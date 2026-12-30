import { describe, expect, it } from 'vitest';
import { apply, areasFor, arrive, historyOf, createInitialState, personOf, questionsOf, readableFor, refuse, visibleLog, type Command } from './access';
import { golden, runGate } from './engine/evaluate';
import { defaults, docById, isAnswerable, oldVersions, passageById, passages, putInIndex, removeFromIndex, retrieve } from './engine';
import { compare } from './engine/diff';
import { resolve } from './engine/followUp';
import { followUps } from './data/questions';
import { MAX_STEPS, planFor, research } from './engine/research';
import type { RagEvent } from './engine/types';
import { plans } from './data/questions';

const s = createInitialState();
const run = (actor: string, c: Command, from = s) => apply(from, actor, c);

describe('roles and groups are separate', () => {
  it('an administrator manages the charter’s readers but cannot read it', () => {
    expect(readableFor(s, 'mira').has('charter')).toBe(false);
    expect(areasFor(personOf(s, 'mira'))).toContain('people');
  });
  it('a role alone opens no document', () => {
    const n = run('mira', { do: 'setRole', personId: 'ines', role: 'owner', on: true });
    expect([...readableFor(n, 'ines')]).toEqual([...readableFor(s, 'ines')]);
  });
  it('a reader has no management screens', () => expect(areasFor(personOf(s, 'ines'))).toEqual([]));
});

describe('rules', () => {
  const refused: [string, string, Command][] = [
    ['an administrator adding themselves to a group', 'mira', { do: 'setGroup', personId: 'mira', groupId: 'legal', on: true }],
    ['an administrator opening a document', 'mira', { do: 'setGrant', docId: 'minutes', groupId: 'staff', on: true }],
    ['an owner opening somebody else’s document', 'tomas', { do: 'setGrant', docId: 'minutes', groupId: 'fleet', on: true }],
    ['a reader changing people', 'ines', { do: 'setGroup', personId: 'ines', groupId: 'fleet', on: true }],
    ['one person as administrator and auditor', 'mira', { do: 'setRole', personId: 'jonas', role: 'admin', on: true }],
    ['a suspended person doing anything', 'per', { do: 'publish', docId: 'x', title: 'x', groups: [], version: 1 }],
    ['an administrator reaching into another organisation', 'mira', { do: 'setGroup', personId: 'leo', groupId: 'b-sales', on: true }],
    ['a group from another organisation', 'mira', { do: 'setGroup', personId: 'ines', groupId: 'b-sales', on: true }],
    ['opening a document to another organisation', 'tomas', { do: 'setGrant', docId: 'charter', groupId: 'b-staff', on: true }],
    ['an administrator making an operator', 'mira', { do: 'setRole', personId: 'ines', role: 'operator', on: true }],
    ['an administrator creating an organisation', 'mira', { do: 'createOrg', name: 'x', admin: 'y', email: 'y@x.example', limit: 1 }],
    ['settings that fail the gate', 'mira', { do: 'saveConfig', config: defaults, gatePassed: false }],
  ];
  it.each(refused)('refuses %s', (_, actor, command) => {
    expect(refuse(s, actor, command)).toBeTruthy();
    expect(run(actor, command)).toBe(s);
  });
});

describe('changes take effect on the next search', () => {
  it('joining a group opens its documents, leaving closes them', () => {
    const on = run('mira', { do: 'setGroup', personId: 'ines', groupId: 'fleet', on: true });
    expect(retrieve('Who pays for the fuel if we cancel the charter?', readableFor(on, 'ines')).reranked[0].id).toMatch(/^charter/);
    const off = run('mira', { do: 'setGroup', personId: 'ines', groupId: 'fleet', on: false }, on);
    expect(readableFor(off, 'ines').has('charter')).toBe(false);
  });
  it('suspending closes everything', () => expect(readableFor(run('mira', { do: 'setActive', personId: 'tomas', on: false }), 'tomas').size).toBe(0));
  it('every change is logged with who did it', () => {
    const n = run('tomas', { do: 'setGrant', docId: 'charter', groupId: 'crew', on: true });
    expect(n.log[0]).toMatchObject({ personId: 'tomas', kind: 'access' });
    expect(n.log.length).toBe(s.log.length + 1);
  });
});

