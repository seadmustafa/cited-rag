import { describe, expect, it } from 'vitest';
import { written } from '../data/questions';
import { localClient } from './client';
import { countLeaks, evaluateOne, GATE, golden, summarise } from './evaluate';
import { canRead, passageById, passages, retrieve } from './index';
import type { RagEvent, ReaderId } from './types';

const ask = async (question: string, reader: ReaderId) => {
  const events: RagEvent[] = [];
  for await (const e of localClient.ask(question, reader, { signal: new AbortController().signal, pace: 0 })) events.push(e);
  return events;
};
const rows = golden.map(evaluateOne);

describe('retrieval quality', () => {
  it('keeps the right passage in the top four often enough', () => {
    const { found, total } = summarise(rows, 'reranked');
    expect(found / total).toBeGreaterThanOrEqual(GATE);
  });
  it('refuses when no document has the answer, and only then', () => {
    expect(rows.filter((r) => r.answered !== (r.item.expected !== null)).map((r) => r.item.question)).toEqual([]);
  });
});

describe('permissions', () => {
  it('never ranks a page the reader may not open', () => expect(countLeaks().leaks).toBe(0));
  it('gives a deck officer no charter answer', async () => {
    const events = await ask('Who pays for the fuel if we cancel the charter?', 'deck');
    const cited = events.flatMap((e) => (e.type === 'answer' ? e.claims : []));
    expect(cited.every((c) => canRead('deck', passageById.get(c.passageId)!.docId))).toBe(true);
    expect(events.some((e) => e.type === 'refusal')).toBe(true);
  });
});

describe('citations', () => {
  it('point at passages that exist and were kept', async () => {
    for (const w of written.filter((x) => x.claims.length)) {
      const events = await ask(w.question, 'fleet');
      const kept = events.flatMap((e) => (e.type === 'reranked' ? e.kept : []));
      const answer = events.find((e) => e.type === 'answer');
      expect(answer, w.question).toBeDefined();
      for (const c of w.claims) {
        expect(passageById.has(c.passageId)).toBe(true);
        expect(kept).toContain(c.passageId);
        const t = retrieve(w.question, 'fleet');
        expect(t.reranked.map((r) => r.id), w.question).toContain(c.passageId);
      }
    }
  });
});

it('flags the planted instruction and never answers from it', () => {
  const bad = passages.filter((p) => p.suspicious);
  expect(bad.map((p) => p.id)).toEqual(['email-1-1']);
  expect(retrieve('Are sprinkler tests still required?', 'deck').reranked[0].id).not.toBe('email-1-1');
});
