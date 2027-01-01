import { written } from '../data/questions';
import { defaults, docById, isAnswerable, passageById, readablePages, retrieve, terms } from './index';
import { research } from './research';
import type { Claim, Config, RagClient, RagEvent, Ranked, Readable, Trace } from './types';

const wait = (ms: number, signal: AbortSignal) =>
  new Promise<void>((resolve, reject) => {
    if (signal.aborted) return reject(signal.reason);
    if (ms <= 0) return resolve();
    const timer = setTimeout(resolve, ms);
    signal.addEventListener('abort', () => { clearTimeout(timer); reject(signal.reason); }, { once: true });
  });

const key = (q: string) => [...new Set(terms(q))].sort().join(' ');

/** How the demo answers, before it is told in events. */
export type Outcome =
  | { type: 'answer'; claims: Claim[]; note?: string; mode: 'written' | 'quoted' }
  | { type: 'refusal'; nearest: string[] };

const ranked = (hits: Ranked[]) => hits.map((h, i) => ({ passageId: h.id, rank: i + 1, score: h.score }));
/** One search, told the way the API tells it. */
export const searchEvents = (trace: Trace, kept: string[]): RagEvent[] => [
  { type: 'meaning', hits: ranked(trace.meaning) },
  { type: 'words', hits: ranked(trace.words) },
  { type: 'merged', hits: ranked(trace.merged) },
  { type: 'reranked', hits: ranked(trace.reranked), kept },
];
let runs = 0;

export function answerNow(question: string, readable: Readable, config: Config = defaults) {
  const trace = retrieve(question, readable, config);
  const script = written.find((w) => key(w.question) === key(question));
  const claims = script?.claims.filter((c) => readable.has(passageById.get(c.passageId)?.docId ?? '')) ?? [];
  let result: Outcome;
  if (!isAnswerable(question, trace, config))
    result = { type: 'refusal', nearest: trace.reranked.slice(0, 3).map((r) => r.id) };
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
    const started = Date.now();
    const done = (outcome: 'answered' | 'quoted' | 'refused'): RagEvent => ({ type: 'done', outcome, tookMs: Date.now() - started });
    yield { type: 'scope', runId: `demo-${++runs}`, readablePages: readablePages(readable) };
    if (several) {
      await wait(700 * pace, signal);
      let claims = 0;
      for (const event of research(question, readable, config)) {
        if (signal.aborted) return;
        yield event;
        if (event.type === 'claim') claims++;
        await wait((event.type === 'steps' ? 850 : 0) * pace, signal);
      }
      yield done(claims ? 'answered' : 'refused');
      return;
    }
    await wait(900 * pace, signal);
    const { trace, result } = answerNow(question, readable, config);
    const cited = result.type === 'answer' ? result.claims.map((c) => c.passageId) : [];
    const kept = result.type === 'refusal' ? result.nearest : [...new Set([...cited, ...trace.reranked.map((r) => r.id)])].slice(0, Math.max(config.keep, cited.length));
    const pauses = [1100, 1100, 900, 1300];
    for (const [i, event] of searchEvents(trace, kept).entries()) {
      if (signal.aborted) return;
      yield event;
      await wait(pauses[i] * pace, signal);
    }
    if (result.type === 'refusal') {
      yield result;
      yield done('refused');
      return;
    }
    for (const [i, c] of result.claims.entries()) yield { type: 'claim', position: i + 1, text: c.text, passageIds: [c.passageId], mode: result.mode };
    if (result.note) yield { type: 'note', text: result.note };
    yield done(result.mode === 'quoted' ? 'quoted' : 'answered');
  },
});
