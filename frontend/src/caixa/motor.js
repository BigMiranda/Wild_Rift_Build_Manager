// Rodada 36: the box's engine, the Arena running in the visitor's browser (GitHub Pages has no server). A small API over
// a Web Worker (motorWorker.js) that holds the fight core compiled by TeaVM to WebAssembly (nucleo.wasm), the same
// Java code the local app runs (nucleo/). Every call runs in the worker, reports progress when it has any, and stops with an AbortSignal:
// stopping ends the worker (a fight in course cannot be cut) and the next call starts a fresh one, seeds included.
//
//   const base = `${import.meta.env.BASE_URL}motor/`;
//   const motor = criarMotor({ wasmUrl: `${base}nucleo.wasm`, runtimeUrl: `${base}nucleo-runtime.js`, sementes });
//   const { resultado, impressao } = await motor.lutar(pedido);
//   const { decisoes } = await motor.lerGuia(guia, partida);
//   const { resumo } = await motor.medirSaida(saida, adversario, nivel, { lutas: 8, onProgress, signal });
//   const linha = await motor.linhaDoTempo(build);   // Rodada 38: with planejadorUrl (dados/planejador.json)
//
// pedido: nucleo/Pedido's tree without its seeds ({entradas, acoes, duracao, quadros, ...}); sementes: {catalogo, mapa}
// once per site; saida: {entrada, duracao?}; adversario: an entry; nivel: a level of niveis_ia_<patch>.yml as the core
// reads it ({key, name, reaction, ...}) or null.

export class MotorParado extends Error {
  constructor() {
    super('parado');
    this.name = 'AbortError';
  }
}

export function criarMotor({ wasmUrl, runtimeUrl, sementes = null, planejadorUrl = null, sementesUrl = null, cerebrosUrl = null, draftUrl = null,
  Worker: W = globalThis.Worker } = {}) {
  let worker = null;
  let starting = null;
  let seq = 0;
  const pending = new Map();

  function start() {
    // the literal `new Worker(new URL(...))` is what Vite bundles as a worker of its own (with lerGuia.js inside); a
    // Worker given by the caller (the Node tests) gets the file's URL
    worker = W === globalThis.Worker
      ? new Worker(new URL('./motorWorker.js', import.meta.url), { type: 'module' })
      : new W(new URL('./motor' + 'Worker.js', import.meta.url), { type: 'module' });
    worker.onmessage = (ev) => {
      const { id, progresso, ok, resposta, erro } = ev.data ?? {};
      const p = pending.get(id);
      if (!p) return;
      if (progresso) {
        p.onProgress?.(progresso);
        return;
      }
      pending.delete(id);
      if (ok) p.resolve(resposta);
      else p.reject(new Error(erro ?? 'erro no motor'));
    };
    worker.onerror = (e) => {
      const err = new Error(e?.message ?? 'o motor falhou');
      for (const p of pending.values()) p.reject(err);
      pending.clear();
      stop();
    };
    const here = globalThis.location?.href;
    const abs = (u) => (here ? new URL(u, here).href : u);
    starting = send('iniciar', { wasmUrl: abs(wasmUrl), runtimeUrl: abs(runtimeUrl), sementes,
      planejadorUrl: planejadorUrl && abs(planejadorUrl), sementesUrl: sementesUrl && abs(sementesUrl),
      cerebrosUrl: cerebrosUrl && abs(cerebrosUrl), draftUrl: draftUrl && abs(draftUrl) });
    return starting;
  }

  function send(tipo, dados, { onProgress } = {}) {
    const id = ++seq;
    return new Promise((resolve, reject) => {
      pending.set(id, { resolve, reject, onProgress });
      worker.postMessage({ id, tipo, dados });
    });
  }

  function stop() {
    worker?.terminate();
    worker = null;
    starting = null;
  }

  async function call(tipo, dados, { onProgress, signal } = {}) {
    if (signal?.aborted) throw new MotorParado();
    if (!worker) start();
    await starting;
    const job = send(tipo, dados, { onProgress });
    if (!signal) return job;
    const id = seq;
    return new Promise((resolve, reject) => {
      const abort = () => {
        pending.delete(id);
        // everything in course goes with the worker
        for (const p of pending.values()) p.reject(new MotorParado());
        pending.clear();
        stop();
        reject(new MotorParado());
      };
      signal.addEventListener('abort', abort, { once: true });
      job.then(resolve, reject).finally(() => signal.removeEventListener('abort', abort));
    });
  }

  return {
    lutar: (pedido, opts) => call('lutar', { pedido }, opts),
    lerGuia: (guia, partida, opts) => call('lerGuia', { guia, partida }, opts),
    medirSaida: (saida, adversario, nivel, { lutas = 8, ...opts } = {}) => call('medirSaida', { saida, adversario, nivel, lutas }, opts),
    linhaDoTempo: (build, opts) => call('linhaDoTempo', { build }, opts),
    /** Rodada 38: a scenario of the app's Arena screen -> {resultado, ms}, as POST /api/arena/run. */
    arena: (cenario, opts) => call('arena', { cenario }, opts),
    /** The sheets' duel, as GET /api/arena/kits/duel. */
    duelo: (champion, rival, opts) => call('duelo', { champion, rival }, opts),
    /** The item comparison: acao 'compare' | 'suggest' | 'fits' | 'delta' | 'valores', the build inline in the request. */
    comparar: (acao, pedido, opts) => call('comparar', { acao, pedido }, opts),
    /** Rodada 38, step 5: one request of the draft screen ({acao: 'sugestoes' | 'estado' | 'jogo' | 'proximo', game, path}). */
    draft: (pedido, opts) => call('draft', { pedido }, opts),
    /** Ends the worker and everything in course. */
    parar: () => {
      for (const p of pending.values()) p.reject(new MotorParado());
      pending.clear();
      stop();
    },
  };
}
