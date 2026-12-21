// Rodada 28, part 6: the frontend's pre-match block (src/guideShape.js: holds, preMatch, reducePre) against the backend's
// (Guide.holds / preMatch / reducePre), through the fixture the Java test writes and checks (backend GuidePreMatchTest).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { preMatch, reducePre } from '../src/guideShape.js';

const fixture = JSON.parse(readFileSync(new URL('./guia-pre-partida.json', import.meta.url), 'utf8'));

const ctxOf = (c) => ({ ...c, laneOpponent: c.enemies[c.laneOpponent] });

test('every block takes the same line and reduces the same as the Java side', () => {
  assert.ok(fixture.cases.length >= 50);
  fixture.cases.forEach((c, i) => {
    const ctx = ctxOf(c.ctx);
    const taken = preMatch(c.block, ctx);
    assert.equal(taken ? taken.runePage.keystone : null, c.taken, `caso ${i}: linha`);
    const reduced = reducePre(c.block, ctx).map((p) => p.runePage.keystone + (p.cond ? `:${p.cond.type}` : ''));
    assert.deepEqual(reduced, c.reduced, `caso ${i}: reduzido`);
  });
});

test('an old guide (no block) takes nothing', () => {
  assert.equal(preMatch(undefined, { enemies: [] }), null);
  assert.deepEqual(reducePre(null, { enemies: [] }), []);
});

// Rodada 38: the old block as the top of the tree (guideTree.absorbPre, mirror of Guide.absorbPre) takes the same line
test('the old block as the top of the tree takes the same runes and spells, and the same ids as the Java side', async () => {
  const { absorbPre, loadoutOn } = await import('../src/guideTree.js');
  const { lerGuia } = await import('../src/caixa/lerGuia.js');
  fixture.cases.forEach((c, i) => {
    const ctx = ctxOf(c.ctx);
    const tree = absorbPre([{ id: 'x', kind: 'decisao', decision: 'item', itemId: 7 }], c.block);
    const { decisoes } = lerGuia(tree, ctx);
    const { page, spells } = loadoutOn(decisoes);
    assert.equal(page ? page.keystone : null, c.taken, `caso ${i}: runas`);
    const taken = preMatch(c.block, ctx);
    assert.deepEqual(spells, taken?.spells?.length ? taken.spells : null, `caso ${i}: feitiços`);
    assert.equal(decisoes.at(-1).itemId, 7, `caso ${i}: o resto da árvore vem depois`);
  });
  const block = [{ cond: { type: 'ouro', value: 'frente' }, runePage: { keystone: 'A' }, spells: ['Flash'] },
    { cond: null, runePage: { keystone: 'B' }, spells: ['Flash', 'Incendiar'] }, { cond: { type: 'ouro', value: 'atras' }, runePage: { keystone: 'C' } }];
  const tree = absorbPre([], block);
  assert.equal(tree.length, 1);
  assert.equal(tree[0].id, 'pre1');
  assert.deepEqual(tree[0].then.map((n) => n.id), ['pre1r', 'pre1f']);
  assert.deepEqual(tree[0].otherwise.map((n) => n.id), ['pre2r', 'pre2f']);
  assert.deepEqual(absorbPre(undefined, undefined), []);
});
