// The guide's tree on the screen (src/guideTree.js): the edits keep the saved model's reading, a fork joins the conditions
// of one subject, one path is followed, and the drawing never overlaps.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  addWay, chainOf, choicesOf, choicesTo, countPaths, edgePath, follow, goldOf, insertAt, layoutTree, moveStep, newCondition, newStep,
  placeOf, removeFork, removeStep, removeWay, varyStep, withIds,
} from '../src/guideTree.js';
import { holds } from '../src/guideShape.js';

test('a component bought before is not paid twice', () => {
  const items = new Map([[1, { cost: 400 }], [2, { cost: 1000, components: [{ itemId: 1, quantity: 2 }] }],
    [3, { cost: 2800, components: [{ itemId: 2, quantity: 1 }, { itemId: 1, quantity: 1 }] }]]);
  assert.equal(goldOf([3], items), 2800);
  assert.equal(goldOf([2, 3], items), 2800);
  assert.equal(goldOf([1, 2, 3], items), 2800);
  assert.equal(goldOf([3, 2], items), 3800);
});

const item = (id) => newStep(id);
const lane = (v) => ({ type: 'adversario_rota', value: v });
const ids = (steps) => steps.map((n) => n.itemId);

/** The backend's reading (Guide.read): a condition sends down one side and what comes after it follows. */
const read = (nodes, ctx) => nodes.flatMap((n) => (n.kind === 'condicao' ? read(holds(n.cond, ctx) ? n.then : n.otherwise, ctx) : [n.itemId]));
const against = (championClass) => ({ enemies: [], laneOpponent: { champion: 'X', championClass } });

test('varying one step keeps it as the default way, and the rest is bought on both', () => {
  const tree = [item(1), item(2), item(3)];
  const { nodes, id } = varyStep(tree, tree[1].id, lane('Mago'));
  const full = insertAt(nodes, { id, side: 'then' }, 0, item(9));
  assert.deepEqual(read(full, against('Mago')), [1, 9, 3]);
  assert.deepEqual(read(full, against('Lutador')), [1, 2, 3]);
  assert.equal(countPaths(full), 2);
});

test('varying from a step on parts the two ways for good, the new one with a copy of what comes after', () => {
  const tree = [item(1), item(2), item(3)];
  const { nodes, id } = varyStep(tree, tree[1].id, lane('Mago'), true);
  assert.deepEqual(read(nodes, against('Mago')), [1, 3]);
  assert.deepEqual(read(nodes, against('Lutador')), [1, 2, 3]);
  assert.equal(nodes.length, 2);
  // the copy has ids of its own: an edit on one way never reaches the other
  const way = nodes[1].then[0];
  assert.notEqual(way.id, nodes[1].otherwise[1].id);
  assert.deepEqual(placeOf(nodes, way.id), { addr: { id, side: 'then' }, index: 0 });
});

test('a fork joins the conditions of one subject, and a way can be added or taken out', () => {
  const tree = [item(1), newCondition(lane('Mago'), [item(2)], [item(3)]), item(4)];
  const fork = tree[1].id;
  const { nodes, id } = addWay(tree, fork, lane('Lutador'));
  const full = insertAt(nodes, { id, side: 'then' }, 0, item(5));
  assert.equal(chainOf(full[1]).length, 2);
  assert.deepEqual(read(full, against('Mago')), [1, 2, 4]);
  assert.deepEqual(read(full, against('Lutador')), [1, 5, 4]);
  assert.deepEqual(read(full, against('Tanque')), [1, 3, 4]);
  assert.equal(countPaths(full), 3);
  const less = removeWay(full, fork);   // the first way out: the second one is the fork now
  assert.deepEqual(read(less, against('Mago')), [1, 3, 4]);
  assert.deepEqual(read(less, against('Lutador')), [1, 5, 4]);
  assert.deepEqual(read(removeFork(full, fork), against('Mago')), [1, 3, 4]);
  // another subject on the "não" side is a fork of its own
  const mixed = [newCondition(lane('Mago'), [], [newCondition({ type: 'ouro', value: 'frente' }, [item(7)], [])])];
  assert.equal(chainOf(mixed[0]).length, 1);
});

test('steps move and leave inside their own list', () => {
  const tree = [item(1), item(2), newCondition(lane('Mago'), [item(3), item(4)], [])];
  assert.deepEqual(ids(moveStep(tree, tree[0].id, 1).slice(0, 2)), [2, 1]);
  assert.equal(moveStep(tree, tree[0].id, -1)[0].itemId, 1);
  const inside = moveStep(tree, tree[2].then[1].id, -1);
  assert.deepEqual(ids(inside[2].then), [4, 3]);
  assert.deepEqual(ids(removeStep(tree, tree[2].then[0].id)[2].then), [4]);
});

test('the path followed: the default without a choice, the first purpose, and a click on a deep way opens the ones above', () => {
  const deep = newCondition({ type: 'ouro', value: 'frente' }, [item(6)], [item(7)]);
  const why = newCondition({ type: 'proposito', value: 'controle_e_protecao' }, [item(1)], [newCondition({ type: 'proposito', value: 'rajada' }, [item(2), deep], [])]);
  const tree = [why, item(8)];
  assert.deepEqual(ids(follow(tree, {}).steps), [1, 8]);
  const rajada = why.otherwise[0].id;
  assert.deepEqual(ids(follow(tree, { [why.id]: rajada }).steps), [2, 7, 8]);
  const to = choicesTo(tree, deep.id, deep.id);
  assert.deepEqual(to, { [deep.id]: deep.id, [why.id]: rajada });
  assert.deepEqual(ids(follow(tree, to).steps), [2, 6, 8]);
  assert.deepEqual(follow(tree, to).when.map((c) => c.type), ['proposito', 'ouro']);
});

