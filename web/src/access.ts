import { docs } from './data/corpus';
import { golden, type Golden } from './data/questions';
import { answerNow } from './engine/client';
import { defaults, passageById } from './engine';
import type { Config, Readable } from './engine/types';

/*
 * Three separate questions, never mixed:
 *   organisation  whose data exists at all for this person
 *   roles         what a person may do
 *   groups        what a person may read
 * An administrator therefore manages access without being able to read, and
 * the platform operator manages organisations without seeing inside them.
 */

export type Role = 'owner' | 'auditor' | 'admin' | 'operator';
export const roleNames: Record<Role, string> = { owner: 'Document owner', auditor: 'Auditor', admin: 'Administrator', operator: 'Platform operator' };
/** The roles an administrator can give. Operator is not one of them. */
export const orgRoles: Role[] = ['owner', 'auditor', 'admin'];

export interface Org { id: string; name: string; active: boolean; /** US dollars a month for the language model. */ limit: number }
export interface Person { id: string; org: string | null; name: string; email: string; job: string; roles: Role[]; groups: string[]; active: boolean; invited?: boolean }
export interface Group { id: string; org: string; name: string }
/** A file that could not be read. Files that worked are simply documents. */
export interface FailedFile { id: string; org: string; name: string; ownerId: string; reason: string }

/** A page as it was when it was cited. */
export interface CitedPage { docId: string; name: string; page: number; version: number }
export type LogKind = 'question' | 'access' | 'document' | 'settings' | 'platform';
export interface LogEntry { id: number; at: number; org: string | null; personId: string; kind: LogKind; text: string; result: string; sources: string[]; pages?: CitedPage[]; /** The person deleted the question. The entry stays without its text. */ forgotten?: boolean }
export interface QueueItem { id: number; question: string; personId: string; why: 'refused' | 'rated wrong' | 'source replaced'; readable: string[] }

export interface State {
  orgs: Org[];
  failed: FailedFile[];
  people: Person[];
  groups: Group[];
  /** Document id to the groups that may open it. */
  grants: Record<string, string[]>;
  owners: Record<string, string>;
  log: LogEntry[];
  queue: QueueItem[];
  added: Golden[];
  /** Search settings for each organisation. */
  config: Record<string, Config>;
  next: number;
}

export type Command =
  | { do: 'setGroup'; personId: string; groupId: string; on: boolean }
  | { do: 'setRole'; personId: string; role: Role; on: boolean }
  | { do: 'setActive'; personId: string; on: boolean }
  | { do: 'setGrant'; docId: string; groupId: string; on: boolean }
  | { do: 'publish'; docId: string; title: string; groups: string[]; version: number }
  | { do: 'deleteDoc'; docId: string; title: string }
  | { do: 'accept'; personId: string; name: string }
  | { do: 'forget'; logId: number }
  | { do: 'invite'; name: string; email: string; job: string; groups: string[] }
  | { do: 'dropFailed'; id: string }
  | { do: 'createOrg'; name: string; admin: string; email: string; limit: number }
  | { do: 'setOrgActive'; orgId: string; on: boolean }
  | { do: 'setLimit'; orgId: string; limit: number }
  | { do: 'saveConfig'; config: Config; gatePassed: boolean }
  | { do: 'asked'; question: string; result: string; pages: CitedPage[]; refused: boolean }
  | { do: 'rateWrong'; question: string }
  | { do: 'settle'; itemId: number; expected: string | null }
  | { do: 'dismiss'; itemId: number };

export type Area = 'organisations' | 'people' | 'documents' | 'review' | 'log' | 'settings' | 'quality';
const areas: Record<Role, Area[]> = {
  owner: ['documents', 'review', 'quality'],
  auditor: ['log', 'quality'],
  admin: ['people', 'documents', 'log', 'settings', 'quality'],
  operator: ['organisations', 'log'],
};
const order: Area[] = ['organisations', 'people', 'documents', 'review', 'log', 'settings', 'quality'];
export const areasFor = (p: Person) => (p.active && !p.invited ? order.filter((a) => p.roles.some((r) => areas[r].includes(a))) : []);

