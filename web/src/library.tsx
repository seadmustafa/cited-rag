import { createContext, useContext, type ComponentType } from 'react';

/** What a passage is marked with while a search runs, and in the answer. */
export type Mark = 'meaning' | 'words' | 'both' | 'cited';

/** A document as it lies on the table. */
export interface Paper {
  id: string;
  title: string;
  short: string;
  version: number;
  pages: number;
  /** Only in the demo is this ever false. A real reader is not told about other documents. */
  open: boolean;
}

/** Where a passage is. */
export interface Place { id: string; docId: string; title: string; version: number; page: number; heading: string }

export interface SheetProps {
  docId: string;
  page: number;
  /** Left out for the current version. */
  version?: number;
  marks?: Map<string, Mark>;
  /** The passage the reader is taken to. */
  target?: string;
  /** A thumbnail. Decoration, so it has no text of its own. */
  small?: boolean;
  /** Called when the marks are in place, which takes a moment for a real page. */
  onReady?: () => void;
}

/**
 * Where the documents come from. There are two: the invented ones in the browser for the demo,
 * and the API. The screens of a reader know only this.
 */
export interface Library {
  papers: Paper[];
  place: (passageId: string) => Place | undefined;
  Sheet: ComponentType<SheetProps>;
}

const Context = createContext<Library | null>(null);
export const LibraryProvider = Context.Provider;
export function useLibrary() {
  const library = useContext(Context);
  if (!library) throw new Error('There is no library around this component');
  return library;
}

export const pageKey = (p: { docId: string; page: number }) => `${p.docId}-${p.page}`;
export const where = (p: Place, papers: Paper[]) => `${papers.find((d) => d.id === p.docId)?.short ?? p.title}, page ${p.page}`;
