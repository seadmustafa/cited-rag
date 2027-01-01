import { describe, expect, it } from 'vitest';
import { begin, ended, follow } from '../useSearch';
import type { RagEvent } from '../engine/types';
import { laidOut } from '../components/Table';
import { area } from '../live/marks';
import { createHttpClient, events } from './client';
import { createApi } from './http';
import { Trouble } from './trouble';

const stream = (chunks: string[], end: 'close' | 'break' | 'hang' = 'close') => {
  const bytes = new TextEncoder();
  let i = 0;
  return new ReadableStream<Uint8Array>({
    pull(c) {
      if (i < chunks.length) return c.enqueue(bytes.encode(chunks[i++]));
      if (end === 'close') c.close();
      if (end === 'break') c.error(new TypeError('network error'));
      if (end === 'hang') return new Promise(() => {});
    },
  });
};
const all = async (source: AsyncIterable<RagEvent>) => { const found: RagEvent[] = []; for await (const e of source) found.push(e); return found; };
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });

describe('the event stream', () => {
  it('survives any cut, comments and both kinds of line end', async () => {
    const text = ':\n\nevent:refusal\ndata:{"type":"refusal","nearest":["ø"]}\r\n\r\n:\n\ndata:{"type":"done","outcome":"refused","tookMs":1}\n\n';
    const bytes = new TextEncoder().encode(text);
    for (const size of [1, 2, 7, 1000]) {
      const cut = new ReadableStream<Uint8Array>({ start(c) { for (let i = 0; i < bytes.length; i += size) c.enqueue(bytes.slice(i, i + size)); c.close(); } });
      expect((await all(events(cut))).map((e) => e.type)).toEqual(['refusal', 'done']);
    }
  });
  it('a broken connection and a silent one are both lost', async () => {
    for (const how of ['break', 'hang'] as const) await expect(all(events(stream([':\n\n'], how), 30))).rejects.toMatchObject({ kind: 'lost' });
  });
  it('sends the question, the mode and what it follows, and nothing about the person', async () => {
    let sent: RequestInit = {};
    const api = createApi(async () => 'token', async (_, init) => { sent = init!; return new Response(stream(['data:{"type":"done","outcome":"refused","tookMs":1}\n\n'])); });
    await all(createHttpClient(api).ask('Why?', 'ines', { signal: new AbortController().signal, pace: 0, follows: 'run-1' }));
    expect(JSON.parse(String(sent.body))).toEqual({ question: 'Why?', mode: 'quick', follows: 'run-1' });
  });
});

describe('requests', () => {
  it('a refused token is renewed once', async () => {
    const asked: (boolean | undefined)[] = [];
    let calls = 0;
    const api = createApi(async (again) => { asked.push(again); return 't'; }, async () => (calls++ ? json(200, []) : json(401, {})));
    expect(await api.get('/api/documents')).toEqual([]);
    expect(asked).toEqual([false, true]);
    await expect(createApi(async () => 't', async () => json(401, {})).get('/api/me')).rejects.toMatchObject({ kind: 'expired' });
  });
  it('a failure is told in the words of the server', async () => {
    await expect(createApi(async () => 't', async () => json(403, { detail: 'This account is suspended.' })).get('/api/me')).rejects.toMatchObject({ kind: 'refused', message: 'This account is suspended.' });
    await expect(createApi(async () => 't', async () => { throw new TypeError('fetch'); }).get('/api/me')).rejects.toBeInstanceOf(Trouble);
  });
  it('fills in the path, and the rest goes into the query', async () => {
    let url = '';
    const api = createApi(async () => 't', async (u) => { url = String(u); return json(200, {}); });
    await api.get('/api/documents/{id}/pages/{number}', { id: 'a/b', number: 3, version: undefined });
    expect(url).toBe('/api/documents/a%2Fb/pages/3');
    await api.get('/api/questions', { limit: 20, before: '2027-01-01T00:00:00Z' });
    expect(url).toBe('/api/questions?limit=20&before=2027-01-01T00%3A00%3A00Z');
  });
});

describe('what a reader sees', () => {
  const go = (...all: RagEvent[]) => all.reduce(follow, begin('q', 'q', 1, 'me', false));
  const claim = (position: number, passageIds: string[], step?: number): RagEvent => ({ type: 'claim', position, text: `c${position}`, passageIds, mode: 'written', step });
  it('claims are added one by one', () => {
    const s = go({ type: 'scope', runId: 'r', readablePages: 3 }, claim(1, ['a', 'b']), claim(2, ['b']));
    expect(s.claims.map((c) => c.passageIds)).toEqual([['a', 'b'], ['b']]);
    expect(ended(s)).toBe(false);
    expect(ended(follow(s, { type: 'done', outcome: 'answered', tookMs: 1 }))).toBe(true);
  });
  it('a rewritten follow-up keeps the words that were typed', () => expect(go({ type: 'rewritten', question: 'longer' })).toMatchObject({ asked: 'q', question: 'longer' }));
  it('each step of research lights the table afresh, and keeps what was cited', () => {
    const steps = (state: 'searching' | 'found'): RagEvent => ({ type: 'steps', steps: [{ id: 1, question: 'x', state }] });
    const hit = { passageId: 'm', rank: 1, score: 1 };
    let s = go(steps('searching'), { type: 'meaning', hits: [hit] }, { type: 'reranked', hits: [hit], kept: ['m'] }, claim(1, ['a'], 1));
    expect(s).toMatchObject({ stage: 'steps', kept: ['a'] });
    s = follow(s, steps('found'));
    expect(s.trace.meaning).toEqual([]);
    expect(s.kept).toEqual(['a']);
  });
  it('an error keeps what has arrived', () => {
    const s = go(claim(1, ['a']), { type: 'error', problem: { title: 'Service Unavailable', status: 503, detail: 'Try again.' } });
    expect(s.claims).toHaveLength(1);
    expect(s.trouble?.message).toBe('Try again.');
  });
  it('an event from a later version changes nothing', () => { const s = go(claim(1, ['a'])); expect(follow(s, { type: 'new' } as unknown as RagEvent)).toBe(s); });
});

describe('marks', () => {
  const page = { width: 600, height: 800 };
  it('start at the edge of the paper and cover all lines', () => {
    const a = area([{ x: 60, y: 100, w: 400, h: 10 }, { x: 60, y: 115, w: 200, h: 10 }], page)!;
    expect(a.left).toBe(0);
    expect(a.width * 600).toBeCloseTo(464);
    expect([a.top * 800, (a.top + a.height) * 800]).toEqual([96, 129]);
  });
  it('do not run over another column', () => expect(area([{ x: 320, y: 100, w: 200, h: 10 }], page)!.left * 600).toBeCloseTo(316));
  it('a passage without a place gets none', () => expect(area([], page)).toBeNull());
  it('a long document shows a few pages, and always the found ones', () => {
    expect(laidOut(3, [])).toEqual([1, 2, 3]);
    expect(laidOut(300, [250, 7])).toEqual([1, 2, 3, 7, 250]);
  });
});
