import type { components } from '../api/schema';

/** The documents one person may open. Decided before a search, never after. */
export type Readable = ReadonlySet<string>;

export type Face = 'handbook' | 'manual' | 'policy' | 'contract' | 'form' | 'email' | 'minutes' | 'pay' | 'plain';

export interface Block {
  heading?: string;
  text: string;
  /** Tables are kept whole: one table is one passage, header row included. */
  table?: string[][];
  figure?: 'bow-door';
}

export interface Doc {
  id: string;
  title: string;
  short: string;
  face: Face;
  org: string;
  version: number;
  pages: Block[][];
}

export interface Passage {
  id: string;
  docId: string;
  page: number;
  heading: string;
  text: string;
  /** Instruction-like text found inside a document. Shown, never obeyed. */
  suspicious: boolean;
}

export interface Ranked {
  id: string;
  score: number;
}

/** A sentence of the demo with its one source. */
export interface Claim {
  /** In research, the step that found it. */
  step?: number;
  text: string;
  passageId: string;
}

/** One search inside a research run. */
export type Step = components['schemas']['Step'];

export interface Trace {
  meaning: Ranked[];
  words: Ranked[];
  merged: Ranked[];
  reranked: Ranked[];
}

/**
 * What the interface needs from a backend: the event stream of docs/api/openapi.yaml.
 * Two clients send it. One asks the API, the other runs in the browser for the demo.
 */
export type RagEvent = components['schemas']['Event'] | { /** Only in the demo: a remark written ahead of time. */ type: 'note'; text: string };

/** Search settings an administrator can change. */
export interface Config {
  method: 'both' | 'words' | 'meaning';
  rerank: boolean;
  /** Share of the question the best passage must cover, 0 to 1. */
  threshold: number;
  /** Passages sent to the model. */
  keep: number;
  model: 'haiku' | 'sonnet' | 'opus';
}

export interface AskOptions {
  signal: AbortSignal;
  /** 1 plays the search at reading speed, 0 returns at once. */
  pace: number;
  /** Lets the pipeline split the question and search several times. */
  research?: boolean;
  /** The run this question follows. The demo completes a follow-up before it asks. */
  follows?: string;
}

export interface RagClient {
  ask(question: string, personId: string, options: AskOptions): AsyncIterable<RagEvent>;
}
