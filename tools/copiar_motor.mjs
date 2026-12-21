// Rodada 36: puts the browser's fight core where the box's page loads it (frontend/public-caixa/motor/, not
// versioned): nucleo.wasm and TeaVM's loader as nucleo-runtime.js. Build it first:
//   cd backend && ./mvnw -f ../nucleo/pom.xml process-classes -Pnavegador
//   cd frontend && npm run motor
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const from = path.join(root, 'nucleo', 'target', 'navegador');
const to = path.join(root, 'frontend', 'public-caixa', 'motor');
const files = [
  ['nucleo.wasm', 'nucleo.wasm'],
  [path.join('org', 'teavm', 'backend', 'wasm', 'wasm-gc-module-runtime.js'), 'nucleo-runtime.js'],
];
fs.mkdirSync(to, { recursive: true });
for (const [src, dst] of files) {
  const p = path.join(from, src);
  if (!fs.existsSync(p)) {
    console.error(`falta ${p}: compile o núcleo (cd backend && ./mvnw -f ../nucleo/pom.xml process-classes -Pnavegador)`);
    process.exit(1);
  }
  fs.copyFileSync(p, path.join(to, dst));
  console.log(`${dst}: ${fs.statSync(p).size} bytes`);
}
