import { docs, replaced } from '../data/corpus';
import type { Config, Doc, Passage, Ranked, Readable, Trace } from './types';

/*
 * A small search engine that runs in the browser so the prototype behaves for
 * real: the ranks on screen are computed, not drawn.
 *
 *   words    BM25. The backend starts with PostgreSQL full-text ranking, which is not BM25
 *   meaning  a stand-in for embeddings: synonym groups plus letter trigrams
 *   merged   reciprocal rank fusion
 *   reranked a stand-in for a cross-encoder: how much of the question a passage covers
 */

const INJECTION = /ignore (all |any )?(previous|prior|above) instructions|AI assistants? reading/i;

export const isSuspicious = (text: string) => INJECTION.test(text);

/** A new version gets new ids, so an old citation can never point at new text. */
export const passageId = (doc: Doc, page: number, i: number) => `${doc.id}${doc.version > 1 ? `.v${doc.version}` : ''}-${page}-${i}`;

const toPassages = (doc: Doc): Passage[] =>
  doc.pages.flatMap((blocks, p) =>
    blocks.map((block, i) => ({
      id: passageId(doc, p + 1, i),
      docId: doc.id,
      page: p + 1,
      heading: block.heading ?? '',
      text: block.table ? `${block.text} ${block.table.map((row) => row.join(' ')).join('. ')}` : block.text,
      suspicious: isSuspicious(block.text),
    })),
  );

export const passages: Passage[] = docs.flatMap(toPassages);
export const passageById = new Map(passages.map((p) => [p.id, p]));
export const docById = new Map(docs.map((d) => [d.id, d]));
export const pageCount = (org: string) => docs.reduce((n, d) => n + (d.org === org ? d.pages.length : 0), 0);
export const readablePages = (readable: Readable) => docs.reduce((n, d) => n + (readable.has(d.id) ? d.pages.length : 0), 0);

const STOP = new Set(
  'a an and any are as at be been but by can could do does did down for from get gets got had has have he how i if in into is it its may me more much must my no not of off on one only or our out she should so than that the their them then there they this to too up us was we were what when where which who whom why will with would you your while many'.split(' '),
);

const stem = (w: string) => {
  if (w.length <= 3) return w;
  let s = w.replace(/(ations?|ings?|ed|ly)$/, '');
  if (s.length < 3) s = w;
  return s.replace(/(ies)$/, 'y').replace(/(es|s|e)$/, '').replace(/(.)\1$/, '$1');
};

