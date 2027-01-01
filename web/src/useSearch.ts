import { useCallback, useRef, useState } from 'react';
import type { components } from './api/schema';
import { Trouble } from './api/trouble';
import type { RagClient, RagEvent, Ranked, Step, Trace } from './engine/types';
import { still } from './motion';

export type Stage = 'idle' | 'scope' | 'steps' | 'meaning' | 'words' | 'merged' | 'reranked' | 'done';
type Event<T extends RagEvent['type']> = Extract<RagEvent, { type: T }>;
export type Claim = Omit<components['schemas']['ClaimEvent'], 'type'>;

export interface Search {
  /** What is searched for. Stands on its own, also for a follow-up. */
  question: string;
  /** What the person typed. */
  asked: string;
  /** Tells two searches for the same words apart. */
  id: number;
  /** The same search on the server. Known once it is accepted. */
  runId?: string;
  /** The run it followed, if any. */
  follows?: string;
  personId: string;
  research: boolean;
  readablePages: number;
  steps: Step[];
  stage: Stage;
  trace: Trace;
  kept: string[];
  /** In the order they arrive. */
  claims: Claim[];
  note?: string;
  refusal?: { nearest: string[] };
  /** Why passages are quoted and nobody wrote an answer. */
  because?: 'unavailable' | 'limit';
  /** The search ended too early. What was found until then stays. */
  trouble?: Trouble;
}

export const ended = (s: Search) => s.stage === 'done' || !!s.trouble;

const none: Ranked[] = [];
const empty: Trace = { meaning: none, words: none, merged: none, reranked: none };
const ranked = (hits: components['schemas']['Hit'][]): Ranked[] => hits.map((h) => ({ id: h.passageId, score: h.score }));
export const begin = (question: string, asked: string, id: number, personId: string, research: boolean): Search =>
  ({ question, asked, id, personId, research, readablePages: 0, steps: [], stage: 'idle', trace: empty, kept: [], claims: [] });

/** What is known after one more event. An event this app does not know changes nothing. */
export function follow(s: Search, e: RagEvent): Search {
  const inSteps = s.steps.length > 0;
  const stage = (now: Stage): Stage => (inSteps ? 'steps' : now);
  switch (e.type) {
    case 'scope': return { ...s, stage: 'scope', runId: e.runId, readablePages: e.readablePages };
    case 'rewritten': return { ...s, question: e.question };
    // Each step of research is a search of its own.
    case 'meaning': return { ...s, stage: stage('meaning'), trace: { ...empty, meaning: ranked(e.hits) } };
    case 'words': case 'merged': return { ...s, stage: stage(e.type), trace: { ...s.trace, [e.type]: ranked(e.hits) } };
    case 'reranked': return { ...s, stage: stage('reranked'), trace: { ...s.trace, reranked: ranked(e.hits) }, kept: inSteps ? s.kept : e.kept };
    case 'steps': return { ...s, stage: 'steps', steps: e.steps, trace: e.steps.some((x) => x.state === 'searching') ? s.trace : empty };
    case 'claim': {
      const { type: _, ...claim } = e as Event<'claim'>;
      return { ...s, claims: [...s.claims, claim], kept: inSteps ? [...new Set([...s.kept, ...e.passageIds])] : s.kept };
    }
    case 'note': return { ...s, note: e.text };
    case 'refusal': return { ...s, refusal: { nearest: e.nearest } };
    case 'done': return { ...s, stage: 'done', because: e.because };
    case 'error': return { ...s, trouble: new Trouble('failed', e.problem.detail ?? e.problem.title) };
    default: return s;
  }
}

/** Turns the event stream from any RagClient into one state object. */
export function useSearch(client: RagClient, onEnd: (search: Search) => void) {
  const finished = useRef(onEnd);
  finished.current = onEnd;
  const [search, setSearch] = useState<Search | null>(null);
  const count = useRef(0);
  const running = useRef<AbortController | null>(null);

  const ask = useCallback(async (question: string, personId: string, research: boolean, { pace = still() ? 0 : 1, asked = question, follows }: { pace?: number; asked?: string; follows?: string } = {}) => {
    running.current?.abort();
    const control = new AbortController();
    running.current = control;
    let s: Search = { ...begin(question, asked, ++count.current, personId, research), follows };
    setSearch(s);
    try {
      for await (const e of client.ask(question, personId, { signal: control.signal, pace, research, follows })) {
        if (control.signal.aborted) return;
        setSearch((s = follow(s, e)));
      }
      if (!ended(s)) throw new Trouble('lost');
    } catch (error) {
      if (control.signal.aborted) return;
      if (!(error instanceof Trouble)) console.error(error);
      s = { ...s, trouble: error instanceof Trouble ? error : new Trouble('failed') };
      setSearch(s);
    }
    finished.current(s);
  }, [client]);

  const clear = useCallback(() => {
    running.current?.abort();
    setSearch(null);
  }, []);

  /** Back to an earlier answer of this conversation. */
  const show = useCallback((earlier: Search) => {
    running.current?.abort();
    setSearch(earlier);
  }, []);

  return { search, ask, clear, show };
}
