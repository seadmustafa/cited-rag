import { useMemo, type CSSProperties } from 'react';
import { docs } from '../data/corpus';
import { passageById } from '../engine';
import type { Readable } from '../engine/types';
import type { Search } from '../useSearch';
import { Page, type Mark } from './Page';

interface Props {
  org: string;
  readable: Readable;
  search: Search | null;
  onOpen: (docId: string, page: number, from: DOMRect) => void;
}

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

export const pageKey = (id: string) => {
  const p = passageById.get(id)!;
  return `${p.docId}-${p.page}`;
};

export function Table({ org, readable, search, onOpen }: Props) {
  const marks = useMemo(() => marksFor(search), [search]);
  const lit = new Set([...marks.keys()].map(pageKey));
  const kept = [...new Set(search?.stage === 'steps' || search?.stage === 'reranked' || search?.stage === 'done' ? search.kept.map(pageKey) : [])];
  const busy = lit.size > 0;

  return (
    <div className={`table${busy ? ' is-busy' : ''}`}>
      {docs.filter((doc) => doc.org === org).map((doc, d) => {
        const open = readable.has(doc.id);
        return (
          <figure key={doc.id} className={`fan${open ? '' : ' is-closed'}`}>
            <div className="fan-pages">
              {doc.pages.map((_, i) => {
                const page = i + 1;
                const key = `${doc.id}-${page}`;
                const rank = kept.indexOf(key) + 1;
                const tilt = ((d * 7 + i * 5) % 5) - 2;
                return (
                  <button
                    key={key}
                    data-page={key}
                    className={`leaf${lit.has(key) ? ' is-lit' : ''}${rank ? ' is-kept' : ''}`}
                    style={{ '--tilt': `${tilt * 0.7}deg`, '--i': i, '--d': d } as CSSProperties}
                    disabled={!open}
                    aria-label={open ? `Open ${doc.short}, page ${page}` : `${doc.short}, page ${page}, withheld`}
                    onClick={(e) => onOpen(doc.id, page, e.currentTarget.getBoundingClientRect())}
                  >
                    <span className="leaf-turn">
                      <span className="leaf-front" aria-hidden="true"><Page docId={doc.id} page={page} marks={marks} /></span>
                      <span className="leaf-back" aria-hidden="true" />
                    </span>
                    {rank > 0 && <b className="rank">{rank}</b>}
                  </button>
                );
              })}
            </div>
            <figcaption>{doc.short}{!open && <span>Withheld</span>}</figcaption>
          </figure>
        );
      })}
    </div>
  );
}
