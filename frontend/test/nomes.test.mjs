/**
 * Every name a file uses exists: the build does not check it, and one forgotten property ("reader" in the OBS scene's
 * preview, 29/12/2026) leaves the whole page blank only when that part is drawn.
 */
import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
// Babel comes with Vite's React plugin
const babel = createRequire(createRequire(import.meta.url).resolve('@vitejs/plugin-react'))('@babel/core');

/** What the browser and the build give. */
const GIVEN = new Set([...Object.getOwnPropertyNames(globalThis), 'window', 'document', 'localStorage', 'sessionStorage', 'location', 'history',
  'navigator', 'self', 'requestAnimationFrame', 'cancelAnimationFrame', 'ResizeObserver', 'IntersectionObserver', 'MutationObserver',
  'getComputedStyle', 'confirm', 'alert', 'prompt', 'Image', 'FileReader', 'Worker', 'HTMLElement', 'Element', 'Node', 'CSS',
  'undefined', 'arguments', 'postMessage', 'onmessage', 'matchMedia', 'WebSocket', 'EventSource', 'CustomEvent', 'KeyboardEvent', 'DOMParser', 'XMLSerializer', 'HashChangeEvent', 'Notification', 'AudioContext', 'AudioBuffer', 'VideoDecoder', 'EncodedVideoChunk']);

/** The names of a file that nothing in it declares or imports. */
export function unknownNames(code, filename = 'x.jsx') {
  const found = new Set();
  babel.transformSync(code, {
    filename, babelrc: false, configFile: false, code: false, parserOpts: { sourceType: 'module', plugins: ['jsx'] },
    plugins: [() => ({ visitor: { Program(path) { for (const n of Object.keys(path.scope.globals)) if (!GIVEN.has(n)) found.add(n); } } })],
  });
  return [...found];
}

test('o conferidor acha um nome que ninguém declarou', () => {
  assert.deepEqual(unknownNames('function Stage({ scene }) { return <Outro a={scene} b={reader} />; }').sort(), ['Outro', 'reader']);
});

test('todo nome usado nas telas existe', () => {
  const files = readdirSync(join(root, 'src'), { recursive: true }).map(String).filter((f) => /\.jsx?$/.test(f));
  assert.ok(files.length > 100);
  const wrong = files.flatMap((f) => unknownNames(readFileSync(join(root, 'src', f), 'utf8'), f).map((n) => `${f}: ${n}`));
  assert.deepEqual(wrong, []);
});
