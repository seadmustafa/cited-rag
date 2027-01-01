import type { Search, Stage } from '../useSearch';

const order: Stage[] = ['idle', 'scope', 'meaning', 'words', 'merged', 'reranked', 'done'];

interface Props {
  search: Search;
  /** All pages there are. Only the demo says so, a real reader is never told. */
  outOf?: number;
  /** Only in the demo, where the search is played slowly. */
  onSkip?: () => void;
  /** Research takes a while, and the first claims are there early. */
  onRead: () => void;
  onAgain: () => void;
}

export function SearchStatus({ search, outOf, onSkip, onRead, onAgain }: Props) {
  const at = order.indexOf(search.stage);
  const number = (n: number, of: string) => `${n} ${of}${n === 1 ? '' : 's'}`;
  const steps: [Stage, string, string][] = [
    ['scope', 'Check access', outOf === undefined ? number(search.readablePages, 'page') : `${search.readablePages} of ${outOf} pages`],
    ['meaning', 'Search by meaning', number(search.trace.meaning.length, 'passage')],
    ['words', 'Search by words', number(search.trace.words.length, 'passage')],
    ['merged', 'Merge both lists', number(search.trace.merged.length, 'passage')],
    ['reranked', 'Re-rank', `${search.kept.length} kept`],
  ];
  const head = <><h1>{search.asked}</h1>{search.asked !== search.question && <p className="means">Searching for “{search.question}”</p>}</>;
  if (search.trouble)
    return (
      <div className="status">
        {head}
        <p className="trouble" role="alert">{search.trouble.message}</p>
        {search.trouble.kind !== 'expired' && <button className="run" onClick={onAgain}>Ask again</button>}
      </div>
    );
  return (
    <div className="status">
      {head}
      {search.research ? (
        <ol className="steps" aria-live="polite">
          {!search.steps.length && <li className="is-searching"><span>Divide the question into steps</span><b>Thinking</b></li>}
          {search.steps.map((s) => (
            <li key={s.id} className={`is-${s.state}`}>
              <span>{s.question}</span><b>{{ waiting: '', searching: 'Searching', found: 'Found', quoted: 'Passages found', nothing: 'Nothing found' }[s.state]}</b>
              {s.because && <small>{s.because}</small>}
            </li>
          ))}
        </ol>
      ) : (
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
      )}
      {onSkip ? <button className="quiet" onClick={onSkip}>Skip to the answer</button>
        : search.claims.length > 0 ? <button className="quiet" onClick={onRead}>Read what has been found so far</button>
        : search.stage === 'reranked' && <p className="writing" role="status">Reading the kept passages<i /></p>}
    </div>
  );
}
