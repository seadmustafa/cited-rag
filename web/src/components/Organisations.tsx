import { useEffect, useMemo, useRef, useState } from 'react';
import { questionsOf, readableFor } from '../access';
import { docs } from '../data/corpus';
import { docById, passageById, retrieve } from '../engine';
import { still } from '../motion';
import { Toggle, type ManageProps } from './Manage';

export function Organisations({ state, act }: ManageProps) {
  const [adding, setAdding] = useState(false);
  // Every test question, asked by every person in every organisation. Counts every page a search touched and keeps the top ones to show.
  const searches = useMemo(() => state.people.filter((p) => p.org).flatMap((p) => {
    const readable = readableFor(state, p.id);
    return state.orgs.flatMap((o) => questionsOf(state, o.id)).map(({ question }) => {
      const trace = retrieve(question, readable);
      const key = (id: string) => `${passageById.get(id)!.docId}-${passageById.get(id)!.page}`;
      const touched = new Set(Object.values(trace).flat().map((r) => r.id));
      return { org: p.org!, pages: trace.reranked.slice(0, 2).map((r) => key(r.id)), crossed: new Set([...touched].filter((id) => docById.get(passageById.get(id)!.docId)!.org !== p.org).map(key)).size };
    });
  }), [state.people, state.orgs, state.grants, state.added]);
  const [at, setAt] = useState(searches.length);
  const timer = useRef(0);
  const run = () => {
    clearInterval(timer.current);
    if (still()) return setAt(searches.length);
    setAt(0);
    timer.current = window.setInterval(() => setAt((n) => {
      if (n >= searches.length) clearInterval(timer.current);
      return Math.min(n + 1, searches.length);
    }), 26);
  };
  useEffect(() => {
    const wait = window.setTimeout(run, 500);
    return () => { clearTimeout(wait); clearInterval(timer.current); };
  }, [searches]);
  const running = at < searches.length;
  const crossed = searches.slice(0, at).reduce((n, s) => n + s.crossed, 0);
  // While it runs, the last few searches glow.
  const lit = new Set(running ? searches.slice(Math.max(0, at - 3), at).flatMap((s) => s.pages) : []);
  const asking = running ? searches[at].org : '';

  return (
    <main className="cloth">
      <h1>{crossed} pages crossed in {at.toLocaleString('en-US')} searches</h1>
      <p className="lead">Every test question, asked by every person in every organisation. You run the platform, so every page here lies face down.</p>
      <div className="orgs">
        {state.orgs.map((o) => {
          const pages = docs.filter((d) => d.org === o.id).flatMap((d) => d.pages.map((_, i) => `${d.id}-${i + 1}`));
          const people = state.people.filter((p) => p.org === o.id).length;
          const asked = state.log.filter((e) => e.org === o.id && e.kind === 'question').length;
          return (
            <article key={o.id} className={`${o.active ? '' : 'is-off'}${asking === o.id ? ' is-asking' : ''}`}>
              <h2>{o.name}</h2>
              <p>{people} {people === 1 ? 'person' : 'people'}, {pages.length} {pages.length === 1 ? 'page' : 'pages'}, {asked} {asked === 1 ? 'question' : 'questions'}</p>
              <div className="backs" aria-hidden="true">{pages.map((k) => <i key={k} className={lit.has(k) ? 'is-lit' : ''} />)}{!pages.length && <span>Empty until its first document</span>}</div>
              <div className="row">
                <label htmlFor={`limit-${o.id}`}>Model limit, $ a month <input id={`limit-${o.id}`} type="number" min="0" max="100000" defaultValue={o.limit} onBlur={(e) => { const n = Math.max(0, Number(e.target.value) || 0); if (n !== o.limit) act({ do: 'setLimit', orgId: o.id, limit: n }); }} /></label>
                <Toggle on={o.active} label="Active" blocked={null} onChange={(on) => act({ do: 'setOrgActive', orgId: o.id, on })} />
              </div>
            </article>
          );
        })}
        <article className="is-new">
          {adding ? (
            <form className="form" onSubmit={(e) => {
              e.preventDefault();
              const f = new FormData(e.currentTarget);
              act({ do: 'createOrg', name: String(f.get('org')).trim(), admin: String(f.get('admin')).trim(), email: String(f.get('email')).trim(), limit: 50 });
              setAdding(false);
            }}>
              <label htmlFor="org">Name</label><input id="org" name="org" required pattern=".*\S.*" maxLength={60} />
              <label htmlFor="admin">First administrator</label><input id="admin" name="admin" required pattern=".*\S.*" maxLength={60} />
              <label htmlFor="email">Their e-mail</label><input id="email" name="email" type="email" required maxLength={120} />
              <div className="row"><button className="run">Create</button><button type="button" className="plain" onClick={() => setAdding(false)}>Cancel</button></div>
            </form>
          ) : <><p>A new organisation starts empty, with one invited administrator and its own search index.</p><button className="run" onClick={() => setAdding(true)}>Add an organisation</button></>}
        </article>
      </div>
      <button className="plain again" onClick={run} disabled={running}>Run the check again</button>
    </main>
  );
}
