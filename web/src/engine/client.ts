import { written } from '../data/questions';
import { docs } from '../data/corpus';
import { canRead, isAnswerable, KEEP, passageById, retrieve, terms, docById } from './index';
import type { RagClient, RagEvent, ReaderId } from './types';

const wait = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve, reject) => {
    if (signal.aborted) return reject(signal.reason);
    if (ms <= 0) return resolve();
    const timer = setTimeout(resolve, ms);
    signal.addEventListener('abort', () => { clearTimeout(timer); reject(signal.reason); }, { once: true });
  });

const key = (q: string) => [...new Set(terms(q))].sort().join(' ');

function compose(question: string, reader: ReaderId, trace: ReturnType<typeof retrieve>): RagEvent {
  const script = written.find((w) => key(w.question) === key(question));
  const claims = script?.claims.filter((c) => canRead(reader, passageById.get(c.passageId)!.docId)) ?? [];
  if (script && claims.length === script.claims.length && claims.length > 0)
    return { type: 'answer', mode: 'written', claims, note: script.note };

  if (!isAnswerable(question, trace))
    return { type: 'refusal', reason: 'No passage you can read covers enough of this question.', nearest: trace.reranked.slice(0, 3).map((r) => r.id) };

  const best = passageById.get(trace.reranked[0].id)!;
  const table = docById.get(best.docId)!.pages[best.page - 1].find((b) => b.heading === best.heading)?.table;
  const text = table ? `${best.heading}: ${table.slice(1).map((r) => r.join(', ')).join('; ')}.` : best.text;
  return { type: 'answer', mode: 'quoted', claims: [{ text, passageId: best.id }] };
}

/** Runs the whole pipeline in the browser and reports it stage by stage. */
export const localClient: RagClient = {
  async *ask(question, reader, { signal, pace }) {
    const trace = retrieve(question, reader);
    const answer = compose(question, reader, trace);
    const cited = answer.type === 'answer' ? answer.claims.map((c) => c.passageId) : [];
    const kept = answer.type === 'refusal' ? answer.nearest : [...new Set([...cited, ...trace.reranked.map((r) => r.id)])].slice(0, Math.max(KEEP, cited.length));

    const steps: [RagEvent, number][] = [
      [{ type: 'scope', readablePages: docs.filter((d) => canRead(reader, d.id)).reduce((n, d) => n + d.pages.length, 0) }, 900],
      [{ type: 'meaning', hits: trace.meaning }, 1100],
      [{ type: 'words', hits: trace.words }, 1100],
      [{ type: 'merged', hits: trace.merged }, 900],
      [{ type: 'reranked', hits: trace.reranked, kept }, 1300],
      [answer, 0],
      [{ type: 'done' }, 0],
    ];
    for (const [event, ms] of steps) {
      if (signal.aborted) return;
      yield event;
      await wait(ms * pace, signal);
    }
  },
};
