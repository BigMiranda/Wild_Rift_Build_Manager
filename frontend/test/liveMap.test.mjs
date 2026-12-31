// Rodada 23, part 1: the objectives' clocks of Draft e partida's map (src/liveMap.js).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { matchSecond, objectiveClocks, objectivesAhead, setMap, mapOf, downFor } from '../src/liveMap.js';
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

test('the stream: the Elder takes the dragon\'s place, and what left the map leaves the list', () => {
  const g = emptyGame();
  const at = (now) => Object.fromEntries(objectivesAhead(g, rules, now).map((o) => [o.key, o]));
  assert.deepEqual(Object.keys(at(100)), ['dragao', 'arauto', 'barao']);
  assert.equal(at(400).arauto.leaves, 290);
  assert.equal(at(400).dragao.since, 40, 'nobody told it was taken: only when it was born is said');
  assert.deepEqual(Object.keys(at(700)), ['dragao', 'barao']);
  assert.equal(at(1115).anciao.in, 25, 'the elemental dragons are gone at 18:30');
  for (const t of [360, 620, 880]) g.events.push({ kind: 'dragao', t, side: 'azul' });
  assert.equal(at(900).anciao.at, 1135);
  g.events.push({ kind: 'dragao', t: 1200, side: 'azul', detail: 'Ancião' });
  assert.equal(at(1210).anciao.in, 260);
});

test('the match\'s second comes from the phone\'s clock, else from the one kept', () => {
  const g = { ...emptyGame(), id: 7 };
  assert.equal(matchSecond({ ...g, clock: { seconds: 0, setAt: null, paused: true } }, null, 5000), null);
  assert.equal(matchSecond({ ...g, clock: { seconds: 60, setAt: 1000, paused: false } }, null, 5000), 64);
  assert.equal(matchSecond(g, { zero: 2000, jogo: 7 }, 92000), 90);
  assert.equal(matchSecond({ ...g, clock: null }, { zero: 2000, jogo: 8 }, 92000), null, 'of another match');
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
