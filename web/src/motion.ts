export const still = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

export const settle = 'cubic-bezier(.2,.85,.25,1)';

/** Moves an element from where its thumbnail lay to where it now belongs. */
export function flyFrom(el: HTMLElement, from: DOMRect, delay = 0) {
  if (still()) return;
  const to = el.getBoundingClientRect();
  if (!to.width) return;
  const scale = from.width / to.width;
  el.animate(
    [
      { transformOrigin: '0 0', transform: `translate(${from.left - to.left}px, ${from.top - to.top}px) scale(${scale})` },
      { transformOrigin: '0 0', transform: 'none' },
    ],
    { duration: 720, delay, easing: settle, fill: 'backwards' },
  );
}
