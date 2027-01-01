#!/usr/bin/env node
/* Checks the running system from the outside, with real sign-ins: node keycloak/check.mjs */
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const ask = (...args) => {
  const { stdout, stderr } = spawnSync(process.execPath, [fileURLToPath(new URL('ask-as.mjs', import.meta.url)), ...args], { encoding: 'utf8' });
  const status = Number(stdout.slice(0, 3));
  if (!status) throw new Error(stderr);
  const json = stdout.slice(stdout.indexOf('\n') + 1);
  if (json.startsWith('event:')) return { status, body: json.split('\n').filter((l) => l.startsWith('data:')).map((l) => JSON.parse(l.slice(5))) };
  return { status, body: json.trim() ? JSON.parse(json) : null };
};
let failed = 0;
const check = (what, found, expected) => {
  const ok = JSON.stringify(found) === JSON.stringify(expected);
  console.log(`${ok ? 'ok    ' : 'FAILED'} ${what}${ok ? '' : `\n       found    ${JSON.stringify(found)}\n       expected ${JSON.stringify(expected)}`}`);
  if (!ok) failed++;
};
const titles = (who) => ask(who, '/api/documents').body.map((d) => d.title);

const ines = 'ines@halden.example', mira = 'mira@halden.example', leo = 'leo@brygga.example', sami = 'sami@cited-rag.example';
const charter = 'Charter Agreement, MV Skarven';

// At the first start, the demo documents are read in the background.
for (let i = 0; i < 60; i++) {
  const jobs = [mira, 'anja@brygga.example'].flatMap((who) => ask(who, '/api/admin/documents').body);
  if (jobs.length >= 11 && jobs.every((d) => d.status === 'ready')) break;
  await new Promise((done) => setTimeout(done, 1000));
}

check('Keycloak’s token is accepted, and our tables say who it is', (({ name, organisation, roles }) => ({ name, organisation, roles }))(ask(ines).body), { name: 'Ines Dahl', organisation: 'Halden Ferries', roles: [] });
check('Leo sees his own organisation only', titles(leo), ['Dock Prices 2026', 'Yard Safety Rules']);
check('The operator sees no document', titles(sami), []);
check('Ines cannot open the charter', titles(ines).includes(charter), false);
check('Ines cannot see the people', ask(ines, '/api/admin/people').status, 403);

const people = ask(mira, '/api/admin/people').body;
const person = (name) => people.find((p) => p.name === name);
const set = (name, groupIds) => ask(mira, `/api/admin/people/${person(name).id}`, 'PATCH', JSON.stringify({ groupIds })).status;
const fleet = person('Tomas Berg').groupIds.find((g) => !person('Mira Holt').groupIds.includes(g));
check('Mira cannot add herself to the Fleet office', set('Mira Holt', [...person('Mira Holt').groupIds, fleet]), 403);
check('Mira adds Ines to it', set('Ines Dahl', [...person('Ines Dahl').groupIds, fleet]), 200);
check('Now Ines can open the charter', titles(ines).includes(charter), true);
check('and Mira still cannot', titles(mira).includes(charter), false);
check('Mira takes Ines out again', set('Ines Dahl', person('Ines Dahl').groupIds), 200);
check('and the charter is closed', titles(ines).includes(charter), false);
check('The auditor sees both changes', ask('jonas@halden.example', '/api/audit?kind=access&limit=2').body.map((e) => e.text), ['Removed Ines Dahl from Fleet office', 'Added Ines Dahl to Fleet office']);

