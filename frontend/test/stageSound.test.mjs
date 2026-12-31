import test from 'node:test';
import assert from 'node:assert/strict';
import { COVER, TOTAL } from '../src/obsBurn.js';
import { buyRings, lookTurn, newTurn } from '../src/stageSound.js';

/** O que toca, olhando em cada [segundo, tela]. */
const heard = (steps, tipo = 'variar', from = 'partida') => {
  let turn = newTurn(from);
  return steps.map(([s, shown]) => { const r = lookTurn(turn, shown, s * 1000, tipo); turn = r.turn; return r.kind; });
};

test('cada troca de tela toca uma vez, a da tela que entra', () => {
  assert.deepEqual(heard([[10, 'partida'], [11, 'draft'], [11.1, 'draft'], [20, 'fora'], [30, 'partida']]), [null, 'martelo', null, 'metal', 'fogo']);
  assert.deepEqual(heard([[11, 'draft']], 'fogo'), ['fogo']);
  assert.deepEqual(heard([[11, 'draft'], [12, 'fora']], 'nao'), [null, null]);
});

test('outra troca com o fogo ainda subindo vai junto; depois de coberto, espera a vez', () => {
  assert.deepEqual(heard([[10, 'draft'], [10 + COVER / 2, 'pausa'], [10 + TOTAL + 1, 'pausa']]), ['martelo', null, null]);
  assert.deepEqual(heard([[10, 'draft'], [10 + COVER + 0.1, 'pausa'], [10 + TOTAL + 0.1, 'pausa']]), ['martelo', null, 'fogo']);
  const r = lookTurn(lookTurn(newTurn('partida'), 'draft', 10000, 'variar').turn, 'pausa', 10000 + COVER * 1000 + 100, 'variar');
  assert.ok(Math.abs(r.wait - (TOTAL - COVER) * 1000 + 100) < 1, 'olha de novo quando a primeira acaba');
});

test('a compra toca na hora, uma vez, e nunca uma velha ou o que foi desfeito', () => {
  const now = 1_000_000;
  const buy = { n: 3, oque: 'comprou', em: now - 400 };
  assert.ok(buyRings(buy, 2, now));
  assert.ok(!buyRings(buy, 3, now));
  assert.ok(!buyRings({ ...buy, em: now - 9000 }, 2, now));
  assert.ok(!buyRings({ ...buy, oque: 'vendeu' }, 2, now));
  assert.ok(!buyRings(undefined, 2, now));
});
