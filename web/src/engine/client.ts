import { written } from '../data/questions';
import { defaults, docById, isAnswerable, passageById, readablePages, retrieve, terms } from './index';
import { research } from './research';
import type { Config, RagClient, RagEvent, Readable } from './types';

const wait = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve, reject) => {
    if (signal.aborted) return reject(signal.reason);
    if (ms <= 0) return resolve();
    const timer = setTimeout(resolve, ms);
    signal.addEventListener('abort', () => { clearTimeout(timer); reject(signal.reason); }, { once: true });
  });

const key = (q: string) => [...new Set(terms(q))].sort().join(' ');

type Outcome = Extract<RagEvent, { type: 'answer' | 'refusal' }>;

export function answerNow(question: string, readable: Readable, config: Config = defaults) {
  const trace = retrieve(question, readable, config);
  const script = written.find((w) => key(w.question) === key(question));
  const claims = script?.claims.filter((c) => readable.has(passageById.get(c.passageId)?.docId ?? '')) ?? [];
  let result: Outcome;
  if (!isAnswerable(question, trace, config))
    result = { type: 'refusal', reason: 'No passage you can read covers enough of this question.', nearest: trace.reranked.slice(0, 3).map((r) => r.id) };
  else if (script && claims.length === script.claims.length && claims.length > 0)
    result = { type: 'answer', mode: 'written', claims, note: script.note };
  else {
    const best = passageById.get(trace.reranked[0].id)!;
    const table = docById.get(best.docId)!.pages[best.page - 1].find((b) => b.heading === best.heading)?.table;
    const text = table ? `${best.heading}: ${table.slice(1).map((r) => r.join(', ')).join('; ')}.` : best.text;
    result = { type: 'answer', mode: 'quoted', claims: [{ text, passageId: best.id }] };
  }
  return { trace, result };
}

/**
 * Runs the whole pipeline in the browser and reports it stage by stage.
 * `session` plays the server's part: it alone knows what a person may read.
 */
export const createLocalClient = (session: (personId: string) => { readable: Readable; config: Config }): RagClient => ({
  async *ask(question, personId, { signal, pace, research: several }) {
    const { readable, config } = session(personId);
    if (several) {
      yield { type: 'scope', readablePages: readablePages(readable) };
      await wait(700 * pace, signal);
      for (const event of research(question, readable, config)) {
        if (signal.aborted) return;
        yield event;
        await wait((event.type === 'steps' ? 850 : 0) * pace, signal);
      }
      yield { type: 'done' };
      return;
    }
    const { trace, result } = answerNow(question, readable, config);
    const cited = result.type === 'answer' ? result.claims.map((c) => c.passageId) : [];
    const kept = result.type === 'refusal' ? result.nearest : [...new Set([...cited, ...trace.reranked.map((r) => r.id)])].slice(0, Math.max(config.keep, cited.length));

    const steps: [RagEvent, number][] = [
      [{ type: 'scope', readablePages: readablePages(readable) }, 900],
      [{ type: 'meaning', hits: trace.meaning }, 1100],
      [{ type: 'words', hits: trace.words }, 1100],
      [{ type: 'merged', hits: trace.merged }, 900],
      [{ type: 'reranked', hits: trace.reranked, kept }, 1300],
      [result, 0],
      [{ type: 'done' }, 0],
    ];
    for (const [event, ms] of steps) {
      if (signal.aborted) return;
      yield event;
      await wait(ms * pace, signal);
    }
  },
});