test('a match answers what it knows, and the rest keeps the choice', () => {
  const a = newCondition(lane('Mago'), [item(1)], [newCondition(lane('Lutador'), [item(2)], [item(3)])]);
  const gold = newCondition({ type: 'ouro', value: 'frente' }, [item(4)], []);
  const second = a.otherwise[0].id;
  assert.deepEqual(choicesOf([a, gold], { [a.id]: false, [second]: true }), { [a.id]: second });
  assert.deepEqual(choicesOf([a, gold], { [a.id]: false, [second]: false }), { [a.id]: 'else' });
});

test('the drawing: nothing overlaps, every box is inside, and the path is numbered in order', () => {
  const tree = withIds([
    { kind: 'decisao', decision: 'item', itemId: 1, note: 'uma anotação comprida o bastante para ocupar mais de uma linha do cartão' },
    newCondition(lane('Mago'), [item(2), newCondition({ type: 'ouro', value: 'atras' }, [item(3)], [item(4), item(5)])],
      [newCondition(lane('Lutador'), [], [item(6)])]),
    item(7),
  ]);
  for (const editable of [true, false]) {
    const { w, h, boxes, edges } = layoutTree(tree, { editable, wayText: () => 'um caso qualquer' });
    const solid = boxes.filter((b) => b.w);
    for (const b of solid) {
      assert.ok(b.x - b.w / 2 >= -0.5 && b.x + b.w / 2 <= w + 0.5 && b.y >= 0 && b.y + b.h <= h + 0.5, `${b.kind} fora da folha`);
      for (const o of solid) {
        if (o === b) continue;
        const apart = Math.abs(o.x - b.x) >= (o.w + b.w) / 2 || o.y >= b.y + b.h || b.y >= o.y + o.h;
        assert.ok(apart, `${b.kind} ${b.key} sobre ${o.kind} ${o.key}`);
      }
    }
    assert.deepEqual(boxes.filter((b) => b.order).map((b) => [b.order, b.node.itemId]), [[1, 1], [2, 6], [3, 7]]);
    edges.forEach((e) => assert.ok(!/NaN|undefined/.test(edgePath(e)) && e.y2 >= e.y1));
    assert.equal(boxes.some((b) => b.kind === 'add'), editable);
  }
  // a folded way hides its steps and keeps its place
  const fork = tree[1].id;
  const folded = layoutTree(tree, { collapsed: new Set([fork]) });
  assert.ok(!folded.boxes.some((b) => b.kind === 'step' && b.node.itemId === 2));
  assert.equal(folded.boxes.find((b) => b.key === fork && b.kind === 'way').steps, 4);
});

// Rodada 38: decisions before the first purchase
test('decisions before any purchase: runes and spells per way, a fork right at the start of a way, and the shop numbered after them', async () => {
  const { afterLoadout, loadoutOn, isLoadout, isPurchase } = await import('../src/guideTree.js');
  const { sameStep } = await import('../src/guideShape.js');
  const runes = (k) => newStep(undefined, 'runas', { runePage: { keystone: k } });
  const spells = (...s) => newStep(undefined, 'feiticos', { spells: s });
  // the lane opponent's class, and inside the mage way, the enemies' damage, before the first item
  const mage = newCondition(lane('Mago'), [runes('Aery'), spells('Flash', 'Barreira')]);
  let tree = insertAt([item(1), item(2)], null, 0, mage);
  const dmg = newCondition({ type: 'inimigos_dano', value: 'magico', count: 3 }, [spells('Flash', 'Purificar')]);
  // "depois, variar conforme…": after the way's own runes and spells, so the nested way's spells refine them
  assert.equal(afterLoadout(mage.then), 2);
  assert.equal(afterLoadout([item(1)]), 0);
  tree = insertAt(tree, { id: mage.id, side: 'then' }, afterLoadout(mage.then), dmg);
  assert.equal(countPaths(tree), 3);
  const ctx = { enemies: Array(3).fill({ damage: 'magico' }), laneOpponent: { champion: 'X', championClass: 'Mago' } };
  const path = follow(tree, choicesOf(tree, { [mage.id]: true, [dmg.id]: true })).steps;
  assert.deepEqual(path.map((n) => n.decision), ['runas', 'feiticos', 'feiticos', 'item', 'item']);
  assert.deepEqual(loadoutOn(path), { page: { keystone: 'Aery' }, spells: ['Flash', 'Purificar'] });   // the last one of each wins
  assert.deepEqual(read(tree, ctx).filter((x) => x != null), [1, 2]);
  assert.ok(path.filter(isLoadout).length === 3 && path.filter(isPurchase).length === 2);
  // the drawing numbers only the purchases: the first item is 1 on every way
  const drawn = layoutTree(tree, { choice: choicesOf(tree, { [mage.id]: true, [dmg.id]: true }) });
  const first = drawn.boxes.find((b) => b.kind === 'step' && b.order === 1);
  assert.equal(first.node.itemId, 1);
  assert.ok(drawn.boxes.filter((b) => b.kind === 'step' && isLoadout(b.node)).every((b) => b.order == null));
  // nothing chosen: no loadout of its own (the build's)
  assert.deepEqual(loadoutOn(follow(tree, {}).steps), { page: null, spells: null });
  assert.ok(sameStep(spells('Flash', 'Barreira'), spells('Flash', 'Barreira')));
  assert.ok(!sameStep(spells('Flash', 'Barreira'), spells('Flash', 'Purificar')));
  assert.ok(!sameStep(spells('Flash'), runes('Flash')));
});
