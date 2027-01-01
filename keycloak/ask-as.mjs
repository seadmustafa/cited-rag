#!/usr/bin/env node
/*
 * Signs in as a demo person, the way a browser does, and asks the API something.
 *   node keycloak/ask-as.mjs ines@halden.example /api/documents
 *   node keycloak/ask-as.mjs mira@halden.example /api/admin/people/<id> PATCH '{"status":"suspended"}'
 *   node keycloak/ask-as.mjs ines@halden.example /api/questions POST '{"question":"How often are the sprinklers tested?"}'
 *   node keycloak/ask-as.mjs tomas@halden.example /api/documents POST @my.pdf groupIds=<id>
 */
import { createHash, randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { basename } from 'node:path';

const keycloak = process.env.KEYCLOAK_URL ?? 'http://localhost:8081';
const api = process.env.API_URL ?? 'http://localhost:8080';
const app = 'http://localhost:5173/';
const [email, path = '/api/me', method = 'GET', body, ...fields] = process.argv.slice(2);
if (!email) {
  console.error('Usage: node keycloak/ask-as.mjs <e-mail> [path] [method] [json, or @file name=value ...]');
  process.exit(1);
}

const cookies = new Map();
const visit = async (url, form) => {
  const response = await fetch(url, {
    redirect: 'manual', method: form ? 'POST' : 'GET', body: form && new URLSearchParams(form),
    headers: { Cookie: [...cookies].map(([k, v]) => `${k}=${v}`).join('; ') },
  });
  for (const c of response.headers.getSetCookie()) {
    const [, name, value] = c.match(/^([^=]+)=([^;]*)/);
    cookies.set(name, value);
  }
  return response;
};

/** Authorization code with PKCE. Follows the pages until Keycloak sends us back with a code. */
async function signIn() {
  const verifier = randomBytes(32).toString('base64url');
  const realm = `${keycloak}/realms/cited-rag/protocol/openid-connect`;
  let response = await visit(`${realm}/auth?${new URLSearchParams({
    client_id: 'cited-rag-web', response_type: 'code', scope: 'openid', redirect_uri: app,
    code_challenge_method: 'S256', code_challenge: createHash('sha256').update(verifier).digest('base64url'),
  })}`);
  for (let page = 0; page < 6; page++) {
    const next = response.headers.get('location');
    if (next?.startsWith(app)) {
      const code = new URL(next).searchParams.get('code');
      const token = await fetch(`${realm}/token`, { method: 'POST', body: new URLSearchParams({ grant_type: 'authorization_code', client_id: 'cited-rag-web', redirect_uri: app, code, code_verifier: verifier }) });
      return (await token.json()).access_token;
    }
    if (next) { response = await visit(new URL(next, keycloak)); continue; }
    const action = (await response.text()).match(/<form[^>]*\baction="([^"]+)"/)?.[1].replaceAll('&amp;', '&');
    if (!action) break;
    response = await visit(new URL(action, keycloak), { username: email, password: process.env.DEMO_PASSWORD ?? 'harbour-demo-26' });
  }
  throw new Error(`Keycloak did not let ${email} in.`);
}

try {
  const token = await signIn();
  let content = body;
  if (body?.startsWith('@')) {
    content = new FormData();
    content.append('file', new Blob([readFileSync(body.slice(1))]), basename(body));
    for (const f of fields) content.append(f.slice(0, f.indexOf('=')), f.slice(f.indexOf('=') + 1));
  }
  const json = typeof content === 'string' && { 'Content-Type': 'application/json' };
  const response = await fetch(api + path, { method, body: content, headers: { Authorization: `Bearer ${token}`, ...json } });
  const text = await response.text();
  console.log(response.status, response.statusText);
  const stream = response.headers.get('content-type')?.startsWith('text/event-stream');
  // The lines that start with a colon only keep the connection open.
  if (text) console.log(stream ? text.replace(/^:.*\n+/gm, '').trim() : JSON.stringify(JSON.parse(text), null, 2));
  process.exitCode = response.ok ? 0 : 1;
} catch (error) {
  console.error(error.cause?.code === 'ECONNREFUSED' ? 'Nothing answers. Start everything with: docker compose up -d --wait' : error.message);
  process.exitCode = 1;
}
