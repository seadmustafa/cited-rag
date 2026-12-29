import { docs } from '../data/corpus';
import { canRead, pageCount } from '../engine';
import type { Search, Stage } from '../useSearch';

const order: Stage[] = ['idle', 'scope', 'meaning', 'words', 'merged', 'reranked', 'done'];

export function SearchStatus({ search, onSkip }: { search: Search; onSkip: () => void }) {
  const at = order.indexOf(search.stage);
  const readable = docs.filter((d) => canRead(search.reader, d.id)).reduce((n, d) => n + d.pages.length, 0);
  const steps: [Stage, string, string][] = [
    ['scope', 'Check access', `${readable} of ${pageCount} pages`],
    ['meaning', 'Search by meaning', `${search.trace.meaning.length} passages`],
    ['words', 'Search by words', `${search.trace.words.length} passages`],
    ['merged', 'Merge both lists', `${search.trace.merged.length} passages`],
    ['reranked', 'Re-rank', `${search.kept.length} kept`],
  ];
  return (
    <div className="status">
      <h1>{search.question}</h1>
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
