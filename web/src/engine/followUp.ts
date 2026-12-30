import { followUps } from '../data/questions';
import { terms } from './index';

const LEAD = /^(and|but|so|then|ok|okay|also)\b[\s,]*/i;
const OPEN = /^(what|how) (about|if)\b/i;
const POINTS = /\b(it|its|that|this|they|them|their|those|these|he|she|same)\b/i;
const same = (a: string, b: string) => terms(a).join() === terms(b).join();

/** Ready-made follow-ups to offer in a conversation. */
export const nextFor = (questions: string[]) => followUps.filter((f) => questions.some((q) => same(f.before, q))).map((f) => f.asked);

/**
 * Turns a follow-up into a question that stands alone. It sees the reader's own
 * earlier questions, newest last, and never document text, so a planted instruction cannot reach it.
 */
export function resolve(asked: string, before: string[]): string {
  const script = followUps.find((f) => before.some((b) => same(f.before, b)) && f.asked.toLowerCase() === asked.toLowerCase());
  if (script) return script.means;
  const rest = asked.replace(LEAD, '');
  if (rest === asked && !OPEN.test(rest) && !POINTS.test(rest) && terms(rest).length > 2) return asked;
  return `${before[before.length - 1].replace(/\?+$/, '')}: ${rest}`;
}
