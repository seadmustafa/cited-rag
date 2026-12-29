import { putInIndex } from './engine';
import type { Block, Doc } from './engine/types';

const MAX_PASSAGE = 700;
const PER_PAGE = 3;

/** Splits long text at sentence ends. */
function pieces(text: string): string[] {
  if (text.length <= MAX_PASSAGE) return [text];
  const out = [''];
  for (const sentence of text.match(/[^.!?]+[.!?]*\s*/g) ?? [text]) {
    if (out[out.length - 1].length + sentence.length > MAX_PASSAGE && out[out.length - 1]) out.push('');
    out[out.length - 1] += sentence;
  }
  return out.map((x) => x.trim()).filter(Boolean);
}

/** Turns plain text or Markdown into pages. Returns a reason when it cannot. */
export function parse(title: string, raw: string): Block[][] | string {
  if (raw.length > 200_000) return 'The text is longer than 200,000 characters.';
  // eslint-disable-next-line no-control-regex
  if (/\u0000/.test(raw)) return 'This is not a text file.';
  let heading = title;
  const blocks: Block[] = [];
  for (const part of raw.replace(/\r\n?/g, '\n').replace(/^(#{1,6} .*)$/gm, '\n$1\n').split(/\n\s*\n/)) {
    const text = part.replace(/\s+/g, ' ').trim();
    if (!text) continue;
    const h = /^#{1,6} (.+)$/.exec(text);
    if (h) heading = h[1];
    else blocks.push(...pieces(text).map((t) => ({ heading, text: t })));
  }
  if (!blocks.length) return 'There is no text to read.';
  return Array.from({ length: Math.ceil(blocks.length / PER_PAGE) }, (_, i) => blocks.slice(i * PER_PAGE, (i + 1) * PER_PAGE));
}

export function publish(meta: Pick<Doc, 'id' | 'title' | 'org' | 'version'>, pages: Block[][]) {
  return putInIndex({ ...meta, short: meta.title.length > 26 ? `${meta.title.slice(0, 25)}…` : meta.title, face: 'plain', pages });
}
