import type { components } from '../api/schema';
import type { Api } from '../api/http';
import type { RagEvent } from '../engine/types';
import type { Library, Paper, Place } from '../library';
import { createPdfSheet } from './PdfSheet';

type Schemas = components['schemas'];
export type PageInfo = Schemas['Page'];

/** Remembers what was fetched, but never a failure. */
function once<T>(fetch: (key: string) => Promise<T>) {
  const known = new Map<string, Promise<T>>();
  return (key: string) => {
    let found = known.get(key);
    if (!found) {
      known.set(key, (found = fetch(key)));
      found.catch(() => known.delete(key));
    }
    return found;
  };
}

/** Where pages, positions and files come from, with everything kept for as long as the tab is open. */
export interface Store {
  /** The version is 0 for the current one. */
  info: (docId: string, version: number, page: number) => Promise<PageInfo>;
  file: (docId: string, version: number) => Promise<ArrayBuffer>;
  place: (passageId: string) => Place | undefined;
}

/** The documents that the API lets this reader open. */
export function createLiveLibrary(api: Api) {
  const places = new Map<string, Place>();
  const infos = once((key) => {
    const [id, version, number] = key.split('/');
    return api.get('/api/documents/{id}/pages/{number}', { id, number, version: Number(version) || undefined });
  });
  const store: Store = {
    info: (docId, version, page) => infos(`${docId}/${version}/${page}`),
    file: (id, version) => api.bytes('/api/documents/{id}/file', { id, readingCopy: 'true', version: version || undefined }),
    place: (id) => places.get(id),
  };
  const Sheet = createPdfSheet(store);
  return {
    /** Learns where passages are, before anything refers to them. */
    notice(e: RagEvent) {
      if (e.type === 'passages') for (const { documentId: docId, ...p } of e.passages) places.set(p.id, { ...p, docId });
    },
    with: (documents: Schemas['Document'][]): Library => ({
      papers: documents.map((d): Paper => ({ id: d.id, title: d.title, short: d.title, version: d.version, pages: d.pages, open: true })),
      place: store.place,
      Sheet,
    }),
  };
}
export type LiveLibrary = ReturnType<typeof createLiveLibrary>;
