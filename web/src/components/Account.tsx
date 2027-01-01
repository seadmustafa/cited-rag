import type { ReactNode } from 'react';
import { roleNames, personOf, type State } from '../access';

interface Props {
  name: string;
  email: string;
  org?: string;
  /** Under the name in the bar. */
  status: string;
  roles: string;
  groups?: string[];
  onSignOut: () => void;
  onAccount?: () => void;
  children?: (close: () => void) => ReactNode;
}

export function Account({ name, email, org, status, roles, groups = [], onSignOut, onAccount, children }: Props) {
  const close = () => document.getElementById('account')?.hidePopover();
  return (
    <div className="who">
      <button id="account-button" popoverTarget="account"><b>{name}</b><span>{status}</span></button>
      <div id="account" popover="auto" aria-label="Your account">
        <h2>{name}</h2>
        <p>{email}</p>
        <dl>
          <dt>Organisation</dt><dd>{org ?? 'None, runs the platform'}</dd>
          <dt>You can do</dt><dd>{roles}</dd>
          {groups.length > 0 && <><dt>You can read through</dt><dd>{groups.join(', ')}</dd></>}
        </dl>
        <div className="row">
          {onAccount && <button className="plain" onClick={onAccount}>Password and security</button>}
          <button className="run" onClick={() => { close(); onSignOut(); }}>Sign out</button>
        </div>
        {children?.(close)}
      </div>
    </div>
  );
}

/** Only in the demo, where changing person is one click. */
export function Switch({ state, actorId, onSwitch }: { state: State; actorId: string; onSwitch: (id: string) => void }) {
  const org = personOf(state, actorId).org;
  return (
    <div className="switch">
      <h3>See it as somebody else</h3>
      <p>Demo only. An open question is asked again with their access.</p>
      {state.people.filter((x) => !x.invited && x.id !== actorId).map((x) => (
        <button key={x.id} data-person={x.id} onClick={() => onSwitch(x.id)}><b>{x.name}</b><span>{x.active ? x.roles.map((r) => roleNames[r]).join(', ') || 'Reader' : 'Suspended'}{x.org && x.org !== org ? `, ${state.orgs.find((o) => o.id === x.org)!.name}` : ''}</span></button>
      ))}
    </div>
  );
}
