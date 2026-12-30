import assert from 'node:assert/strict';
import test from 'node:test';
import { CARD_SECONDS, cardAt, pauseDeck } from '../src/pauseCards.js';

const match = (i, more = {}) => ({ id: i, campeao: 'Ornn', venceu: i % 2 === 0, itens: [1, i % 4 ? 2 : 3], bota: 9, golpes: i % 2 ? 'fisica' : 'magica', inimigos: ['Shen'], ...more });
const mine = Array.from({ length: 24 }, (_, i) => match(i));

test('each kind of enemy damage has its own card, with the use and the win rate of every item', () => {
  const deck = pauseDeck(mine, null);
  const phys = deck.find((c) => c.k === 'fisica');
  assert.deepEqual([phys.n, phys.v, phys.d, phys.pct], [12, 0, 12, 0]);
  assert.deepEqual(phys.rows[0], { item: 1, valor: 100, extra: { n: 12, v: 0, d: 12, pct: 0 } });
  assert.equal(deck.find((c) => c.k === 'magica').pct, 100);
  assert.ok(!deck.some((c) => c.k === 'mista'), 'nothing is said of a kind never met');
});

test('the report: the lane rival, who hits from outside, and what may still be luck', () => {
  const deck = pauseDeck(mine, {
    partidas: 200, rotas: { rota: 'Barão', n: 100, de: [{ rota: 'Barão', parte: 0.34, rival: true }, { rota: 'Selva', parte: 0.2, rival: false }] },
    vida: { muita: 0.36, pouca: 0.31, certo: true }, fora: [{ campeao: 'Sivir', parte: 0.31, usual: 0.23, n: 12, v: 5 }],
    itensVitoria: [{ id: 5, venceu: 0.61, mais: 0.13, n: 62, certo: false }],
  });
  const lanes = deck.find((c) => c.k === 'rotas');
  assert.deepEqual([lanes.rows[0].valor, lanes.rows[0].rival, lanes.muita, lanes.pouca], [34, true, 36, 31]);
  assert.deepEqual(deck.find((c) => c.k === 'fora').rows[0].extra, { usual: 23, n: 12, v: 5, d: 7 });
  assert.equal(deck.find((c) => c.k === 'itensVitoria').sorte, true);
});

test('an uncertain reading about health is not said, and few matches make no deck', () => {
  const deck = pauseDeck([], { rotas: { rota: 'Barão', n: 9, de: [{ rota: 'Barão', parte: 0.3, rival: true }] }, vida: { muita: 0.3, pouca: 0.29, certo: false } });
  assert.equal(deck[0].muita, undefined);
  assert.deepEqual(pauseDeck(mine.slice(0, 3), null), []);
  assert.equal(cardAt([], 0), null);
});

test('the clock picks the card, and every one has its turn', () => {
  const deck = pauseDeck(mine, null);
  const seen = new Set(deck.map((_, i) => cardAt(deck, i * CARD_SECONDS * 1000).k));
  assert.equal(seen.size, deck.length);
});
