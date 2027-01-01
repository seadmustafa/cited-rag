import { useEffect, useRef, useState } from 'react';
import type { PDFDocumentProxy } from 'pdfjs-dist';
import { Trouble } from '../api/trouble';
import type { SheetProps } from '../library';
import type { PageInfo, Store } from './library';
import { area, percent } from './marks';

/** A page of a real document: the PDF itself, with the marks where the passages were found. */
export function createPdfSheet(store: Store) {
  const files = new Map<string, Promise<PDFDocumentProxy>>();
  const file = (docId: string, version: number) => {
    const key = `${docId}/${version}`;
    let found = files.get(key);
    if (!found) {
      found = Promise.all([import('./pdf'), store.file(docId, version)]).then(([pdf, data]) => pdf.open(data));
      files.set(key, found);
      found.catch(() => files.delete(key));
    }
    return found;
  };

  return function PdfSheet({ docId, page, version = 0, marks, target, small, onReady }: SheetProps) {
    const root = useRef<HTMLElement>(null);
    const paper = useRef<HTMLDivElement>(null);
    const ready = useRef(onReady);
    ready.current = onReady;
    const [near, setNear] = useState(!small);
    const [width, setWidth] = useState(0);
    const [info, setInfo] = useState<PageInfo | null>(null);
    const [trouble, setTrouble] = useState('');
    const [drawn, setDrawn] = useState(false);

    // A thumbnail is not drawn before somebody can see it.
    useEffect(() => {
      if (near) return;
      const observer = new IntersectionObserver((all) => { if (all.some((e) => e.isIntersecting)) setNear(true); }, { rootMargin: '300px' });
      observer.observe(root.current!);
      return () => observer.disconnect();
    }, [near]);

    useEffect(() => {
      let timer: ReturnType<typeof setTimeout>;
      const observer = new ResizeObserver(([e]) => {
        clearTimeout(timer);
        const now = Math.round(e.contentRect.width);
        timer = setTimeout(() => setWidth(now), 60);
      });
      observer.observe(root.current!);
      return () => { clearTimeout(timer); observer.disconnect(); };
    }, []);

    const marked = !!target || [...(marks?.keys() ?? [])].some((id) => { const p = store.place(id); return p?.docId === docId && p.page === page; });
    useEffect(() => {
      if (small && !marked) return;
      let gone = false;
      store.info(docId, version, page).then((i) => { if (!gone) setInfo(i); }, (e) => { if (!gone) setTrouble(e instanceof Trouble ? e.message : 'This page cannot be shown right now.'); });
      return () => { gone = true; };
    }, [docId, version, page, small, marked]);
    useEffect(() => { if (info) ready.current?.(); }, [info, target]);

    useEffect(() => {
      if (!near || !width) return;
      const control = new AbortController();
      void (async () => {
        try {
          const pdf = await file(docId, version);
          const { draw } = await import('./pdf');
          const canvas = await draw(pdf, page, Math.min(width * Math.min(devicePixelRatio, 3), 3000), control.signal);
          if (!canvas || control.signal.aborted) return;
          paper.current?.replaceChildren(canvas);
          setDrawn(true);
        } catch (e) {
          if (!control.signal.aborted) setTrouble(e instanceof Trouble ? e.message : 'This page cannot be shown right now.');
        }
      })();
      return () => control.abort();
    }, [docId, version, page, near, width]);

    return (
      <article ref={root} className={`page pdf${drawn ? ' is-drawn' : ''}`} data-pdf={`${docId}/${page}`} style={{ aspectRatio: info ? `${info.width} / ${info.height}` : '595 / 842' }}>
        <div className="paper" ref={paper} aria-hidden="true" />
        {info?.passages.map((p) => {
          const mark = target === p.id ? 'cited' : marks?.get(p.id);
          const at = (mark || (p.suspicious && !small)) && area(p.boxes, info);
          if (!at) return null;
          return (
            <i key={p.id} aria-hidden="true" className={`inked${mark ? ` is-${mark}` : ''}${target === p.id ? ' is-target' : ''}${p.suspicious ? ' is-planted' : ''}`} data-passage={p.id} style={percent(at)}>
              {p.suspicious && !small && <b>Reads like an instruction to an AI. Kept as text, never followed.</b>}
            </i>
          );
        })}
        {trouble && !drawn && !small && <p className="page-trouble" role="alert">{trouble}</p>}
        {/* The canvas is a picture. This is the same page for everybody who cannot see it. */}
        {!small && info && <div className={trouble && !drawn ? 'page-text' : 'sr'}>{info.passages.map((p) => (
          <section key={p.id} aria-current={p.id === target ? 'true' : undefined}>{p.heading && <h4>{p.heading}</h4>}<p>{p.text}</p></section>
        ))}</div>}
      </article>
    );
  };
}
