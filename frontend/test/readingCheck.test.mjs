import test from 'node:test';
import assert from 'node:assert/strict';
import { groupCases, kdaOf, matchCases } from '../src/readingCheck.js';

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
