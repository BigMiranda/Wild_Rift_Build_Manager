// Rodada 36: the Web Worker of the box's engine (src/caixa/motor.js). It loads the fight core compiled for the browser
// (nucleo.wasm, TeaVM's WebAssembly GC target, with TeaVM's loader beside it: `cd backend && ./mvnw -f
// ../nucleo/pom.xml process-classes -Pnavegador`, then `npm run motor`) and answers one job at a time: {id, tipo, dados}
// -> {id, progresso} ... {id, ok, resposta} | {id, erro}. Stopping a job is the page's business: it ends this worker (a
// fight runs to its end once started) and starts another.
import { lerGuia } from './lerGuia.js';

let ready = null;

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
      await ready;
      if (dados.sementes) jobs.sementes(dados);
      self.postMessage({ id, ok: true, resposta: true });
      return;
    }
    await ready;
    const job = jobs[tipo];
    if (!job) throw new Error(`pedido desconhecido: ${tipo}`);
    const resposta = job(dados ?? {}, (p) => self.postMessage({ id, progresso: p }));
    self.postMessage({ id, ok: true, resposta });
  } catch (e) {
    self.postMessage({ id, erro: String(e?.message ?? e) });
  }
};
