import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import { pageKey, useLibrary, where, type Mark } from '../library';
import { flyFrom, still } from '../motion';
import { ended, type Claim, type Search } from '../useSearch';
import { AskBar } from './AskBar';
import { RankPaths } from './RankPaths';
import { rest } from './useBands';

interface Props {
  search: Search;
  /** Where each kept page lay on the table, so it can fly from there. */
  origins: Map<string, DOMRect>;
  onAsk: (q: string) => void;
  /** The questions of this conversation, oldest first. */
  turns: Search[];
  onTurn: (turn: Search) => void;
  /** Questions to offer next. */
  next?: string[];
  /** Asks the person's own words, without the earlier question. */
  onAlone: () => void;
  onAgain: () => void;
  onWrong: () => void | Promise<void>;
  research: boolean;
  onMode: (research: boolean) => void;
}

/** One claim with one of its sources. The arrow keys go from stop to stop. */
interface Stop { claim: number; passage: string }

const notices = {
  unavailable: 'The language model did not answer, so these are the best passages, word for word. Nobody has checked that they answer the question.',
  limit: 'Your organisation has used up its budget for this month, so these are the best passages, word for word. Nobody has checked that they answer the question.',
};

/**
 * One highlighter stroke in three parts: the claim, the band across the gap,
 * and the passage. The band is redrawn whenever either side scrolls.
 */
function useStroke(active: string, claimAt: number, landed: number) {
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
      // From the layout and not from the screen, because the page may still be on its way here.
      scroller.scrollTo({ top: rest(passage).top - rest(scroller).top - scroller.clientHeight * 0.3, behavior: 'instant' });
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
  }, [active, claimAt, landed, draw]);

  return { root, band };
}

