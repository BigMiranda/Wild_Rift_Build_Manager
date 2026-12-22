// Rodada 37: the box's pure parts (routes) and its rules: what it may import from the local app, the theme's contrast,
// the size budget of the generated site. Rodada 38, step 6: the workbench, the visitor's guides and the words went with
// the screens the app's replaced; an old link goes to the app's screen (destinoAntigo).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { destinoAntigo, lerRota, noApp, rota } from '../src/caixa/rotas.js';

const here = path.dirname(fileURLToPath(import.meta.url));
const front = path.join(here, '..');

// ---------------------------------------------------------------- routes

test('rotas: ida e volta', () => {
  assert.deepEqual(lerRota(''), { tela: 'campeoes', partes: [], q: {} });
  assert.deepEqual(lerRota('#/guia/LEE_SIN'), { tela: 'guia', partes: ['LEE_SIN'], q: {} });
  const h = rota('build', ['KAISA', 'kaisa-ao_acertar'], { min: '15', contra: 'mago', vazio: '' });
  assert.equal(h, '#/build/KAISA/kaisa-ao_acertar?min=15&contra=mago');
  assert.deepEqual(lerRota(h), { tela: 'build', partes: ['KAISA', 'kaisa-ao_acertar'], q: { min: '15', contra: 'mago' } });
  assert.equal(rota('campeoes'), '#/');
  assert.deepEqual(lerRota(rota('comparar', [], { a: 'ORNN/ornn-tanque' })).q, { a: 'ORNN/ornn-tanque' });
  assert.equal(lerRota('#/coisa/que/nao/existe').tela, 'campeoes');
});

test('um link antigo vai para a tela do app que a substituiu', () => {
  const indice = { campeoes: [{ codigo: 'ORNN', builds: [1234567, 1234568] }, { codigo: 'ZED', builds: [] }] };
  assert.equal(noApp('/build/guias', { build: 12, vazio: '' }), './app.html#/build/guias?build=12');
  assert.equal(destinoAntigo(lerRota('#/guia/ORNN'), indice), './app.html#/build/guias?build=1234567');
  assert.equal(destinoAntigo(lerRota('#/build/ORNN/ornn-tanque?min=15'), indice), './app.html#/build/loja?build=1234567');
  assert.equal(destinoAntigo(lerRota('#/guia/ZED'), indice), './app.html#/build/guias');
  assert.equal(destinoAntigo(lerRota('#/arena/ORNN/x'), indice), './app.html#/simulacoes/arena');
  assert.equal(destinoAntigo(lerRota('#/minhas'), indice), './app.html#/build/guias');
  assert.equal(destinoAntigo(lerRota('#/'), indice), null);
  assert.equal(destinoAntigo(lerRota('#/sobre'), indice), null);
});

// ---------------------------------------------------------------- what the box imports

/** Every file the box's entry reaches by relative imports. */
function alcancados(entrada) {
  const vistos = new Set();
  const fila = [entrada];
  while (fila.length) {
    const f = fila.pop();
    if (vistos.has(f)) continue;
    vistos.add(f);
    if (!/\.(m?js|jsx)$/.test(f)) continue;
    const texto = fs.readFileSync(f, 'utf8');
    for (const m of texto.matchAll(/(?:import|export)[^'"]*?from\s*['"](\.[^'"]+)['"]|import\s*['"](\.[^'"]+)['"]|new URL\(\s*['"](\.[^'"]+)['"]/g)) {
      const rel = m[1] ?? m[2] ?? m[3];
      fila.push(path.resolve(path.dirname(f), rel));
    }
  }
  return [...vistos];
}

test('a caixa só importa do app local o que a lista permite', () => {
  const permitidos = ['src/guideTree.js', 'src/guideShape.js', 'src/tema/forja.css'];
  const todos = alcancados(path.join(front, 'caixa', 'main.jsx')).map((f) => path.relative(front, f).split(path.sep).join('/'));
  const fora = todos.filter((f) => !f.startsWith('caixa/') && !f.startsWith('src/caixa/') && !permitidos.includes(f));
  assert.deepEqual(fora, []);
  assert.ok(todos.includes('src/caixa/Telas.jsx'), 'a porta de entrada');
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

const dados = path.join(front, 'public-caixa', 'dados');
test('o orçamento: o site abaixo de 300 MB, nenhum arquivo acima de 50 MB, a entrada e um campeão abaixo de 5 MB', { skip: !fs.existsSync(path.join(dados, 'indice.json')) && 'sem exportação' }, () => {
  const raiz = fs.existsSync(path.join(front, 'dist-caixa', 'index.html')) ? path.join(front, 'dist-caixa') : path.join(front, 'public-caixa');
  const t = tamanho(raiz);
  assert.ok(t.total < 300e6, `site: ${(t.total / 1e6).toFixed(1)} MB`);
  assert.ok(t.maior < 50e6, `maior arquivo: ${(t.maior / 1e6).toFixed(1)} MB`);
  // what opening the first page and one champion loads: the page's code, the index, the catalog, every portrait (the
  // grid shows them all), the heaviest champion's file and its items' pictures
  const ind = JSON.parse(fs.readFileSync(path.join(dados, 'indice.json'), 'utf8'));
  let entrada = fs.statSync(path.join(dados, 'indice.json')).size + fs.statSync(path.join(dados, 'catalogo.json')).size;
  const assets = path.join(front, 'dist-caixa', 'assets');
  if (fs.existsSync(assets)) entrada += tamanho(assets).total;
  for (const c of ind.campeoes) {
    const f = c.retrato && path.join(front, 'public-caixa', c.retrato);
    if (f && fs.existsSync(f)) entrada += fs.statSync(f).size;
  }
  const arquivos = fs.readdirSync(path.join(dados, 'campeoes')).map((f) => path.join(dados, 'campeoes', f));
  const pesado = arquivos.sort((a, b) => fs.statSync(b).size - fs.statSync(a).size)[0];
  entrada += fs.statSync(pesado).size;
  const c = JSON.parse(fs.readFileSync(pesado, 'utf8'));
  for (const id of new Set(c.saidas.flatMap((s) => s.itens))) {
    const f = path.join(front, 'public-caixa', 'img', 'itens', `${id}.png`);
    if (fs.existsSync(f)) entrada += fs.statSync(f).size;
  }
  console.log(`site ${(t.total / 1e6).toFixed(1)} MB; maior arquivo ${(t.maior / 1e6).toFixed(2)} MB; entrada e um campeão ${(entrada / 1e6).toFixed(2)} MB`);
  assert.ok(entrada < 5e6, `entrada e um campeão: ${(entrada / 1e6).toFixed(2)} MB`);
});
