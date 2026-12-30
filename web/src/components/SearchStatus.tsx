import { pageCount, readablePages } from '../engine';
import type { Readable } from '../engine/types';
import type { Search, Stage } from '../useSearch';

const order: Stage[] = ['idle', 'scope', 'meaning', 'words', 'merged', 'reranked', 'done'];

export function SearchStatus({ search, org, readable, onSkip }: { search: Search; org: string; readable: Readable; onSkip: () => void }) {
  const at = order.indexOf(search.stage);
  const steps: [Stage, string, string][] = [
    ['scope', 'Check access', `${readablePages(readable)} of ${pageCount(org)} pages`],
    ['meaning', 'Search by meaning', `${search.trace.meaning.length} passages`],
    ['words', 'Search by words', `${search.trace.words.length} passages`],
    ['merged', 'Merge both lists', `${search.trace.merged.length} passages`],
    ['reranked', 'Re-rank', `${search.kept.length} kept`],
  ];
  if (search.research)
    return (
      <div className="status">
        <h1>{search.asked}</h1>{search.asked !== search.question && <p className="means">Searching for “{search.question}”</p>}
        <ol className="steps" aria-live="polite">
          {search.steps.map((s) => (
            <li key={s.id} className={`is-${s.state}`}>
              <span>{s.question}</span><b>{{ waiting: '', searching: 'Searching', found: 'Found', nothing: 'Nothing found' }[s.state]}</b>
              {s.because && <small>{s.because}</small>}
            </li>
          ))}
        </ol>
        <button className="quiet" onClick={onSkip}>Skip to the answer</button>
      </div>
    );
  return (
    <div className="status">
      <h1>{search.asked}</h1>{search.asked !== search.question && <p className="means">Searching for “{search.question}”</p>}
      <ol aria-live="polite">
        {steps.map(([id, label, result]) => {
          const i = order.indexOf(id);
          return (
            <li key={id} className={`step-${id}${i <= at ? ' is-on' : ''}${i === at ? ' is-now' : ''}`}>
              <span>{label}</span><b>{i <= at ? result : ''}</b>
            </li>
          );
        })}
      </ol>
      <button className="quiet" onClick={onSkip}>Skip to the answer</button>
    </div>
  );
}
