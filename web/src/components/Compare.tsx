import { useMemo, useState } from 'react';
import { docById, oldVersions } from '../engine';
import { compare, type Change, type Part } from '../engine/diff';
import { useBands } from './useBands';

const Text = ({ parts, tag: Tag }: { parts: Part[]; tag: 'ins' | 'del' }) => <p>{parts.map((p, i) => (p.own ? <Tag key={i}>{p.text} </Tag> : <span key={i}>{p.text} </span>))}</p>;

interface Props {
  title: string;
  now: number;
  /** The version that is compared with the current one. */
  old: number;
  /** All versions that were replaced. */
  olds: number[];
  rows: Change[];
  onPick: (version: number) => void;
  onClose: () => void;
}

/** Two versions side by side, with the marker from each changed passage to what it became. */
export function Comparison({ title, now, old, olds, rows, onPick, onClose }: Props) {
  const of = (kind: string) => rows.filter((r) => r.kind === kind).length;
  const { box, paths } = useBands(rows.flatMap((r, i) => (r.kind === 'changed' ? [[`old-${i}`, `new-${i}`] as [string, string]] : [])));
  const say = [[of('changed'), 'changed'], [of('added'), 'new'], [of('removed'), 'removed']].filter(([n]) => n).map(([n, w], i) => (i ? `${n} ${w}` : `${n} ${n === 1 ? 'passage' : 'passages'} ${w}`)).join(', ');
  return (
    <section className="access compare" aria-label={`Changes in ${title}`}>
      <header>
        <h2>{say || 'Nothing changed in the text'}</h2>
        <p>{title}. Answers use version {now}. A citation of version {old} still means the older text.</p>
        <div className="row">
          {olds.length > 1 && olds.map((v) => <button key={v} className="plain" aria-pressed={v === old} onClick={() => onPick(v)}>Version {v}</button>)}
          <button className="plain" onClick={onClose}>Close the comparison</button>
        </div>
      </header>
      <div className="versions" ref={box} key={old}>
        <svg aria-hidden="true">{paths.map((p) => <path key={p.key} d={p.d} />)}</svg>
        <article className="was"><h3>Version {old}</h3>{rows.map((r, i) => r.before && (
          <section key={i} data-band={`old-${i}`} className={`is-${r.kind}`}><h4>{r.heading}{r.kind === 'removed' && <span>Removed</span>}</h4>{r.kind !== 'same' && <Text parts={r.before} tag="del" />}</section>
        ))}</article>
        <article className="now"><h3>Version {now}</h3>{rows.map((r, i) => r.after && (
          <section key={i} data-band={`new-${i}`} className={`is-${r.kind}`}><h4>{r.heading}{r.kind === 'added' && <span>New</span>}</h4>{r.kind !== 'same' && <Text parts={r.after} tag="ins" />}</section>
        ))}</article>
      </div>
    </section>
  );
}

/** The same for the documents of the demo, compared in the browser. */
export function Compare({ docId, version, onClose }: { docId: string; version?: number; onClose: () => void }) {
  const now = docById.get(docId)!;
  const olds = oldVersions.get(docId) ?? [];
  const [picked, setPicked] = useState(version ?? olds[olds.length - 1].version);
  const old = olds.find((d) => d.version === picked) ?? olds[olds.length - 1];
  const rows = useMemo(() => compare(old, now), [old, now]);
  return <Comparison title={now.title} now={now.version} old={old.version} olds={olds.map((d) => d.version)} rows={rows} onPick={setPicked} onClose={onClose} />;
}
