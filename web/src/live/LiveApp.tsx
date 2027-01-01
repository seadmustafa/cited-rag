import { useCallback, useEffect, useMemo, useState } from 'react';
import { createHttpClient } from '../api/client';
import { createApi } from '../api/http';
import type { components } from '../api/schema';
import { Trouble } from '../api/trouble';
import { roleNames } from '../access';
import type { Session } from '../auth';
import { Account } from '../components/Account';
import { AskBar } from '../components/AskBar';
import { Stopped } from '../components/Enter';
import { PageDialog } from '../components/PageDialog';
import { Reading } from '../components/Reading';
import { SearchStatus } from '../components/SearchStatus';
import { Table } from '../components/Table';
import type { RagClient } from '../engine/types';
import { LibraryProvider } from '../library';
import { useOrigins, useView } from '../useDesk';
import { ended, useSearch, type Search } from '../useSearch';
import { triesFor } from './examples';
import { createLiveLibrary } from './library';
import { LiveHistory } from './LiveHistory';

type Me = components['schemas']['Me'];
type Document = components['schemas']['Document'];

/** The app on the real API. The server knows who is signed in and what they may read. This page only asks. */
export function LiveApp({ session }: { session: Session }) {
  const api = useMemo(() => createApi(session.token), [session]);
  const [me, setMe] = useState<Me | null>(null);
  const [trouble, setTrouble] = useState<Trouble | null>(null);
  useEffect(() => { api.get('/api/me').then(setMe, (e: unknown) => setTrouble(e instanceof Trouble ? e : new Trouble('failed'))); }, [api]);

  if (trouble?.kind === 'refused')
    return <Stopped title="No way in yet"><p className="enter-lead">{trouble.message} Ask an administrator for help.</p><p><button className="is-primary" onClick={session.signOut}>Sign out</button></p></Stopped>;
  if (trouble?.kind === 'expired')
    return <Stopped title="Signed out"><p className="enter-lead">Your sign-in has ended.</p><p><button className="is-primary" onClick={session.signIn}>Sign in again</button></p></Stopped>;
  if (trouble)
    return <Stopped title="The service does not answer"><p className="enter-lead">You are signed in, but the documents cannot be reached right now.</p><p><button className="is-primary" onClick={() => location.reload()}>Try again</button></p></Stopped>;
  return me && <Desk me={me} session={session} api={api} />;
}

const allowed = (wanted: string): 'ask' | 'history' => (wanted === 'history' ? 'history' : 'ask');

