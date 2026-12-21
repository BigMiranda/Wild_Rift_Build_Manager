// Rodada 38: the planner of the core compiled for the browser (nucleo.wasm, TeaVM) on the builds the Java test wrote, in
// Node (the V8 of Chrome): each build's timeline must be the app's, text for text.
//
//   node tools/planejador_paridade.mjs <nucleo.wasm | nucleo.js> <folder with planejador.json and builds.json>
//
// builds.json: [{nome, build, esperado}] (the build as the app's JSON, the timeline as the core's codec writes it).
// Prints one JSON line: {iguais, total, diferentes: [nomes], ms, msCarga}.
import { createRequire } from 'module';
import fs from 'fs';
import path from 'path';
import { pathToFileURL } from 'url';

const require = createRequire(import.meta.url);
const RUNTIME = 'org/teavm/backend/wasm/wasm-gc-module-runtime.js';
const [, , js, dir] = process.argv;
if (js.endsWith('.wasm')) {
  const runtime = await import(pathToFileURL(path.join(path.dirname(path.resolve(js)), RUNTIME)).href);
  const teavm = await runtime.load(fs.readFileSync(path.resolve(js)), { nodejs: true });
  teavm.exports.main([]);
} else {
  require(path.resolve(js)).main([]);
}
const g = globalThis;
let t0 = performance.now();
// the data as text: JSON.parse would turn 1.0 into 1, and the core keeps the seeds' number types
g.nucleoPlanejador(fs.readFileSync(path.join(dir, 'planejador.json'), 'utf8'));
const msCarga = Math.round(performance.now() - t0);
const casos = JSON.parse(fs.readFileSync(path.join(dir, 'builds.json'), 'utf8'));
const diferentes = [];
t0 = performance.now();
for (const c of casos) {
  const got = g.nucleoLinhaDoTempo(c.build);
  if (got !== c.esperado) {
    diferentes.push(c.nome);
    if (diferentes.length === 1) {
      let i = 0;
      while (i < got.length && got[i] === c.esperado[i]) i++;
      process.stderr.write(`${c.nome}: first difference at ${i}\n  core: ${got.slice(Math.max(0, i - 80), i + 80)}\n`
        + `  app:  ${c.esperado.slice(Math.max(0, i - 80), i + 80)}\n`);
    }
  }
}
const ms = Math.round((performance.now() - t0) / Math.max(1, casos.length));
console.log(JSON.stringify({ iguais: casos.length - diferentes.length, total: casos.length, diferentes, ms, msCarga }));
