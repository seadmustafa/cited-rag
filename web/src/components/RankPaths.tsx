import { useEffect, useRef, useState } from 'react';
import type { Trace } from '../engine/types';
import { useLibrary } from '../library';

const columns: [keyof Trace, string][] = [['words', 'Words'], ['meaning', 'Meaning'], ['merged', 'Merged'], ['reranked', 'Re-ranked']];
const ROW = 38;

/** Follows each passage through the four lists. The cited ones are drawn heavy. */
export function RankPaths({ trace, kept }: { trace: Trace; kept: string[] }) {
  const { papers, place } = useLibrary();
  const box = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const observer = new ResizeObserver(([e]) => setWidth(e.contentRect.width));
    observer.observe(box.current!);
    return () => observer.disconnect();
  }, []);

  const ids = trace.reranked.slice(0, 7).map((r) => r.id);
  const labels = Math.min(190, width * 0.42);
  const x = (i: number) => 24 + (i * (width - labels - 48)) / 3;
  const y = (rank: number) => 50 + rank * ROW;
  const drawn = [...ids].sort((a, b) => Number(kept.includes(a)) - Number(kept.includes(b)));

  return (
    <div className="ranks" ref={box}>
      <p>Position of each passage in the four lists. Heavy lines were cited.</p>
      {width > 0 && (
        <svg width={width} height={y(ids.length) - 6} role="img" aria-label="Rank of each passage by words, meaning, merged and re-ranked">
          {columns.map(([id, label], i) => <text key={id} x={x(i)} y="16" textAnchor={i === 0 ? 'start' : 'middle'} dx={i === 0 ? -12 : 0} className="col">{label}</text>)}
          {drawn.map((id) => {
            const points = columns.flatMap(([c], i) => {
              const rank = trace[c].findIndex((r) => r.id === id);
              return rank < 0 || rank > 6 ? [] : [{ i, rank }];
            });
            const d = points.map((p, n) => {
              if (!n) return `M${x(p.i)} ${y(p.rank)}`;
              const q = points[n - 1];
              const m = (x(q.i) + x(p.i)) / 2;
              return `C${m} ${y(q.rank)} ${m} ${y(p.rank)} ${x(p.i)} ${y(p.rank)}`;
            }).join('');
            const p = place(id);
            const rank = ids.indexOf(id);
            return (
              <g key={id} className={kept.includes(id) ? 'is-cited' : ''}>
                <path d={d} pathLength={1} />
                {points.map((pt) => <g key={pt.i}><circle cx={x(pt.i)} cy={y(pt.rank)} r="11" /><text x={x(pt.i)} y={y(pt.rank) + 4.5} textAnchor="middle" className="n">{pt.rank + 1}</text></g>)}
                <foreignObject x={x(3) + 20} y={y(rank) - 18} width={labels} height="36"><div className="lab"><b>{p?.heading || p?.title}</b><span>{papers.find((d) => d.id === p?.docId)?.short ?? p?.title}</span></div></foreignObject>
              </g>
            );
          })}
        </svg>
      )}
    </div>
  );
}
