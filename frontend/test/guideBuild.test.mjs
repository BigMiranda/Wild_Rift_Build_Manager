// Rodada 39: a guide's path as a build and the open build as steps of a guide (moments, sales, runes, spells and
// adjustments included), a whole build as a branch, and what a condition's explanation says of a champion.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { branchWithBuild, buildOfPath, chainOf, countPaths, follow, insertAt, layoutTree, minorRunes, newCondition, newStep, SIZE, stepsOfBuild, stepsTo } from '../src/guideTree.js';
import { sameStep } from '../src/guideShape.js';
import { examplesOf, fits, plain, reasons } from '../src/conditionHelp.js';

const page = { primary: 'Precisão', secondary: 'Dominação', keystone: 'Conquistador', primaryRunes: ['A', 'B', 'C'], secondaryRune: 'D', options: { A: 2 } };
const edited = {
  id: 7, folderId: 3, name: 'Editada', unitCode: 'ORNN', goldPerMin: 650, xpPerMin: 700, runePage: page, spells: ['Flash', 'Teleporte'],
  championSetup: { skillOrder: [3, 1, 2] }, itemSetup: { options: { x: 1 } },
  steps: [{ itemId: 1, includeConditional: true }, { kind: 'moment', atMinute: null, afterMinutes: 2 }, { itemId: 1, includeConditional: true },
    { itemId: 2, includeConditional: false }, { kind: 'moment', atMinute: 9.5, afterMinutes: null }, { kind: 'sell', itemId: 1, includeConditional: true, sellWhen: 'afford' }, { itemId: 3, includeConditional: true }],
};
const other = { id: null, folderId: 9, name: 'Outra', unitCode: 'ORNN', goldPerMin: 400, xpPerMin: 500, steps: [{ itemId: 8 }], runePage: { keystone: 'Cometa' }, spells: ['Flash'] };
const lane = (value) => ({ type: 'adversario_rota', value });

test('an edited build put in a guide comes back whole when its path is opened', () => {
  const back = buildOfPath(other, stepsOfBuild(edited), { whole: (id) => id !== 1 });
  assert.deepEqual(back.steps, edited.steps);
  for (const k of ['runePage', 'spells', 'championSetup', 'itemSetup', 'goldPerMin']) assert.deepEqual(back[k], edited[k], k);
  assert.equal(back.folderId, 9);
  // the guide holds a copy: an edit of the build later does not reach it
  const steps = stepsOfBuild(edited);
  assert.notEqual(steps[0].runePage, edited.runePage);
});

test('in the middle of a path the build brings only what is missing', () => {
  const tree = [newStep(1), newCondition(lane('Mago'), [], [newStep(5)])];
  const addr = { id: tree[1].id, side: 'then' };
  const before = stepsTo(tree, addr, 0, {});
  assert.deepEqual(before.map((n) => n.itemId), [1]);
  const add = stepsOfBuild(edited, { before });
  assert.deepEqual(add.map((n) => n.decision), ['ajustes', 'momento', 'item', 'item', 'momento', 'venda', 'item']);
  assert.deepEqual(add.filter((n) => n.itemId != null).map((n) => n.itemId), [1, 2, 3]);
  assert.equal(stepsTo(tree, { id: 'x', side: 'then' }, 0, {}), null);
});

test('a finished item a rejoined path repeats is bought once, and again after it is sold', () => {
  const steps = [newStep(2), newStep(3), newStep(2), newStep(undefined, 'venda', { sells: 2 }), newStep(2)];
  assert.deepEqual(buildOfPath(other, steps).steps.map((s) => s.kind ?? s.itemId), [2, 3, 'sell', 2]);
  const called = new Map([[4, [{ itemId: 2 }, { kind: 'moment', afterMinutes: 1 }, { itemId: 6 }]]]);
  assert.deepEqual(buildOfPath(other, [newStep(2), newStep(undefined, 'build', { buildId: 4 })], { called }).steps.map((s) => s.itemId), [2, 6]);
});

test('a path with no loadout keeps the open build\'s', () => {
  const b = buildOfPath(other, [newStep(2)]);
  assert.equal(b.runePage.keystone, 'Cometa');
  assert.deepEqual(b.spells, ['Flash']);
  assert.equal(b.goldPerMin, 400);
});

