// Rodada 36: the box's worker with the real core (nucleo.wasm) in Node: a fight and an exit's series give Java's
// fingerprints, written by the backend's NucleoBrowserParityTest into backend/target/nucleo-paridade. Skipped when the
// core is not built (`cd backend && ./mvnw -f ../nucleo/pom.xml process-classes -Pnavegador`) or that test has not run.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
const built = path.join(root, 'nucleo', 'target', 'navegador');
const wasm = path.join(built, 'nucleo.wasm');
const runtime = path.join(built, 'org', 'teavm', 'backend', 'wasm', 'wasm-gc-module-runtime.js');
const cases = path.join(root, 'backend', 'target', 'nucleo-paridade');
const ready = fs.existsSync(wasm) && fs.existsSync(runtime) && fs.existsSync(path.join(cases, 'casos.json'));

async function worker() {
  globalThis.self = globalThis;
  const replies = [];
  globalThis.postMessage = (m) => replies.push(m);
  await import('../src/caixa/motorWorker.js');
  let seq = 0;
  return async (tipo, dados) => {
    const id = ++seq;
    await globalThis.onmessage({ data: { id, tipo, dados } });
    const mine = replies.filter((m) => m.id === id);
    const end = mine.at(-1);
    if (end.erro) throw new Error(end.erro);
    return { resposta: end.resposta, progresso: mine.filter((m) => m.progresso).map((m) => m.progresso) };
  };
}

test('the worker fights as Java does', { skip: !ready && 'sem nucleo.wasm ou sem os casos do NucleoBrowserParityTest' }, async () => {
  const call = await worker();
  const sementes = fs.readFileSync(path.join(cases, 'sementes.json'), 'utf8');
  await call('iniciar', { wasmUrl: wasm, runtimeUrl: pathToFileURL(runtime).href, sementes });
  const casos = JSON.parse(fs.readFileSync(path.join(cases, 'casos.json'), 'utf8'));
  for (const c of casos.slice(0, 3)) {
    const pedido = fs.readFileSync(path.join(cases, c.arquivo), 'utf8');
    const { resposta } = await call('lutar', { pedido });
    assert.equal(resposta.impressao.numeros, c.numeros, c.nome);
    assert.equal(resposta.resultado.duration, c.duracao, c.nome);
  }
  const s = JSON.parse(fs.readFileSync(path.join(cases, 'saida.json'), 'utf8'));
  const { resposta, progresso } = await call('medirSaida', { saida: s.saida, adversario: s.adversario, nivel: s.nivel, lutas: s.lutas });
  assert.deepEqual(resposta.lutas.map((r) => r.impressao), s.linhas.map((r) => r.impressao));
  assert.deepEqual(resposta.resumo, s.resumo);
  assert.equal(progresso.length, s.lutas);
  const guia = [{ id: 'a', kind: 'decisao', itemId: 1 }];
  assert.deepEqual((await call('lerGuia', { guia, partida: { enemies: [] } })).resposta.decisoes.map((n) => n.id), ['a']);
});

// Rodada 38: the planner in the worker, on the builds the backend's PlannerParityTest wrote (target/planejador-paridade)
const plan = path.join(root, 'backend', 'target', 'planejador-paridade');
const planReady = fs.existsSync(wasm) && fs.existsSync(runtime) && fs.existsSync(path.join(plan, 'builds.json'));

test('the worker gives the app\'s timelines', { skip: !planReady && 'sem nucleo.wasm ou sem os casos do PlannerParityTest' }, async () => {
  const call = await worker();
  await call('iniciar', { wasmUrl: wasm, runtimeUrl: pathToFileURL(runtime).href, planejadorUrl: path.join(plan, 'planejador.json') });
  const casos = JSON.parse(fs.readFileSync(path.join(plan, 'builds.json'), 'utf8'));
  for (const c of casos.slice(0, 4)) {
    const { resposta } = await call('linhaDoTempo', { build: c.build });
    assert.deepEqual(resposta, JSON.parse(c.esperado), c.nome);
  }
});
