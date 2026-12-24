import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

// the module's loader needs the app's api (Vite): only its pure part is read here
const source = readFileSync(new URL('../src/patchNotes.js', import.meta.url), 'utf8')
  .replace(/^import .*$/m, 'const api = { get: async () => [] };');
const { inLang, ranked, touched, verdict } = await import(`data:text/javascript,${encodeURIComponent(source)}`);

const line = (extra) => ({ o: ['x', 'y'], de: '1', para: '2', lado: 'bom', ...extra });
const note = {
  campeoes: [{ nome: 'Fizz', linhas: [line({ nao_medido: true })] }, { nome: 'Diana', linhas: [line()] }, { nome: 'Kayle', linhas: [line(), line({ nao_medido: true })] },
    { nome: 'Milio', linhas: [line()] }],
  itens: [{ nome: 'Ápice', linhas: [line()] }],
  medido: { campeoes: { Fizz: { forca: 3, partes: {} }, Diana: { forca: 0.2, partes: { duelos: 1 } }, Kayle: { forca: 2, partes: {} } } },
};

test('a champion with a change the simulation does not have gets no verdict from the rest', () => {
  assert.equal(verdict(note.campeoes[0], { forca: 3 }), 'out');
  assert.equal(verdict(note.campeoes[1], { forca: -0.6 }), 'down');
  assert.equal(verdict(note.campeoes[1], undefined), null);
  assert.equal(verdict(note.campeoes[1], { forca: -1.5, ruido: 1 }), 'same', 'inside the luck of the fights');
  assert.equal(verdict(note.campeoes[1], { forca: 2.5, ruido: 1 }), 'up');
});

test('who gained the most comes first, what was not measured last', () => {
  assert.deepEqual(ranked(note).map((c) => [c.nome, c.verdict]), [['Kayle', 'part'], ['Diana', 'same'], ['Fizz', 'out'], ['Milio', null]]);
  assert.equal(ranked(note).find((c) => c.nome === 'Fizz').parts, null);
});

test('a champion page says the champion and the items of its build that changed', () => {
  assert.deepEqual(touched(note, 'Diana', ['Ápice', 'Outro']), ['Diana', 'Ápice']);
  assert.deepEqual(touched(note, 'Ornn', ['Outro']), []);
  assert.equal(inLang(['a', 'b'], 'en'), 'b');
  assert.equal(inLang('10 s', 'en'), '10 s');
});
