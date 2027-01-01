import { useEffect, useRef, useState } from 'react';

/** Where an element rests in the layout. An entry animation moves what is seen, not this. */
export function rest(el: HTMLElement) {
  let [left, top] = [0, 0];
  for (let e: HTMLElement | null = el; e; e = e.offsetParent as HTMLElement | null) { left += e.offsetLeft; top += e.offsetTop; }
  const [width, height] = [el.offsetWidth, el.offsetHeight];
  return { left, top, width, height, right: left + width, bottom: top + height };
}

/** Draws a filled band between pairs of elements, the same stroke that joins a claim to its source. */
export function useBands(pairs: [from: string, to: string][]) {
  const box = useRef<HTMLDivElement>(null);
  const [paths, setPaths] = useState<{ key: string; d: string }[]>([]);
  const wanted = pairs.map((p) => p.join('>')).join('|');

  useEffect(() => {
    const root = box.current;
    if (!root) return;
    const draw = () => {
      const o = rest(root);
      const at = (id: string) => { const el = root.querySelector<HTMLElement>(`[data-band="${id}"]`); return el && rest(el); };
      const keys = wanted.split('|').filter(Boolean);
      // Bands that share an end share its height.
      const slice = (r: ReturnType<typeof rest>, all: string[], key: string) => {
        const h = r.height / all.length;
        const top = r.top + all.indexOf(key) * h;
        return [top, top + h];
      };
      setPaths(keys.flatMap((key) => {
        const [from, to] = key.split('>');
        const [a, b] = [at(from), at(to)];
        if (!a?.width || !b?.width) return [];
        // A tall block, such as the person, sends each band straight across.
        const tall = a.height > b.height * 2;
        const [a1, a2] = tall ? [b.top, b.bottom] : slice(a, keys.filter((k) => k.startsWith(`${from}>`)), key);
        const [b1, b2] = slice(b, keys.filter((k) => k.endsWith(`>${to}`)), key);
        const [x1, x2] = [a.right - o.left - 1, b.left - o.left + 1];
        const m = (x1 + x2) / 2;
        const y = (v: number) => v - o.top;
        return [{ key, d: `M${x1} ${y(a1)}C${m} ${y(a1)} ${m} ${y(b1)} ${x2} ${y(b1)}V${y(b2)}C${m} ${y(b2)} ${m} ${y(a2)} ${x1} ${y(a2)}Z` }];
      }));
    };
    draw();
    const observer = new ResizeObserver(draw);
    observer.observe(root);
    return () => observer.disconnect();
  }, [wanted]);

  return { box, paths };
}
