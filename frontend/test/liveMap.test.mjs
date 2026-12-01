// Rodada 23, part 1: the objectives' clocks of Draft e partida's map (src/liveMap.js).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { objectiveClocks, setMap, mapOf, downFor } from '../src/liveMap.js';
import { emptyGame } from '../src/liveGame.js';

const rules = { dragao: { aparece: { valor: 360 }, renasce: { valor: 255 } }, barao: { aparece: { valor: 660 }, renasce: { valor: 210 } } };

test('the clocks follow the seed times and the events told', () => {
  const g = emptyGame();
  let c = objectiveClocks(g, rules, 300);
  assert.equal(c[0].state, 'espera');
  assert.equal(c[0].in, 60);
  assert.equal(c[2].in, 360);
  g.events.push({ kind: 'dragao', t: 400, side: 'azul' });
  c = objectiveClocks(g, rules, 500);
  assert.equal(c[0].at, 655);
  assert.equal(c[0].state, 'espera');
  assert.equal(c[1].state, 'vivo');
  c = objectiveClocks(g, rules, 700);
  assert.equal(c[1].state, 'fora');
  assert.equal(c[2].state, 'vivo');
  g.events.push({ kind: 'arauto', t: 420, side: 'vermelho' });
  assert.equal(objectiveClocks(g, rules, 430)[1].state, 'fora');
});

test('the map state of a player', () => {
  const g = emptyGame();
  g.blue.players[0].champion = 'Ornn';
  const h = setMap(g, 'azul', 0, { x: 1000, y: 2000, hp: 0.5, flashAt: 100 });
  assert.equal(mapOf(h.blue.players[0]).x, 1000);
  assert.equal(mapOf(g.blue.players[0]).x, null);
  assert.equal(downFor(100, 200, 150), 50);
  assert.equal(downFor(null, 200, 150), null);
});