export const configOf = (s: State, org: string | null) => s.config[org ?? ''] ?? defaults;
export const personOf = (s: State, id: string) => s.people.find((p) => p.id === id)!;

/** Every reason this person may open this document. Empty means they may not. */
export function why(s: State, personId: string, docId: string): string[] {
  const p = personOf(s, personId);
  const org = docs.find((d) => d.id === docId)?.org;
  if (!p.active || p.invited || !p.org || p.org !== org || !s.orgs.find((o) => o.id === org)?.active) return [];
  const through = (s.grants[docId] ?? []).filter((g) => p.groups.includes(g));
  return s.owners[docId] === personId ? ['owner', ...through] : through;
}
export const readableFor = (s: State, personId: string): Readable => new Set(docs.filter((d) => why(s, personId, d.id).length > 0).map((d) => d.id));

/** Why a command is not allowed, in words for the person who tried it. Null when it is allowed. */
export function refuse(s: State, actorId: string, c: Command): string | null {
  const actor = personOf(s, actorId);
  if (!actor.active) return 'This account is suspended.';
  if (actor.invited && c.do === 'accept' && c.personId === actorId && s.orgs.find((o) => o.id === actor.org)?.active) return null;
  if (actor.invited) return 'This invitation has not been accepted yet.';
  if (actor.org && !s.orgs.find((o) => o.id === actor.org)?.active) return 'This organisation is suspended.';
  const has = (r: Role) => actor.roles.includes(r);
  const orgOfDoc = (id: string) => docs.find((d) => d.id === id)?.org;
  switch (c.do) {
    case 'setGroup': case 'setRole': case 'setActive':
      if (!has('admin')) return 'Only an administrator can change people.';
      if (c.personId === actorId) return 'You cannot change your own access. Another administrator has to do it.';
      if (personOf(s, c.personId).org !== actor.org) return 'This person belongs to another organisation.';
      if (c.do === 'setGroup' && s.groups.find((g) => g.id === c.groupId)?.org !== actor.org) return 'This group belongs to another organisation.';
      if (c.do === 'setRole' && c.role === 'operator') return 'An organisation cannot give the operator role.';
      if (c.do === 'setRole' && c.on) {
        const roles = personOf(s, c.personId).roles;
        if ((c.role === 'auditor' && roles.includes('admin')) || (c.role === 'admin' && roles.includes('auditor')))
          return 'One person cannot be both administrator and auditor.';
      }
      return null;
    case 'setGrant':
      if (s.owners[c.docId] !== actorId || !has('owner')) return 'Only the owner of a document decides which groups can open it.';
      return s.groups.find((g) => g.id === c.groupId)?.org === orgOfDoc(c.docId) ? null : 'This group belongs to another organisation.';
    case 'publish':
      if (!has('owner')) return 'Only document owners can add documents.';
      if (s.owners[c.docId] && s.owners[c.docId] !== actorId) return 'Only the owner can add a new version.';
      return c.groups.every((id) => s.groups.find((g) => g.id === id)?.org === actor.org) ? null : 'This group belongs to another organisation.';
    case 'deleteDoc': return s.owners[c.docId] === actorId && has('owner') ? null : 'Only the owner can delete a document.';
    case 'accept': return 'This invitation belongs to somebody else.';
    case 'forget': {
      const e = s.log.find((x) => x.id === c.logId);
      return e?.personId === actorId && e.kind === 'question' ? null : 'You can only delete your own questions.';
    }
    case 'dropFailed': return s.failed.find((f) => f.id === c.id)?.ownerId === actorId ? null : 'Only the person who added the file can remove it.';
    case 'invite':
      if (!has('admin')) return 'Only an administrator can invite people.';
      if (emailTaken(s, c.email)) return 'This e-mail address already has an account.';
      return c.groups.every((id) => s.groups.find((g) => g.id === id)?.org === actor.org) ? null : 'This group belongs to another organisation.';
    case 'createOrg': case 'setOrgActive': case 'setLimit':
      if (!has('operator')) return 'Only the platform operator manages organisations.';
      return c.do === 'createOrg' && emailTaken(s, c.email) ? 'This e-mail address already has an account.' : null;
    case 'saveConfig':
      if (!has('admin')) return 'Only an administrator can change settings.';
      return c.gatePassed ? null : 'These settings fail the quality gate, so they cannot be saved.';
    case 'settle': case 'dismiss': {
      if (!has('owner')) return 'Only document owners review questions.';
      if (c.do === 'settle' && c.expected && !readableFor(s, actorId).has(passageById.get(c.expected)!.docId)) return 'You cannot choose a passage you may not read.';
      return null;
    }
    case 'asked': case 'rateWrong': return null;
  }
}

