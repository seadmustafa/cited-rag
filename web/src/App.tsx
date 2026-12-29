import { flushSync } from 'react-dom';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { apply, areasFor, configOf, createInitialState, personOf, readableFor, roleNames, sourceNames, type Area, type Command } from './access';
import { AskBar } from './components/AskBar';
import { Documents } from './components/Documents';
import { Log } from './components/Log';
import type { ManageProps } from './components/Manage';
import { Organisations } from './components/Organisations';
import { PageDialog } from './components/PageDialog';
import { People } from './components/People';
import { Quality } from './components/Quality';
import { Reading } from './components/Reading';
import { Review } from './components/Review';
import { SearchStatus } from './components/SearchStatus';
import { Settings } from './components/Settings';
import { pageKey, Table } from './components/Table';
import { examples } from './data/questions';
import { pageCount, readablePages } from './engine';
import { createLocalClient } from './engine/client';
import { still } from './motion';
import { useSearch, type Search } from './useSearch';

type View = 'ask' | Area;
const screens: Record<Area, { name: string; Screen: (props: ManageProps) => React.JSX.Element }> = {
  organisations: { name: 'Organisations', Screen: Organisations },
  people: { name: 'People', Screen: People },
  documents: { name: 'Documents', Screen: Documents },
  review: { name: 'Review', Screen: Review },
  log: { name: 'Log', Screen: Log },
  settings: { name: 'Settings', Screen: Settings },
  quality: { name: 'Quality', Screen: Quality },
};
const wantedView = () => location.hash.slice(1) as View;

