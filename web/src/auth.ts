import type { Token } from './api/http';
import { Trouble } from './api/trouble';

export interface Session {
  token: Token;
  signIn: () => void;
  signOut: () => void;
  /** Keycloak's own page for the password, two-step sign-in and open sessions. */
  account: () => void;
}

/** Set in the mode "keycloak". */
export const keycloakUrl: string | undefined = import.meta.env.VITE_KEYCLOAK_URL;

/**
 * Signs in with Keycloak: authorization code with PKCE. The tokens stay in
 * memory, so a script that reads the browser's storage finds nothing.
 */
export async function signInWithKeycloak(): Promise<Session> {
  const { default: Keycloak } = await import('keycloak-js');
  const keycloak = new Keycloak({ url: keycloakUrl!, realm: 'cited-rag', clientId: 'cited-rag-web' });
  // An accepted invitation arrives with a code this app did not ask for. Drop it and sign in afresh.
  const query = new URLSearchParams(location.search);
  const asked = query.get('state');
  if ((query.has('code') || query.has('error')) && !(asked && localStorage.getItem(`kc-callback-${asked}`))) history.replaceState(null, '', location.pathname + location.hash);
  // Answers in the query, because the part after # is the app's own address.
  await keycloak.init({ onLoad: 'login-required', pkceMethod: 'S256', responseMode: 'query', checkLoginIframe: false });
  // From here on it must not leave the page by itself. What somebody is reading stays until they decide.
  keycloak.loginRequired = false;
  return {
    // Renewed when it is about to end. After a refusal, the API has the last word and a new one is fetched.
    token: async (afterRefusal) => {
      try { await keycloak.updateToken(afterRefusal ? -1 : 20); } catch { throw new Trouble(keycloak.refreshToken ? 'lost' : 'expired'); }
      if (!keycloak.token) throw new Trouble('expired');
      return keycloak.token;
    },
    signIn: () => void keycloak.login(),
    signOut: () => void keycloak.logout({ redirectUri: `${location.origin}/` }),
    account: () => void keycloak.accountManagement(),
  };
}
