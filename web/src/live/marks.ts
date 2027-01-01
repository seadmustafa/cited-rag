import type { components } from '../api/schema';

type Box = components['schemas']['Box'];
/** In shares of the page, so a mark stays on its lines at every width. */
export interface Area { left: number; top: number; width: number; height: number }

const PAD = 4;

/**
 * The stroke over one passage. It starts at the edge of the paper, where the band from the
 * answer arrives, unless there is another column in between.
 */
export function area(boxes: Box[], page: { width: number; height: number }): Area | null {
  if (!boxes.length) return null;
  const left = Math.min(...boxes.map((b) => b.x));
  const top = Math.max(0, Math.min(...boxes.map((b) => b.y)) - PAD);
  const right = Math.min(page.width, Math.max(...boxes.map((b) => b.x + b.w)) + PAD);
  const bottom = Math.min(page.height, Math.max(...boxes.map((b) => b.y + b.h)) + PAD);
  const from = left < page.width * 0.35 ? 0 : left - PAD;
  return { left: from / page.width, top: top / page.height, width: (right - from) / page.width, height: (bottom - top) / page.height };
}
export const percent = (a: Area) => ({ left: `${a.left * 100}%`, top: `${a.top * 100}%`, width: `${a.width * 100}%`, height: `${a.height * 100}%` });
