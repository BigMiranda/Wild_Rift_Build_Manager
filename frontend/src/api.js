import { CAIXA, PUBLIC, STATIC } from './publicMode.js';
import { handleLocal, inlineLocalBuilds } from './localStore.js';
import { staticFile } from './staticPath.js';

/** The static site's answer to anything that would calculate (Rodada 11.b). */
export const NOT_STATIC = 'Não existe no site estático: os números aparecem quando a build for calculada no app completo.';

/** An icon's address: the backend's, or the static site's file (relative, so the site works under any folder). */
export const asset = (url) => (CAIXA ? caixaAsset(url) : STATIC ? staticFile(url, true) : url);

/** The box's icon: its exported copy (the static site's names); the dev server's backend on `dev:caixa`. */
const caixaAsset = (url) => (import.meta.env.DEV ? url : `./dados/${staticFile(url, true)}`);

// Rodada 38: the box's answers, loaded only in the box (the other builds drop this branch, the motor's worker with it)
let caixa = null;
const loadCaixa = () => (caixa ??= Promise.all([import('./caixaApi.js'), import('./localGuides.js'), import('./localScenarios.js'),
  import('./localDraft.js')])
  .then(([a, g, sc, d]) => ({ request: a.caixaRequest, guides: g.handleLocalGuides, scenarios: sc.handleLocalScenarios,
    drafts: (method, url, body) => d.handleLocalDraft(method, url, body, a.draftCore) })));

/** The static site: a GET reads the generated file; anything else does not exist. */
async function staticRequest(method, url) {
  if (method !== 'GET') throw new Error(NOT_STATIC);
  const res = await fetch(staticFile(url));
  if (!res.ok) throw new Error(res.status === 404 ? 'Ainda não calculado para o site.' : `${res.status} ${res.statusText}`);
  return res.json();
}

/** The public version's answers past its limits (429 / 503), in the visitor's words. */
const LATER = 'Muitos pedidos ou servidor ocupado: tente mais tarde.';

async function network(method, url, body) {
  const res = await fetch(url, {
    method,
    headers: body !== undefined ? { 'Content-Type': 'application/json' } : undefined,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (!res.ok) {
    let msg = `${res.status} ${res.statusText}`;
    try {
      const err = await res.json();
      if (err.message) msg = err.message;
    } catch {
      /* not json */
    }
    if (PUBLIC && (res.status === 429 || res.status === 503) && !/tente mais tarde/i.test(msg)) msg = LATER;
    throw new Error(msg);
  }
  const text = await res.text();
  return text ? JSON.parse(text) : null;
}

async function request(method, url, body) {
  if (CAIXA) {
    // Rodada 38: the box, no server: the visitor's builds in the browser, files and the core for the rest
    const { request: caixaRequest, guides, scenarios, drafts } = await loadCaixa();
    const local = await handleLocal(method, url, body, caixaRequest) ?? await guides(method, url, body, caixaRequest)
      ?? scenarios(method, url, body) ?? await drafts(method, url, body);
    if (local) return local.value;
    return caixaRequest(method, url, method === 'POST' ? inlineLocalBuilds(body) : body);
  }
  if (STATIC) {
    // the visitor's builds live in the browser, as in the public version; the rest is a file
    const local = await handleLocal(method, url, body, (m, u) => staticRequest(m, u));
    if (local) return local.value;
    return staticRequest(method, url);
  }
  if (PUBLIC) {
    // the visitor's folders and builds live in the browser (Rodada 11)
    const local = await handleLocal(method, url, body, network);
    if (local) return local.value;
    return network(method, url, method === 'POST' ? inlineLocalBuilds(body) : body);
  }
  return network(method, url, body);
}

export const api = {
  get: (url) => request('GET', url),
  post: (url, body) => request('POST', url, body ?? {}),
  put: (url, body) => request('PUT', url, body),
  del: (url) => request('DELETE', url),
};
