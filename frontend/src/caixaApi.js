/**
 * The box's answers to the app's API (Rodada 38, part 2): there is no server. `api.js` sends here every call the
 * visitor's own data (localStore.js) does not answer:
 *
 * - a GET reads the exported file, `dados/` + the static site's name of the address (staticPath.js), written by
 *   `tools/exportar_caixa.py`;
 * - a calculation the core already does runs in the browser, in caixa/motor.js's Worker (`POST /api/calculate` = the
 *   planner's timeline, the same Java code as the app's);
 * - anything else is the local app's only, said in the visitor's words ({@link SO_LOCAL}).
 *
 * On the box's dev server (`npm run dev:caixa`, with API_TARGET) a missing file is asked from that backend instead and
 * listed in `globalThis.__caixaFaltando`: that list is what the export still lacks.
 */
import { staticFile } from './staticPath.js';
import { criarMotor } from './caixa/motor.js';
import { draftAnswers } from './guideShape.js';

export const SO_LOCAL = 'Só no app local: este cálculo ainda não roda no site.';
export const NAO_EXPORTADO = 'Não exportado para o site.';

/** The page's folder: app.html sits next to dados/ and motor/. */
const here = (rel) => `./${rel}`;

let motor = null;
function motorDoApp() {
  if (!motor) {
    motor = criarMotor({
      wasmUrl: here('motor/nucleo.wasm'),
      runtimeUrl: here('motor/nucleo-runtime.js'),
      planejadorUrl: here('dados/planejador.json'),
    });
  }
  return motor;
}

/** Dev only: what the export lacks, by method and address. */
function falta(method, url) {
  const list = (globalThis.__caixaFaltando ??= new Set());
  const key = `${method} ${url}`;
  if (!list.has(key)) {
    list.add(key);
    console.warn('[caixa] falta', key);
  }
}

async function devNetwork(method, url, body) {
  const res = await fetch(url, {
    method,
    headers: body !== undefined ? { 'Content-Type': 'application/json' } : undefined,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (!res.ok) throw new Error(`${res.status} ${res.statusText}`);
  const text = await res.text();
  return text ? JSON.parse(text) : null;
}

/** An exported answer: the static site's file name under dados/. */
async function file(url) {
  const res = await fetch(here(`dados/${staticFile(url)}`));
  // a missing file is a 404 on GitHub Pages and the page itself on a dev server
  if (res.ok && (res.headers.get('content-type') ?? '').includes('json')) return res.json();
  if (import.meta.env.DEV) {
    falta('GET', url);
    return devNetwork('GET', url);
  }
  throw new Error(NAO_EXPORTADO);
}

/** A guide's conditions answered with a match's champions: each as the server reads it (exported), the same rule. */
async function guideAnswers(body) {
  const [enemies, groups] = await Promise.all([file('/api/caixa/inimigos'), file('/api/guides/grupos')]);
  const byName = new Map(enemies.map((e) => [e.champion, e]));
  const byKey = Object.fromEntries((groups ?? []).map((g) => [g.chave, g]));
  return draftAnswers(body?.guide?.nodes, body?.draft, (n) => byName.get(n), byKey);
}

/** The calculations the browser does, by path. */
const CALCULOS = {
  'POST /api/calculate': (body) => motorDoApp().linhaDoTempo(body),
  'POST /api/guides/respostas': guideAnswers,
};

export async function caixaRequest(method, url, body) {
  const path = url.split('?')[0];
  // an exported build's timeline: its file, then the planner in the browser (no timeline is exported)
  const tl = method === 'GET' && path.match(/^\/api\/builds\/(\d+)\/timeline$/);
  if (tl) return motorDoApp().linhaDoTempo(await file(`/api/builds/${tl[1]}`));
  if (method === 'GET') return file(url);
  const calc = CALCULOS[`${method} ${path}`];
  if (calc) return calc(body);
  if (import.meta.env.DEV) {
    falta(method, url);
    return devNetwork(method, url, body);
  }
  throw new Error(SO_LOCAL);
}
