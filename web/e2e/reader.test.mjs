/*
 * The main paths of a reader, in a real browser against the running system:
 *   docker compose up -d --wait && npm run e2e
 * Without a key for Claude the answers are quotes. Where a test needs a written answer or a broken
 * connection, it replays a stream that it puts together from real passages.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { after, before, describe, test } from 'node:test';
import { chromium } from 'playwright-core';

const app = process.env.APP_URL ?? 'http://localhost:5173';
const password = process.env.DEMO_PASSWORD ?? 'harbour-demo-26';
const SPRINKLERS = 'How often are the car deck sprinklers tested?';
const demo = (name) => readFileSync(new URL(`../../demo/files/${name}`, import.meta.url));

let browser;
before(async () => { browser = await chromium.launch(process.env.CHROME_PATH ? { executablePath: process.env.CHROME_PATH } : { channel: 'chrome' }); });
after(() => browser?.close());

/** Signs in through Keycloak's own pages. `bearer` is the token the page sends, to ask the API beside it. */
async function enter(t, who, options = {}) {
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, ...options });
  t.after(() => context.close());
  const page = await context.newPage();
  page.setDefaultTimeout(15_000);
  const wrong = [];
  page.on('pageerror', (e) => wrong.push(e.message));
  page.on('console', (m) => { if (m.type() === 'error' && /Content Security Policy/.test(m.text())) wrong.push(m.text()); });
  t.after(() => assert.deepEqual(wrong, [], 'the page threw an error, or broke its own rules'));
  let bearer = '';
  page.on('request', (r) => { if (r.url().includes('/api/')) bearer = r.headers().authorization ?? bearer; });
  await page.goto(app);
  await page.fill('#username', who);
  await page.keyboard.press('Enter');
  await page.fill('#password', password);
  await page.keyboard.press('Enter');
  await page.waitForSelector('.bar');
  const api = async (path, init = {}) => {
    const response = await fetch(app + path, { ...init, headers: { ...init.headers, Authorization: bearer } });
    assert.ok(response.ok, `${path}: ${response.status}`);
    return response.status === 204 ? null : response.json();
  };
  return { page, context, api };
}
async function ask(page, question) {
  await page.fill('#question', question);
  await page.keyboard.press('Enter');
  await page.waitForSelector('.reading .answer[aria-busy=false]', { timeout: 30_000 });
}
const settle = (page) => page.waitForFunction(() => document.getAnimations().every((a) => a.playState !== 'running' || a.effect.getTiming().iterations === Infinity));

/** Replays events instead of asking. They refer to passages that were really found. */
async function replay(page, build) {
  await page.route('**/api/questions', async (route) => {
    const events = build(JSON.parse(route.request().postData()));
    await route.fulfill({ status: 200, contentType: 'text/event-stream', body: events.map((e) => `event:${e.type}\ndata:${JSON.stringify(e)}\n\n`).join('') });
  }, { times: 1 });
}
const placed = async (api, title, number, pick) => {
  const { id: documentId, version } = (await api('/api/documents')).find((d) => d.title === title);
  const page = await api(`/api/documents/${documentId}/pages/${number}`);
  const { id, heading } = page.passages.find((p) => pick.test(p.text));
  return { id, documentId, title, version, page: number, heading };
};
const searched = (places) => [
  { type: 'scope', runId: '00000000-0000-7000-8000-000000000000', readablePages: 14 }, { type: 'passages', passages: places },
  ...['meaning', 'words', 'merged'].map((type) => ({ type, hits: places.map((p, i) => ({ passageId: p.id, rank: i + 1, score: 1 })) })),
  { type: 'reranked', hits: places.map((p, i) => ({ passageId: p.id, rank: i + 1, score: 1 })), kept: places.map((p) => p.id) },
];

