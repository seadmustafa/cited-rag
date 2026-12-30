import { useState } from 'react';
import { historyOf, readableFor, type CitedPage } from '../access';
import { docById, oldVersions } from '../engine';
import { Compare } from './Compare';
import { when, type ManageProps } from './Manage';
import { Page } from './Page';
import { useBands } from './useBands';

/** Your own questions, each still tied to the pages that answered it. */
export function History({ state, actorId, act, onAsk }: ManageProps & { onAsk: (question: string) => void }) {
  const items = historyOf(state, actorId);
  const [picked, setPicked] = useState(items[0]?.id ?? 0);
  const [comparing, setComparing] = useState<CitedPage | null>(null);
  const item = items.find((e) => e.id === picked) ?? items[0];
  const mine = readableFor(state, actorId);
  const pages = item?.pages ?? [];
  const { box, paths } = useBands(pages.map((_, i) => ['asked', `page-${i}`]));

  if (!item) return <main className="cloth"><h1>No questions yet</h1><p className="lead">What you ask is kept here, for you to find again or delete.</p><a className="run go" href="#ask">Ask something</a></main>;

  return (
    <main className="split">
      <section className="list asked" aria-label="Your questions">
        <h1>Your questions</h1>
        <ul>{items.map((e) => (
          <li key={e.id}><button className={e === item ? 'is-active' : ''} aria-pressed={e === item} onClick={() => { setPicked(e.id); setComparing(null); }}>
            <b>{e.text}</b><span>{when(e.at)}{e.result === 'Refused' ? ', not answered' : ''}</span>
          </button></li>
        ))}</ul>
      </section>
      {comparing && docById.has(comparing.docId) ? <Compare docId={comparing.docId} version={comparing.version} onClose={() => setComparing(null)} /> : (
        <section className="access past" aria-label="Its sources" key={item.id}>
          <div className="trace" ref={box}>
            <svg aria-hidden="true">{paths.map((p) => <path key={`${item.id}${p.key}`} d={p.d} />)}</svg>
            <div className={`trace-question${pages.length ? '' : ' is-none'}`} data-band="asked">
              <p>{when(item.at)}</p><h2>{item.text}</h2>
              {!pages.length && <p>The documents you could read then did not answer this. That may have changed.</p>}
              <div className="row"><button className="run" onClick={() => onAsk(item.text)}>Ask it again</button><button className="plain" onClick={() => act({ do: 'forget', logId: item.id })}>Delete</button></div>
            </div>
            <div className="trace-pages">{pages.map((p, i) => {
              const doc = docById.get(p.docId);
              const open = !!doc && mine.has(p.docId);
              const newer = open && doc.version > p.version;
              return (
                <figure key={i} className={open ? '' : 'is-shut'}>
                  <div className="mini" data-band={`page-${i}`} aria-hidden="true">{open && !newer && p.page <= doc.pages.length ? <Page docId={p.docId} page={p.page} /> : null}</div>
                  <figcaption><b>{p.name}</b>, page {p.page}
                    <span>{!doc ? 'This document has been deleted.' : !open ? 'You can no longer open this document.' : newer ? `From version ${p.version}. It has been replaced, so ask again for today’s answer.` : `Version ${p.version}, still current.`}</span>
                    {newer && oldVersions.has(p.docId) && <button className="plain" onClick={() => setComparing(p)}>See what changed</button>}
                  </figcaption>
                </figure>
              );
            })}</div>
          </div>
          <p>Only you see this list. Deleting a question removes its text everywhere. The log keeps the time and the pages, for the auditor.</p>
        </section>
      )}
    </main>
  );
}
