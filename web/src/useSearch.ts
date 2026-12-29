import { useCallback, useRef, useState } from 'react';
import type { Claim, RagClient, Ranked, Step, Trace } from './engine/types';

export type Stage = 'idle' | 'scope' | 'steps' | 'meaning' | 'words' | 'merged' | 'reranked' | 'done';

export interface Search {
  question: string;
  personId: string;
  research: boolean;
  steps: Step[];
  stage: Stage;
  trace: Trace;
  kept: string[];
  answer?: { claims: Claim[]; note?: string; mode: 'written' | 'quoted' | 'research' };
  refusal?: { reason: string; nearest: string[] };
}

const none: Ranked[] = [];
const empty: Trace = { meaning: none, words: none, merged: none, reranked: none };
const still = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

/** Turns the event stream from any RagClient into one state object. */
export function useSearch(client: RagClient, onDone: (search: Search) => void) {
  const finished = useRef(onDone);
  finished.current = onDone;
  const [search, setSearch] = useState<Search | null>(null);
  const running = useRef<AbortController | null>(null);

  const ask = useCallback(async (question: string, personId: string, research: boolean, pace = still() ? 0 : 1) => {
    running.current?.abort();
    const control = new AbortController();
    running.current = control;
    let s: Search = { question, personId, research, steps: [], stage: 'idle', trace: empty, kept: [] };
    setSearch(s);
    try {
      for await (const e of client.ask(question, personId, { signal: control.signal, pace, research })) {
        if (control.signal.aborted) return;
        if (e.type === 'meaning' || e.type === 'words' || e.type === 'merged') s = { ...s, stage: e.type, trace: { ...s.trace, [e.type]: e.hits } };
        else if (e.type === 'reranked') s = { ...s, stage: 'reranked', trace: { ...s.trace, reranked: e.hits }, kept: e.kept };
        else if (e.type === 'steps') s = { ...s, stage: 'steps', steps: e.steps, trace: e.trace ?? empty, kept: e.kept };
        else if (e.type === 'answer') s = { ...s, answer: e };
        else if (e.type === 'refusal') s = { ...s, refusal: e };
        else s = { ...s, stage: e.type };
        setSearch(s);
        if (e.type === 'done') finished.current(s);
      }
    } catch (error) {
      if (!control.signal.aborted) throw error;
    }
  }, [client]);

  const clear = useCallback(() => {
    running.current?.abort();
    setSearch(null);
  }, []);

  return { search, ask, clear };
}
