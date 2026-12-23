// Rodada 36: the Web Worker of the box's engine (src/caixa/motor.js). It loads the fight core compiled for the browser
// (nucleo.wasm, TeaVM's WebAssembly GC target, with TeaVM's loader beside it: `cd backend && ./mvnw -f
// ../nucleo/pom.xml process-classes -Pnavegador`, then `npm run motor`) and answers one job at a time: {id, tipo, dados}
// -> {id, progresso} ... {id, ok, resposta} | {id, erro}. Stopping a job is the page's business: it ends this worker (a
// fight runs to its end once started) and starts another.
import { lerGuia } from './lerGuia.js';

let ready = null;
// Rodada 38: the planner's data (dados/planejador.json): fetched once, on the first timeline
let plannerUrl = null;
let plannerReady = null;

/** A data file as text: a file path or file: URL is the Node tests'; the page fetches its URL. */
function readText(url, what) {
  const local = url.startsWith('file:') || /^[a-z]:[\\/]/i.test(url) || url.startsWith('/') && !globalThis.location;
  return local
    ? import(/* @vite-ignore */ 'node:' + 'fs').then((fs) => fs.readFileSync(url.startsWith('file:') ? new URL(url) : url, 'utf8'))
    : fetch(url).then((r) => {
      if (!r.ok) throw new Error(`${what}: ${r.status}`);
      return r.text();
    });
}

function planner() {
  if (!plannerReady) {
    if (!plannerUrl) throw new Error('o motor não recebeu os dados do planejador');
    plannerReady = readText(plannerUrl, 'dados do planejador').then((t) => self.nucleoPlanejador(t));
    plannerReady.catch(() => { plannerReady = null; });
  }
  return plannerReady;
}

// Rodada 38, step 3: the Arena's data (the fight's seeds and the levels, dados/sementes.json; the brains,
// dados/cerebros.json), over the planner's: fetched once, on the first scenario
let arenaUrls = {};
let arenaReady = null;

function arenaData() {
  if (!arenaReady) {
    if (!arenaUrls.sementesUrl || !arenaUrls.cerebrosUrl) throw new Error('o motor não recebeu os dados da Arena');
    arenaReady = Promise.all([planner(), readText(arenaUrls.sementesUrl, 'sementes da Arena'),
      readText(arenaUrls.cerebrosUrl, 'cérebros da Arena')]).then(([, s, c]) => {
      self.nucleoSementes(s);
      self.nucleoArenaDados(JSON.stringify({ niveis: JSON.parse(s).niveis ?? {}, cerebros: JSON.parse(c) }));
    });
    arenaReady.catch(() => { arenaReady = null; });
  }
  return arenaReady;
}

// Rodada 38, step 5: the draft's data (dados/draft.json): fetched once, on the first request of the draft screen
let draftUrl = null;
let draftReady = null;

function draftData() {
  if (!draftReady) {
    if (!draftUrl) throw new Error('o motor não recebeu os dados do draft');
    draftReady = readText(draftUrl, 'dados do draft').then((d) => { self.nucleoDraftDados(d); });
    draftReady.catch(() => { draftReady = null; });
  }
  return draftReady;
}

async function load({ wasmUrl, runtimeUrl }) {
  const runtime = await import(/* @vite-ignore */ runtimeUrl);
  const teavm = await runtime.load(wasmUrl);
  // main puts the core's functions on the worker's global object (nucleoSementes, nucleoLutar, ...)
  teavm.exports.main([]);
  if (typeof self.nucleoLutar !== 'function') throw new Error('o motor não carregou (nucleo.wasm sem as funções)');
}

const text = (v) => (typeof v === 'string' ? v : JSON.stringify(v));

const jobs = {
  // the seeds every fight shares: {catalogo, mapa, rift?, regras?} (object or JSON text)
  sementes: ({ sementes }) => JSON.parse(self.nucleoSementes(text(sementes))),
  // a fight: the request (its seeds left out) -> {impressao, resultado, ms}
  lutar: ({ pedido }) => JSON.parse(self.nucleoLutar(text(pedido))),
  lerGuia: ({ guia, partida }) => lerGuia(guia?.nodes ?? guia, partida),
  // Rodada 38: a saved build -> its timeline, as the app's POST /api/calculate answers
  linhaDoTempo: async ({ build }) => {
    await planner();
    return JSON.parse(self.nucleoLinhaDoTempo(text(build)));
  },
  // Rodada 38: a scenario of the app's Arena screen -> {resultado, ms}
  arena: async ({ cenario }) => {
    await arenaData();
    return JSON.parse(self.nucleoArena(text(cenario)));
  },
  // the sheets' duel (Admin › Fichas): {champion, rival} -> what each side dealt, as GET /api/arena/kits/duel
  duelo: async ({ champion, rival }) => {
    await arenaData();
    return JSON.parse(self.nucleoDuelo(JSON.stringify({ champion, rival: rival ?? null })));
  },
  // the item comparison: {acao: 'compare' | 'suggest' | 'fits' | 'delta' | 'valores', pedido} -> as /api/quick/... answers
  comparar: async ({ acao, pedido }) => {
    await arenaData();
    return JSON.parse(self.nucleoComparar(JSON.stringify({ acao, pedido })));
  },
  // Rodada 38, step 5: the draft screen's lists and games, as the app's /api/draft/... answer them
  draft: async ({ pedido }) => {
    await draftData();
    return JSON.parse(self.nucleoDraft(text(pedido)));
  },
  // an exit against an opponent at a level: n fights, one at a time, with progress
  medirSaida: ({ saida, adversario, nivel, lutas = 8 }, progress) => {
    const rows = [];
    for (let k = 0; k < lutas; k++) {
      rows.push(JSON.parse(self.nucleoMedirUma(JSON.stringify({ saida, adversario, nivel, k }))));
      progress({ feitas: k + 1, total: lutas });
    }
    return { resumo: JSON.parse(self.nucleoResumo(JSON.stringify(rows))), lutas: rows };
  },
};

self.onmessage = async (ev) => {
  const { id, tipo, dados } = ev.data ?? {};
  try {
    if (tipo === 'iniciar') {
      ready = load(dados);
      plannerUrl = dados.planejadorUrl ?? plannerUrl;
      if (dados.sementesUrl) arenaUrls = { sementesUrl: dados.sementesUrl, cerebrosUrl: dados.cerebrosUrl };
      draftUrl = dados.draftUrl ?? draftUrl;
      await ready;
      if (dados.sementes) jobs.sementes(dados);
      self.postMessage({ id, ok: true, resposta: true });
      return;
    }
    await ready;
    const job = jobs[tipo];
    if (!job) throw new Error(`pedido desconhecido: ${tipo}`);
    const resposta = await job(dados ?? {}, (p) => self.postMessage({ id, progresso: p }));
    self.postMessage({ id, ok: true, resposta });
  } catch (e) {
    self.postMessage({ id, erro: String(e?.message ?? e) });
  }
};
