import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { docById, passageById } from '../engine';
import { nextFor } from '../engine/followUp';
import { flyFrom, still } from '../motion';
import type { Search } from '../useSearch';
import { AskBar } from './AskBar';
import { Page, type Mark } from './Page';
import { RankPaths } from './RankPaths';

interface Props {
  search: Search;
  /** Where each kept page lay on the table, so it can fly from there. */
  origins: Map<string, DOMRect>;
  onAsk: (q: string) => void;
  /** The other questions of this conversation, oldest first. */
  turns: Search[];
  onTurn: (turn: Search) => void;
  /** Asks the person's own words, without the earlier question. */
  onAlone: () => void;
  onWrong: () => void;
  research: boolean;
  onMode: (research: boolean) => void;
}

const place = (id: string) => {
  const p = passageById.get(id)!;
  return `${docById.get(p.docId)!.short}, page ${p.page}`;
};

/**
 * One highlighter stroke in three parts: the claim, the band across the gap,
 * and the passage. The band is redrawn whenever either side scrolls.
 */
function useStroke(active: string, claimAt: number) {
  const root = useRef<HTMLDivElement>(null);
  const band = useRef<SVGPathElement>(null);

  const draw = useCallback(() => {
    const box = root.current;
    const path = band.current;
    const left = box?.querySelector<HTMLElement>('.answer');
    const right = box?.querySelector<HTMLElement>('.source-scroll');
    const claim = box?.querySelector<HTMLElement>('.claim.is-active');
    const passage = box?.querySelector<HTMLElement>('.sheet .is-target');
    const sheet = box?.querySelector<HTMLElement>('.sheet');
    if (!box || !path || !left || !right || !claim || !passage || !sheet) return path?.setAttribute('d', '');
    const o = box.getBoundingClientRect();
    const [l, r, c, p, s] = [left, right, claim, passage, sheet].map((e) => e.getBoundingClientRect());
    const scroller = left.querySelector('.answer-scroll')!.getBoundingClientRect();
    if (s.left <= l.right) return path.setAttribute('d', '');
    const clampY = (y: number, a: DOMRect) => Math.min(Math.max(y, a.top), a.bottom) - o.top;
    const [a1, a2] = [clampY(c.top, scroller), clampY(c.bottom, scroller)];
    const [b1, b2] = [clampY(p.top, r), clampY(p.bottom, r)];
    if (a2 - a1 < 2 || b2 - b1 < 2) return path.setAttribute('d', '');
    const x1 = l.right - o.left - 1;
    const x2 = s.left - o.left + 1;
    const m = (x1 + x2) / 2;
    path.setAttribute('d', `M${x1} ${a1}C${m} ${a1} ${m} ${b1} ${x2} ${b1}V${b2}C${m} ${b2} ${m} ${a2} ${x1} ${a2}Z`);
  }, []);

  useLayoutEffect(() => {
    const box = root.current;
    if (!box) return;
    const scroller = box.querySelector<HTMLElement>('.source-scroll');
    const passage = box.querySelector<HTMLElement>('.sheet .is-target');
    if (scroller && passage) {
      const off = passage.getBoundingClientRect().top - scroller.getBoundingClientRect().top;
      scroller.scrollTo({ top: scroller.scrollTop + off - scroller.clientHeight * 0.3, behavior: 'instant' });
    }
    // Follow the page while it lands, then only on scroll and resize.
    let frame = 0;
    const until = performance.now() + 1400;
    const follow = () => { draw(); if (performance.now() < until) frame = requestAnimationFrame(follow); };
    follow();
    const observer = new ResizeObserver(draw);
    observer.observe(box);
    box.addEventListener('scroll', draw, true);
    return () => { cancelAnimationFrame(frame); observer.disconnect(); box.removeEventListener('scroll', draw, true); };
  }, [active, claimAt, draw]);

  return { root, band };
}