const emailTaken = (s: State, email: string) => s.people.some((p) => p.email.toLowerCase() === email.toLowerCase());

/** Tests whose passage is gone go back to review. */
const reviewStale = (before: State, after: State, org: string | null) =>
  [...golden, ...before.added].filter((g) => g.expected && !passageById.has(g.expected) && questionsOf(before, org, true).includes(g))
    .reduce((so, g) => enqueue(so, g.question, g.reader, 'source replaced', so.next), after);

const toggle = <T,>(list: T[], item: T, on: boolean) => (on ? [...new Set([...list, item])] : list.filter((x) => x !== item));

/** Applies a command and writes it to the log. A refused command changes nothing. */
export function apply(s: State, actorId: string, c: Command, now = Date.now()): State {
  if (refuse(s, actorId, c)) return s;
  const actor = personOf(s, actorId);
  const log = (kind: LogKind, text: string, result = '', sources: string[] = []): State =>
    ({ ...s, next: s.next + 1, log: [{ id: s.next, at: now, org: actor.org, personId: actorId, kind, text, result, sources }, ...s.log] });
  const edit = (id: string, change: (p: Person) => Partial<Person>) => s.people.map((p) => (p.id === id ? { ...p, ...change(p) } : p));
  const group = (id: string) => s.groups.find((g) => g.id === id)!.name;
  const title = (id: string) => docs.find((d) => d.id === id)?.title ?? id;
  switch (c.do) {
    case 'setGroup': {
      const text = c.on ? `Added ${personOf(s, c.personId).name} to ${group(c.groupId)}` : `Removed ${personOf(s, c.personId).name} from ${group(c.groupId)}`;
      return { ...log('access', text), people: edit(c.personId, (p) => ({ groups: toggle(p.groups, c.groupId, c.on) })) };
    }
    case 'setRole': {
      const text = `${c.on ? 'Gave' : 'Took'} the role ${roleNames[c.role].toLowerCase()} ${c.on ? 'to' : 'from'} ${personOf(s, c.personId).name}`;
      return { ...log('access', text), people: edit(c.personId, (p) => ({ roles: toggle(p.roles, c.role, c.on) })) };
    }
    case 'setActive':
      return { ...log('access', `${c.on ? 'Restored' : 'Suspended'} ${personOf(s, c.personId).name}`), people: edit(c.personId, () => ({ active: c.on })) };
    case 'setGrant':
      return { ...log('access', `${c.on ? 'Opened' : 'Closed'} “${title(c.docId)}” ${c.on ? 'to' : 'for'} ${group(c.groupId)}`), grants: { ...s.grants, [c.docId]: toggle(s.grants[c.docId] ?? [], c.groupId, c.on) } };
    case 'publish': {
      // A new version keeps the groups the document already had.
      const n: State = { ...log('document', c.version > 1 ? `Published version ${c.version} of “${c.title}”` : `Added “${c.title}”`), grants: c.version > 1 ? s.grants : { ...s.grants, [c.docId]: c.groups }, owners: { ...s.owners, [c.docId]: actorId } };
      return reviewStale(s, n, actor.org);
    }
    case 'deleteDoc': {
      const without = <T,>(all: Record<string, T>) => Object.fromEntries(Object.entries(all).filter(([id]) => id !== c.docId));
      return reviewStale(s, { ...log('document', `Deleted “${c.title}”`), grants: without(s.grants), owners: without(s.owners) }, actor.org);
    }
    case 'accept': return { ...log('access', 'Accepted the invitation'), people: edit(actorId, (p) => ({ invited: false, name: c.name.trim() || p.name })) };
    case 'forget': {
      const { text } = s.log.find((e) => e.id === c.logId)!;
      const mine = (e: LogEntry) => e.personId === actorId && e.kind === 'question' && e.text === text;
      return { ...s, log: s.log.map((e) => (mine(e) ? { ...e, text: '', forgotten: true } : e)), queue: s.queue.filter((q) => q.personId !== actorId || q.question !== text) };
    }
    case 'dropFailed': return { ...log('document', `Removed the failed file “${s.failed.find((f) => f.id === c.id)!.name}”`), failed: s.failed.filter((f) => f.id !== c.id) };
    case 'invite': return { ...log('access', `Invited ${c.name}`), people: [...s.people, { id: `p${s.next}`, org: actor.org, name: c.name, email: c.email, job: c.job, roles: [], groups: c.groups, active: true, invited: true }] };
    case 'createOrg': {
      const id = `o${s.next}`;
      return {
        ...log('platform', `Created the organisation ${c.name}`),
        orgs: [...s.orgs, { id, name: c.name, active: true, limit: c.limit }],
        groups: [...s.groups, { id: `${id}-staff`, org: id, name: 'All staff' }],
        people: [...s.people, { id: `p${s.next}`, org: id, name: c.admin, email: c.email, job: 'First administrator', roles: ['admin'], groups: [`${id}-staff`], active: true, invited: true }],
      };
    }
    case 'setOrgActive': return { ...log('platform', `${c.on ? 'Restored' : 'Suspended'} the organisation ${s.orgs.find((o) => o.id === c.orgId)!.name}`), orgs: s.orgs.map((o) => (o.id === c.orgId ? { ...o, active: c.on } : o)) };
    case 'setLimit': return { ...log('platform', `Set the monthly limit of ${s.orgs.find((o) => o.id === c.orgId)!.name} to $${c.limit}`), orgs: s.orgs.map((o) => (o.id === c.orgId ? { ...o, limit: c.limit } : o)) };
    case 'saveConfig': return { ...log('settings', 'Changed the search settings', 'Gate passed'), config: { ...s.config, [actor.org!]: c.config } };
    case 'asked': {
      const l = log('question', c.question, c.result, c.pages.map(pageName));
      const n = { ...l, log: [{ ...l.log[0], pages: c.pages }, ...l.log.slice(1)] };
      return c.refused ? enqueue(n, c.question, actorId, 'refused', s.next + 1) : n;
    }
    case 'rateWrong': return enqueue(log('question', c.question, 'Rated wrong'), c.question, actorId, 'rated wrong', s.next + 1);
    case 'settle': {
      const item = s.queue.find((q) => q.id === c.itemId)!;
      // If the person who asked may not open the page, refusing was right and the test expects a refusal.
      const expected = c.expected && item.readable.includes(passageById.get(c.expected)!.docId) ? c.expected : null;
      const n = log('settings', `Made a test question: ${item.question}`);
      return { ...n, queue: s.queue.filter((q) => q !== item), added: [...s.added, { question: item.question, reader: item.personId, expected, readable: item.readable }] };
    }
    case 'dismiss': return { ...s, queue: s.queue.filter((q) => q.id !== c.itemId) };
  }
}

