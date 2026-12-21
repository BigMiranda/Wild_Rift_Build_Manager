// Rodada 34, part 2: the conditions on champions by name and on groups, in the frontend's mirror (src/guideShape.js:
// holds) against the backend's (Guide.holds), through the fixture the Java test writes and checks (backend
// GuideChampionConditionTest).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { holds } from '../src/guideShape.js';

const fixture = JSON.parse(readFileSync(new URL('./guia-campeoes.json', import.meta.url), 'utf8'));

test('every champion and group condition reads the same as the Java side', () => {
  assert.ok(fixture.cases.length >= 100);
  fixture.cases.forEach((c, i) => {
    const ctx = { ...c.ctx, laneOpponent: c.ctx.enemies[c.ctx.laneOpponent], groups: fixture.groups };
    assert.equal(holds(c.cond, ctx), c.holds, `caso ${i}: ${JSON.stringify(c.cond)}`);
  });
});
