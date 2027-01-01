import { Page } from '../components/Page';
import { docs } from '../data/corpus';
import type { Library, Place } from '../library';
import { docById, passageById } from './index';
import type { Readable } from './types';

const place = (id: string): Place | undefined => {
  const p = passageById.get(id);
  const doc = p && docById.get(p.docId);
  return doc && { id, docId: doc.id, title: doc.title, version: doc.version, page: p.page, heading: p.heading };
};

/** The invented documents of the demo, with the withheld ones face down. */
export const localLibrary = (org: string | undefined, readable: Readable): Library => ({
  papers: docs.filter((d) => d.org === org).map((d) => ({ id: d.id, title: d.title, short: d.short, version: d.version, pages: d.pages.length, open: readable.has(d.id) })),
  place,
  Sheet: Page,
});
