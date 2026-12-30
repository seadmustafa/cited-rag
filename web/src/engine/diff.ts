import type { Block, Doc } from './types';

/** A run of words that both versions share, or that only this one has. */
export interface Part { text: string; own: boolean }
export interface Change { kind: 'same' | 'changed' | 'added' | 'removed'; heading: string; before?: Part[]; after?: Part[] }

const textOf = (b: Block) => (b.table ? `${b.text} ${b.table.map((r) => r.join(' ')).join('. ')}` : b.text);

/** Longest common run of words, kept in order. */
function words(a: string, b: string): { before: Part[]; after: Part[]; shared: number } {
  const [x, y] = [a.split(/\s+/), b.split(/\s+/)];
  const best = Array.from({ length: x.length + 1 }, () => new Uint16Array(y.length + 1));
  for (let i = x.length - 1; i >= 0; i--)
    for (let j = y.length - 1; j >= 0; j--) best[i][j] = x[i] === y[j] ? best[i + 1][j + 1] + 1 : Math.max(best[i + 1][j], best[i][j + 1]);
  const before: Part[] = [];
  const after: Part[] = [];
  const add = (list: Part[], text: string, own: boolean) => {
    const last = list[list.length - 1];
    if (last?.own === own) last.text += ` ${text}`;
    else list.push({ text, own });
  };
  let [i, j] = [0, 0];
  while (i < x.length || j < y.length) {
    if (i < x.length && j < y.length && x[i] === y[j]) { add(before, x[i++], false); add(after, y[j++], false); }
    else if (j >= y.length || (i < x.length && best[i + 1][j] >= best[i][j + 1])) add(before, x[i++], true);
    else add(after, y[j++], true);
  }
  return { before, after, shared: best[0][0] / Math.max(x.length, y.length) };
}

/** Matches passages by heading first, then by what they say, so a renamed one is still found. */
export function compare(old: Doc, now: Doc): Change[] {
  const left = old.pages.flat();
  const right = now.pages.flat();
  const partner = new Map<Block, Block>();
  const taken = new Set<Block>();
  const pair = (a: Block, b: Block) => { partner.set(b, a); taken.add(a); };
  for (const b of right) {
    const a = left.find((x) => !taken.has(x) && x.heading === b.heading && textOf(x) === textOf(b)) ?? left.find((x) => !taken.has(x) && x.heading === b.heading);
    if (a) pair(a, b);
  }
  for (const b of right.filter((x) => !partner.has(x))) {
    const [near] = left.filter((x) => !taken.has(x)).map((a) => ({ a, shared: words(textOf(a), textOf(b)).shared })).sort((p, q) => q.shared - p.shared);
    if (near && near.shared > 0.5) pair(near.a, b);
  }
  const out: Change[] = right.map((b) => {
    const a = partner.get(b);
    const heading = b.heading ?? '';
    if (!a) return { kind: 'added', heading, after: [{ text: textOf(b), own: true }] };
    const { before, after } = words(textOf(a), textOf(b));
    return { kind: textOf(a) === textOf(b) && a.heading === b.heading ? 'same' : 'changed', heading, before, after };
  });
  // A removed passage goes back where it used to stand.
  left.forEach((a, i) => {
    if (taken.has(a)) return;
    const previous = left[i - 1];
    const next = right.find((b) => partner.get(b) === previous);
    const at = next ? out.findIndex((c) => c.after && c.heading === (next.heading ?? '')) + 1 : i === 0 ? 0 : out.length;
    out.splice(at, 0, { kind: 'removed', heading: a.heading ?? '', before: [{ text: textOf(a), own: true }] });
  });
  return out;
}
