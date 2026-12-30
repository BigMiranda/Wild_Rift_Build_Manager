// Rodada 40: how a champion deals damage and stays alive, read in the browser.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { answers, bestDefense, closes, damagePhrases, measuredAt, order, parts, pressure, standing, survivalPhrases, typed, withBuild } from '../src/signature.js';

const f = JSON.parse(fs.readFileSync(new URL('./assinatura-paridade.json', import.meta.url), 'utf8'));
const near = (a, b, d = 0.004) => assert.ok(Math.abs(a - b) <= d * Math.max(1, Math.abs(b)), `${a} != ${b}`);

test('as contas do navegador são as do SignatureModel', () => {
  const p = pressure(f.inimigos, f.eu);
  Object.keys(f.pressao).forEach((k) => near(p[k], f.pressao[k]));
  const c = closes(f.inimigos, f.eu, f.precos);
  Object.keys(f.fecha).forEach((k) => near(c[k], f.fecha[k]));
});

test('as partes somam 100', () => {
  assert.deepEqual(parts({ a: 1 / 3, b: 1 / 3, c: 1 / 3 }, ['a', 'b', 'c']).map((x) => x.pct).reduce((a, b) => a + b), 100);
  assert.deepEqual(parts({ a: 0.996, b: 0.004 }, ['a', 'b', 'c']).map((x) => x.pct), [100, 0, 0]);
});

test('a frase e o que responde ao dano', () => {
  const s = { tipo: { fisico: 0.1, magico: 0.7, verdadeiro: 0.2 }, cresce: { vida_max: 0.3 }, explosao: 2.4, sobrevive: { vida: 0.3, resistencias: 0.5, cura: 0.2, escudo: 0 } };
  assert.deepEqual(damagePhrases(s).map((x) => x.k), ['tipo.magico', 'vida_max', 'explosao']);
  assert.deepEqual(answers(s), ['rm', 'verdadeiro', 'vida_max', 'explosao']);
  assert.deepEqual(survivalPhrases(s), [{ k: 'vive.resistencias', pct: 50 }, { k: 'corta', pct: 20 }]);
});

test('a build aberta entra no lugar da medida', () => {
  const cut = { fisico: 50, magico: 20 };
  const total = { 'Max Health': f.eu.vida * 2 };
  const me = withBuild(f.eu, total, cut);
  near(me.resistencia.fisico, 100);
  near(me.resistencia.magico, 25);
  near(me.aguenta.verdadeiro, 2 * f.eu.aguenta.verdadeiro);
  assert.ok(standing(f.inimigos, me) > standing(f.inimigos, withBuild(f.eu, { 'Max Health': f.eu.vida }, cut)));
  assert.equal(withBuild(f.eu, {}, cut), f.eu, 'sem build, a medida');
  assert.equal(measuredAt(15), 12);
  assert.equal(measuredAt(25), 20);
});

test('defesas que dão quase no mesmo são ditas assim', () => {
  assert.equal(bestDefense({ vida: 1.1, armadura: 1.12, rm: 1.02 }).same, true);
  assert.deepEqual(bestDefense({ vida: 1.1, armadura: 1.2, rm: 1.02 }), { best: 'armadura', gain: 1.2, second: 'vida', same: false });
});

test('a ordem só aparece confirmada, e só com o que os jogadores compram', () => {
  const items = new Map([[1, { name: 'A' }], [2, { name: 'B' }]]);
  const side = { confirmada: true, itens: { C: [3, 3], B: [2, 2], A: [1, 1] } };
  assert.deepEqual(order(side, [1, 2], items).map((x) => x.id), [2, 1]);
  assert.deepEqual(order({ ...side, confirmada: false }, [1, 2], items), []);
  assert.deepEqual(order(undefined, [1, 2], items), []);
});

test('o tipo do dano contado nas partidas reais vence o simulado, sem mudar o total', () => {
  const s = f.inimigos[0];
  const real = { jogos: 5, tipo: { fisico: 0.5, magico: 0.4, verdadeiro: 0.1 } };
  const r = typed(s, real);
  const dealt = (x) => Object.fromEntries(Object.entries(x.ritmo).map(([k, v]) => [k, v[0] + 2000 * v[1] + 1000 * v[2] - v[4]]));
  const all = (x) => Object.values(dealt(x)).reduce((a, b) => a + b, 0);
  near(all(r), all(s));
  Object.keys(real.tipo).forEach((k) => near(dealt(r)[k] / all(r), real.tipo[k]));
  assert.equal(typed(s, null), s);
});