const file = (name) => `@${fileURLToPath(new URL(`../demo/${name}`, import.meta.url))}`;
const tomas = 'tomas@halden.example';
const upload = async (name, ...fields) => {
  const { status, body } = ask(tomas, '/api/documents', 'POST', file(name), ...fields);
  if (status !== 202) return { status: `${status}: ${body.detail}` };
  for (let i = 0; i < 60; i++) {
    const job = ask(tomas, `/api/jobs/${body.id}`).body;
    if (['ready', 'failed'].includes(job.status)) return job;
    await new Promise((done) => setTimeout(done, 500));
  }
  return body;
};
const scan = await upload('trial/scan.pdf', `groupIds=${fleet}`);
check('A scan is refused, with the reason', [scan.status, /text recognition/.test(scan.reason)], ['failed', true]);
const added = await upload('trial/tricky.pdf', 'title=Trial', `groupIds=${fleet}`);
check('Tomas adds a PDF', added.status, 'ready');
const page = ask(tomas, `/api/documents/${added.documentId}/pages/2`);
check('and its table is one passage with a place on the page', page.body?.passages?.map((p) => [p.text.includes('Pump') && p.text.includes('Hose'), p.boxes.length > 0]), [[true, true]]);
check('Ines cannot open it', ask(ines, `/api/documents/${added.documentId}/pages/2`).status, 404);
check('Tomas deletes it', ask(tomas, `/api/documents/${added.documentId}`, 'DELETE').status, 204);
check('and it is gone', ask(tomas, `/api/documents/${added.documentId}/pages/2`).status, 404);

const question = (who, text) => ask(who, '/api/questions', 'POST', JSON.stringify({ question: text })).body;
const last = (events) => events.at(-1);
// Without a key for Claude the answer is a quote, and with one it is written. Both have sources.
const sprinklers = question(ines, 'How often are the car deck sprinklers tested?');
check('Ines asks a question and follows the search', sprinklers.filter((e) => e.type !== 'passages').slice(0, 5).map((e) => e.type), ['scope', 'meaning', 'words', 'merged', 'reranked']);
check('The answer has a source', [['answered', 'quoted'].includes(last(sprinklers).outcome), /seven days/i.test(sprinklers.find((e) => e.type === 'claim')?.text), sprinklers.filter((e) => e.type === 'claim').every((e) => e.passageIds.length > 0)], [true, true, true]);
const leos = question(leo, 'How often are the car deck sprinklers tested?');
check('Leo asks the same and gets nothing from the other organisation', leos.find((e) => e.type === 'reranked').kept.some((id) => sprinklers.find((e) => e.type === 'merged').hits.some((h) => h.passageId === id)), false);
check('The auditor sees what Ines asked', ask('jonas@halden.example', '/api/audit?kind=question&limit=1').body.map((e) => [e.actor, e.text]), [['Ines Dahl', 'How often are the car deck sprinklers tested?']]);
check('Mira sees only that she asked', ask(mira, '/api/audit?kind=question&limit=1').body.map((e) => [e.actor, e.text]), [['Ines Dahl', null]]);

const run = sprinklers.find((e) => e.type === 'scope').runId;
const mine = () => ask(ines, '/api/questions').body.find((q) => q.id === run);
check('Ines finds it in her history, with its pages', [mine()?.question, mine()?.pages.length > 0], ['How often are the car deck sprinklers tested?', true]);
check('She marks the answer as wrong', [ask(ines, `/api/questions/${run}/feedback`, 'POST').status, mine()?.markedWrong], [204, true]);
check('Leo cannot delete her question', ask(leo, `/api/questions/${run}`, 'DELETE').status, 404);
check('She deletes it', [ask(ines, `/api/questions/${run}`, 'DELETE').status, mine()], [204, undefined]);

const inSteps = ask(ines, '/api/questions', 'POST', JSON.stringify({ question: 'How often are the sprinklers tested, and who do I call when I am ill?', mode: 'research' })).body;
const steps = inSteps.filter((e) => e.type === 'steps').at(-1).steps;
check('Research answers two things in steps', [steps.length >= 2 && steps.length <= 6, steps.every((s) => ['found', 'quoted', 'nothing'].includes(s.state)), inSteps.some((e) => e.type === 'claim' && e.step === 2 && /duty desk/.test(e.text))], [true, true, true]);

check('Without a token there is no answer', (await fetch(`${process.env.API_URL ?? 'http://localhost:8080'}/api/me`)).status, 401);
process.exit(failed ? 1 : 0);
