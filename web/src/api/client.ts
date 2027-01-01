import type { RagClient, RagEvent } from '../engine/types';
import type { Api } from './http';
import { Trouble } from './trouble';

/** The server writes at least a comment every second. */
const SILENCE_MS = 15_000;

/** Reads `data:` lines. Every event of this API fits on one. */
export async function* events(body: ReadableStream<Uint8Array>, silence = SILENCE_MS): AsyncGenerator<RagEvent> {
  const reader = body.pipeThrough(new TextDecoderStream() as ReadableWritablePair<string, Uint8Array>).getReader();
  let text = '';
  try {
    for (;;) {
      let timer: ReturnType<typeof setTimeout> | undefined;
      const quiet = new Promise<never>((_, reject) => { timer = setTimeout(() => reject(new Trouble('lost')), silence); });
      const part = await Promise.race([reader.read(), quiet]).catch((e) => { throw e instanceof Trouble ? e : new Trouble('lost'); }).finally(() => clearTimeout(timer));
      if (part.done) return;
      text += part.value;
      const lines = text.split(/\r?\n/);
      text = lines.pop()!;
      for (const line of lines) if (line.startsWith('data:')) yield JSON.parse(line.slice(5)) as RagEvent;
    }
  } finally { void reader.cancel().catch(() => {}); }
}

/** How long each step of a search stays on the table, at least. The next one is already on its way. */
const shown: Partial<Record<RagEvent['type'], number>> = { scope: 250, meaning: 420, words: 420, merged: 320, reranked: 650 };

/** Reads on while the reader looks, so the pauses cost no time when the model is slower than they are. */
async function* ahead(source: AsyncIterable<RagEvent>): AsyncGenerator<RagEvent> {
  const waiting: RagEvent[] = [];
  let wake = () => {};
  let over: { error?: unknown } | null = null;
  const read = (async () => {
    try { for await (const e of source) { waiting.push(e); wake(); } over = {}; } catch (error) { over = { error }; }
    wake();
  })();
  for (;;) {
    while (waiting.length) yield waiting.shift()!;
    if (over) { if ('error' in (over as object)) throw (over as { error: unknown }).error; return void await read; }
    await new Promise<void>((resolve) => { wake = resolve; if (waiting.length || over) resolve(); });
  }
}

/** Asks the real API. */
export const createHttpClient = (api: Api): RagClient => ({
  async *ask(question, _, { signal, pace, research, follows }) {
    const response = await api.call('/api/questions', {
      method: 'POST', signal, headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify({ question, mode: research ? 'research' : 'quick', follows }),
    });
    for await (const e of ahead(events(response.body!))) {
      yield e;
      const ms = (shown[e.type] ?? 0) * pace;
      if (ms) await new Promise((done) => setTimeout(done, ms));
    }
  },
});
