export type ReaderId = 'deck' | 'fleet' | 'legal';

export interface Reader {
  id: ReaderId;
  name: string;
  role: string;
}

export type Face = 'handbook' | 'manual' | 'policy' | 'contract' | 'form' | 'email' | 'minutes' | 'pay';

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
  access: ReaderId[];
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
  text: string;
  passageId: string;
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
  | { type: 'answer'; claims: Claim[]; note?: string; mode: 'written' | 'quoted' }
  | { type: 'refusal'; reason: string; nearest: string[] }
  | { type: 'done' };

export interface AskOptions {
  signal: AbortSignal;
  /** 1 plays the search at reading speed, 0 returns at once. */
  pace: number;
}

export interface RagClient {
  ask(question: string, reader: ReaderId, options: AskOptions): AsyncIterable<RagEvent>;
}
