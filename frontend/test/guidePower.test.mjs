// Rodada 39, part 5: the power timing in the guide's conditions: their words, their explanation and who gains with time.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { whoScales } from '../src/guideShape.js';
import { SUBJECTS, subjectOf } from '../src/guideTree.js';
import { fullText, MANY, POWER_MARKS, POWER_PEAKS, POWER_SHAPES, wayText, WHO_SCALES } from '../src/guideWords.js';
import { explain, explainCond, fits, hasExamples, powerText, reasons } from '../src/conditionHelp.js';

const late = { campeao: 'A', classe: 'Mago', poder: { forma: 'fim', keys: ['fim', 'acumulos', 'pico_4'], tendencia: 1.1, picoNivel: 14, picoItens: 4, confianca: 'media' } };
const blind = { campeao: 'B', classe: 'Mago', poder: { forma: null, keys: ['acumulos'], tendencia: null, picoNivel: null, picoItens: null, ressalva: 'a ficha não joga os acúmulos' } };

test('every value of the power timing has its words and its text', () => {
  for (const v of [...POWER_SHAPES, ...POWER_MARKS, ...POWER_PEAKS]) {
    const e = explain('adversario_poder', v, null);
    assert.ok(e.title && !e.title.startsWith('g.'), v);
    assert.ok(e.text && !e.text.startsWith('gh.'), v);
    for (const type of ['adversario_poder', 'inimigos_poder', 'aliados_poder', 'meu_poder']) {
      for (const say of [wayText, fullText]) assert.ok(!/undefined|g\.|_/.test(say({ type, value: v })), `${type} ${v}: ${say({ type, value: v })}`);
    }
  }
  for (const v of WHO_SCALES) assert.ok(!/g\.|undefined/.test(wayText({ type: 'se_demorar', value: v })));
  assert.match(wayText({ type: 'meu_pico', number: 13, count: 4 }), /13.*4/);
  assert.equal(explainCond({ type: 'meu_pico', number: 13, count: 4 }, null).length, 1);
});

test('each new condition has its subject, and takes several values', () => {
  assert.deepEqual(SUBJECTS.poder, ['meu_poder', 'se_demorar']);
  assert.equal(subjectOf({ type: 'adversario_poder' }), 'adversario');
  assert.equal(subjectOf({ type: 'inimigos_poder' }), 'inimigos');
  assert.equal(subjectOf({ type: 'aliados_poder' }), 'aliados');
  assert.equal(subjectOf({ type: 'meu_pico' }), 'momento');
  assert.ok(MANY.test('meu_poder'));
});

test('the examples: who fits, and the measured peak or the caveat as the reason', () => {
  assert.ok(fits({ type: 'meu_poder', value: 'fim,cedo' }, late, {}));
  assert.ok(!fits({ type: 'adversario_poder', value: 'fim' }, blind, {}));
  assert.ok(fits({ type: 'inimigos_poder', value: 'acumulos', count: 3 }, blind, {}));
  assert.ok(!hasExamples({ type: 'se_demorar', value: 'nos' }));
  assert.match(reasons({ type: 'adversario_poder', value: 'fim' }, late)[0].text, /14.*4/);
  assert.equal(reasons({ type: 'inimigos_poder', value: 'acumulos' }, blind).at(-1).text, blind.poder.ressalva);
  assert.equal(powerText(null), null);
});

test('who gains with time needs three measured champions per side', () => {
  const side = (...v) => v.map((x) => ({ late: x }));
  assert.equal(whoScales({ enemies: side(0, 0, 0), allies: side(1, 1) }), null);
  assert.equal(whoScales({ enemies: side(0, 0, 0), allies: side(1, 1), me: { late: 1 } }), 'nos');
  assert.equal(whoScales({ enemies: side(1, 1, 1), allies: side(0, 0, null, 0) }), 'eles');
  assert.equal(whoScales({ enemies: side(0.1, 0, 0), allies: side(0, 0, 0) }), 'parelho');
});
