import test from 'node:test';
import assert from 'node:assert/strict';

const { isWriting, lastChanged, newHistory, record, travel, undoKey } = await import('../src/undoKeys.js');

test('desfazer e refazer passo a passo; uma mudança nova apaga o refazer', () => {
  let h = newHistory({ v: 0 });
  h = record(h, { v: 1 }, 1000);
  h = record(h, { v: 2 }, 3000);
  h = travel(h, true);
  assert.equal(h.now.v, 1);
  h = travel(travel(h, true), true);
  assert.equal(h.now.v, 0, 'no começo não volta mais');
  h = travel(h, false);
  assert.equal(h.now.v, 1);
  h = record(h, { v: 9 }, 3100);
  assert.deepEqual([h.now.v, h.future.length, h.past.length], [9, 0, 2]);
});

test('mudanças em sequência rápida (controle deslizante) são um passo só, e a que não muda nada não conta', () => {
  let h = newHistory({ v: 0 });
  for (let i = 1; i <= 20; i++) h = record(h, { v: i }, 1000 + i * 50);
  assert.equal(h.past.length, 1);
  assert.equal(travel(h, true).now.v, 0);
  assert.equal(record(h, { v: 20 }, 9000), h);
  h = record(h, { v: 21 }, 9000);
  assert.equal(travel(h, true).now.v, 20);
});

test('as teclas, o texto sendo escrito e quem mudou por último', () => {
  const k = (key, more) => undoKey({ key, ctrlKey: true, ...more });
  assert.deepEqual([k('z'), k('Z', { shiftKey: true }), k('y'), k('x'), undoKey({ key: 'z' })], ['undo', 'redo', 'redo', null, null]);
  assert.equal(isWriting({ tagName: 'INPUT', type: 'text' }), true);
  assert.equal(isWriting({ tagName: 'INPUT', type: 'range' }), false);
  assert.equal(isWriting({ tagName: 'TEXTAREA' }), true);
  const f = () => {};
  const list = [{ undo: f, at: 5, n: 'partida' }, { undo: f, at: 9, n: 'cena' }, { undo: null, at: 20, n: 'nada' }];
  assert.equal(lastChanged(list, 'undo').n, 'cena');
  assert.equal(lastChanged(list, 'redo'), null);
});
