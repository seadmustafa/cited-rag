import { testReadable } from '../access';
import { golden, type Golden } from '../data/questions';
import { defaults, evidenceFor, isAnswerable, passageById, retrieve } from './index';
import type { Config, Readable, Trace } from './types';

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
  /** Share of the question covered by the best passage. */
  evidence: number;
}

export const evaluateOne = (item: Golden, config: Config = defaults): Row => {
  const trace = retrieve(item.question, item.readable ? new Set(item.readable) : testReadable.get(item.reader)!, config);
  const rank = (id: keyof Trace) => trace[id].slice(0, 4).findIndex((r) => r.id === item.expected) + 1;
  return {
    item,
    ranks: { words: rank('words'), meaning: rank('meaning'), merged: rank('merged'), reranked: rank('reranked') },
    answered: isAnswerable(item.question, trace, config),
    evidence: evidenceFor(item.question, trace),
  };
};

export const summarise = (rows: Row[], method: keyof Trace) => {
  const ranked = rows.filter((r) => r.item.expected).map((r) => r.ranks[method]);
  return { total: ranked.length, first: ranked.filter((r) => r === 1).length, found: ranked.filter((r) => r > 0).length };
};

/** Every question asked as every person. Counts results from a document that person may not open. */
export const countLeaks = (questions: Golden[], access: Iterable<Readable>) => {
  let searches = 0;
  let leaks = 0;
  for (const readable of access)
    for (const { question } of questions) {
      searches++;
      leaks += Object.values(retrieve(question, readable)).flat().filter((r) => !readable.has(passageById.get(r.id)!.docId)).length;
    }
  return { searches, leaks };
};

export const GATE = 0.9;

/** The check a settings change or a pull request has to pass. */
export function runGate(questions: Golden[], config: Config) {
  const rows = questions.map((q) => evaluateOne(q, config));
  const { first, found, total } = summarise(rows, 'reranked');
  const none = rows.filter((r) => !r.item.expected);
  const refused = none.filter((r) => !r.answered).length;
  const wronglyRefused = rows.filter((r) => r.item.expected && !r.answered).length;
  return { rows, first, found, total, none: none.length, refused, wronglyRefused, pass: found / total >= GATE && refused / Math.max(1, none.length) >= GATE && wronglyRefused / total <= 0.05 };
}
export { golden };
