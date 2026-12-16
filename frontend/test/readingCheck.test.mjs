import test from 'node:test';
import assert from 'node:assert/strict';
import { cellBox, DADOS_LAYOUTS, DADOS_ROWS, DADOS_TITLES, groupCases, iconBox, kdaOf, matchCases, numberCases, spotShots } from '../src/readingCheck.js';
import { readFileSync } from 'node:fs';

const player = (k, campeao, extra = {}) => ({ lado: k[0], n: Number(k[1]), campeao, confirmado: 0, medidas: '{}', ...extra });
const ten = (over = {}) => ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5'].map((k, i) => over[k] ?? player(k, `C${i}`));
const sure = Object.fromEntries(['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5'].map((k, i) => [k, { campeao: `C${i}`, distancia: 0.05, fonte: 'referencia' }]));

test('a match read with sure suggestions has no case to look at', () => {
  assert.deepEqual(matchCases({ id: 1, jogadores: ten(), sugestoes: sure }, null), []);
});

test('a missing, a repeated and an unsure champion are cases; a confirmed one is not', () => {
  const m = {
    id: 2,
    jogadores: ten({ a1: player('a1', null), a2: player('a2', 'C9'), a3: player('a3', 'C2', { confirmado: 1 }) }),
    sugestoes: { ...sure, a3: { campeao: 'X', distancia: 0.9, fonte: 'referencia' }, a4: { campeao: 'C3', distancia: 0.4, fonte: 'referencia' } },
  };
  const cases = matchCases(m, null).filter((c) => c.kind === 'campeao');
  assert.deepEqual(cases.map((c) => `${c.k}:${c.reason}`).sort(), ['a1:falta', 'a2:repetido', 'a4:incerto', 'i5:repetido']);
});

test('an icon read with doubt is a case until the user corrects that kind', () => {
  const medidas = JSON.stringify({ equipamento: { itens: [{ nome: 'Espada', distancia: 0.7 }, { nome: 'Botas', distancia: 0.2 }] } });
  const m = { id: 3, jogadores: ten({ a1: player('a1', 'C0', { medidas }) }), sugestoes: sure };
  const cat = { boots: new Set(['Botas']), groups: {} };
  const cases = matchCases(m, cat);
  assert.equal(cases.length, 1);
  assert.deepEqual([cases[0].kind, cases[0].slot, cases[0].read], ['itens', 0, 'Espada']);
  assert.deepEqual(matchCases({ ...m, anotacao: { correcoes: { a1: { itens: ['Espada'] } } } }, cat), []);
});

test('cases of many matches group by what was read, the bigger group first', () => {
  const g = groupCases([
    { kind: 'campeao', reason: 'incerto', campeao: 'Ornn' },
    { kind: 'campeao', reason: 'incerto', campeao: 'Garen' },
    { kind: 'campeao', reason: 'incerto', campeao: 'Ornn' },
  ]);
  assert.deepEqual(g.map((x) => [x.name, x.cases.length]), [['Ornn', 2], ['Garen', 1]]);
});

test('K / D / A come from the Dados numbers (a real scoreboard: 1 / 5 / 3)', () => {
  const x = {
    dano_causado: { 'Abates de Campeões': { valor: 1 } },
    dano_sofrido: { 'Total de dano sofrido': { valor: 22809 }, 'Dano sofrido por morte': { valor: 3802 } },
    geral: { 'Participação em confrontos de equipe': { pct: 18 } },
  };
  assert.deepEqual(kdaOf(x, 22), { kills: 1, deaths: 5, assists: 3 });
});

test('a corrected K / D / A wins over the derived one', () => {
  const x = { kda: { abates: 16, mortes: 5, assistencias: 12, corrigido: true }, dano_causado: { 'Abates de Campeões': { valor: 1 } } };
  assert.deepEqual(kdaOf(x, 30), { kills: 16, deaths: 5, assists: 12, fixed: true });
});

