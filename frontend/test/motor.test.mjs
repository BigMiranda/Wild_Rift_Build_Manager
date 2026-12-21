// Rodada 36: the box's engine API (src/caixa/motor.js) over a fake Worker: answers, progress, errors and stopping
// (an AbortSignal ends the worker; the next call starts another, seeds included).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { criarMotor, MotorParado } from '../src/caixa/motor.js';

function fakeWorker(log) {
  return class {
    constructor() {
      log.push('novo');
      this.alive = true;
    }

    postMessage({ id, tipo, dados }) {
      log.push(tipo);
      const reply = (m) => setTimeout(() => this.alive && this.onmessage({ data: { id, ...m } }), 5);
      if (tipo === 'iniciar') reply({ ok: true, resposta: dados.sementes != null });
      else if (tipo === 'lutar') reply({ ok: true, resposta: { impressao: { numeros: 'abc' } } });
      else if (tipo === 'medirSaida') {
        let k = 0;
        const step = () => {
          if (!this.alive) return;
          if (k < dados.lutas) {
            this.onmessage({ data: { id, progresso: { feitas: ++k, total: dados.lutas } } });
            setTimeout(step, 5);
          } else this.onmessage({ data: { id, ok: true, resposta: { resumo: { lutas: k } } } });
        };
        setTimeout(step, 5);
      } else reply({ erro: `pedido desconhecido: ${tipo}` });
    }

    terminate() {
      log.push('fim');
      this.alive = false;
    }
  };
}

test('a fight answers through the worker, started once with the seeds', async () => {
  const log = [];
  const motor = criarMotor({ wasmUrl: 'a.wasm', runtimeUrl: 'r.js', sementes: {}, Worker: fakeWorker(log) });
  assert.equal((await motor.lutar({})).impressao.numeros, 'abc');
  await motor.lutar({});
  assert.deepEqual(log, ['novo', 'iniciar', 'lutar', 'lutar']);
});

test('an exit measure reports its progress', async () => {
  const motor = criarMotor({ wasmUrl: 'a.wasm', runtimeUrl: 'r.js', Worker: fakeWorker([]) });
  const seen = [];
  const r = await motor.medirSaida({}, {}, null, { lutas: 3, onProgress: (p) => seen.push(p.feitas) });
  assert.deepEqual(seen, [1, 2, 3]);
  assert.equal(r.resumo.lutas, 3);
});

test('stopping ends the worker and the next call starts another', async () => {
  const log = [];
  const motor = criarMotor({ wasmUrl: 'a.wasm', runtimeUrl: 'r.js', Worker: fakeWorker(log) });
  const stop = new AbortController();
  const job = motor.medirSaida({}, {}, null, { lutas: 50, signal: stop.signal, onProgress: (p) => p.feitas === 2 && stop.abort() });
  await assert.rejects(job, (e) => e instanceof MotorParado && e.name === 'AbortError');
  assert.ok(log.includes('fim'));
  await assert.rejects(motor.lutar({}, { signal: stop.signal }), MotorParado);   // already stopped: nothing starts
  assert.equal((await motor.lutar({})).impressao.numeros, 'abc');
  assert.equal(log.filter((x) => x === 'novo').length, 2);
});

test('an error of the engine reaches the caller', async () => {
  const motor = criarMotor({ wasmUrl: 'a.wasm', runtimeUrl: 'r.js', Worker: fakeWorker([]) });
  await assert.rejects(motor.lerGuia([], {}), /pedido desconhecido: lerGuia/);   // the fake knows no guides
});