function enqueue(s: State, question: string, personId: string, reason: QueueItem['why'], id: number): State {
  if (s.queue.some((q) => q.question === question && q.personId === personId)) return s;
  return { ...s, next: Math.max(s.next, id + 1), queue: [{ id, question, personId, why: reason, readable: [...readableFor(s, personId)] }, ...s.queue] };
}

const person = (id: string, org: string | null, name: string, job: string, roles: Role[], groups: string[]): Person => ({ id, org, name, email: `${id}@${org ?? 'cited-rag'}.example`, job, roles, groups, active: true });
const base: State = {
  orgs: [{ id: 'halden', name: 'Halden Ferries', active: true, limit: 200 }, { id: 'brygga', name: 'Brygga Boatyard', active: true, limit: 50 }],
  people: [
    person('ines', 'halden', 'Ines Dahl', 'Deck officer', [], ['staff', 'crew']),
    person('tomas', 'halden', 'Tomas Berg', 'Fleet manager', ['owner'], ['staff', 'fleet']),
    person('ruth', 'halden', 'Ruth Amsel', 'Legal counsel', ['owner'], ['staff', 'legal']),
    person('elin', 'halden', 'Elin Vik', 'People and policy', ['owner'], ['staff', 'hr']),
    person('jonas', 'halden', 'Jonas Lund', 'Internal audit', ['auditor'], ['staff']),
    person('mira', 'halden', 'Mira Holt', 'IT administrator', ['admin'], ['staff']),
    person('per', 'halden', 'Per Nygaard', 'Former captain', [], ['staff', 'crew']),
    person('anja', 'brygga', 'Anja Moen', 'Yard manager', ['owner', 'admin'], ['b-staff', 'b-sales']),
    person('leo', 'brygga', 'Leo Strand', 'Welder', [], ['b-staff']),
    person('sami', null, 'Sami Rask', 'Runs the platform', ['operator'], []),
  ],
  groups: [
    { id: 'staff', org: 'halden', name: 'All staff' }, { id: 'crew', org: 'halden', name: 'Crew' }, { id: 'fleet', org: 'halden', name: 'Fleet office' },
    { id: 'legal', org: 'halden', name: 'Legal' }, { id: 'hr', org: 'halden', name: 'Human resources' },
    { id: 'b-staff', org: 'brygga', name: 'All staff' }, { id: 'b-sales', org: 'brygga', name: 'Sales' },
  ],
  grants: {
    handbook: ['staff'], policy: ['staff'], incident: ['staff'], manual: ['crew', 'fleet'], email: ['crew', 'fleet'],
    charter: ['fleet', 'legal'], minutes: ['legal'], pay: ['fleet', 'hr'], yard: ['b-staff'], prices: ['b-staff'], offers: ['b-sales'],
  },
  owners: { handbook: 'elin', policy: 'elin', incident: 'tomas', manual: 'tomas', email: 'tomas', charter: 'tomas', minutes: 'ruth', pay: 'elin', yard: 'anja', prices: 'anja', offers: 'anja' },
  failed: [{ id: 'f1', org: 'halden', name: 'Safety certificate 2019 (scan).pdf', ownerId: 'tomas', reason: 'The pages are pictures with no text. This file needs text recognition.' }],
  log: [], queue: [], added: [], config: {}, next: 1,
};