function Desk({ me, session, api }: { me: Me; session: Session; api: ReturnType<typeof createApi> }) {
  const [view] = useView(allowed);
  const [documents, setDocuments] = useState<Document[] | null>(null);
  const [turns, setTurns] = useState<Search[]>([]);
  const [research, setResearch] = useState(false);
  const [early, setEarly] = useState(false);
  const [expired, setExpired] = useState(false);
  const [notice, setNotice] = useState('');
  const [open, setOpen] = useState<{ docId: string; page: number; from: DOMRect | null } | null>(null);

  const live = useMemo(() => createLiveLibrary(api), [api]);
  const library = useMemo(() => live.with(documents ?? []), [live, documents]);
  const client = useMemo((): RagClient => {
    const http = createHttpClient(api);
    return { async *ask(...question) { for await (const e of http.ask(...question)) { live.notice(e); yield e; } } };
  }, [api, live]);

  /** Every failure ends here. An ended sign-in covers the page, and what was on it stays. */
  const fail = useCallback((e: unknown) => {
    if (e instanceof Trouble && e.kind === 'expired') setExpired(true);
    else setNotice(e instanceof Trouble ? e.message : 'This did not work. Try again in a moment.');
  }, []);

  const { search, ask, clear: clearSearch, show } = useSearch(client, (s) => {
    setTurns((t) => [...t, s]);
    if (s.trouble?.kind === 'expired') setExpired(true);
  });
  const { origins, forget } = useOrigins(search, library.place);

  // Rights and versions change, so the table is laid again whenever the reader comes back to it.
  const atTable = view === 'ask' && !search;
  useEffect(() => {
    if (!atTable) return;
    let gone = false;
    api.get('/api/documents').then((d) => { if (!gone) { setDocuments(d); setNotice(''); } }, (e) => { if (!gone) fail(e); });
    return () => { gone = true; };
  }, [atTable, api, fail]);

  const clear = useCallback(() => { clearSearch(); setTurns([]); }, [clearSearch]);

  /** @param follows the run that it leans on. Without it, `stay` keeps the question in this conversation */
  const start = (asked: string, { follows, stay = !!follows, several = research }: { follows?: string; stay?: boolean; several?: boolean } = {}) => {
    setResearch(several);
    setEarly(false);
    if (!stay) setTurns([]);
    forget();
    scrollTo({ top: 0 });
    void ask(asked, me.id, several, { follows });
  };
  /** The same words again, in the same place of the conversation. */
  const again = (s: Search) => {
    setTurns((t) => t.filter((x) => x !== s));
    start(s.asked, { follows: s.follows, stay: true, several: s.research });
  };

  const reading = view === 'ask' && !!search && (search.stage === 'done' || (search.claims.length > 0 && (!search.research || early || ended(search))));
  const roles = me.roles.map((r) => roleNames[r]).join(', ') || 'Reader';
  const tries = triesFor(me.organisation);

  return (
    <LibraryProvider value={library}>
      <div className={`app${reading ? ' is-reading' : ''}`}>
        <nav className="bar">
          <span className="name">Cited RAG</span>
          <div className="links">
            <a href="#ask" aria-current={view === 'ask' ? 'page' : undefined} onClick={clear}>Ask</a>
            {me.organisation && <a href="#history" aria-current={view === 'history' ? 'page' : undefined}>History</a>}
          </div>
          <Account name={me.name} email={me.email} org={me.organisation} status={roles} roles={roles} onSignOut={session.signOut} onAccount={session.account} />
        </nav>

        {!me.organisation ? (
          <main className="library"><div className="intro"><h1>You run the platform</h1><p className="lead">You belong to no organisation, so there is nothing for you to read or ask. The screen for organisations is not connected to the service yet.</p></div></main>
        ) : view === 'history' ? (
          <LiveHistory api={api} library={library} onTrouble={fail} onAsk={(q) => { location.hash = 'ask'; start(q, { several: false }); }} />
        ) : reading ? (
          <Reading key={search.id} search={search} origins={origins.current} turns={turns.includes(search) ? turns : [...turns, search]} onTurn={(t) => { forget(); show(t); }}
            onAsk={(q) => start(q, { follows: search.runId, stay: true })} onAlone={() => start(search.asked, { stay: true })} onAgain={() => again(search)}
            onWrong={async () => { try { await api.send('POST', '/api/questions/{id}/feedback', { id: search.runId! }); } catch (e) { if (e instanceof Trouble && e.kind === 'expired') setExpired(true); throw e; } }}
            research={research} onMode={setResearch} />
        ) : (
          <main className="library">
            {search ? <SearchStatus search={search} onRead={() => setEarly(true)} onAgain={() => again(search)} /> : (
              <div className="intro">
                <h1>Ask the documents of {me.organisation}</h1>
                <AskBar label={research ? 'Ask something that takes several searches' : 'Type a question'} onAsk={(q) => start(q)} research={research} onMode={setResearch} />
                {tries && <div className="tries">{(research ? tries.research : tries.quick).map((q) => <button key={q} onClick={() => start(q)}>{q}</button>)}</div>}
              </div>
            )}
            {documents?.length === 0 && <p className="lead">No document is open to you yet. Ask your administrator to add you to a group.</p>}
            <Table search={search} onOpen={(docId, page, from) => !search && setOpen({ docId, page, from })} />
          </main>
        )}

        {notice && <div className="toast" role="alert"><p>{notice}</p><button onClick={() => setNotice('')}>Close</button></div>}
        {expired && <Expired onSignIn={session.signIn} onStay={() => setExpired(false)} />}
        {open && <PageDialog {...open} onTurn={(page) => setOpen({ ...open, page, from: null })} onClose={() => setOpen(null)} />}
      </div>
    </LibraryProvider>
  );
}

/** What was on the page stays readable. Everything new needs a sign-in. */
function Expired({ onSignIn, onStay }: { onSignIn: () => void; onStay: () => void }) {
  return (
    <dialog className="expired" aria-labelledby="expired" ref={(d) => { if (d && !d.open) d.showModal(); }} onClose={onStay}>
      <h2 id="expired">You are signed out</h2>
      <p>Your sign-in has ended. What is on this page stays until you leave it.</p>
      <div className="row"><button className="run" onClick={onSignIn}>Sign in again</button><button className="plain" onClick={(e) => e.currentTarget.closest('dialog')!.close()}>Keep reading</button></div>
    </dialog>
  );
}