export function Reading({ search, origins, onAsk, turns, onTurn, next = [], onAlone, onAgain, onWrong, research, onMode }: Props) {
  const { papers, place, Sheet } = useLibrary();
  const name = (id: string) => { const p = place(id); return p ? where(p, papers) : 'A page'; };
  const { claims } = search;
  const nearest = search.refusal?.nearest ?? [];
  const refused = !!search.refusal;
  const stops = useMemo<Stop[]>(() => (refused ? nearest.map((passage) => ({ claim: -1, passage })) : claims.flatMap((c, claim) => c.passageIds.map((passage) => ({ claim, passage })))), [claims, search.refusal]);
  const [at, setAt] = useState(0);
  const [showRanks, setShowRanks] = useState(false);
  const [copied, setCopied] = useState('');
  const [sent, setSent] = useState('');
  const [landed, setLanded] = useState(0);
  const active = stops[at]?.passage ?? '';
  const source = place(active);
  const sheet = useRef<HTMLDivElement>(null);
  const first = useRef(true);
  const { root, band } = useStroke(active, at, landed);

  const marks = useMemo(() => new Map<string, Mark>(claims.flatMap((c) => c.passageIds.map((id) => [id, 'cited'] as const))), [claims]);
  const shown = source ? pageKey(source) : '';

  useLayoutEffect(() => {
    if (!shown) return;
    const from = origins.get(shown);
    if (first.current && from && sheet.current) flyFrom(sheet.current, from);
    else if (!first.current && !still())
      sheet.current?.animate([{ transform: 'translateX(48px) rotate(1.2deg)', opacity: 0 }, { transform: 'none', opacity: 1 }], { duration: 380, easing: 'cubic-bezier(.2,.85,.25,1)' });
    first.current = false;
  }, [shown, origins]);

  const count = stops.length;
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
    const text = `${search.question}\n\n${claims.map((c) => `${c.text} [${c.passageIds.map(name).join('; ')}]`).join('\n')}`;
    try { await navigator.clipboard.writeText(text); setCopied('Copied'); }
    catch { setCopied('Copy was blocked'); }
    setTimeout(() => setCopied(''), 1800);
  };
  const wrong = async () => {
    try { await onWrong(); setSent('Marked as wrong'); }
    catch { setSent('This could not be saved'); }
  };

  const step = (c: Claim) => search.steps.find((s) => s.id === c.step);
  const searching = search.steps.find((s) => s.state === 'searching');
  const over = ended(search);

  return (
    <div className={`reading${refused ? ' is-refused' : ''}`} ref={root}>
      <section className="answer" aria-label="Answer" aria-busy={!over}>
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
                  <li key={id}><button className={i === at ? 'is-active' : ''} onClick={() => setAt(i)}><b>{place(id)?.heading || place(id)?.title}</b><span>{name(id)}</span></button></li>
                ))}</ul>
              )}
            </>
          ) : (
            <>
              {search.because ? <p className="why">{notices[search.because]}</p> : claims[0]?.mode === 'quoted' && over && <p className="why">Quoted word for word from the best passage.</p>}
              <ol className="claims" aria-live="polite">{claims.map((c, i) => {
                const from = stops.findIndex((s) => s.claim === i);
                const on = stops[at]?.claim === i;
                const part = step(c);
                return (
                  <li key={c.position}>
                    {part && c.step !== claims[i - 1]?.step && <p className="step-name">{part.question}{part.because && <span>{part.because}</span>}</p>}
                    <div className={`claim${on ? ' is-active' : ''}`} style={{ animationDelay: `${Math.min(i, 4) * 160}ms` }}>
                      <button className="claim-text" aria-pressed={on} onClick={() => setAt(from)}>
                        <span>{c.text}</span>
                        {c.passageIds.length === 1 && <span className="claim-source">{name(c.passageIds[0])}</span>}
                      </button>
                      {c.passageIds.length > 1 && (
                        <div className="claim-sources" role="group" aria-label="Sources">{c.passageIds.map((id, k) => (
                          <button key={id} className="claim-source" aria-pressed={at === from + k} onClick={() => setAt(from + k)}>{name(id)}</button>
                        ))}</div>
                      )}
                    </div>
                  </li>
                );
              })}</ol>
              {over && search.steps.filter((s) => s.state === 'nothing' && !s.because).map((s) => (
                <p className="gap" key={s.id}><b>{s.question}</b> Not answered by the documents you can read.</p>
              ))}
              {search.note && <p className="note">{search.note}</p>}
              {!over && <p className="writing" role="status">{searching ? `Step ${searching.id} of ${search.steps.length}: ${searching.question}` : 'Still writing'}<i /></p>}
              {search.trouble && (
                <div className="trouble" role="alert">
                  <p><b>{search.trouble.message}</b> The answer is not complete. What arrived until then stays here.</p>
                  {search.trouble.kind !== 'expired' && <button onClick={onAgain}>Ask again</button>}
                </div>
              )}
            </>
          )}
          {over && (
            <div className="tools">
              {!refused && <button onClick={copy}>{copied || 'Copy with sources'}</button>}
              {!refused && !search.trouble && <button disabled={!!sent} onClick={wrong}>{sent || 'Wrong answer'}</button>}
              {!search.research && search.trace.merged.length > 0 && <button aria-expanded={showRanks} onClick={() => setShowRanks((v) => !v)}>{showRanks ? 'Hide the ranking' : 'Show the ranking'}</button>}
            </div>
          )}
          {showRanks && <RankPaths trace={search.trace} kept={[...marks.keys()]} />}
        </div>
        {over && next.length > 0 && <div className="next" role="group" aria-label="Ask next">{next.map((q) => <button key={q} onClick={() => onAsk(q)}>{q}</button>)}</div>}
        <AskBar compact label="Ask a follow-up" onAsk={onAsk} research={research} onMode={onMode} />
      </section>

      <svg className="band" aria-hidden="true"><path key={`${active}-${at}`} ref={band} /></svg>

      <section className="source" aria-label="Source page">
        {source ? (
          <>
            <p className="source-name"><b>{source.title}</b> Page {source.page}</p>
            <div className="source-scroll" tabIndex={0}>
              <div className="sheet" ref={sheet}><Sheet docId={source.docId} page={source.page} version={source.version} marks={marks} target={active} onReady={() => setLanded((n) => n + 1)} key={`${shown}-${source.version}`} /></div>
            </div>
          </>
        ) : <div className="blank">No page to show</div>}
      </section>
    </div>
  );
}
