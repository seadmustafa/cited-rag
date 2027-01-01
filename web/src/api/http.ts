import type { paths } from './schema';
import { Trouble, type Kind } from './trouble';

/** Gives a token that is still valid, or throws {@link Trouble} of the kind "expired". */
export type Token = (afterRefusal?: boolean) => Promise<string>;

type Ok<T> = T extends { responses: { 200: { content: { 'application/json': infer B } } } } ? B : never;
type Readable = { [P in keyof paths]: Ok<paths[P]['get']> extends never ? never : P }[keyof paths];

const kindOf = (status: number): Kind => (status === 401 ? 'expired' : status === 403 ? 'refused' : status === 404 ? 'missing' : status === 502 || status === 504 ? 'lost' : 'failed');

/** Fills in the {names} of a path from the contract. */
const fill = (path: string, values: Record<string, string | number | undefined>) => {
  const rest = { ...values };
  const filled = path.replace(/\{(\w+)\}/g, (_, name: string) => { const v = String(rest[name]); delete rest[name]; return encodeURIComponent(v); });
  const query = Object.entries(rest).filter(([, v]) => v !== undefined).map(([k, v]) => `${k}=${encodeURIComponent(String(v))}`).join('&');
  return query ? `${filled}?${query}` : filled;
};

export type Api = ReturnType<typeof createApi>;

/** The API at the address of this page. Every failure is a {@link Trouble}. */
export function createApi(token: Token, send: typeof fetch = (...a) => fetch(...a)) {
  async function call(path: string, init: RequestInit = {}): Promise<Response> {
    for (let again = false; ; again = true) {
      const headers = { ...init.headers, Authorization: `Bearer ${await token(again)}` };
      let response: Response;
      try { response = await send(path, { ...init, headers }); } catch (e) {
        if (init.signal?.aborted) throw e;
        throw new Trouble('lost', 'Nothing answers at the moment. Check your connection.');
      }
      if (response.ok) return response;
      // The clocks can differ a little. So one fresh token, and then it is over.
      if (response.status === 401 && !again) continue;
      const problem = await response.json().catch(() => null) as { detail?: string } | null;
      throw new Trouble(kindOf(response.status), response.status === 401 ? undefined : problem?.detail);
    }
  }
  return {
    call,
    get: async <P extends Readable>(path: P, values: Record<string, string | number | undefined> = {}) => await (await call(fill(path, values))).json() as Ok<paths[P]['get']>,
    send: async (method: 'POST' | 'DELETE', path: keyof paths, values: Record<string, string> = {}) => void await call(fill(path, values), { method }),
    bytes: async (path: keyof paths, values: Record<string, string | number | undefined>) => await (await call(fill(path, values))).arrayBuffer(),
  };
}
