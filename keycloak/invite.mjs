#!/usr/bin/env node
/*
 * Invites a person to an organisation, the way the backend will.
 *   node keycloak/invite.mjs halden kari@halden.example Kari Lie
 * The e-mail arrives at http://localhost:8025.
 */
const base = process.env.KEYCLOAK_URL ?? 'http://localhost:8081';
const [alias, email, firstName = '', lastName = ''] = process.argv.slice(2);
if (!alias || !email) {
  console.error('Usage: node keycloak/invite.mjs <organisation> <e-mail> [first name] [last name]');
  process.exit(1);
}

const call = async (path, options = {}) => {
  const response = await fetch(base + path, options);
  if (!response.ok) throw new Error(`${path.split('?')[0]} answered ${response.status}. ${await response.text()}`);
  return response;
};

try {
  const { access_token } = await (await call('/realms/master/protocol/openid-connect/token', {
    method: 'POST',
    body: new URLSearchParams({ grant_type: 'password', client_id: 'admin-cli', username: process.env.KEYCLOAK_ADMIN ?? 'admin', password: process.env.KEYCLOAK_ADMIN_PASSWORD ?? 'admin' }),
  })).json();
  const headers = { Authorization: `Bearer ${access_token}` };
  const found = await (await call('/admin/realms/cited-rag/organizations?briefRepresentation=true', { headers })).json();
  const org = found.find((o) => o.alias === alias);
  if (!org) throw new Error(`There is no organisation “${alias}”. Choose one of: ${found.map((o) => o.alias).join(', ')}.`);
  await call(`/admin/realms/cited-rag/organizations/${org.id}/members/invite-user?client_id=cited-rag-invite`, { method: 'POST', headers, body: new URLSearchParams({ email, firstName, lastName }) });
  console.log(`Invited ${email} to ${org.name}. Read the e-mail at http://localhost:8025.`);
} catch (error) {
  console.error(error.cause?.code === 'ECONNREFUSED' ? `Keycloak does not answer at ${base}. Start it with: docker compose up` : error.message);
  process.exit(1);
}
