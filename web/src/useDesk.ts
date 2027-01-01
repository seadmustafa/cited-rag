import { useCallback, useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { pageKey, type Place } from './library';
import { still } from './motion';
import type { Search } from './useSearch';

export const wantedView = () => location.hash.slice(1);

/** The screen in the address, if this person may see it. */
export function useView<V extends string>(allowed: (wanted: string) => V) {
  const [view, setView] = useState<V>(() => allowed(wantedView()));
  useEffect(() => {
    const go = () => { setView(allowed(wantedView())); scrollTo({ top: 0 }); };
    // The marker under the menu slides to the new screen while the old one leaves.
    const turn = () => ('startViewTransition' in document && !still() ? void document.startViewTransition(() => flushSync(go)) : go());
    go();
    addEventListener('hashchange', turn);
    return () => removeEventListener('hashchange', turn);
  }, [allowed]);
  return [view, setView] as const;
}

/** Remembers where the kept pages lie just before the table gives way to the reading view. */
export function useOrigins(search: Search | null, place: (id: string) => Place | undefined) {
  const origins = useRef(new Map<string, DOMRect>());
  useEffect(() => {
    if (search?.stage !== 'reranked' && search?.stage !== 'steps') return;
    const measure = () => {
      const found = search.kept.flatMap((id) => {
        const p = place(id);
        const el = p && document.querySelector(`[data-page="${pageKey(p)}"]`);
        return el ? [[pageKey(p), el.getBoundingClientRect()] as const] : [];
      });
      // The table may be gone already. Then the last measurement is the right one.
      if (found.length) origins.current = new Map(found);
    };
    measure();
    const timer = setTimeout(measure, 700);
    return () => clearTimeout(timer);
  }, [search, place]);
  const forget = useCallback(() => { origins.current = new Map(); }, []);
  return { origins, forget };
}
