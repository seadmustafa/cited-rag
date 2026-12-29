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

export interface Claim {
  /** In research, the step that found it. */
  step?: number;
  text: string;
  passageId: string;
}

/** One search inside a research run. */
export interface Step {
  id: number;
  question: string;
  /** Set when an earlier finding led here, such as a clause that names another clause. */
  because?: string;
  state: 'waiting' | 'searching' | 'found' | 'nothing';
}

export interface Trace {
  meaning: Ranked[];
  words: Ranked[];
  merged: Ranked[];
  reranked: Ranked[];
}

/**
 * What the interface needs from a backend. The Spring service will send the
 * same events over SSE, so only the client behind this contract changes.
 */
export type RagEvent =
  | { type: 'scope'; readablePages: number }
  | { type: 'meaning'; hits: Ranked[] }
  | { type: 'words'; hits: Ranked[] }
  | { type: 'merged'; hits: Ranked[] }
  | { type: 'reranked'; hits: Ranked[]; kept: string[] }
  | { type: 'steps'; steps: Step[]; trace?: Trace; kept: string[] }
  | { type: 'answer'; claims: Claim[]; note?: string; mode: 'written' | 'quoted' | 'research' }
  | { type: 'refusal'; reason: string; nearest: string[] }
  | { type: 'done' };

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
}

export interface RagClient {
  ask(question: string, personId: string, options: AskOptions): AsyncIterable<RagEvent>;
}