test('an impossible K / D / A and an empty cell among filled ones are number cases', () => {
  const cell = (valor, pct) => ({ valor, pct });
  const players = {};
  ['a1', 'a2', 'a3', 'a4', 'a5', 'i1'].forEach((k, i) => {
    players[k] = { x: { dano_causado: { 'Dano causado': cell(1000 * (i + 1), 10), 'Participação': cell(null, 50) } }, kda: { kills: 1, deaths: 2, assists: 3 } };
  });
  players.a4.x.dano_causado['Dano causado'] = cell(null, 13);
  players.a2.kda = { kills: 16, deaths: 5999, assists: 12 };
  players.a3.kda = { kills: 16, deaths: 5, assists: 12, fixed: true };
  players.i1.x.dano_causado['Participação'] = cell(null, null);   // empty in a column of percentages
  const cases = numberCases(players);
  assert.deepEqual(cases.map((c) => [c.k, c.tipo, c.coluna ?? '', c.reason]),
    [['a2', 'kda', '', 'impossivel'], ['a4', 'celula', 'Dano causado', 'vazia'], ['i1', 'celula', 'Participação', 'vazia']]);
  assert.equal(cases[1].coluna, 'Dano causado');
  players.a4.x.dano_causado['Dano causado'] = { valor: 26923, pct: 13, corrigido: true };
  assert.equal(numberCases(players).length, 2);
});

test('an icon case points at the screen and the box the reader looked at', () => {
  const spell = iconBox('feiticos', 'a5', 1);
  assert.equal(spell.print, '01-placar');
  assert.ok(Math.abs(spell.box.x * 2756 - 734) < 1e-6 && Math.abs(spell.box.y * 1268 - 996) < 1e-6);
  const boots = iconBox('itens', 'i2', 5);
  assert.equal(boots.print, '30-item-i2');
  assert.ok(Math.abs(boots.box.x * 2756 - (2280 + 255)) < 1e-6 && Math.abs(boots.box.w * 2756 - 41) < 1e-6);
  assert.equal(iconBox('runas', 'a1', 0).print, '20-runa-a1');
  assert.equal(iconBox('runas', 'a1', 5), null);
  assert.equal(iconBox('itens', 'x1', 0), null);
});

test('the Dados cells mirror tools/coletor/telas.yml', () => {
  const yml = readFileSync(new URL('../../tools/coletor/telas.yml', import.meta.url), 'utf8');
  const list = (re) => JSON.parse(yml.match(re)[1]);
  assert.deepEqual(list(/cinco:\s*\n\s*aliadas: (\[[^\]]*\])/), DADOS_LAYOUTS.cinco.a);
  assert.deepEqual(list(/cinco:\s*\n\s*aliadas: \[[^\]]*\]\s*\n\s*inimigas: (\[[^\]]*\])/), DADOS_LAYOUTS.cinco.i);
  assert.deepEqual(list(/tres:\s*\n\s*aliadas: (\[[^\]]*\])/), DADOS_LAYOUTS.tres.a);
  assert.deepEqual(list(/tres:\s*\n\s*aliadas: \[[^\]]*\]\s*\n\s*inimigas: (\[[^\]]*\])/), DADOS_LAYOUTS.tres.i);
  assert.deepEqual(list(/\n\s*linhas: (\[[^\]]*\])/), DADOS_ROWS);
  for (const [view, titles] of Object.entries(DADOS_TITLES)) {
    const block = yml.slice(yml.indexOf(`      ${view}:`));
    assert.deepEqual(JSON.parse(block.match(/titulos: (\[[^\]]*\])/)[1]), titles, view);
  }
});

test('a place to correct points at its screens and the boxes read there', () => {
  // ler_print.cell_box('geral', 'a', row 2, col 2): x 860-62 .. 1048-66, y 662-36 .. 662-12
  const b = cellBox('geral', 'a3', 'Total de cura e Escudo');
  assert.ok(Math.abs(b.x * 2756 - 798) < 1e-6 && Math.abs(b.w * 2756 - 184) < 1e-6 && Math.abs(b.y * 1268 - 626) < 1e-6);
  // the last column: as wide as the step minus 6
  assert.ok(Math.abs(cellBox('visao', 'i1', 2).w * 2756 - 308) < 1e-6);
  assert.equal(cellBox('geral', 'a1', 'nao existe'), null);
  const cell = spotShots({ k: 'a3', tipo: 'celula', visao: 'geral', coluna: 'Total de cura e Escudo' });
  assert.equal(cell[0].print, '10-dados-0-geral');
  assert.equal(cell[0].boxes.length, 1);
  const kda = spotShots({ k: 'i2', tipo: 'kda' });
  assert.deepEqual(kda.map((s) => [s.print, s.boxes.length]), [['01-placar', 0], ['10-dados-2-dano_causado', 1], ['10-dados-3-dano_sofrido', 2]]);
  const rune = spotShots({ k: 'a1', tipo: 'numeros', aba: 'runas', linha: 4, nome: 'Inabalável' });
  assert.equal(rune[0].print, '20-runa-a1');
  assert.ok(Math.abs(rune[0].boxes[0].box.y * 1268 - (959 - 86)) < 1e-6);
});