describe('organisations', () => {
  const org = (id: string) => passages.filter((p) => readableFor(s, id).has(p.docId)).map((p) => docById.get(p.docId)!.org);
  it('nobody reads across organisations', () => {
    for (const p of s.people) expect(new Set(org(p.id)).size, p.name).toBeLessThanOrEqual(1);
    expect(org('anja')).toContain('brygga');
  });
  it('the operator reads nothing', () => expect(readableFor(s, 'sami').size).toBe(0));
  it('one organisation’s words do not change another’s ranking', () => {
    const before = retrieve('Can I bring my dog?', readableFor(s, 'ines'));
    putInIndex({ id: 'noise', org: 'brygga', version: 1, title: 'Dogs', short: 'Dogs', face: 'plain', pages: [[{ heading: 'Dogs', text: 'dog dog dog dog' }]] });
    expect(retrieve('Can I bring my dog?', readableFor(s, 'ines'))).toEqual(before);
  });
  it('suspending an organisation closes everything in it', () => {
    const n = run('sami', { do: 'setOrgActive', orgId: 'halden', on: false });
    expect(readableFor(n, 'ines').size).toBe(0);
    expect(readableFor(n, 'leo').size).toBeGreaterThan(0);
  });
});

describe('research', () => {
  const go = (q: string, who: string) => [...research(q, readableFor(s, who), defaults)];
  const last = (events: RagEvent[]) => events.filter((e) => e.type === 'steps').at(-1)!;
  it('follows a clause that refers to another clause', () => {
    const steps = last(go(plans[1].question, 'ruth')).steps;
    expect(steps.map((x) => x.state)).toEqual(['found', 'found', 'found']);
    expect(steps[2].question).toBe('Read 5. Fuel');
  });
  it('keeps every step inside the reader’s permissions', () => {
    for (const p of s.people) for (const plan of plans)
      for (const e of go(plan.question, p.id)) if (e.type === 'steps') for (const id of e.kept) expect(readableFor(s, p.id).has(passageById.get(id)!.docId)).toBe(true);
    expect(last(go(plans[1].question, 'tomas')).steps[1].state).toBe('nothing');
  });
  it('stops at the step limit', () => expect(planFor('a1, b2, c3, d4, e5, f6, g7, h8').length).toBeLessThanOrEqual(MAX_STEPS));
});

it('the gate passes with the default settings and fails with a careless one', () => {
  expect(runGate(golden, defaults).pass).toBe(true);
  expect(runGate(golden, { ...defaults, threshold: 0.1 }).pass).toBe(false);
  expect(runGate(golden, { ...defaults, method: 'words' }).pass).toBe(false);
});

it('a reviewed question becomes a test question', () => {
  const item = s.queue[0];
  const n = run('elin', { do: 'settle', itemId: item.id, expected: null });
  expect(n.queue).toHaveLength(s.queue.length - 1);
  expect(n.added[0].question).toBe(item.question);
});

it('a new version keeps its groups, retires old citations and sends their tests to review', () => {
  const doc = docById.get('incident')!;
  putInIndex({ ...doc, version: 2, pages: [[{ heading: 'Summary', text: 'The report was withdrawn.' }]] });
  const n = run('tomas', { do: 'publish', docId: 'incident', title: doc.title, groups: [], version: 2 });
  expect(n.grants.incident).toEqual(['staff']);
  expect(passageById.has('incident-1-1')).toBe(false);
  expect(n.queue.some((q) => q.why === 'source replaced' && q.question.includes('November'))).toBe(true);
  expect(questionsOf(n, 'halden').some((q) => q.expected === 'incident-1-1')).toBe(false);
});

it('hides what people asked from administrators', () => {
  expect(visibleLog(s, 'jonas').some((e) => e.text.includes('captain earn'))).toBe(true);
  expect(visibleLog(s, 'mira').filter((e) => e.kind === 'question').every((e) => !e.text && !e.sources.length)).toBe(true);
  expect(visibleLog(s, 'mira').every((e) => e.org === 'halden')).toBe(true);
  expect(visibleLog(s, 'ines')).toEqual([]);
});

