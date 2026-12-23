// The site (docs/reconstrucao.md: the app itself with no server): the theme's contrast and the size budget of what was
// generated. Its addresses, the old ones included, are in routes.test.mjs.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
const front = path.join(here, '..');

test('um link de app.html (a página que saiu) segue para a página do site com a sua tela', () => {
  const html = fs.readFileSync(path.join(front, 'caixa', 'app.html'), 'utf8');
  assert.match(html, /location\.replace\('\.\/' \+ window\.location\.search \+ window\.location\.hash\)/);
});

// ---------------------------------------------------------------- the theme's contrast (AA)

const lum = (hex) => {
  const c = hex.replace('#', '').match(/../g).map((x) => parseInt(x, 16) / 255).map((v) => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
  return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
};
export const contraste = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((m, n) => n - m); return (x + 0.05) / (y + 0.05); };

test('o tema da forja: cada par marcado passa no AA', () => {
  const css = fs.readFileSync(path.join(front, 'src', 'tema', 'forja.css'), 'utf8');
  const cor = Object.fromEntries([...css.matchAll(/(--[a-z0-9-]+):\s*(#[0-9A-Fa-f]{6})/g)].map((m) => [m[1], m[2]]));
  const pares = [...css.matchAll(/par:\s*(--[a-z0-9-]+)\s+sobre\s+(--[a-z0-9-]+)\s+(texto|grande)/g)];
  assert.ok(pares.length >= 10, 'os pares do tema');
  for (const [, frente, fundo, tipo] of pares) {
    const r = contraste(cor[frente], cor[fundo]);
    assert.ok(r >= (tipo === 'texto' ? 4.5 : 3), `${frente} sobre ${fundo}: ${r.toFixed(2)}`);
  }
  // the damage types stay apart: physical and magic never look alike
  const dif = (a, b) => Math.hypot(...a.match(/\w\w/g).map((x, i) => parseInt(x, 16) - parseInt(b.match(/\w\w/g)[i], 16)));
  assert.ok(dif(cor['--dano-fisico'].slice(1), cor['--dano-magico'].slice(1)) > 150);
  // the app's own styles read the theme's variables
  const app = fs.readFileSync(path.join(front, 'src', 'styles.css'), 'utf8');
  assert.match(app, /--bg:\s*var\(--forja-carvao\)/);
});

// ---------------------------------------------------------------- the size budget (when the site was generated)

const tamanho = (dir) => {
  let total = 0;
  let maior = 0;
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const f = path.join(dir, e.name);
    if (e.isDirectory()) {
      const t = tamanho(f);
      total += t.total;
      maior = Math.max(maior, t.maior);
    } else {
      const s = fs.statSync(f).size;
      total += s;
      maior = Math.max(maior, s);
    }
  }
  return { total, maior };
};

const dist = path.join(front, 'dist-caixa');
const feito = fs.existsSync(path.join(dist, 'dados', 'api', 'campeoes.json'));
test('o orçamento: o site abaixo de 200 MB, nenhum arquivo acima de 50 MB, a primeira página abaixo de 3 MB', { skip: !feito && 'sem o site gerado' }, () => {
  const t = tamanho(dist);
  assert.ok(t.total < 200e6, `site: ${(t.total / 1e6).toFixed(1)} MB`);
  assert.ok(t.maior < 50e6, `maior arquivo: ${(t.maior / 1e6).toFixed(1)} MB`);
  // what the first page asks, as GitHub Pages sends it (text compressed, pictures as they are): the page's code, the
  // app's data and every portrait
  const texto = (f) => zlib.gzipSync(fs.readFileSync(f)).length;
  const api = path.join(dist, 'dados', 'api');
  let entrada = 0;
  for (const f of fs.readdirSync(path.join(dist, 'assets'))) {
    if (/^(index|App|main)-.*\.(js|css)$/.test(f)) entrada += texto(path.join(dist, 'assets', f));
  }
  for (const f of ['meta', 'items', 'champions', 'builds', 'folders', 'campeoes']) entrada += texto(path.join(api, `${f}.json`));
  const icones = path.join(api, 'champions', 'icons');
  if (fs.existsSync(icones)) entrada += tamanho(icones).total;
  console.log(`site ${(t.total / 1e6).toFixed(1)} MB; maior arquivo ${(t.maior / 1e6).toFixed(2)} MB; primeira página ${(entrada / 1e6).toFixed(2)} MB`);
  assert.ok(entrada < 3e6, `primeira página: ${(entrada / 1e6).toFixed(2)} MB`);
});