export function Reading({ search, origins, onAsk, turns, onTurn, onAlone, onWrong, research, onMode }: Props) {
  const claims = search.answer?.claims ?? [];
  const nearest = search.refusal?.nearest ?? [];
  const [at, setAt] = useState(0);
  const [showRanks, setShowRanks] = useState(false);
  const [copied, setCopied] = useState('');
  const [sent, setSent] = useState(false);
  const active = claims[at]?.passageId ?? nearest[at] ?? '';
  const refused = !!search.refusal;
  const next = refused ? [] : nextFor([...turns.map((t) => t.question), search.question]).filter((q) => !turns.some((t) => t.asked === q));
  const source = passageById.get(active);
  const sheet = useRef<HTMLDivElement>(null);
  const first = useRef(true);
  const { root, band } = useStroke(active, at);

  const marks = useMemo(() => new Map<string, Mark>(claims.map((c) => [c.passageId, 'cited'])), [claims]);
  const pageId = source ? `${source.docId}-${source.page}` : '';

  useLayoutEffect(() => {
    const from = origins.get(pageId);
    if (first.current && from && sheet.current) flyFrom(sheet.current, from);
    else if (!first.current && !still())
      sheet.current?.animate([{ transform: 'translateX(48px) rotate(1.2deg)', opacity: 0 }, { transform: 'none', opacity: 1 }], { duration: 380, easing: 'cubic-bezier(.2,.85,.25,1)' });
    first.current = false;
  }, [pageId, origins]);

  const count = claims.length || nearest.length;
  useEffect(() => {
    const move = (e: KeyboardEvent) => {
      if (/INPUT|TEXTAREA|SELECT/.test((e.target as HTMLElement).tagName) || document.querySelector('dialog[open]')) return;
      const step = e.key === 'ArrowDown' || e.key === 'j' ? 1 : e.key === 'ArrowUp' || e.key === 'k' ? -1 : 0;
      if (!step || !count) return;
      e.preventDefault();
      setAt((i) => (i + step + count) % count);
    };
    addEventListener('keydown', move);
    return () => removeEventListener('keydown', move);
  }, [count]);

  const copy = async () => {
    const text = `${search.question}\n\n${claims.map((c) => `${c.text} [${place(c.passageId)}]`).join('\n')}`;
    try { await navigator.clipboard.writeText(text); setCopied('Copied'); }
    catch { setCopied('Copy was blocked'); }
    setTimeout(() => setCopied(''), 1800);
  };

  return (
    <div className={`reading${refused ? ' is-refused' : ''}`} ref={root}>
      <section className="answer" aria-label="Answer">
        <div className="answer-scroll">
          {turns.length > 1 && (
            <ol className="turns" aria-label="This conversation">{turns.map((t) => (
              <li key={t.id}><button aria-current={t.id === search.id ? 'true' : undefined} onClick={() => onTurn(t)}>{t.asked}</button></li>
            ))}</ol>
          )}
          <h1>{search.asked}</h1>
          {search.asked !== search.question && <p className="means">Searched for “{search.question}” <button onClick={onAlone}>Search for my words only</button></p>}
          {refused ? (
            <>
              <p className="no-answer">The documents you can read do not answer this.</p>
              <p className="why">{nearest.length ? 'These pages came closest. None covers enough of the question to be used as a source.' : 'Nothing in them mentions it, so there is no page to show.'}</p>
              {nearest.length > 0 && (
                <ul className="near">{nearest.map((id, i) => (
                  <li key={id}><button className={i === at ? 'is-active' : ''} onClick={() => setAt(i)}><b>{passageById.get(id)!.heading}</b><span>{place(id)}</span></button></li>
                ))}</ul>
              )}
            </>
          ) : (
            <>
              {search.answer?.mode === 'quoted' && <p className="why">Quoted word for word from the best passage.</p>}
              <ol className="claims">{claims.map((c, i) => (
                <li key={c.passageId}>
                  {c.step !== undefined && c.step !== claims[i - 1]?.step && <p className="step-name">{search.steps[c.step].question}{search.steps[c.step].because && <span>{search.steps[c.step].because}</span>}</p>}
                  <button className={`claim${i === at ? ' is-active' : ''}`} style={{ animationDelay: `${i * 160}ms` }} aria-pressed={i === at} onClick={() => setAt(i)}>
                    <span className="claim-text">{c.text}</span>
                    <span className="claim-source">{place(c.passageId)}</span>
                  </button>
                </li>
              ))}</ol>
              {search.steps.filter((s) => s.state === 'nothing').map((s) => (
                <p className="gap" key={s.id}><b>{s.question}</b> Not answered by the documents you can read.</p>
              ))}
              {search.answer?.note && <p className="note">{search.answer.note}</p>}
            </>
          )}
          <div className="tools">
            {!refused && <button onClick={copy}>{copied || 'Copy with sources'}</button>}
            {!refused && <button disabled={sent} onClick={() => { onWrong(); setSent(true); }}>{sent ? 'Sent for review' : 'Wrong answer'}</button>}
            {!search.research && search.trace.merged.length > 0 && <button aria-expanded={showRanks} onClick={() => setShowRanks((v) => !v)}>{showRanks ? 'Hide the ranking' : 'Show the ranking'}</button>}
          </div>
          {showRanks && <RankPaths trace={search.trace} kept={claims.map((c) => c.passageId)} />}
        </div>
        {next.length > 0 && <div className="next" role="group" aria-label="Ask next">{next.map((q) => <button key={q} onClick={() => onAsk(q)}>{q}</button>)}</div>}
        <AskBar compact label="Ask a follow-up" onAsk={onAsk} research={research} onMode={onMode} />
      </section>

      <svg className="band" aria-hidden="true"><path key={`${active}-${at}`} ref={band} /></svg>

      <section className="source" aria-label="Source page">
        {source ? (
          <>
            <p className="source-name"><b>{docById.get(source.docId)!.title}</b> Page {source.page}</p>
            <div className="source-scroll" tabIndex={0}>
              <div className="sheet" ref={sheet}><Page docId={source.docId} page={source.page} marks={marks} target={active} key={active} /></div>
            </div>
          </>
        ) : <div className="blank">No page to show</div>}
      </section>
    </div>
  );
}
