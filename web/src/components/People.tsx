import { useState } from 'react';
import { orgRoles, personOf, roleNames, why, type Command } from '../access';
import { docs } from '../data/corpus';
import { blockedBy, Toggle, type ManageProps } from './Manage';
import { useBands } from './useBands';

export function People(props: ManageProps) {
  const { state, actorId, act, openInvitation } = props;
  const org = personOf(state, actorId).org!;
  const people = state.people.filter((p) => p.org === org);
  const groups = state.groups.filter((g) => g.org === org);
  const orgDocs = docs.filter((d) => d.org === org);
  const [picked, setPicked] = useState(people.find((p) => p.id !== actorId)!.id);
  const [inviting, setInviting] = useState(false);
  const [taken, setTaken] = useState('');
  const blocked = blockedBy(props);
  const p = personOf(state, picked);
  const live = p.active && !p.invited;

  const reasons = new Map(orgDocs.map((d) => [d.id, why(state, p.id, d.id)]));
  const owns = orgDocs.some((d) => state.owners[d.id] === p.id) && live;
  const joined = groups.filter((g) => p.groups.includes(g.id) && live);
  const { box, paths } = useBands([
    ...joined.map((g) => ['person', `g-${g.id}`] as [string, string]),
    ...(owns ? [['person', 'g-owner'] as [string, string]] : []),
    ...orgDocs.flatMap((d) => reasons.get(d.id)!.map((r) => [`g-${r}`, `d-${d.id}`] as [string, string])),
  ]);
  const open = orgDocs.filter((d) => reasons.get(d.id)!.length).length;
  const locked = blocked({ do: 'setActive', personId: p.id, on: !p.active });

  return (
    <main className="split">
      <section className="list" aria-label="People">
        <h1>People</h1>
        <ul>{people.map((x) => (
          <li key={x.id}>
            <button className={x.id === picked ? 'is-active' : ''} aria-pressed={x.id === picked} onClick={() => setPicked(x.id)}>
              <b>{x.name}</b><span>{x.job}</span>
              <em>{x.invited ? 'Invited' : !x.active ? 'Suspended' : x.roles.map((r) => roleNames[r]).join(', ') || 'Reader'}</em>
            </button>
          </li>
        ))}</ul>
        {inviting ? (
          <form className="form" onSubmit={(e) => {
            e.preventDefault();
            const f = new FormData(e.currentTarget);
            const command: Command = { do: 'invite', name: String(f.get('name')).trim(), email: String(f.get('email')).trim(), job: String(f.get('job')).trim(), groups: [groups[0].id] };
            const no = blocked(command);
            setTaken(no ?? '');
            if (no) return;
            act(command);
            setPicked(`p${state.next}`);
            setInviting(false);
          }}>
            <label htmlFor="name">Name</label><input id="name" name="name" required pattern=".*\S.*" maxLength={60} />
            <label htmlFor="email">E-mail</label><input id="email" name="email" type="email" required maxLength={120} aria-invalid={!!taken} aria-describedby="taken" onChange={() => setTaken('')} /><span id="taken" role="alert">{taken}</span>
            <label htmlFor="job">Job</label><input id="job" name="job" required pattern=".*\S.*" maxLength={60} />
            <p>They join {groups[0].name} as a reader. {openInvitation ? 'This demo sends no e-mail, but you can open the invitation yourself.' : 'To send a real invitation, run keycloak/invite.mjs. Sending from here comes with the backend.'}</p>
            <div className="row"><button className="run">Invite</button><button type="button" className="plain" onClick={() => setInviting(false)}>Cancel</button></div>
          </form>
        ) : <button className="run" onClick={() => setInviting(true)}>Invite a person</button>}
      </section>

      <section className="access" aria-label={`Access of ${p.name}`}>
        <header>
          <h2>{live ? `${p.name} can open ${open} of ${orgDocs.length} documents` : p.invited ? `${p.name} has not accepted the invitation` : `${p.name} is suspended and can open nothing`}</h2>
          {p.invited && openInvitation && <button className="run letter" onClick={() => openInvitation(p.id)}>Open the invitation as {p.name}</button>}
          <div className="row">
            {orgRoles.map((role) => {
              const on = p.roles.includes(role);
              return <Toggle key={role} on={on} label={roleNames[role]} blocked={blocked({ do: 'setRole', personId: p.id, role, on: !on })} onChange={(v) => act({ do: 'setRole', personId: p.id, role, on: v })} />;
            })}
            <Toggle on={p.active} label="Active" blocked={locked} onChange={(on) => act({ do: 'setActive', personId: p.id, on })} />
          </div>
          <p>{locked ?? 'Roles decide what a person can do. Groups decide what they can read. You see titles here, never the text.'}</p>
        </header>
        <div className="map" ref={box}>
          <svg aria-hidden="true">{paths.map((x) => <path key={`${p.id}${x.key}`} d={x.d} className={x.key.startsWith('person') ? '' : 'is-second'} />)}</svg>
          <div className={`map-person${live ? '' : ' is-off'}`} data-band="person"><b>{p.name}</b></div>
          <div className="map-groups">
            {groups.map((g) => {
              const on = p.groups.includes(g.id);
              return <Toggle key={g.id} band={`g-${g.id}`} on={on} label={g.name} blocked={blocked({ do: 'setGroup', personId: p.id, groupId: g.id, on: !on })} onChange={(v) => act({ do: 'setGroup', personId: p.id, groupId: g.id, on: v })} />;
            })}
            {owns && <div className="owner" data-band="g-owner">Owner</div>}
          </div>
          <ul className="map-docs">{orgDocs.map((d) => {
            const r = reasons.get(d.id)!;
            const through = r.map((x) => (x === 'owner' ? 'owner' : groups.find((g) => g.id === x)!.name)).join(', ');
            return <li key={d.id} data-band={`d-${d.id}`} className={r.length ? 'is-open' : ''}><b>{d.short}</b><span className="sr">{r.length ? `open through ${through}` : 'closed'}</span></li>;
          })}</ul>
        </div>
      </section>
    </main>
  );
}
