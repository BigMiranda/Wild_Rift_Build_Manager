import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { computeText } from '../src/abilityMath.js';

const cases = JSON.parse(readFileSync(new URL('./texto-por-posto.json', import.meta.url), 'utf8'));
const zero = { total: {}, base: {} };
const parts = (onde, rank, level = 1, stats = zero) => {
  const c = cases.find((x) => x.onde === onde);
  return computeText(c.texto, c.niveis, rank, stats, c.por_nivel, level, c.por_posto).filter((p) => typeof p !== 'string');
};
const values = (...a) => parts(...a).filter((p) => p.formula).map((p) => p.value);

test('the numbers the table does not have follow the rank', () => {
  assert.deepEqual([1, 2, 3].map((r) => values('Gwen · R', r)), [[35, 105, 175], [50, 150, 250], [65, 195, 325]]);
  assert.deepEqual(values('Riven · R', 3), [200, 600]);
  assert.deepEqual(values('Renekton · 1', 4), [230, 10, 40, 155, 345, 30, 120, 650]);
  assert.equal(values('Hwei · 1', 4)[2], 595);
});

test('a ratio follows it too', () => {
  const stats = { total: { 'Attack Damage': 100 }, base: {} };
  assert.deepEqual(values('Darius · 1', 4, 1, stats).map((v) => Number(v.toFixed(2))), [110.25, 315]);
});

test('by the rank and by the level at once', () => {
  assert.equal(values('Shyvana · 3', 1, 1)[1], 110);
  assert.equal(values('Shyvana · 3', 4, 15)[1], 330);
  assert.equal(Number(values('Mordekaiser · 1', 4, 15)[1].toFixed(2)), (170 + 70) * 1.6);
  assert.equal(values('Zoe · 1', 4, 15)[1], 375 + 130);
});

test('Olaf hurts himself by the eight readings on the phone', () => {
  const at = (rank, level, ad) => values('Olaf · 3', rank, level, { total: { 'Attack Damage': ad }, base: {} })[1];
  // Attack Damage 64 to 128, the level curve; the game rounds up
  for (const [rank, ad, read] of [[1, 64, 28], [2, 71.3, 47], [2, 74.9, 48], [3, 82.7, 67], [4, 87, 86], [1, 128, 38], [2, 128, 56], [3, 128, 74], [4, 128, 92]]) {
    assert.equal(Math.ceil(at(rank, 1, ad)), read, `posto ${rank}, DdA ${ad}`);
  }
});

test('a number that goes by the rank of the ultimate (Yunara, Arco da Ruína)', () => {
  const c = cases.find((x) => x.onde === 'Yunara · 2');
  const ruin = (rank, ult) => computeText(c.texto, c.niveis, rank, zero, c.por_nivel, 1, c.por_posto, { R: ult }).find((p) => p.original === 160);
  assert.deepEqual([1, 2, 3].map((ult) => ruin(4, ult).value), [160, 320, 480]);
  assert.equal(ruin(4, 0).value, 160);   // not learned: as at rank 1
  assert.equal(ruin(1, 3).value, 480);
  assert.deepEqual(ruin(4, 3).rankOf, { slot: 'R', rank: 3 });
});

test('fixed ones stay, unknown ones say so from rank 2 on', () => {
  const pyke = parts('Pyke · 3', 4).find((p) => p.original === 1.5);
  assert.equal(pyke.value, 1.5);
  assert.ok(!pyke.unknownRank);
  const unread = (rank) => computeText('Causa 160 de Dano Mágico (160 + 75%{PdH}).', { Dano: [8, 14, 20, 26] }, rank, zero, null, 1,
    [{ trecho: '160 + 75%{PdH}', conferir: 'o dano no último posto' }]).find((p) => p.original === 160);
  assert.equal(unread(1).unknownRank, false);
  assert.equal(unread(4).unknownRank, true);
});

test('every entry is read: its value shows at the last rank', () => {
  for (const c of cases) {
    for (const e of c.por_posto.filter((x) => x.valores && !/^[\d,.]+%/.test(x.trecho) && !x.mais_nv15)) {
      const last = e.valores[e.valores.length - 1];
      const got = values(c.onde, e.valores.length);
      assert.ok(got.some((v) => Math.abs(v - last) < 1e-6) || c.onde === 'Zoe · 1', `${c.onde}: ${e.trecho} -> ${got}`);
    }
  }
});

test('a % with a formula goes by the rank, without the stats part', () => {
  const text = 'Causa 15% de Lentidão (15 + 5%{PdH}).';
  const rows = { 'Redução de Velocidade': ['15%', '20%', '25%', '30%'] };
  const at = (rank) => computeText(text, rows, rank, { total: { 'Ability Power': 100 }, base: {} }, null, 1);
  assert.deepEqual(at(1), [text]);
  const p = at(3)[1];
  assert.equal(p.value, 25);
  assert.equal(p.rest, '% de Lentidão (25 + 5%{PdH})');
  assert.ok(p.byRank);
});
