import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { computeText, levelText, levelValue } from '../src/abilityMath.js';

const cases = JSON.parse(readFileSync(new URL('./texto-por-nivel.json', import.meta.url), 'utf8'));

test('the text at a level is the backend\'s', () => {
  for (const c of cases) {
    const known = c.por_nivel.filter((e) => e.nv15 != null);   // the backend leaves the others as the game shows them
    for (const [level, text] of Object.entries(c.niveis)) assert.equal(levelText(c.texto, known, Number(level)).text, text, `${c.onde}, nível ${level}`);
  }
});

test('every entry shows in the recomputed text, known or marked as level 1 only', () => {
  const stats = { total: {}, base: {} };
  for (const c of cases) {
    const marks = levelText(c.texto, c.por_nivel, 15).marks.length;
    const parts = computeText(c.texto, null, 1, stats, c.por_nivel, 15);
    assert.ok(marks >= c.por_nivel.length, c.onde);
    assert.ok(!/[~§]/.test(parts.map((p) => (typeof p === 'string' ? p : p.rest)).join('')), `${c.onde}: sobrou marca`);
  }
});

test('Mordekaiser goes from 3% to 12%, in steps', () => {
  const p = cases.find((c) => c.onde === 'Mordekaiser · P');
  const at = (level) => computeText(p.texto, null, 1, { total: {}, base: {} }, p.por_nivel, level)
    .find((x) => x.level && x.level.first === 3 && x.level.last === 12).value;
  assert.deepEqual([1, 4, 5, 9, 13, 15].map(at), [3, 3, 6, 9, 12, 12]);
  assert.equal(levelValue(5, 10, null, 8), 7.5);
});

test('a number that goes by the level does not follow the rank table', () => {
  const parts = computeText('Causa 10 de Dano Mágico (10 ({nível}) + 50%{PdH}).', { 'Dano base': [10, 40] }, 2,
    { total: { 'Ability Power': 100 }, base: {} }, [{ trecho: '10 ({nível})', nv15: 24 }], 8);
  const v = parts.find((x) => x.formula);
  assert.equal(v.value, 17 + 50);
});

test('without a level the text is the game\'s', () => {
  for (const c of cases) assert.deepEqual(computeText(c.texto, null, 1, null, c.por_nivel, null), [c.texto]);
});