describe('signing in', () => {
  const who = { email: 'kari@halden.example', name: 'Kari Lie', org: 'halden', roles: [] as string[] };
  it('matches a known person by e-mail and ignores the roles in the token', () => {
    const found = arrive(s, { email: 'INES@halden.example', name: 'x', org: 'halden', roles: ['admin'] })!;
    expect(found.id).toBe('ines');
    expect(personOf(found.state, 'ines').roles).toEqual([]);
  });
  it('gives a new person the first group and the roles from the token', () => {
    const { state, id } = arrive(s, { ...who, roles: ['owner', 'operator'] })!;
    expect(personOf(state, id)).toMatchObject({ org: 'halden', roles: ['owner'], groups: ['staff'] });
  });
  it('never combines administrator and auditor', () => {
    const { state, id } = arrive(s, { ...who, roles: ['auditor', 'admin'] })!;
    expect(personOf(state, id).roles).toEqual(['admin']);
  });
  it('turns away a person without an organisation, or from another one', () => {
    expect(arrive(s, { ...who, org: null })).toBeNull();
    expect(arrive(s, { ...who, org: 'elsewhere', roles: ['admin'] })).toBeNull();
    expect(arrive(s, { ...who, email: 'ines@halden.example', org: 'brygga' })).toBeNull();
  });
  it('an invitation can be accepted by the invited person only', () => {
    const n = run('mira', { do: 'invite', name: 'Kari Lie', email: who.email, job: 'Mate', groups: ['staff'] });
    const id = n.people.at(-1)!.id;
    expect(readableFor(n, id).size).toBe(0);
    expect(refuse(n, 'ines', { do: 'accept', personId: id, name: 'x' })).toBeTruthy();
    expect(readableFor(apply(n, id, { do: 'accept', personId: id, name: 'Kari Lie' }), id).has('handbook')).toBe(true);
    expect(readableFor(arrive(n, who)!.state, id).has('handbook')).toBe(true);
    expect(refuse(n, 'mira', { do: 'invite', name: 'k', email: who.email, job: 'x', groups: ['staff'] })).toMatch(/already/);
  });
});

describe('history', () => {
  it('holds only your own questions, and a deleted one loses its text everywhere', () => {
    const mine = historyOf(s, 'ines');
    expect(mine.length).toBeGreaterThan(3);
    const wifi = mine.find((e) => e.text === 'What is the wifi password?')!;
    expect(refuse(s, 'jonas', { do: 'forget', logId: wifi.id })).toBeTruthy();
    const n = run('ines', { do: 'forget', logId: wifi.id });
    expect(historyOf(n, 'ines')).toHaveLength(mine.length - 1);
    expect(JSON.stringify([visibleLog(n, 'jonas'), n.queue])).not.toMatch(/wifi/);
    expect(n.log).toHaveLength(s.log.length);
  });
});

describe('follow-ups', () => {
  it.each(followUps)('“$asked” finds an answer', ({ before, asked, means }) => {
    expect(resolve(asked, [before])).toBe(means);
    expect(isAnswerable(means, retrieve(means, readableFor(s, 'tomas')))).toBe(true);
  });
  it('leaves a question that stands alone as it is', () => expect(resolve('How often are the car deck sprinklers tested?', ['Can I bring my dog?'])).toBe('How often are the car deck sprinklers tested?'));
  it('still understands the first question two turns later', () => expect(resolve('What if we are only two hours late?', ['Can a passenger get a refund if fog cancels the crossing?', 'How soon is a refund paid?'])).toBe('How much do we pay when a ferry is two hours late?'));
  it('leans on the earlier question when it has to', () => expect(resolve('And in winter?', ['What is the daily dock price?'])).toBe('What is the daily dock price: in winter?'));
});

describe('versions', () => {
  it('finds what changed, what is new and what is gone', () => {
    const rows = compare(oldVersions.get('manual')![0], docById.get('manual')!);
    const of = (kind: string) => rows.filter((r) => r.kind === kind).map((r) => r.heading);
    expect(of('changed')).toEqual(['4.2 Before departure', '4.3 Bow door alarm under way', '6.1 Car deck sprinklers']);
    expect(of('added')).toEqual(['4.4 Resetting the alarm']);
    expect(of('removed')).toEqual(['6.3 Hose reels']);
    expect(rows.find((r) => r.heading.startsWith('6.1'))!.before!.filter((p) => p.own).map((p) => p.text)).toEqual(['14']);
  });
  it('a replaced version is never searched', () => expect(passages.some((p) => /14 days, one zone/.test(p.text))).toBe(false));
});

describe('deleting a document', () => {
  it('takes it out of the search, the comparison and the tests', () => {
    const command: Command = { do: 'deleteDoc', docId: 'charter', title: 'Charter' };
    expect(refuse(s, 'mira', command)).toBeTruthy();
    expect(refuse(s, 'ruth', command)).toBeTruthy();
    const before = questionsOf(s, 'halden').length;
    removeFromIndex('charter');
    const n = run('tomas', command);
    expect(readableFor(n, 'tomas').has('charter')).toBe(false);
    expect(retrieve('Who pays for the fuel if we cancel the charter?', readableFor(n, 'tomas')).reranked.some((r) => r.id.startsWith('charter'))).toBe(false);
    expect(questionsOf(n, 'halden').length).toBe(before - 3);
    const stale = n.queue.filter((q) => q.why === 'source replaced').map((q) => q.question);
    for (const g of golden.filter((q) => q.expected?.startsWith('charter'))) expect(stale).toContain(g.question);
  });
});
