import test from 'node:test';
import assert from 'node:assert/strict';

const { buy, moveItem, swapItem } = await import('../src/liveGame.js');

const done = (id, components = []) => ({ id, section: 'aprimorado', tabs: ['Defesa'], components: components.map((itemId) => ({ itemId, quantity: 1 })) });
const items = [
  done(1, [9]), done(2), done(3), done(4),
  { id: 5, section: 'botas', tabs: ['Botas'], components: [] },
  { id: 6, section: 'botas', tabs: ['Botas'], components: [{ itemId: 5, quantity: 1 }] },
  { id: 9, section: 'basico', tabs: ['Defesa'], components: [] },
];
const p = (...ids) => ({ items: ids, components: [9] });

test('a ordem de compra muda: para antes, para depois e para o fim', () => {
  assert.deepEqual(moveItem([1, 2, 3, 4], 3, 0), [4, 1, 2, 3]);
  assert.deepEqual(moveItem([1, 2, 3, 4], 0, 2), [2, 1, 3, 4]);
  assert.deepEqual(moveItem([1, 2, 3, 4], 0, 4), [2, 3, 4, 1]);
  assert.deepEqual(moveItem([1, 2, 3, 4], 1, 1), [1, 2, 3, 4]);
});

test('a bota aprimorada fica no lugar da bota, e o item novo vai para o fim', () => {
  assert.deepEqual(buy(p(1, 5, 2), 6, items).items, [1, 6, 2]);
  assert.deepEqual(buy(p(2, 3), 1, items), { items: [2, 3, 1], components: [] });
  assert.deepEqual(buy(p(2, 3), 2, items).items, [2, 3], 'o mesmo item não entra duas vezes');
});

test('trocar um item: o novo entra no lugar dele', () => {
  assert.deepEqual(swapItem(p(1, 2, 3), 1, 4, items).items, [1, 4, 3]);
  assert.deepEqual(swapItem(p(1, 2, 3), 0, 3, items).items, [3, 2], 'um que ele já tem muda de lugar');
  assert.deepEqual(swapItem(p(1, 2, 3), 2, 1, items).items, [2, 1]);
  assert.deepEqual(swapItem(p(1, 2, 3), 1, 2, items).items, [1, 2, 3]);
  assert.deepEqual(swapItem(p(1, 5, 2), 0, 6, items).items, [6, 2], 'só uma bota');
  assert.deepEqual(swapItem(p(1, 2), 0, 9, items), { items: [1, 2], components: [9, 9] }, 'um componente não ocupa o lugar');
  assert.deepEqual(swapItem(p(1), null, 2, items).items, [1, 2]);
});