/** Names, not only links: the log must still make sense after a document is gone. */
export const pageName = (p: CitedPage) => `${p.name}, page ${p.page}, version ${p.version}`;
export const citedPages = (ids: string[]): CitedPage[] => {
  const all = ids.map((id) => {
    const p = passageById.get(id)!;
    const d = docs.find((x) => x.id === p.docId)!;
    return { docId: d.id, name: d.short, page: p.page, version: d.version };
  });
  return all.filter((p, i) => all.findIndex((q) => pageName(q) === pageName(p)) === i);
};

/** What the log records about an answer. */
export function record(question: string, readable: Readable, config: Config): Extract<Command, { do: 'asked' }> {
  const { result } = answerNow(question, readable, config);
  const refused = result.type === 'refusal';
  return { do: 'asked', question, refused, result: refused ? 'Refused' : 'Answered', pages: refused ? [] : citedPages(result.claims.map((c) => c.passageId)) };
}

/** Starts mid-use: a day of earlier activity, produced by the same commands and the same search. */
export function createInitialState(now = Date.now()): State {
  const minutes = (m: number) => now - m * 60_000;
  let s = base;
  // Asked before the manual changed, so its source is a version that has since been replaced.
  s = apply(s, 'ines', { do: 'asked', question: 'How often do we test the sprinklers on the car deck?', refused: false, result: 'Answered', pages: [{ docId: 'manual', name: 'Technical manual', page: 3, version: 1 }] }, minutes(1545));
  s = apply(s, 'tomas', { do: 'publish', docId: 'manual', title: 'MV Skarven Technical Manual', groups: base.grants.manual, version: 2 }, minutes(1515));
  s = apply(s, 'mira', { do: 'setActive', personId: 'per', on: false }, minutes(1490));
  const extra = [{ reader: 'ines', question: 'Can I swap my shift with a captain?' }, { reader: 'elin', question: 'Do we pay for parking at the harbour?' }, { reader: 'leo', question: 'How strong can the wind be for a crane lift?' }];
  [...golden.filter((g, i) => i % 2 === 0 || !g.expected), ...extra].forEach((g, i) => {
    const command = record(g.question, readableFor(s, g.reader), defaults);
    // A withheld answer is a correct refusal, so it does not go to review.
    s = apply(s, g.reader, { ...command, refused: command.refused && g.question !== 'What does a captain earn?' }, minutes(1400 - i * 97));
  });
  return s;
}

