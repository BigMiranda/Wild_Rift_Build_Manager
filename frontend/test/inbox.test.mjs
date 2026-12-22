// Rodada 39: what goes from the box to the site's inbox, and how its answers are read (the network is never called here).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { buildsCalled, guideData, MAX_MESSAGE, message, sendToInbox } from '../src/inbox.js';

const guide = {
  id: -4, publico: true, updatedAt: 'x', nota_usuario: 4, unitCode: 'ornn', name: 'G',
  nodes: [{ id: 'a', decision: 'item', itemId: 1 }, { id: 'b', kind: 'condicao', cond: { type: 'ouro', value: 'frente' }, then: [{ id: 'c', decision: 'build', buildId: -9 }], otherwise: [] }],
};

test('a guide goes with nothing of this browser, and the builds it calls go as items', () => {
  assert.deepEqual(buildsCalled(guide.nodes), [-9]);
  const g = guideData(guide, new Map([[-9, [{ itemId: 2 }, { kind: 'moment', atMinute: 9 }, { itemId: 3 }, { itemId: 2, kind: 'sell' }]]]));
  assert.deepEqual(Object.keys(g).sort(), ['formato', 'name', 'nodes', 'unitCode', 'versao']);
  assert.deepEqual(g.nodes[1].then.map((n) => [n.decision, n.itemId]), [['item', 2], ['item', 3]]);
  assert.ok(!JSON.stringify(g).includes('buildId'));
});

test('the message keeps the script limits', () => {
  const m = message({ kind: 'guia', title: 'x'.repeat(200), text: ' oi ', data: { a: 1 } });
  assert.deepEqual([m.acao, m.tipo, m.titulo.length, m.mensagem, m.site], ['enviar', 'guia', 120, 'oi', '']);
  assert.throws(() => message({ kind: 'denuncia', text: 'x'.repeat(MAX_MESSAGE + 1) }), /tamanho/);
  assert.throws(() => message({ kind: 'guia', data: { a: 'x'.repeat(200000) } }), /tamanho/);
});

test('the answer: ok gives the number, an error its name, no answer is the network', async () => {
  let asked;
  const fake = (r) => async (url, o) => { asked = o; return { json: async () => r }; };
  assert.equal(await sendToInbox({ a: 1 }, fake({ ok: true, id: 'i1' })), 'i1');
  assert.equal(asked.headers['Content-Type'], 'text/plain;charset=utf-8');
  assert.equal(asked.credentials, 'omit');
  await assert.rejects(sendToInbox({}, fake({ ok: false, erro: 'limite' })), /limite/);
  await assert.rejects(sendToInbox({}, async () => { throw new TypeError('x'); }), /rede/);
});
