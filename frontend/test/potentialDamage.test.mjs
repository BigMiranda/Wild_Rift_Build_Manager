import test from 'node:test';
import assert from 'node:assert/strict';
import { potentialDamage } from '../src/potentialDamage.js';

const victim = {
  jogador: 'i1',
  medidas: { dicas: { dano_sofrido: { 'Dano pré-mitigação sofrido': { linhas: [
    { jogador: 'a1', valor: 16000, dano: { fisico: 8000, verdadeiro: 8000 } },
    { jogador: 'a2', valor: 5000, dano: { magico: 4000, verdadeiro: 1000 } },
  ] } } } },
};
const players = [{ jogador: 'a1', medidas: {} }, { jogador: 'a2', medidas: {} }, victim];

test('the executions leave the potential damage, and only of who made them', () => {
  const { by, read } = potentialDamage(players, { i1: { a1: 7100 } });
  assert.equal(read, 1);
  assert.deepEqual([by.a1.fisico, by.a1.verdadeiro, by.a1.total, by.a1.to.i1], [8000, 900, 8900, 8900]);
  assert.deepEqual([by.a2.magico, by.a2.verdadeiro, by.a2.total], [4000, 1000, 5000]);
});

test('without executions the tooltips stand as read', () => {
  assert.equal(potentialDamage(players).by.a1.total, 16000);
});
