import { describe, expect, it } from 'vitest';
import { apply, areasFor, createInitialState, personOf, questionsOf, readableFor, refuse, visibleLog, type Command } from './access';
import { golden, runGate } from './engine/evaluate';
import { defaults, docById, passageById, passages, putInIndex, retrieve } from './engine';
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
    ['an administrator creating an organisation', 'mira', { do: 'createOrg', name: 'x', admin: 'y', limit: 1 }],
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
