// Rodada 39: a guide's path as a build and the open build as steps of a guide (moments, sales, runes, spells and
// adjustments included), a whole build as a branch, and what a condition's explanation says of a champion.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { branchAt, branchWithBuild, buildOfPath, chainOf, countPaths, follow, insertAt, layoutTree, minorRunes, newCondition, newStep, SIZE, stepsOfBuild, stepsTo } from '../src/guideTree.js';
import { sameStep } from '../src/guideShape.js';
import { almost, asked, askedChange, changeOf, common, examplesOf, fits, funnel, plain, reasons, sideOfBranch, together, traitOptions, traitRows } from '../src/conditionHelp.js';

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

// ---------------------------------------------------------------- the whole branch in a way's explanation
const who = (campeao, classe, tem, dano = 'fisico', itens = [1]) => champion({ campeao, classe, tem, dano, previa: { itens } });
const people = [who('V', 'Atirador', ['pct', 'verdadeiro'], 'fisico', [1, 2]), who('K', 'Atirador', ['pct'], 'misto', [1, 3]), who('J', 'Atirador', []), who('F', 'Lutador', ['pct', 'verdadeiro'])];
const enemy = (value, count) => ({ type: 'inimigos_mecanica', value, count });
const opp = (value) => ({ type: 'adversario_mecanica', value });
const at = (tree, id, side = 'then') => branchAt(tree, { id, side });

test('the branch of a way is every decision it hangs from, with the ways ruled out before it', () => {
  const real = newCondition(opp('verdadeiro'), [newStep(9)]);
  const pct = newCondition(opp('pct'), [newStep(5), real]);
  const second = newCondition(lane('Atirador'), [pct]);
  const first = newCondition(lane('Mago'), [], [second]);
  const tree = [newStep(1), newCondition(lane('Tanque'), [newStep(2)]), newStep(3), newStep(4), first];
  const branch = at(tree, real.id);
  assert.deepEqual(branch.map((b) => b.cond.value), ['Atirador', 'pct', 'verdadeiro'], 'a fork that rejoined before is not in the branch');
  assert.deepEqual(branch[0].not.map((c) => c.value), ['Mago']);
  assert.equal(branch[0].fork.id, first.id);
  assert.deepEqual(at(tree, second.id, 'otherwise').map((b) => [b.cond, b.not.length]), [[null, 2]]);
  assert.deepEqual(branchAt(tree, null), []);
  // the example of the user: marksman, then % of maximum health, then true damage
  assert.deepEqual(funnel(branch, 'eles', people, {}).map((b) => b.left), [3, 2, 1]);
  assert.equal(names(together(branch, 'eles', people, {})), 'V');
  assert.equal(asked(branch, 'eles').apart, false, 'the lane opponent is one champion');
});

test('a branch nobody answers alone says who is one part away, and a team may answer it by parts', () => {
  const branch = [{ cond: enemy('pct'), not: [] }, { cond: enemy('verdadeiro', 2), not: [] }, { cond: { type: 'inimigos_dano', value: 'misto' }, not: [] }];
  assert.equal(names(together(branch, 'eles', people, {})), '');
  assert.deepEqual(almost(branch, 'eles', people, {}).map((r) => [r.x.campeao, r.missing.value]), [['V', 'misto'], ['K', 'verdadeiro'], ['F', 'misto']]);
  assert.ok(asked(branch, 'eles').apart);
});

test('what was ruled out only counts for the champion it was about', () => {
  const notMarksman = { cond: null, not: [lane('Atirador')] };
  assert.equal(names(together([notMarksman, { cond: opp('pct'), not: [] }], 'eles', people, {})), 'F');
  assert.equal(names(together([notMarksman, { cond: enemy('pct'), not: [] }], 'eles', people, {})), 'VKF', 'another enemy may be a marksman');
  assert.equal(names(together([{ cond: null, not: [enemy('verdadeiro')] }, { cond: enemy('pct'), not: [] }], 'eles', people, {})), 'K');
  assert.equal(names(together([{ cond: null, not: [enemy('verdadeiro', 2)] }, { cond: enemy('pct'), not: [] }], 'eles', people, {})), 'VKF', 'not two of them may still be one');
  // gold and the own team are not about the enemy
  const mixed = [{ cond: opp('pct'), not: [] }, { cond: { type: 'aliados_classe', value: 'Mago' }, not: [] }, { cond: { type: 'ouro', value: 'atras' }, not: [] }];
  assert.deepEqual(funnel(mixed, 'eles', people, {}).map((b) => b.left), [3, null, null]);
  assert.equal(sideOfBranch(mixed), 'aliados');
  assert.equal(sideOfBranch([mixed[2]]), null);
});

test('what the champions of a branch have in common', () => {
  const c = common(people.slice(0, 2));
  assert.deepEqual(c.damage, [['fisico', 1], ['misto', 1]]);
  assert.deepEqual(c.items, [[1, 2], [2, 1], [3, 1]]);
});

test('a champion\'s page says every classification, and what a report asks', () => {
  const x = who('V', 'Atirador', ['pct', 'pct', 'cura']);
  assert.deepEqual(traitRows(x).map((r) => [r.campo, r.values.length]), [['classe', 1], ['dano', 1], ['tem', 2], ['rota', 1]]);
  assert.ok(!traitOptions('tem', x).includes('cura') && traitOptions('tem', x).includes('escudos'));
  assert.ok(!traitOptions('tem', { ...x, corrigido: ['tem.escudos'] }).includes('escudos'), 'one taken out by hand comes back from its own chip');
  assert.deepEqual(askedChange('tem', 'cura', ''), { campo: 'tem', valor: 'cura', acao: 'tirar' });
  assert.deepEqual(askedChange('tem', null, 'escudos'), { campo: 'tem', valor: 'escudos', acao: 'por' });
  assert.deepEqual(askedChange('classe', 'Atirador', 'Mago'), { campo: 'classe', valor: 'Mago', acao: 'trocar' });
  assert.equal(askedChange('classe', 'Atirador', ''), null);
  assert.equal(askedChange('perfil', 'x', ''), null, 'a measured one is only reported');
});

test('a report from a stranger only becomes a change when it is a known one', () => {
  const pedido = { campo: 'tem', valor: 'cura', acao: 'tirar' };
  assert.deepEqual(changeOf({ alvo: 'classificacao', campeao: 'Vayne', pedido }), pedido);
  for (const bad of [null, {}, { alvo: 'ficha', campeao: 'Vayne', pedido }, { alvo: 'classificacao', campeao: { a: 1 }, pedido },
    { alvo: 'classificacao', campeao: 'Vayne', pedido: { ...pedido, campo: '__proto__' } }, { alvo: 'classificacao', campeao: 'Vayne', pedido: { ...pedido, acao: 'apagar' } },
    { alvo: 'classificacao', campeao: 'Vayne', pedido: { ...pedido, valor: ['x'] } }]) assert.equal(changeOf(bad), null);
});