// Each test signs in by itself, so they can run side by side.
describe('a reader', { concurrency: 4 }, () => {

test('a question ends on the right lines of the real page, at every width', async (t) => {
  const { page, api } = await enter(t, 'ines@halden.example');
  await page.waitForSelector('.leaf .pdf.is-drawn');
  assert.ok(!(await page.textContent('.library')).includes('Charter'), 'a closed document is not mentioned');
  await ask(page, SPRINKLERS);
  assert.match(await page.textContent('.claim.is-active'), /every seven days/i);
  const target = await placed(api, 'MV Skarven Technical Manual', 3, /seven days/);
  const info = await api(`/api/documents/${target.documentId}/pages/3`);
  const { boxes } = info.passages.find((p) => p.id === target.id);
  const right = Math.max(...boxes.map((b) => b.x + b.w)) / info.width;
  const top = Math.min(...boxes.map((b) => b.y)) / info.height, bottom = Math.max(...boxes.map((b) => b.y + b.h)) / info.height;

  for (const [width, height] of [[1920, 1080], [1440, 900], [1024, 768], [900, 1100], [768, 1024], [390, 844], [320, 640]]) {
    await page.setViewportSize({ width, height });
    await page.waitForSelector('.reading .pdf.is-drawn');
    await page.waitForTimeout(150);
    await settle(page);
    const at = await page.evaluate(() => {
      const box = (s) => { const r = document.querySelector(s).getBoundingClientRect(); return { x: r.x, y: r.y, w: r.width, h: r.height }; };
      // Is there dark ink under the mark? Then it is on text, and not only where the numbers say.
      const canvas = document.querySelector('.reading canvas'), mark = box('.inked.is-target'), sheet = box('.reading .pdf');
      const scale = canvas.width / sheet.w;
      const ink = (y, h) => { const d = canvas.getContext('2d').getImageData(0, Math.round(y * scale), canvas.width, Math.max(1, Math.round(h * scale))).data; let n = 0; for (let i = 0; i < d.length; i += 4) if (d[i] < 190) n++; return n; };
      const claim = box('.claim.is-active'), source = box('.source-scroll');
      const d = document.querySelector('.band path').getAttribute('d').match(/-?[\d.]+/g)?.map(Number);
      return { canvas: canvas.width, mark, sheet, claim, source, band: d, frame: box('.reading'), ink: ink(mark.y - sheet.y, mark.h), overflow: document.documentElement.scrollWidth > innerWidth };
    });
    const where = `${width} px`;
    assert.equal(at.overflow, false, `${where}: nothing sticks out`);
    assert.ok(Math.abs((at.mark.y - at.sheet.y) / at.sheet.h - top) < 0.01 && Math.abs((at.mark.y + at.mark.h - at.sheet.y) / at.sheet.h - bottom) < 0.01, `${where}: the mark covers the lines`);
    assert.ok(Math.abs(at.mark.x - at.sheet.x) < 1 && Math.abs((at.mark.x + at.mark.w - at.sheet.x) / at.sheet.w - right) < 0.01, `${where}: and all of their width, from the edge of the paper`);
    assert.ok(at.ink > 50, `${where}: there is text under the mark`);
    assert.ok(at.canvas >= at.sheet.w - 2, `${where}: the page is sharp`);
    assert.ok(at.mark.y < at.source.y + at.source.h && at.mark.y + at.mark.h > at.source.y, `${where}: the mark is in view`);
    if (width > 860) {
      // M x1 a1 C … x2 b1 V b2 …: from the claim to the passage, touching both.
      const [x1, a1, , , , , x2, b1, b2] = at.band;
      assert.ok(Math.abs(x1 + at.frame.x - (at.claim.x + at.claim.w)) < 3 && Math.abs(a1 + at.frame.y - at.claim.y) < 2, `${where}: the band leaves the claim`);
      assert.ok(Math.abs(x2 + at.frame.x - at.sheet.x) < 3 && Math.abs(b1 + at.frame.y - at.mark.y) < 2 && Math.abs(b2 + at.frame.y - at.mark.y - at.mark.h) < 2, `${where}: the band arrives at the passage`);
    } else assert.equal(at.band, undefined, `${where}: no band, the page is below`);
  }
});

test('the example questions find the page that answers them', async (t) => {
  const sources = {
    'ines@halden.example': { 'Can a passenger get a refund if fog cancels the crossing?': 'Passenger Rights Policy, page 1', 'What do I do if the bow door alarm sounds at sea?': 'MV Skarven Technical Manual, page 2', 'How much rest must deck crew have?': 'Crew Handbook, page 1' },
    'ruth@halden.example': { 'Who pays for the fuel if we cancel the charter?': 'Charter Agreement, MV Skarven, page' },
    'leo@brygga.example': { 'How strong can the wind be for a crane lift?': 'Yard Safety Rules, page' },
  };
  await Promise.all(Object.entries(sources).map(async ([who, questions]) => {
    const { page } = await enter(t, who);
    for (const [question, source] of Object.entries(questions)) {
      await page.click('.links a[href="#ask"]');
      await page.click(`.tries button:text-is("${question}")`);
      await page.waitForSelector('.reading .answer[aria-busy=false]', { timeout: 30_000 });
      assert.ok((await page.locator('.claim').allTextContents()).some((c) => c.includes(source)), `${question} → ${source}`);
      await page.waitForSelector('.reading .inked.is-target');
    }
  }));
});

test('claims arrive with several sources, and each source can be opened', async (t) => {
  const { page, api } = await enter(t, 'ines@halden.example');
  const manual = await placed(api, 'MV Skarven Technical Manual', 3, /seven days/), email = await placed(api, 'E-mail from Brannvik Fire Systems', 1, /weekly test/);
  await replay(page, () => [...searched([manual, email]), { type: 'claim', position: 1, text: 'Every seven days. <b>Not bold</b>', passageIds: [manual.id, email.id], mode: 'written' }, { type: 'something-new' }, { type: 'done', outcome: 'answered', tookMs: 5 }]);
  await ask(page, SPRINKLERS);
  assert.match(await page.textContent('.claim-text'), /<b>Not bold<\/b>/, 'text from the model is never HTML');
  assert.match(await page.textContent('.source-name'), /Technical Manual/);
  await page.click('.claim-sources button:has-text("Brannvik")');
  assert.match(await page.textContent('.source-name'), /Brannvik/);
  await page.waitForSelector(`.inked.is-target[data-passage="${email.id}"]`);
  await page.keyboard.press('ArrowUp');
  assert.match(await page.textContent('.source-name'), /Technical Manual/);
});

test('a lost connection keeps what has arrived', async (t) => {
  const { page, api } = await enter(t, 'ines@halden.example');
  const manual = await placed(api, 'MV Skarven Technical Manual', 3, /seven days/);
  await replay(page, () => [...searched([manual]), { type: 'claim', position: 1, text: 'Every seven days.', passageIds: [manual.id], mode: 'written' }]);
  await ask(page, SPRINKLERS);
  assert.match(await page.textContent('.answer .trouble'), /connection was lost/i);
  assert.match(await page.textContent('.claim'), /Every seven days/);
  await page.click('.trouble button');
  await page.waitForSelector('.reading .answer[aria-busy=false]:not(:has(.trouble))', { timeout: 30_000 });
  assert.equal(await page.locator('.turns').count(), 0, 'the broken attempt is not a turn of its own');

  await page.route('**/api/questions', (route) => route.abort());
  await page.fill('#question', 'And at sea?');
  await page.keyboard.press('Enter');
  assert.match(await page.textContent('.status .trouble'), /Nothing answers/);
  await page.unroute('**/api/questions');
  await page.click('.status button:text-is("Ask again")');
  await page.waitForSelector('.reading .answer[aria-busy=false]', { timeout: 30_000 });
  assert.equal(await page.locator('.turns li').count(), 2);
});

test('research shows its steps while it searches, and its gaps at the end', async (t) => {
  const { page } = await enter(t, 'ruth@halden.example');
  await page.click('.mode');
  await page.fill('#question', 'How often are the sprinklers tested, and who do I call when I am ill?');
  await page.keyboard.press('Enter');
  await page.waitForSelector('.status .steps li:nth-child(2)');
  await page.waitForSelector('.reading .answer[aria-busy=false]', { timeout: 30_000 });
  assert.ok(await page.locator('.step-name').count() >= 2);
  assert.ok((await page.locator('.claim').allTextContents()).some((c) => /duty desk/i.test(c)));
});

test('a follow-up stays in the conversation', async (t) => {
  const { page } = await enter(t, 'ines@halden.example');
  await ask(page, SPRINKLERS);
  const sent = page.waitForRequest((r) => r.method() === 'POST' && r.url().endsWith('/api/questions'));
  await ask(page, 'And who writes down the pressure?');
  assert.match(JSON.parse((await sent).postData()).follows, /^[0-9a-f-]{36}$/);
  assert.equal(await page.locator('.turns li').count(), 2);
  await page.click('.turns li:first-child button');
  assert.match(await page.textContent('h1'), /sprinklers/);
});

test('a question can be marked as wrong, found again and deleted', async (t) => {
  const { page } = await enter(t, 'elin@halden.example');
  const question = `How long is the probation period? ${Date.now() % 1000}`;
  await ask(page, question);
  if (await page.locator('.claim').count()) {
    await page.click('.tools button:text-is("Wrong answer")');
    await page.waitForSelector('.tools button:text-is("Marked as wrong")');
  }
  await page.click('.links a[href="#history"]');
  await page.waitForSelector(`.asked button:has-text("${question}")`);
  await page.click(`.asked button:has-text("${question}")`);
  await page.click('.past button:text-is("Delete")');
  await page.waitForFunction((q) => !document.body.textContent.includes(q), question);
  await page.reload();
  await page.waitForSelector('.bar');
  await page.waitForFunction(() => document.querySelector('.cloth h1, .asked h1'));
  assert.ok(!(await page.textContent('body')).includes(question), 'and it stays deleted');
});

test('the history follows new versions and closed documents', async (t) => {
  const { page, api } = await enter(t, 'tomas@halden.example');
  const { groupIds } = await api('/api/me');
  const upload = async (name, fields) => {
    const form = new FormData();
    form.set('file', new Blob([demo(name)]), name);
    for (const [k, v] of Object.entries(fields)) form.append(k, v);
    const job = await api('/api/documents', { method: 'POST', body: form });
    for (let i = 0; i < 80; i++) {
      const now = await api(`/api/jobs/${job.id}`);
      if (now.status === 'ready') return job.documentId;
      assert.notEqual(now.status, 'failed', now.reason);
      await new Promise((done) => setTimeout(done, 250));
    }
    assert.fail('The file was not read in time');
  };
  const title = `Trial manual ${Date.now() % 10000}`;
  const id = await upload('manual-v1.pdf', { title, groupIds: groupIds[0] }).catch((e) => e);
  if (id instanceof Error) throw id;
  try {
    const old = await placed(api, title, 3, /14 days/);
    await page.click('.links a[href="#ask"]');
    await ask(page, 'Every how many days does the crew test the sprinklers, 14 days?');
    const cited = await page.locator('.claim').allTextContents();
    assert.ok(cited.some((c) => c.includes(title)), `${title} was quoted: ${cited}`);
    await upload('manual-v2.pdf', { documentId: id });
    await page.click('.links a[href="#history"]');
    await page.click('.trace-pages button:text-is("See what changed")');
    await page.waitForSelector('.versions .is-changed del:has-text("14")');
    await page.waitForSelector('.versions .is-changed ins:has-text("seven")');
    assert.equal(old.version, 1);
  } finally { await api(`/api/documents/${id}`, { method: 'DELETE' }); }
  await page.reload();
  await page.waitForSelector('.trace-pages figure.is-shut');
  assert.match(await page.textContent('.trace-pages'), /has been deleted/);
});

test('no token is left in the browser, and the end of a sign-in is said', async (t) => {
  const { page, context, api } = await enter(t, 'ines@halden.example');
  await ask(page, SPRINKLERS);
  const kept = await page.evaluate(() => JSON.stringify([{ ...localStorage }, { ...sessionStorage }, document.cookie]));
  assert.ok(!kept.includes('eyJ'), 'T17: nothing that looks like a token');
  await api('/api/me');
  // Every request is refused, and Keycloak gives no new token.
  await page.route('**/protocol/openid-connect/token', (route) => route.fulfill({ status: 400, contentType: 'application/json', body: '{"error":"invalid_grant"}', headers: { 'Access-Control-Allow-Origin': app, 'Access-Control-Allow-Credentials': 'true' } }));
  await page.route('**/api/**', (route) => route.fulfill({ status: 401, contentType: 'application/problem+json', body: '{"title":"Unauthorized","status":401}' }));
  await page.fill('#question', 'And at sea?');
  await page.keyboard.press('Enter');
  await page.waitForSelector('.expired[open]');
  await page.click('.expired .plain');
  await context.clearCookies();
});

test('the platform operator has nothing to read', async (t) => {
  const { page } = await enter(t, 'sami@cited-rag.example');
  assert.match(await page.textContent('h1'), /run the platform/);
  assert.equal(await page.locator('.leaf').count(), 0);
});

});