test('a build as a branch: the guide it had is the other cases, or one more way of its only fork', () => {
  const tree = [newStep(1), newStep(2)];
  const one = branchWithBuild(tree, lane('Mago'), stepsOfBuild(edited));
  assert.deepEqual(follow(one.nodes, {}).steps.map((n) => n.itemId), [1, 2]);
  assert.deepEqual(follow(one.nodes, { [one.fork]: one.id }).steps.filter((n) => n.itemId != null).map((n) => n.itemId), [1, 1, 2, 3]);
  const two = branchWithBuild(one.nodes, lane('Tanque'), [newStep(9)]);
  assert.equal(two.nodes.length, 1);
  assert.equal(chainOf(two.nodes[0]).length, 2);
  assert.equal(countPaths(two.nodes), 3);
  assert.deepEqual(follow(two.nodes, { [two.fork]: two.id }).steps.map((n) => n.itemId), [9]);
  assert.deepEqual(follow(two.nodes, {}).steps.map((n) => n.itemId), [1, 2]);
});

test('moments, sales and adjustments are compared by what they are', () => {
  const m = (x) => newStep(undefined, 'momento', x);
  assert.ok(sameStep(m({ atMinute: 9 }), m({ atMinute: 9 })));
  assert.ok(!sameStep(m({ atMinute: 9 }), m({ afterMinutes: 9 })));
  assert.ok(!sameStep(newStep(undefined, 'venda', { sells: 1 }), newStep(undefined, 'venda', { sells: 2 })));
});

test('a rune step has room for the other four runes', () => {
  const box = (n) => layoutTree([n]).boxes.find((b) => b.kind === 'step');
  assert.equal(minorRunes(page).length, 4);
  assert.equal(box(newStep(undefined, 'runas', { runePage: page })).h, box(newStep(1)).h + SIZE.runes);
  const tree = insertAt([newStep(1)], null, 0, newStep(undefined, 'momento', { atMinute: 5 }));
  assert.equal(layoutTree(tree).boxes.find((b) => b.node?.itemId === 1).order, 1, 'a moment is not a purchase');
});

const champion = (x) => ({ rotas: ['Barão'], subclasses: [], tem: [], perfil: [], propositos: [], motivos: {}, ...x });
const list = [
  champion({ campeao: 'A', classe: 'Lutador', dano: 'fisico', fisico: 0.9, magico: 0.1, tem: ['pen_pct', 'dano_fisico'], motivos: { pen_pct: [{ onde: 'habilidade', nome: 'Pegar', texto: '15% de Penetração' }, { onde: 'item', nome: 'Lança', itemId: 4 }] } }),
  champion({ campeao: 'B', classe: 'Mago', dano: 'magico', fisico: 0, magico: 1, tem: ['cura'], previa: { itens: [11], arquetipo: 'mago' }, rotas: ['Meio'] }),
];
const names = (l) => l.map((x) => x.campeao).join('');

test('a condition\'s examples are the champions it holds for, and say why', () => {
  const pen = { type: 'inimigos_mecanica', value: 'pen_pct,red_pct', count: 2 };
  assert.equal(names(examplesOf(pen, [], list, {})), 'A');
  assert.deepEqual(reasons(pen, list[0]).map((r) => r.where), ['habilidade', 'item']);
  assert.ok(fits({ type: 'rota', value: 'Meio' }, list[1], {}));
  assert.ok(fits({ type: 'item_adversario', itemId: 11 }, list[1], {}));
  assert.ok(fits({ type: 'adversario_rota', value: 'Mago' }, list[1], {}));
  assert.ok(!fits({ type: 'ouro', value: 'frente' }, list[1], {}));
  assert.ok(fits({ type: 'grupo', value: 'g' }, list[0], { g: { campeoes: ['A'] } }));
  // the other cases: the champions none of the ways takes
  assert.equal(names(examplesOf(null, [{ cond: lane('Mago') }], list, {})), 'A');
});

test('an ability sentence loses the marks of the game text', () => {
  assert.equal(plain('Rell rouba 1,5–3 de Armadura ({nível}).'), 'Rell rouba 1,5–3 de Armadura.');
  assert.equal(plain('causa 21 (30%{DdA}) de dano'), 'causa 21 (30% DdA) de dano');
});
