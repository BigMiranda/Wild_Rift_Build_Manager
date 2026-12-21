// Rodada 36: the fight core compiled for the browser (nucleo.js, TeaVM) on the fights the Java test wrote, in Node
// (the V8 of Chrome): the same fingerprints as Java, and the time of each fight against Java's.
//
//   node tools/nucleo_paridade.mjs <nucleo.js | nucleo.wasm> <folder with sementes.json and casos.json> [repetitions]
//
// A .wasm (TeaVM's WebAssembly GC target) is loaded through TeaVM's runtime, unpacked beside it by the build.
// saida.json, when there: an exit's series (MedidaSaida) fought again here, row by row against Java's.
//
// casos.json: [{nome, arquivo, numeros, tudo, msJava}], each request in its own file.
// Prints one JSON line: {casos: [{nome, numeros, tudo, ms, msJava}], saida: {iguais, ms}, memoriaMb, iguais, total}.
import { createRequire } from 'module';
import fs from 'fs';
import path from 'path';
import { pathToFileURL } from 'url';

const require = createRequire(import.meta.url);
const RUNTIME = 'org/teavm/backend/wasm/wasm-gc-module-runtime.js';
const [, , js, dir, reps = '3'] = process.argv;
if (js.endsWith('.wasm')) {
  const runtime = await import(pathToFileURL(path.join(path.dirname(path.resolve(js)), RUNTIME)).href);
  const teavm = await runtime.load(fs.readFileSync(path.resolve(js)), { nodejs: true });
  teavm.exports.main([]);
} else {
  require(path.resolve(js)).main([]);
}
const g = globalThis;
g.nucleoSementes(fs.readFileSync(path.join(dir, 'sementes.json'), 'utf8'));
const casos = JSON.parse(fs.readFileSync(path.join(dir, 'casos.json'), 'utf8'));
const out = [];
let iguais = 0;
for (const c of casos) {
  // the request as Java wrote it (read as text: JSON.parse would turn 1.0 into 1, and the core keeps the seeds' types)
  const pedido = fs.readFileSync(path.join(dir, c.arquivo), 'utf8');
  let r = JSON.parse(g.nucleoImpressao(pedido));   // first run: warm-up
  const times = [];
  for (let i = 0; i < Number(reps); i++) {
    const t0 = performance.now();
    r = JSON.parse(g.nucleoImpressao(pedido));
    times.push(performance.now() - t0);
  }
  times.sort((a, b) => a - b);
  const ok = r.impressao.numeros === c.numeros && r.impressao.tudo === c.tudo;
  if (ok) iguais++;
  out.push({
    nome: c.nome, numeros: r.impressao.numeros === c.numeros, tudo: r.impressao.tudo === c.tudo,
    ms: Math.round(times[Math.floor(times.length / 2)] * 10) / 10, msJava: c.msJava,
  });
}
let saida = null;
if (fs.existsSync(path.join(dir, 'saida.json'))) {
  const s = JSON.parse(fs.readFileSync(path.join(dir, 'saida.json'), 'utf8'));
  const rows = [];
  const t0 = performance.now();
  for (let k = 0; k < s.lutas; k++) {
    rows.push(JSON.parse(g.nucleoMedirUma(JSON.stringify({ saida: s.saida, adversario: s.adversario, nivel: s.nivel, k }))));
  }
  const ms = performance.now() - t0;
  const resumo = JSON.parse(g.nucleoResumo(JSON.stringify(rows)));
  const iguais = rows.every((r, k) => r.impressao === s.linhas[k].impressao && r.vencedor === s.linhas[k].vencedor)
    && JSON.stringify(resumo) === JSON.stringify(s.resumo);
  saida = { iguais, ms: Math.round(ms), linhas: rows.map((r) => r.impressao) };
}
const memoriaMb = Math.round(process.memoryUsage().heapUsed / 1e5) / 10;
console.log(JSON.stringify({ casos: out, saida, memoriaMb, iguais, total: casos.length }));
