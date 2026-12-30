import { personOf, roleNames, type State } from '../access';

interface Props {
  state: State;
  actorId: string;
  /** Only in the demo, where changing person is one click. */
  onSwitch?: (id: string) => void;
  onSignOut: () => void;
  onAccount?: () => void;
}

export function Account({ state, actorId, onSwitch, onSignOut, onAccount }: Props) {
  const p = personOf(state, actorId);
  const org = state.orgs.find((o) => o.id === p.org);
  const roles = p.roles.map((r) => roleNames[r]).join(', ') || 'Reader';
  const groups = state.groups.filter((g) => p.groups.includes(g.id)).map((g) => g.name).join(', ');
  const close = () => document.getElementById('account')?.hidePopover();
  return (
    <div className="who">
      <button id="account-button" popoverTarget="account"><b>{p.name}</b><span>{p.active ? roles : 'Suspended'}</span></button>
      <div id="account" popover="auto" aria-label="Your account">
        <h2>{p.name}</h2>
        <p>{p.email}</p>
        <dl>
          <dt>Organisation</dt><dd>{org?.name ?? 'None, runs the platform'}</dd>
          <dt>You can do</dt><dd>{roles}</dd>
          {groups && <><dt>You can read through</dt><dd>{groups}</dd></>}
        </dl>
        <div className="row">
          {onAccount && <button className="plain" onClick={onAccount}>Password and security</button>}
          <button className="run" onClick={() => { close(); onSignOut(); }}>Sign out</button>
        </div>
        {onSwitch && (
          <div className="switch">
            <h3>See it as somebody else</h3>
            <p>Demo only. An open question is asked again with their access.</p>
            {state.people.filter((x) => !x.invited && x.id !== actorId).map((x) => (
              <button key={x.id} data-person={x.id} onClick={() => { close(); onSwitch(x.id); }}><b>{x.name}</b><span>{x.active ? x.roles.map((r) => roleNames[r]).join(', ') || 'Reader' : 'Suspended'}{x.org && x.org !== p.org ? `, ${state.orgs.find((o) => o.id === x.org)!.name}` : ''}</span></button>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
