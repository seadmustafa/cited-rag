/*
 * The marker joins the field you are filling in to the page it will open.
 * Used by the Keycloak pages and by the app's simulated sign-in.
 */
const FIELDS = 'input:not([type=hidden], [type=submit], [type=button], [type=checkbox], [type=radio], [readonly])';
const LEAVES = [[34, 6, -5, 2], [66, 14, 6, 27], [22, 45, 4, 52], [56, 52, -4, 74]];

/** The pages on the table. Decoration, so hidden from screen readers. */
export const table = () => LEAVES.map(([x, y, r, m], i) =>
  `<span class="enter-leaf" style="--x:${x}%;--y:${y}%;--r:${r}deg;--i:${i};--m:${m}"><span class="enter-turn"><span class="enter-front"><i></i><i></i><i></i><u></u><i></i><i></i><i></i></span><span class="enter-back"></span></span></span>`).join('');

export function mountEnter(root) {
  const holder = root.querySelector('.enter-table');
  const path = root.querySelector('.enter-band path');
  holder.innerHTML = table();
  const leaves = [...holder.children];
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  let shown = null;
  let frame = 0;

  const ends = (field) => {
    const o = root.getBoundingClientRect();
    const sheet = root.querySelector('.enter-sheet').getBoundingClientRect();
    const f = field.getBoundingClientRect();
    const leaf = leaves[([...root.querySelectorAll(FIELDS)].indexOf(field) + Number(root.dataset.first ?? 0)) % leaves.length];
    const l = leaf.getBoundingClientRect();
    // From the field's edge, across the sheet, to the middle of the page.
    return { leaf, at: [f.right - o.left - 1, f.top - o.top, f.bottom - o.top, sheet.right - o.left, l.left - o.left + l.width / 2, l.top - o.top + l.height * .42, l.top - o.top + l.height * .62] };
  };
  const line = ([x, a, b, edge, x2, c, d]) => {
    const m = (edge + x2) / 2;
    return `M${x} ${a}H${edge}C${m} ${a} ${m} ${c} ${x2} ${c}V${d}C${m} ${d} ${m} ${b} ${edge} ${b}H${x}Z`;
  };
  const draw = (slow) => {
    const field = root.contains(document.activeElement) && document.activeElement.matches(FIELDS) ? document.activeElement : null;
    cancelAnimationFrame(frame);
    leaves.forEach((l) => l.classList.remove('is-next'));
    if (!field) { path.setAttribute('d', ''); shown = null; return; }
    const { leaf, at } = ends(field);
    leaf.classList.add('is-next');
    const from = shown ?? [at[0], at[1], at[2], at[0], at[0], at[1], at[2]];
    const began = performance.now();
    const ms = slow && !still ? 420 : 0;
    const step = () => {
      const t = ms ? Math.min(1, (performance.now() - began) / ms) : 1;
      const e = 1 - (1 - t) ** 3;
      shown = at.map((v, i) => from[i] + (v - from[i]) * e);
      path.setAttribute('d', line(shown));
      if (t < 1) frame = requestAnimationFrame(step);
    };
    step();
  };
  const focus = () => draw(true);
  const settle = () => draw(false);
  const submit = () => root.classList.add('is-in');
  root.addEventListener('focusin', focus);
  root.addEventListener('focusout', focus);
  root.addEventListener('submit', submit);
  const observer = new ResizeObserver(settle);
  observer.observe(root);
  // Wait for the sheet and the pages to land.
  const first = setTimeout(() => {
    if (!root.contains(document.activeElement) && matchMedia('(min-width: 861px)').matches) root.querySelector(FIELDS)?.focus();
    focus();
  }, still ? 0 : 950);
  return () => { clearTimeout(first); cancelAnimationFrame(frame); observer.disconnect(); root.removeEventListener('focusin', focus); root.removeEventListener('focusout', focus); root.removeEventListener('submit', submit); };
}
