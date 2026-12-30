import { useEffect, useRef, useState, type ReactNode } from 'react';
import '../../../keycloak/themes/cited-rag/login/resources/css/enter.css';
import { mountEnter } from '../../../keycloak/themes/cited-rag/login/resources/js/enter.js';
import { personOf, roleNames, type Person, type State } from '../access';
import { still } from '../motion';

/** The same markup and styles as the Keycloak pages, so both sign-ins look alike. */
export function EnterPage({ children }: { children: ReactNode }) {
  const root = useRef<HTMLElement>(null);
  useEffect(() => mountEnter(root.current!), []);
  return (
    <main className="enter" ref={root}>
      <section className="enter-sheet"><span className="enter-brand">Cited RAG</span>{children}</section>
      <div className="enter-table" aria-hidden="true" />
      <svg className="enter-band" aria-hidden="true"><path /></svg>
    </main>
  );
}

const what = (p: Person) => p.roles.map((r) => roleNames[r].toLowerCase()).join(' and ') || 'reader';

/** Turns the pages over, then goes on. */
const turnThen = (from: HTMLElement, go: () => void) => {
  from.closest('.enter')?.classList.add('is-in');
  setTimeout(go, still() ? 0 : 900);
};

export function SignIn({ state, onEnter }: { state: State; onEnter: (id: string) => void }) {
  const [email, setEmail] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const enter = (p: Person | undefined, from: HTMLElement) => {
    if (p) setEmail(p.email);
    if (!p) return setError('Nobody in this demo has that address.');
    if (p.invited) return setError('This invitation has not been accepted yet. An administrator can open it under People.');
    if (!p.active) return setError('This account is suspended. Ask your administrator.');
    setError('');
    setBusy(true);
    turnThen(from, () => onEnter(p.id));
  };
  return (
    <EnterPage>
      <h1>Sign in</h1>
      <p className="enter-lead">Pages stay face down until we know who you are.</p>
      <form onSubmit={(e) => { e.preventDefault(); e.stopPropagation(); if (!busy) enter(state.people.find((p) => p.email.toLowerCase() === email.trim().toLowerCase()), e.currentTarget); }}>
        <div>
          <label htmlFor="username">E-mail</label>
          <input id="username" type="email" autoComplete="off" required value={email} aria-invalid={!!error} aria-describedby="input-error" onChange={(e) => { setEmail(e.target.value); setError(''); }} />
          <span id="input-error" aria-live="polite">{error}</span>
        </div>
        <button className="is-primary" disabled={busy}>Continue</button>
      </form>
      <h2>Or come in as</h2>
      <ul className="enter-people">{state.people.filter((p) => !p.invited).map((p) => (
        <li key={p.id}><button disabled={busy} onClick={(e) => enter(p, e.currentTarget)}><b>{p.name}</b><span>{p.org ? state.orgs.find((o) => o.id === p.org)!.name : 'Platform'}, {p.active ? what(p) : 'suspended'}</span></button></li>
      ))}</ul>
      <p className="enter-note">A simulated sign-in with invented people, so it asks for no password. Run the project from its repository and Keycloak serves this page, with real passwords.</p>
    </EnterPage>
  );
}

/** What an invited person sees after opening the link in their e-mail. */
export function Invitation({ state, personId, onAccept, onLeave }: { state: State; personId: string; onAccept: (name: string) => void; onLeave: () => void }) {
  const p = personOf(state, personId);
  const [name, setName] = useState(p.name);
  const org = state.orgs.find((o) => o.id === p.org)!;
  return (
    <EnterPage>
      <h1>Join {org.name}</h1>
      <p className="enter-lead">You can ask questions about its documents and open the page behind each answer. Which documents you can open is up to their owners.</p>
      <form onSubmit={(e) => { e.preventDefault(); e.stopPropagation(); turnThen(e.currentTarget, () => onAccept(name)); }}>
        <div><label htmlFor="email">E-mail</label><input id="email" value={p.email} readOnly /></div>
        <div><label htmlFor="name">Your name</label><input id="name" value={name} onChange={(e) => setName(e.target.value)} required pattern=".*\S.*" maxLength={60} /></div>
        <div id="kc-form-buttons"><button className="is-primary">Accept the invitation</button><button type="button" className="enter-quiet" onClick={onLeave}>Not now</button></div>
      </form>
      <p className="enter-note">Simulated. With Keycloak this page also asks for a password.</p>
    </EnterPage>
  );
}

/** Shown when Keycloak cannot be reached, or knows a person this installation does not. */
export function Stopped({ title, children }: { title: string; children: ReactNode }) {
  return <EnterPage><h1>{title}</h1>{children}</EnterPage>;
}
