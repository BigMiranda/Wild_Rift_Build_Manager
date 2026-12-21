// Rodada 36: the browser's reading of a guide (src/caixa/lerGuia.js) against the backend's Guide.read, through the
// fixture the Java test writes and checks (backend GuideReadParityTest).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { lerGuia } from '../src/caixa/lerGuia.js';

const fixture = JSON.parse(readFileSync(new URL('./guia-leitura.json', import.meta.url), 'utf8'));

test('every guide takes the same decisions as the Java side', () => {
  assert.ok(fixture.cases.length >= 50);
  fixture.cases.forEach((c, i) => {
    const ctx = { ...c.ctx, laneOpponent: c.ctx.enemies[c.ctx.laneOpponent] };
    const { decisoes } = lerGuia(c.nodes, ctx);
    assert.deepEqual(decisoes.map((n) => n.id), c.taken, `caso ${i}`);
  });
});

test('a guide with no fork reads its steps in order', () => {
  const nodes = [{ id: 'a', kind: 'decisao', itemId: 1 }, { id: 'b', kind: 'decisao', itemId: 2 }];
  assert.deepEqual(lerGuia(nodes, { enemies: [] }).decisoes.map((n) => n.id), ['a', 'b']);
});
