// Rodada 22, part 3: the frontend's core and branches (src/guideShape.js) against the backend's (GuideGraph.shape),
// through the fixture the Java test writes and checks (backend GuideGraphTest).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { guideShape } from '../src/guideShape.js';

const fixture = JSON.parse(readFileSync(new URL('./guia-forma.json', import.meta.url), 'utf8'));
const ids = (steps) => steps.map((n) => n.itemId ?? null);

test('every tree gives the same core and branches as the Java side', () => {
  assert.ok(fixture.cases.length > 10);
  fixture.cases.forEach((c, i) => {
    const s = guideShape(c.tree);
    assert.deepEqual(ids(s.core), c.core, `caso ${i}: núcleo`);
    assert.equal(s.branches.length, c.branches.length, `caso ${i}: ramos`);
    s.branches.forEach((b, j) => {
      const want = c.branches[j];
      assert.equal(b.at, want.at, `caso ${i}, ramo ${j}: saída`);
      assert.equal(b.rejoin, want.rejoin, `caso ${i}, ramo ${j}: volta`);
      assert.deepEqual(ids(b.steps), want.steps, `caso ${i}, ramo ${j}: passos`);
      assert.deepEqual(ids(b.replaced), want.replaced, `caso ${i}, ramo ${j}: no lugar de`);
      assert.ok(Math.abs(b.weight - want.weight) < 1e-9, `caso ${i}, ramo ${j}: peso`);
    });
  });
});