export function App() {
  const [state, setState] = useState(createInitialState);
  const [actorId, setActorId] = useState('ines');
  const [view, setView] = useState<View>('ask');
  const [research, setResearch] = useState(false);
  const [open, setOpen] = useState<{ docId: string; page: number; from: DOMRect | null } | null>(null);
  const origins = useRef(new Map<string, DOMRect>());
  const latest = useRef(state);
  latest.current = state;

  const actAs = useCallback((who: string, command: Command) => setState((s) => apply(s, who, command)), []);
  
  const client = useMemo(() => createLocalClient((id) => ({ readable: readableFor(latest.current, id), config: configOf(latest.current, personOf(latest.current, id).org) })), []);
  const { search, ask, clear } = useSearch(client, (s: Search) => {
    const refused = !!s.refusal;
    actAs(s.personId, {
      do: 'asked', question: s.question, refused,
      result: refused ? 'Refused' : s.research ? `Answered in ${s.steps.length} ${s.steps.length === 1 ? 'step' : 'steps'}` : 'Answered',
      sources: sourceNames(s.answer?.claims.map((c) => c.passageId) ?? []),
    });
  });

  const act = useCallback((command: Command) => {
    // A new version or a rights change makes an open answer out of date.
    if (command.do !== 'rateWrong') clear();
    actAs(actorId, command);
  }, [actAs, actorId, clear]);

  const actor = personOf(state, actorId);
  const areas = areasFor(actor);
  const operator = actor.roles.includes('operator');
  const allowed = useCallback((v: View) => (areas.includes(v as Area) ? v : operator ? 'organisations' : 'ask'), [areas.join(), operator]);

  useEffect(() => {
    const go = () => { setView(allowed(wantedView())); scrollTo({ top: 0 }); };
    // The marker under the menu slides to the new screen while the old one leaves.
    const turn = () => ('startViewTransition' in document && !still() ? void document.startViewTransition(() => flushSync(go)) : go());
    go();
    addEventListener('hashchange', turn);
    return () => removeEventListener('hashchange', turn);
  }, [allowed]);

  // Remember where the kept pages lie just before the table gives way to the reading view.
  useEffect(() => {
    if (search?.stage !== 'reranked' && search?.stage !== 'steps') return;
    const measure = () => {
      origins.current = new Map(search.kept.flatMap((id) => {
        const el = document.querySelector(`[data-page="${pageKey(id)}"]`);
        return el ? [[pageKey(id), el.getBoundingClientRect()] as const] : [];
      }));
    };
    measure();
    const timer = setTimeout(measure, 700);
    return () => clearTimeout(timer);
  }, [search]);

  const start = useCallback((question: string, several = research) => {
    setResearch(several);
    origins.current = new Map();
    scrollTo({ top: 0 });
    void ask(question, actorId, several);
  }, [ask, actorId, research]);

  const signIn = (id: string) => {
    const next = personOf(state, id);
    const nextAreas = areasFor(next);
    setActorId(id);
    setOpen(null);
    const same = next.org === actor.org;
    if (search && same && next.active && view === 'ask') void ask(search.question, id, search.research);
    else {
      clear();
      const home = next.roles.includes('operator') || next.roles.includes('admin') ? nextAreas[0] : 'ask';
      const target = view !== 'ask' && nextAreas.includes(view as Area) ? view : home ?? 'ask';
      history.replaceState(null, '', `#${target}`);
      setView(target);
    }
  };

  const org = state.orgs.find((o) => o.id === actor.org);
  const readable = readableFor(state, actorId);
  const withheld = org ? pageCount(org.id) - readablePages(readable) : 0;
  const tries = examples[org?.id ?? ''];
  const reading = view === 'ask' && search?.stage === 'done';
  const Screen = view === 'ask' ? null : screens[view].Screen;

  return (
    <div className={`app${reading ? ' is-reading' : ''}`}>
      <nav className="bar">
        <span className="name">Cited RAG</span>
        <div className="links">
          {!operator && <a href="#ask" aria-current={view === 'ask' ? 'page' : undefined} onClick={clear}>Ask</a>}
          {areas.map((a) => <a key={a} href={`#${a}`} aria-current={view === a ? 'page' : undefined}>{screens[a].name}</a>)}
        </div>
        <label className="who" htmlFor="person">
          <span>Signed in as</span>
          <select id="person" value={actorId} onChange={(e) => signIn(e.target.value)}>
            {state.orgs.map((o) => (
              <optgroup key={o.id} label={o.name}>
                {state.people.filter((p) => p.org === o.id && !p.invited).map((p) => <option key={p.id} value={p.id}>{p.name}, {p.active ? p.roles.map((r) => roleNames[r].toLowerCase()).join(' and ') || 'reader' : 'suspended'}</option>)}
              </optgroup>
            ))}
            <optgroup label="Platform">{state.people.filter((p) => !p.org).map((p) => <option key={p.id} value={p.id}>{p.name}, platform operator</option>)}</optgroup>
          </select>
        </label>
      </nav>

      {Screen ? <Screen key={actorId} state={state} actorId={actorId} act={act} /> : reading ? (
        <Reading key={`${search.question}-${search.personId}-${search.research}`} search={search} origins={origins.current} onAsk={start} onWrong={() => act({ do: 'rateWrong', question: search.question })} research={research} onMode={setResearch} />
      ) : (
        <main className="library">
          {search ? <SearchStatus search={search} org={org!.id} readable={readable} onSkip={() => ask(search.question, search.personId, search.research, 0)} /> : (
            <div className="intro">
              <h1>{!actor.active ? 'This account is suspended' : !org?.active ? `${org?.name} is suspended` : `Ask the documents of ${org.name}`}</h1>
              {actor.active && org?.active && <>
                <AskBar label={research ? 'Ask something that takes several searches' : 'Type a question'} onAsk={start} research={research} onMode={setResearch} />
                <div className="tries">{(research ? tries?.research : tries?.quick)?.map((q) => <button key={q} onClick={() => start(q)}>{q}</button>)}</div>
              </>}
            </div>
          )}
          {org && <Table org={org.id} readable={readable} search={search} onOpen={(docId, page, from) => !search && setOpen({ docId, page, from })} />}
          <div className="demo">
            <p>A demo with invented companies and documents. {withheld > 0 && `${withheld === 1 ? 'One page is' : `${withheld} pages are`} withheld from ${actor.name}, shown here face down. A real reader would not be told.`}</p>
            {actorId === 'ines' && !search && <p>There is more behind other accounts: <button onClick={() => signIn('mira')}>administrator</button>, <button onClick={() => signIn('tomas')}>document owner</button>, <button onClick={() => signIn('jonas')}>auditor</button>, <button onClick={() => signIn('sami')}>platform operator</button>.</p>}
          </div>
        </main>
      )}

      {open && <PageDialog {...open} onTurn={(page) => setOpen({ ...open, page, from: null })} onClose={() => setOpen(null)} />}
    </div>
  );
}