/** The access the built-in test questions were written for. */
export const testReadable = new Map(base.people.map((p) => [p.id, readableFor(base, p.id)]));

/** The part of the log a person may see. Administrators do not see what people asked. */
export function visibleLog(s: State, actorId: string): LogEntry[] {
  const actor = personOf(s, actorId);
  if (actor.roles.includes('operator')) return s.log.filter((e) => e.kind === 'platform');
  const own = s.log.filter((e) => e.org === actor.org);
  if (actor.roles.includes('auditor')) return own;
  if (!actor.roles.includes('admin')) return [];
  return own.map((e) => (e.kind === 'question' ? { ...e, text: '', sources: [], pages: undefined } : e));
}

/** Test questions of one organisation. Ones whose passage was replaced wait in review instead. */
export const questionsOf = (s: State, org: string | null, withStale = false): Golden[] =>
  [...golden, ...s.added].filter((g) => personOf(s, g.reader).org === org && (withStale || !g.expected || passageById.has(g.expected)));

/** A person's own questions, newest first, without the ones they deleted. */
export const historyOf = (s: State, personId: string) => s.log.filter((e) => e.personId === personId && e.kind === 'question' && !e.forgotten && e.result !== 'Rated wrong');

/** What a sign-in tells the app. It says who someone is, not what they may read. */
export interface Identity { email: string; name: string; org: string | null; roles: string[] }

/**
 * Finds the person behind a sign-in. Roles in the token only matter the first
 * time. After that the app's own record decides, so a change takes effect at once.
 */
export function arrive(s: State, who: Identity): { state: State; id: string } | null {
  const known = s.people.find((p) => p.email.toLowerCase() === who.email.toLowerCase());
  if (known) {
    if (known.org !== who.org) return null;
    return { state: known.invited ? apply(s, known.id, { do: 'accept', personId: known.id, name: who.name }) : s, id: known.id };
  }
  const org = s.orgs.find((o) => o.id === who.org);
  const operator = !who.org && who.roles.includes('operator');
  if (!org && !operator) return null;
  const given = orgRoles.filter((r) => who.roles.includes(r));
  const roles: Role[] = operator ? ['operator'] : given.includes('admin') ? given.filter((r) => r !== 'auditor') : given;
  const id = `p${s.next}`;
  const everyone = s.groups.find((g) => g.org === who.org);
  const added: State = { ...s, next: s.next + 1, people: [...s.people, { id, org: org?.id ?? null, name: who.name || who.email, email: who.email, job: 'Joined through Keycloak', roles, groups: everyone ? [everyone.id] : [], active: true }] };
  return { state: { ...added, next: added.next + 1, log: [{ id: added.next, at: Date.now(), org: org?.id ?? null, personId: id, kind: 'access', text: 'Signed in for the first time', result: '', sources: [] }, ...added.log] }, id };
}
