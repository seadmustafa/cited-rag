import { useCallback, useEffect, useRef, useState } from 'react';
import { AskBar } from './components/AskBar';
import { PageDialog } from './components/PageDialog';
import { Quality } from './components/Quality';
import { Reading } from './components/Reading';
import { SearchStatus } from './components/SearchStatus';
import { pageKey, Table } from './components/Table';
import { docs, readers } from './data/corpus';
import { written } from './data/questions';
import { canRead } from './engine';
import type { ReaderId } from './engine/types';
import { useSearch } from './useSearch';

type View = 'documents' | 'quality';
const viewFromHash = (): View => (location.hash === '#quality' ? 'quality' : 'documents');

export function App() {
  const [reader, setReader] = useState<ReaderId>('deck');
  const [view, setView] = useState<View>(viewFromHash);
  const [open, setOpen] = useState<{ docId: string; page: number; from: DOMRect | null } | null>(null);
  const { search, ask, clear } = useSearch();
  const origins = useRef(new Map<string, DOMRect>());

  useEffect(() => {
    const go = () => setView(viewFromHash());
    addEventListener('hashchange', go);
    return () => removeEventListener('hashchange', go);
  }, []);

  const done = search?.stage === 'done';

  // Remember where the kept pages lie just before the table gives way to the reading view.
  useEffect(() => {
    if (search?.stage !== 'reranked') return;
    const measure = () => {
      origins.current = new Map(search.kept.flatMap((id) => {
        const el = document.querySelector(`[data-page="${pageKey(id)}"]`);
        return el ? [[pageKey(id), el.getBoundingClientRect()] as const] : [];
      }));
    };
    measure();
    const timer = setTimeout(measure, 1000);
    return () => clearTimeout(timer);
  }, [search]);

  const start = useCallback((question: string, as: ReaderId = reader) => {
    if (viewFromHash() === 'quality') history.replaceState(null, '', '#documents');
    setView('documents');
    setReader(as);
    origins.current = new Map();
    scrollTo({ top: 0 });
    void ask(question, as);
  }, [ask, reader]);

  const changeReader = (next: ReaderId) => {
    setReader(next);
    if (search) void ask(search.question, next);
  };

  const withheld = docs.filter((d) => !canRead(reader, d.id)).reduce((n, d) => n + d.pages.length, 0);
  const reading = view === 'documents' && done;

  return (
    <div className={`app${reading ? ' is-reading' : ''}`}>
      <nav className="bar">
        <a className="name" href="#documents" onClick={clear}>Cited RAG</a>
        <a href="#documents" aria-current={view === 'documents' ? 'page' : undefined} onClick={clear}>Documents</a>
        <a href="#quality" aria-current={view === 'quality' ? 'page' : undefined}>Quality</a>
        <label className="who">
          <span>Reading as</span>
          <select id="reader" value={reader} onChange={(e) => changeReader(e.target.value as ReaderId)}>
            {readers.map((r) => <option key={r.id} value={r.id}>{r.name}, {r.role.toLowerCase()}</option>)}
          </select>
        </label>
      </nav>

      {view === 'quality' ? <Quality onAsk={start} /> : reading ? (
        <Reading key={`${search.question}-${search.reader}`} search={search} origins={origins.current} onAsk={start} />
      ) : (
        <main className="library">
          {search ? <SearchStatus search={search} onSkip={() => ask(search.question, search.reader, 0)} /> : (
            <div className="intro">
              <h1>Ask the ferry company’s documents</h1>
              <AskBar label="Type a question" onAsk={start} />
              <div className="tries">{written.map((w) => <button key={w.question} onClick={() => start(w.question)}>{w.question}</button>)}</div>
            </div>
          )}
          <Table reader={reader} search={search} onOpen={(docId, page, from) => !search && setOpen({ docId, page, from })} />
          <p className="demo">Halden Ferries and its documents are invented for this demo. {withheld} pages are withheld from this reader and lie face down here. A real reader would not be told they exist.</p>
        </main>
      )}

      {open && <PageDialog {...open} onTurn={(page) => setOpen({ ...open, page, from: null })} onClose={() => setOpen(null)} />}
    </div>
  );
}
