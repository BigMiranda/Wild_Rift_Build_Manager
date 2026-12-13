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
