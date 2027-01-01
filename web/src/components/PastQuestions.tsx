import { useState, type ReactNode } from 'react';
import { useLibrary } from '../library';
import { when } from './Manage';
import { useBands } from './useBands';

/** A page as it was cited, with what the reader may do with it today. */
export interface PastPage { docId?: string; name: string; page: number; version: number; state: 'current' | 'replaced' | 'closed' | 'deleted'; /** The old page can still be shown. */ visible: boolean }
export interface PastQuestion { id: string; text: string; at: number; result: 'answered' | 'refused' | 'unfinished'; wrong?: boolean; pages: PastPage[] }

interface Props {
  items: PastQuestion[];
  onAsk: (question: string) => void;
  onForget: (id: string) => void;
  /** Shows the comparison in place of the pages. */
  compare: (page: PastPage, close: () => void) => ReactNode;
  /** Set when there are older questions to fetch. */
  onMore?: () => void;
}

const say = (p: PastPage) => ({
  deleted: 'This document has been deleted.',
  closed: 'You can no longer open this document.',
  replaced: `From version ${p.version}. It has been replaced, so ask again for today’s answer.`,
  current: `Version ${p.version}, still current.`,
})[p.state];

/** Your own questions, each still tied to the pages that answered it. */
export function PastQuestions({ items, onAsk, onForget, compare, onMore }: Props) {
  const { Sheet } = useLibrary();
  const [picked, setPicked] = useState('');
  const [comparing, setComparing] = useState<PastPage | null>(null);
  const item = items.find((e) => e.id === picked) ?? items[0];
  const pages = item?.pages ?? [];
  const { box, paths } = useBands(pages.map((_, i) => ['asked', `page-${i}`]));

  if (!item) return <main className="cloth"><h1>No questions yet</h1><p className="lead">What you ask is kept here, for you to find again or delete.</p><a className="run go" href="#ask">Ask something</a></main>;

  return (
    <main className="split">
      <section className="list asked" aria-label="Your questions">
        <h1>Your questions</h1>
        <ul>{items.map((e) => (
          <li key={e.id}><button className={e === item ? 'is-active' : ''} aria-pressed={e === item} onClick={() => { setPicked(e.id); setComparing(null); }}>
            <b>{e.text}</b><span>{when(e.at)}{{ answered: '', refused: ', not answered', unfinished: ', not finished' }[e.result]}{e.wrong ? ', marked as wrong' : ''}</span>
          </button></li>
        ))}</ul>
        {onMore && <button className="plain" onClick={onMore}>Show older questions</button>}
      </section>
      {comparing ? compare(comparing, () => setComparing(null)) : (
        <section className="access past" aria-label="Its sources" key={item.id}>
          <div className="trace" ref={box}>
            <svg aria-hidden="true">{paths.map((p) => <path key={`${item.id}${p.key}`} d={p.d} />)}</svg>
            <div className={`trace-question${pages.length ? '' : ' is-none'}`} data-band="asked">
              <p>{when(item.at)}</p><h2>{item.text}</h2>
              {!pages.length && <p>{item.result === 'unfinished' ? 'This ended before there was an answer.' : 'The documents you could read then did not answer this. That may have changed.'}</p>}
              <div className="row"><button className="run" onClick={() => onAsk(item.text)}>Ask it again</button><button className="plain" onClick={() => onForget(item.id)}>Delete</button></div>
            </div>
            <div className="trace-pages">{pages.map((p, i) => (
              <figure key={i} className={p.state === 'closed' || p.state === 'deleted' ? 'is-shut' : ''}>
                <div className="mini" data-band={`page-${i}`} aria-hidden="true">{p.docId && p.visible ? <Sheet docId={p.docId} page={p.page} version={p.version} small /> : null}</div>
                <figcaption><b>{p.name}</b>, page {p.page}
                  <span>{say(p)}</span>
                  {p.state === 'replaced' && <button className="plain" onClick={() => setComparing(p)}>See what changed</button>}
                </figcaption>
              </figure>
            ))}</div>
          </div>
          <p>Only you see this list. Deleting a question removes its text everywhere. The log keeps the time and the pages, for the auditor.</p>
        </section>
      )}
    </main>
  );
}
