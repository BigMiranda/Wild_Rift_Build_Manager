import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

globalThis.localStorage ??= { getItem: () => null, setItem: () => {} };
const { textKeys } = await import('../src/i18n.js');

test('todo texto existe em português e em inglês', () => {
  const { pt, en } = textKeys();
  const only = (a, b) => { const has = new Set(b); return a.filter((k) => !has.has(k)); };
  assert.deepEqual(only(pt, en), [], 'sem inglês');
  assert.deepEqual(only(en, pt), [], 'sem português');
});

test('nenhum texto tem o nome de outro no mesmo dicionário', () => {
  const src = readFileSync(new URL('../src/i18n.js', import.meta.url), 'utf8');
  const cut = src.indexOf('\nconst PT = {');
  for (const block of [src.slice(0, cut), src.slice(cut)]) {
    const keys = [...block.matchAll(/^ {2}'([\w.-]+)':/gm)].map((m) => m[1]);
    assert.deepEqual(keys.filter((k, i) => keys.indexOf(k) !== i), []);
  }
});
