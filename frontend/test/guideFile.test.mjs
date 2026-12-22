// Rodada 38, step 6: a guide as a file (the box's export and import).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { guideFileName, guideFromFile, guideToFile } from '../src/guideFile.js';

test('uma guia vai para o arquivo e volta igual, sem id nem datas', () => {
  const doc = { id: -3, unitCode: 'KSANTE', name: 'Contra magos', nodes: [{ id: 'a', itemId: 12 }], saidas: [{ id: 's1' }],
    createdAt: 'x', updatedAt: 'y', local: true };
  const text = guideToFile(doc);
  assert.doesNotMatch(text, /createdAt|"id": -3|local/);
  assert.deepEqual(guideFromFile(text), { unitCode: 'KSANTE', name: 'Contra magos', nodes: [{ id: 'a', itemId: 12 }], saidas: [{ id: 's1' }] });
  assert.equal(guideFileName(doc), 'guia-ksante-contra-magos.json');
  assert.equal(guideFileName({ unitCode: 'NUNU', name: 'Ção ' }), 'guia-nunu-cao.json');
});

test('um arquivo da caixa antiga também abre', () => {
  const old = JSON.stringify({ formato: 'caixa-guia', codigo: 'ORNN', nome: 'Ornn (minha)', nodes: [], saidas: [] });
  assert.deepEqual(guideFromFile(old), { unitCode: 'ORNN', name: 'Ornn (minha)', nodes: [] });
});

test('o que não é guia diz por quê', () => {
  assert.throws(() => guideFromFile('{'), /não é um JSON/);
  assert.throws(() => guideFromFile('{"nodes": []}'), /falta o campeão/);
  assert.throws(() => guideFromFile('[1]'), /falta o campeão/);
});
