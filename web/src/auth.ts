import type { Identity } from './access';

export interface Session {
  who: Identity;
  signOut: () => void;
  /** Keycloak's own page for the password, two-step sign-in and open sessions. */
  account: () => void;
}

/** Set by `npm run dev:keycloak`. Without it the app runs with a simulated sign-in. */
export const keycloakUrl: string | undefined = import.meta.env.VITE_KEYCLOAK_URL;

/**
 * Signs in with Keycloak: authorization code with PKCE. The tokens stay in
 * memory, so a script that reads the browser's storage finds nothing.
 */
export async function signInWithKeycloak(onEnd: () => void): Promise<Session> {
  const { default: Keycloak } = await import('keycloak-js');
  const keycloak = new Keycloak({ url: keycloakUrl!, realm: 'cited-rag', clientId: 'cited-rag-web' });
  keycloak.onTokenExpired = () => { keycloak.updateToken(30).catch(onEnd); };
  keycloak.onAuthLogout = onEnd;
  // An accepted invitation arrives with a code this app did not ask for. Drop it and sign in afresh.
  const query = new URLSearchParams(location.search);
  const asked = query.get('state');
  if ((query.has('code') || query.has('error')) && !(asked && localStorage.getItem(`kc-callback-${asked}`))) history.replaceState(null, '', location.pathname + location.hash);
  // Answers in the query, because the part after # is the app's own address.
  await keycloak.init({ onLoad: 'login-required', pkceMethod: 'S256', responseMode: 'query' });
  const t = keycloak.idTokenParsed ?? {};
  // A list of names, or an object with the names as keys. It depends on the mapper.
  const orgs: string[] = Array.isArray(t.organization) ? t.organization : Object.keys(t.organization ?? {});
  return {
    who: { email: t.email ?? '', name: t.name ?? '', org: orgs[0] ?? null, roles: Array.isArray(t.roles) ? t.roles : [] },
    signOut: () => void keycloak.logout({ redirectUri: `${location.origin}/` }),
    account: () => void keycloak.accountManagement(),
  };
}
