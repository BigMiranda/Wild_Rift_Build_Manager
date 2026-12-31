import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { hammerCursor, MOUSE, mouseOf } from '../src/siteHammer.js';

const src = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'src');

test('o mouse: martelo com som por padrão, e a escolha do usuário vale', () => {
  assert.equal(mouseOf(undefined), 'som');
  assert.equal(mouseOf('outro'), 'som');
  for (const m of MOUSE) assert.equal(mouseOf(m), m);
});

test('cada ponteiro é uma imagem diferente, com a ponta dentro dela e o do sistema de reserva', () => {
  const all = [{}, { hot: true, or: 'pointer' }, { up: true }, { hot: true, up: true }].map(hammerCursor);
  assert.equal(new Set(all).size, 4);
  for (const c of all) {
    const [, x, y, or] = c.match(/^url\("data:image\/svg\+xml,[^"]+"\) (\d+) (\d+), (auto|pointer)$/);
    assert.ok(+x < 32 && +y < 32 && or);
  }
});

test('o que se clica usa o ponteiro do martelo: nenhum "cursor: pointer" solto, a não ser na tela do celular', () => {
  const loose = [];
  const look = (dir) => {
    for (const f of fs.readdirSync(dir, { withFileTypes: true })) {
      const p = path.join(dir, f.name);
      if (f.isDirectory()) { if (f.name !== 'site') look(p); } else if (f.name.endsWith('.css') && f.name !== 'phoneScreen.css' && /cursor:\s*(pointer|default)/.test(fs.readFileSync(p, 'utf8'))) loose.push(f.name);
    }
  };
  look(src);
  assert.deepEqual(loose, []);
});