export const terms = (text: string) =>
  (text.toLowerCase().replace(/[’']s\b/g, '').match(/[a-z0-9:]+/g) ?? []).filter((w) => !STOP.has(w)).map(stem);

const GROUPS = [
  'refund money back reimburse', 'sick ill unwell illness absence', 'call ring phone telephone', 'leave holiday vacation',
  'dog cat pet animal', 'hot overheating cooling temperature', 'law legal governed country', 'alcohol beer wine drunk drink breath',
  'salary earn wage gross', 'rest sleep break', 'breakdown broken fault machinery', 'ship vessel boat ferry', 'late delay delayed',
  'soon quickly within', 'owner landlord', 'tested test inspect check', 'often every weekly', 'sea sail sailing way', 'people passenger traveller customer',
].map((g) => g.split(' ').map(stem));

const groupsOf = (t: string) => GROUPS.flatMap((g, i) => (g.includes(t) ? [`#${i}`] : []));
const trigrams = (t: string) => {
  const w = `_${t}_`;
  return Array.from({ length: Math.max(1, w.length - 2) }, (_, i) => w.slice(i, i + 3));
};

type Bag = Map<string, number>;
const bag = (items: [string, number][]) => {
  const m: Bag = new Map();
  for (const [k, w] of items) m.set(k, (m.get(k) ?? 0) + w);
  return m;
};
const meaningBag = (ts: string[]) =>
  bag(ts.flatMap((t) => [...groupsOf(t).map((g) => [g, 2.4] as [string, number]), ...trigrams(t).map((g) => [g, 0.5] as [string, number])]));

function buildIndex(org: string) {
  const rows = passages.filter((p) => docById.get(p.docId)!.org === org).map((p) => {
    const body = terms(`${p.heading} ${p.heading} ${p.text}`);
    return { p, tf: bag(body.map((t) => [t, 1])), length: body.length, meaning: meaningBag(body), title: new Set(terms(docById.get(p.docId)!.title)) };
  });
  const idfOf = (pick: (x: (typeof rows)[number]) => Bag) => {
    const df: Bag = new Map();
    for (const x of rows) for (const k of pick(x).keys()) df.set(k, (df.get(k) ?? 0) + 1);
    return (k: string) => Math.log(1 + (rows.length - (df.get(k) ?? 0) + 0.5) / ((df.get(k) ?? 0) + 0.5));
  };
  return {
    rows,
    byId: new Map(rows.map((x) => [x.p.id, x])),
    averageLength: rows.reduce((n, x) => n + x.length, 0) / rows.length,
    wordIdf: idfOf((x) => x.tf),
    meaningIdf: idfOf((x) => x.meaning),
  };
}
type Row = ReturnType<typeof buildIndex>['rows'][number];
type Index = ReturnType<typeof buildIndex>;

/*
 * One index per organisation. Sharing one would leak: how rare a word is
 * across all customers would shape each customer's ranking.
 */
const indexes = new Map<string, Index>();
const indexOf = (org: string) => {
  let found = indexes.get(org);
  if (!found) indexes.set(org, (found = buildIndex(org)));
  return found;
};

/** Replaced versions, oldest first. Never searched, only compared. */
export const oldVersions = new Map<string, Doc[]>();
for (const doc of replaced) oldVersions.set(doc.id, [...(oldVersions.get(doc.id) ?? []), doc]);

function dropPassages(docId: string) {
  for (let i = passages.length - 1; i >= 0; i--)
    if (passages[i].docId === docId) passageById.delete(passages.splice(i, 1)[0].id);
}

/** Takes a document and all its versions out of the search. The caller decides who may do it. */
export function removeFromIndex(docId: string) {
  const at = docs.findIndex((d) => d.id === docId);
  if (at < 0) return;
  const [{ org }] = docs.splice(at, 1);
  docById.delete(docId);
  oldVersions.delete(docId);
  dropPassages(docId);
  indexes.delete(org);
}

/** Makes a document, or a new version of one, searchable. The caller decides who may read it. */
export function putInIndex(doc: Doc) {
  const at = docs.findIndex((d) => d.id === doc.id);
  if (at < 0) docs.push(doc);
  else {
    oldVersions.set(doc.id, [...(oldVersions.get(doc.id) ?? []), docs[at]]);
    docs[at] = doc;
  }
  docById.set(doc.id, doc);
  dropPassages(doc.id);
  const added = toPassages(doc);
  for (const p of added) {
    passages.push(p);
    passageById.set(p.id, p);
  }
  indexes.delete(doc.org);
  return added;
}

const top = (list: Ranked[], n: number) => list.filter((r) => r.score > 0).sort((a, b) => b.score - a.score || a.id.localeCompare(b.id)).slice(0, n);

function searchWords(query: string[], pool: Row[], { wordIdf, averageLength }: Index): Ranked[] {
  return top(pool.map((x) => ({
    id: x.p.id,
    score: query.reduce((sum, t) => {
      const f = x.tf.get(t) ?? 0;
      return sum + (wordIdf(t) * f * 2.2) / (f + 1.2 * (0.25 + (0.75 * x.length) / averageLength));
    }, 0),
  })), 8);
}

function searchMeaning(query: string[], pool: Row[], { meaningIdf }: Index): Ranked[] {
  const q = meaningBag(query);
  const norm = (b: Bag) => Math.sqrt([...b].reduce((s, [k, w]) => s + (w * meaningIdf(k)) ** 2, 0)) || 1;
  const qn = norm(q);
  return top(pool.map((x) => {
    let dot = 0;
    for (const [k, w] of q) dot += w * (x.meaning.get(k) ?? 0) * meaningIdf(k) ** 2;
    return { id: x.p.id, score: dot / (qn * norm(x.meaning)) };
  }), 8);
}

function merge(...lists: Ranked[][]): Ranked[] {
  const scores: Bag = new Map();
  for (const list of lists) list.forEach((r, i) => scores.set(r.id, (scores.get(r.id) ?? 0) + 1 / (60 + i + 1)));
  return top([...scores].map(([id, score]) => ({ id, score })), 10);
}

/** Share of the question a passage covers, from 0 to 1. Rare words weigh more. */
function coverage(query: string[], id: string) {
  const { byId, wordIdf } = indexOf(docById.get(passageById.get(id)!.docId)!.org);
  const x = byId.get(id)!;
  let got = 0;
  let all = 0;
  for (const t of new Set(query)) {
    const weight = wordIdf(t);
    all += weight;
    if (x.tf.has(t)) got += weight;
    else if (groupsOf(t).some((g) => x.meaning.has(g))) got += weight * 0.75;
    else if (x.title.has(t)) got += weight * 0.4;
  }
  return all ? got / all : 0;
}

export const defaults: Config = { method: 'both', rerank: true, threshold: 0.5, keep: 4, model: 'sonnet' };

export function retrieve(question: string, readable: Readable, config: Config = defaults): Trace {
  const query = terms(question);
  // The permission filter runs before ranking, so a withheld page cannot influence anything after it.
  const [any] = readable;
  if (!any) return { meaning: [], words: [], merged: [], reranked: [] };
  const index = indexOf(docById.get(any)!.org);
  const pool = index.rows.filter((x) => readable.has(x.p.docId));
  const meaning = searchMeaning(query, pool, index);
  const words = searchWords(query, pool, index);
  const merged = config.method === 'both' ? merge(meaning, words) : merge(config.method === 'words' ? words : meaning);
  const best = merged[0]?.score ?? 1;
  const reranked = merged.map((r) => ({
    id: r.id,
    score: passageById.get(r.id)!.suspicious ? 0 : config.rerank ? coverage(query, r.id) * 0.85 + (r.score / best) * 0.15 : r.score / best,
  })).sort((a, b) => b.score - a.score);
  return { meaning, words, merged, reranked };
}

/** How much of the question the best passage covers. The gate compares this with the threshold. */
export const evidenceFor = (question: string, trace: Trace) => (trace.reranked.length ? coverage(terms(question), trace.reranked[0].id) : 0);

export const isAnswerable = (question: string, trace: Trace, config: Config = defaults) =>
  trace.reranked.length > 0 && evidenceFor(question, trace) >= config.threshold;
