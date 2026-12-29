import { golden, type Golden } from '../data/questions';
import { canRead, isAnswerable, passageById, retrieve } from './index';
import type { ReaderId, Trace } from './types';

export const methods = [
  { id: 'words', label: 'Words only' },
  { id: 'meaning', label: 'Meaning only' },
  { id: 'merged', label: 'Both, merged' },
  { id: 'reranked', label: 'Merged, re-ranked' },
] as const satisfies readonly { id: keyof Trace; label: string }[];

export interface Row {
  item: Golden;
  /** Position of the right passage for each method, 0 when it was not in the top four. */
  ranks: Record<keyof Trace, number>;
  answered: boolean;
}

export const evaluateOne = (item: Golden): Row => {
  const trace = retrieve(item.question, item.reader);
  const rank = (id: keyof Trace) => trace[id].slice(0, 4).findIndex((r) => r.id === item.expected) + 1;
  return {
    item,
    ranks: { words: rank('words'), meaning: rank('meaning'), merged: rank('merged'), reranked: rank('reranked') },
    answered: isAnswerable(item.question, trace),
  };
};

export const summarise = (rows: Row[], method: keyof Trace) => {
  const ranked = rows.filter((r) => r.item.expected).map((r) => r.ranks[method]);
  return { total: ranked.length, first: ranked.filter((r) => r === 1).length, found: ranked.filter((r) => r > 0).length };
};

/** Every test question asked as every reader. Counts results from a page that reader may not open. */
export const countLeaks = () => {
  let searches = 0;
  let leaks = 0;
  for (const reader of ['deck', 'fleet', 'legal'] as ReaderId[])
    for (const { question } of golden) {
      const trace = retrieve(question, reader);
      searches++;
      leaks += Object.values(trace).flat().filter((r) => !canRead(reader, passageById.get(r.id)!.docId)).length;
    }
  return { searches, leaks };
};

export const GATE = 0.9;
export { golden };
