import { useMemo, type CSSProperties } from 'react';
import { pageKey, useLibrary, type Mark, type Paper } from '../library';
import type { Search } from '../useSearch';

interface Props {
  search: Search | null;
  onOpen: (docId: string, page: number, from: DOMRect) => void;
}

/** A large library does not fit on a table. What a search finds always gets a place. */
const MOST_PAGES = 5, MOST_PAPERS = 24;

/** Which passages carry which ink at this moment of the search. */
export function marksFor(search: Search | null): Map<string, Mark> {
  const marks = new Map<string, Mark>();
  if (!search) return marks;
  if (search.stage === 'reranked' || search.stage === 'done') {
    search.kept.forEach((id) => marks.set(id, 'cited'));
    return marks;
  }
  search.trace.meaning.forEach((r) => marks.set(r.id, 'meaning'));
  search.trace.words.forEach((r) => marks.set(r.id, marks.has(r.id) ? 'both' : 'words'));
  if (search.stage === 'steps') search.kept.forEach((id) => marks.set(id, 'cited'));
  return marks;
}

/** The pages of one document that lie on the table: the found ones, and the first ones while there is room. */
export function laidOut(pages: number, found: number[]): number[] {
  const some = new Set(found.filter((n) => n <= pages).slice(0, MOST_PAGES));
  for (let n = 1; n <= pages && some.size < MOST_PAGES; n++) some.add(n);
  return [...some].sort((a, b) => a - b);
}

export function Table({ search, onOpen }: Props) {
  const { papers, place, Sheet } = useLibrary();
  const marks = useMemo(() => marksFor(search), [search]);
  const at = (id: string) => { const p = place(id); return p ? [p] : []; };
  const lit = new Set([...marks.keys()].flatMap(at).map(pageKey));
  const keeps = search?.stage === 'steps' || search?.stage === 'reranked' || search?.stage === 'done';
  const kept = [...new Set(keeps ? search.kept.flatMap(at).map(pageKey) : [])];
  const found = (d: Paper) => [...kept, ...lit].filter((k) => k.startsWith(`${d.id}-`)).map((k) => Number(k.slice(d.id.length + 1)));
  const shown = papers.length <= MOST_PAPERS ? papers : [...papers].sort((a, b) => Number(found(b).length > 0) - Number(found(a).length > 0)).slice(0, MOST_PAPERS);

  return (
    <>
      <div className={`table${lit.size > 0 ? ' is-busy' : ''}`}>
        {shown.map((doc, d) => (
          <figure key={doc.id} className={`fan${doc.open ? '' : ' is-closed'}`}>
            <div className="fan-pages">
              {laidOut(doc.pages, found(doc)).map((page, i) => {
                const key = `${doc.id}-${page}`;
                const rank = kept.indexOf(key) + 1;
                const tilt = ((d * 7 + i * 5) % 5) - 2;
                return (
                  <button
                    key={key}
                    data-page={key}
                    className={`leaf${lit.has(key) ? ' is-lit' : ''}${rank ? ' is-kept' : ''}`}
                    style={{ '--tilt': `${tilt * 0.7}deg`, '--i': i, '--d': d } as CSSProperties}
                    disabled={!doc.open}
                    aria-label={doc.open ? `Open ${doc.short}, page ${page}` : `${doc.short}, page ${page}, withheld`}
                    onClick={(e) => onOpen(doc.id, page, e.currentTarget.getBoundingClientRect())}
                  >
                    <span className="leaf-turn">
                      <span className="leaf-front" aria-hidden="true"><Sheet docId={doc.id} page={page} version={doc.version} marks={marks} small /></span>
                      <span className="leaf-back" aria-hidden="true" />
                    </span>
                    {rank > 0 && <b className="rank">{rank}</b>}
                  </button>
                );
              })}
            </div>
            <figcaption>{doc.short}{!doc.open && <span>Withheld</span>}{doc.pages > MOST_PAGES && <span>{doc.pages} pages</span>}</figcaption>
          </figure>
        ))}
      </div>
      {shown.length < papers.length && <p className="more">{papers.length - shown.length} more documents are searched too.</p>}
    </>
  );
}
