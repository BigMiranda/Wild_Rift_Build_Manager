// The item comparison of the core compiled for the browser (nucleo.wasm, TeaVM) on the requests the Java test wrote, in
// Node (the V8 of Chrome): each answer must be the app's, text for text (but the time it took).
//
//   node tools/comparacao_paridade.mjs <nucleo.wasm> <folder with planejador.json, sementes.json, arena.json, pedidos.json>
//
// arena.json: {niveis, cerebros}; pedidos.json: [{nome, pedido, esperado}]. Prints one JSON line:
// {iguais, total, diferentes: [nomes], ms: {acao: mean ms}}.
import fs from 'fs';
import path from 'path';
import { pathToFileURL } from 'url';

const RUNTIME = 'org/teavm/backend/wasm/wasm-gc-module-runtime.js';
const [, , wasm, dir] = process.argv;
const runtime = await import(pathToFileURL(path.join(path.dirname(path.resolve(wasm)), RUNTIME)).href);
const teavm = await runtime.load(fs.readFileSync(path.resolve(wasm)), { nodejs: true });
teavm.exports.main([]);
const g = globalThis;
const read = (f) => fs.readFileSync(path.join(dir, f), 'utf8');
g.nucleoPlanejador(read('planejador.json'));
g.nucleoSementes(read('sementes.json'));
g.nucleoArenaDados(read('arena.json'));
const plain = (s) => s.replace(/"ms":[^,}]+/, '"ms":0');
const casos = JSON.parse(read('pedidos.json'));
const diferentes = [];
const tempos = {};
for (const c of casos) {
  const t0 = performance.now();
  const got = plain(g.nucleoComparar(c.pedido));
  (tempos[JSON.parse(c.pedido).acao] ??= []).push(performance.now() - t0);
  const want = plain(c.esperado);
  if (got !== want) {
    diferentes.push(c.nome);
    if (diferentes.length === 1) {
      let i = 0;
      while (i < got.length && got[i] === want[i]) i++;
      process.stderr.write(`${c.nome}: first difference at ${i}\n  core: ${got.slice(Math.max(0, i - 80), i + 80)}\n`
        + `  app:  ${want.slice(Math.max(0, i - 80), i + 80)}\n`);
    }
  }
}
const ms = Object.fromEntries(Object.entries(tempos).map(([k, v]) => [k, Math.round(v.reduce((a, b) => a + b, 0) / v.length)]));
console.log(JSON.stringify({ iguais: casos.length - diferentes.length, total: casos.length, diferentes, ms }));
