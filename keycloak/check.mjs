#!/usr/bin/env node
/* Checks the running system from the outside, with real sign-ins: node keycloak/check.mjs */
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const ask = (...args) => {
  const { stdout, stderr } = spawnSync(process.execPath, [fileURLToPath(new URL('ask-as.mjs', import.meta.url)), ...args], { encoding: 'utf8' });
  const status = Number(stdout.slice(0, 3));
  if (!status) throw new Error(stderr);
  const json = stdout.slice(stdout.indexOf('\n') + 1);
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
check('Without a token there is no answer', (await fetch(`${process.env.API_URL ?? 'http://localhost:8080'}/api/me`)).status, 401);
process.exit(failed ? 1 : 0);
