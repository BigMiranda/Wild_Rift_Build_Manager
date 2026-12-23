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
import { localBuild } from './localStore.js';

export const SO_LOCAL = 'Só no app local: este cálculo ainda não roda no site.';
export const NAO_EXPORTADO = 'Não exportado para o site.';

/** The page sits next to dados/ and motor/. */
const here = (rel) => `./${rel}`;

let motor = null;
function motorDoApp() {
  if (!motor) {
    motor = criarMotor({
      wasmUrl: here('motor/nucleo.wasm'),
      runtimeUrl: here('motor/nucleo-runtime.js'),
      planejadorUrl: here('dados/planejador.json'),
      sementesUrl: here('dados/sementes.json'),
      cerebrosUrl: here('dados/cerebros.json'),
      draftUrl: here('dados/draft.json'),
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
  const [enemies, groups, champions] = await Promise.all([file('/api/caixa/inimigos'), file('/api/guides/grupos'), file('/api/champions')]);
  const mine = (champions ?? []).find((c) => c.code === body?.guide?.unitCode)?.nome ?? null;
  const byName = new Map(enemies.map((e) => [e.champion, e]));
  const byKey = Object.fromEntries((groups ?? []).map((g) => [g.chave, g]));
  return draftAnswers(body?.guide?.nodes, { campeao: mine, ...body?.draft }, (n) => byName.get(n), byKey);
}

/** A build by id: the visitor's from the browser, a published one from its file. */
const byId = async (id) => (Number(id) < 0 ? localBuild(id) : file(`/api/builds/${id}`));

/** The item comparison in the browser (the core knows no saved build: it goes inline). */
const compara = (acao) => async (body) => {
  const { buildId, ...pedido } = body ?? {};
  if (!pedido.build && buildId != null) {
    pedido.build = await byId(buildId);
    if (!pedido.build) throw new Error(`A build ${buildId} não está neste navegador nem no site.`);
  }
  return motorDoApp().comparar(acao, pedido);
};

/**
 * A scenario with every build inline (the core has no database): the visitor's from the browser, the published ones
 * from their files; a ragdoll wearing a build gets it by the same way.
 */
async function inlineScenario(sc) {
  const worn = {};
  const fighters = await Promise.all((sc?.fighters ?? []).map(async (f) => {
    let out = f;
    if (f.buildId != null && !f.build) {
      const build = await byId(f.buildId);
      if (!build) throw new Error(`A build ${f.buildId} não está neste navegador nem no site.`);
      out = { ...out, build };
    }
    if (f.dummy?.wearBuildId != null) {
      const b = await byId(f.dummy.wearBuildId);
      if (!b) throw new Error(`A build ${f.dummy.wearBuildId} não está neste navegador nem no site.`);
      worn[f.dummy.wearBuildId] = b;   // the core reads a ragdoll's worn build by its id
    }
    return out;
  }));
  return { ...sc, fighters, construcoes: worn };
}

/** Rodada 38, step 5: the core's draft, for the visitor's games kept in the browser (localDraft.js). */
export const draftCore = (pedido) => motorDoApp().draft(pedido);

/** The calculations the browser does, by path. */
const CALCULOS = {
  'POST /api/calculate': (body) => motorDoApp().linhaDoTempo(body),
  'POST /api/guides/respostas': guideAnswers,
  // Rodada 38, step 3: the Arena's scenario, prepared and fought in the browser (the app's own code, nucleo.wasm)
  'POST /api/draft/sugestoes': (body) => motorDoApp().draft({ acao: 'sugestoes', game: body?.game, path: body?.path ?? [] }),
  'POST /api/draft/estado': (body) => motorDoApp().draft({ acao: 'estado', game: body }),
  // the item comparison and the passives' values (nucleo/ComparacaoCaixa, the app's own code)
  'POST /api/quick/compare': compara('compare'),
  'POST /api/quick/suggest': compara('suggest'),
  'POST /api/quick/fits': compara('fits'),
  'POST /api/quick/delta': compara('delta'),
  'POST /api/lab/effect-values': compara('valores'),
  'POST /api/arena/run': async (body) => (await motorDoApp().arena(await inlineScenario(body))).resultado,
};

export async function caixaRequest(method, url, body) {
  const path = url.split('?')[0];
  // an exported build's timeline: its file, then the planner in the browser (no timeline is exported)
  const tl = method === 'GET' && path.match(/^\/api\/builds\/(\d+)\/timeline$/);
  if (tl) return motorDoApp().linhaDoTempo(await file(`/api/builds/${tl[1]}`));
  if (method === 'GET' && path === '/api/arena/kits/duel') {
    const q = new URLSearchParams(url.split('?')[1] ?? '');
    return motorDoApp().duelo(q.get('champion'), q.get('rival'));
  }
  if (method === 'GET') return file(url);
  const calc = CALCULOS[`${method} ${path}`];
  if (calc) return calc(body);
  if (import.meta.env.DEV) {
    falta(method, url);
    return devNetwork(method, url, body);
  }
  throw new Error(SO_LOCAL);
}
