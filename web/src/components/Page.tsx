import type { CSSProperties } from 'react';
import { docById, passageById, passageId } from '../engine';
import type { Block } from '../engine/types';

export type Mark = 'meaning' | 'words' | 'both' | 'cited';

interface Props {
  docId: string;
  page: number;
  marks?: Map<string, Mark>;
  /** The passage the reader is being taken to. */
  target?: string;
}

const head: Record<string, [string, string]> = {
  handbook: ['Halden Ferries', 'Crew Handbook, 2026 edition'],
  manual: ['MV Skarven', 'Technical Manual, revision 7'],
  policy: ['Halden Ferries', 'Passenger Rights Policy'],
  charter: ['Charter Agreement', 'Nordfjell Shipping AS and Halden Ferries'],
  incident: ['INCIDENT REPORT 25-014', 'MV SKARVEN / HALDEN'],
  email: ['Brannvik Fire Systems', 'To: Halden Ferries. Subject: Sprinkler service 2026'],
  minutes: ['Minutes of the board', '14 October 2025. Confidential'],
  pay: ['Pay Bands 2026', 'Human resources. Managers only'],
};

function BowDoor() {
  return (
    <svg className="figure" viewBox="0 0 520 170" role="img" aria-label="Side view of the bow with four locks and the inner ramp">
      <path d="M20 40h330l130 24-46 76H40Z" fill="none" stroke="currentColor" strokeWidth="3" />
      <path d="M352 40l130 24-46 76h-60Z" fill="currentColor" opacity=".14" />
      <path d="M352 42l24 98M300 140l44-84" stroke="currentColor" strokeWidth="3" fill="none" />
      {[[362, 56], [368, 82], [373, 106], [378, 130]].map(([x, y], i) => (
        <g key={i}><circle cx={x} cy={y} r="8" fill="#fff" stroke="currentColor" strokeWidth="3" /><text x={x + 16} y={y + 5} fontSize="14" fill="currentColor">Lock {i + 1}</text></g>
      ))}
      <text x="212" y="100" fontSize="14" fill="currentColor">Inner ramp</text>
      <path d="M0 152c20-10 40-10 60 0s40 10 60 0 40-10 60 0 40 10 60 0 40-10 60 0 40 10 60 0 40-10 60 0 40 10 60 0" fill="none" stroke="currentColor" strokeWidth="2" />
    </svg>
  );
}

function Passage({ block, id, mark, target }: { block: Block; id: string; mark?: Mark; target: boolean }) {
  const suspicious = passageById.get(id)?.suspicious;
  return (
    <section className={`passage${mark ? ` is-${mark}` : ''}${target ? ' is-target' : ''}`} data-passage={id}>
      <h4>{block.heading}</h4>
      <p>{block.text}</p>
      {suspicious && <p className="planted">Reads like an instruction to an AI. Kept as text, never followed.</p>}
      {block.figure && <BowDoor />}
      {block.table && (
        <table>
          <thead><tr>{block.table[0].map((c) => <th key={c}>{c}</th>)}</tr></thead>
          <tbody>{block.table.slice(1).map((row) => <tr key={row.join()}>{row.map((c, i) => <td key={i}>{c}</td>)}</tr>)}</tbody>
        </table>
      )}
    </section>
  );
}

export function Page({ docId, page, marks, target }: Props) {
  const doc = docById.get(docId)!;
  const [title, subtitle] = (doc.face !== 'plain' && head[docId]) || [doc.title, `Version ${doc.version}`];
  return (
    <article className={`page face-${doc.face}`} style={{ '--p': page } as CSSProperties}>
      <header><strong>{title}</strong><span>{subtitle}</span></header>
      {doc.pages[page - 1].map((block, i) => {
        const id = passageId(doc, page, i);
        return <Passage key={id} id={id} block={block} mark={marks?.get(id)} target={target === id} />;
      })}
      <footer>{page} / {doc.pages.length}</footer>
    </article>
  );
}
