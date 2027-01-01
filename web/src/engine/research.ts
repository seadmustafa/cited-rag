import { plans } from '../data/questions';
import { answerNow, searchEvents } from './client';
import { docById, passages, passageById, terms } from './index';
import type { Config, RagEvent, Readable, Step } from './types';

export const MAX_STEPS = 6;

/** A written plan if there is one. Otherwise the question is split where it joins two things. */
export function planFor(question: string): string[] {
  const same = (a: string, b: string) => terms(a).join() === terms(b).join();
  const script = plans.find((p) => same(p.question, question));
  if (script) return script.steps;
  const parts = question.replace(/\?+$/, '').split(/,\s*(?:and\s+)?|;\s*|\s+and\s+|\?\s*/i).map((p) => p.trim()).filter((p) => terms(p).length > 0);
  return (parts.length > 1 ? parts : [question]).slice(0, MAX_STEPS);
}

/** Clauses this passage sends the reader to, in the same document. */
const references = (passageId: string) => {
  const p = passageById.get(passageId)!;
  return [...p.text.matchAll(/clause (\d+)/gi)].flatMap(([, n]) => passages.find((x) => x.docId === p.docId && x.heading.startsWith(`${n}.`)) ?? []);
};

/**
 * Several searches for one question. Each uses the same permission filter and
 * the same evidence gate as a single search, and the number of steps is capped.
 */
export function* research(question: string, readable: Readable, config: Config): Generator<RagEvent> {
  const steps: Step[] = planFor(question).map((q, i) => ({ id: i + 1, question: q, state: 'waiting' }));
  const kept: string[] = [];
  const now = (): RagEvent => ({ type: 'steps', steps: steps.map((s) => ({ ...s })) });

  yield now();
  for (let i = 0; i < steps.length; i++) {
    const step = steps[i];
    step.state = 'searching';
    yield now();
    const target = /^Read (.+)$/.exec(step.question);
    const linked = step.because && target ? passages.find((p) => p.heading === target[1] && readable.has(p.docId) && docById.has(p.docId)) : undefined;
    const { trace, result } = answerNow(step.question, readable, config);
    const found = linked ? [{ text: linked.text, passageId: linked.id }] : result.type === 'answer' ? result.claims.slice(0, 2) : [];
    if (!linked) yield* searchEvents(trace, found.map((c) => c.passageId));

    step.state = found.length ? 'found' : 'nothing';
    for (const c of found) {
      if (kept.includes(c.passageId)) continue;
      kept.push(c.passageId);
      yield { type: 'claim', position: kept.length, text: c.text, passageIds: [c.passageId], mode: 'written', step: step.id };
      for (const p of references(c.passageId))
        if (steps.length < MAX_STEPS && !kept.includes(p.id) && !steps.some((s) => s.question === `Read ${p.heading}`))
          steps.push({ id: steps.length + 1, question: `Read ${p.heading}`, because: `“${passageById.get(c.passageId)!.heading}” refers to it`, state: 'waiting' });
    }
    yield now();
  }
  if (!kept.length) yield { type: 'refusal', nearest: [] };
}
