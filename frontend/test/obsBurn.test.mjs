import test from 'node:test';
import assert from 'node:assert/strict';

const { CHOICES, COVER, HOLD, KINDS, kindFor, makeBurn, paintBurn, soundOf, TOTAL } = await import('../src/obsBurn.js');
const { readScene, SCREENS } = await import('../src/obsScene.js');

const alphas = (burn, t) => { const d = new Uint8ClampedArray(burn.w * burn.h * 4); paintBurn(burn, t, d); return d.filter((_, i) => i % 4 === 3); };
const share = (a, ok) => a.filter(ok).length / a.length;

test('a troca acontece escondida: tudo opaco enquanto está coberto, nada antes nem depois', () => {
  for (const kind of KINDS) for (const [w, h] of [[96, 54], [54, 96]]) {
    const b = makeBurn(kind, w, h);
    for (const t of [COVER, COVER + 0.01, COVER + HOLD / 2, COVER + HOLD]) assert.equal(share(alphas(b, t), (v) => v === 255), 1, `${kind} ${t}`);
    for (const t of [0, TOTAL, TOTAL + 1]) assert.equal(share(alphas(b, t), (v) => v === 0), 1, `${kind} ${t}`);
    // sem salto nas pontas: quase tudo já coberto pouco antes, quase nada pouco antes do fim
    assert.ok(share(alphas(b, COVER - 0.02), (v) => v === 255) > 0.95, kind);
    assert.ok(share(alphas(b, 0.04), (v) => v > 200) < 0.05, kind);
    assert.ok(share(alphas(b, TOTAL - 0.04), (v) => v > 200) < 0.05, kind);
  }
});

test('o som nunca estoura, começa e termina em silêncio e sai sempre igual', () => {
  for (const kind of KINDS) {
    const s = soundOf(kind, 8000);
    assert.ok(s.every((v) => Number.isFinite(v) && Math.abs(v) <= 0.901), kind);
    assert.ok(Math.abs(s[s.length - 1]) < 0.001, kind);
    assert.deepEqual(soundOf(kind, 8000), s);
  }
});

test('uma transição para cada tela, ou a escolhida; a cena antiga ganha a padrão', () => {
  for (const s of SCREENS) assert.ok(KINDS.includes(kindFor('variar', s)), s);
  assert.equal(kindFor('metal', 'draft'), 'metal');
  assert.deepEqual(readScene({}).transicao, { tipo: 'variar', som: true, volume: 50 });
  assert.deepEqual(readScene({ transicao: { tipo: 'x', som: false, volume: 900 } }).transicao, { tipo: 'variar', som: false, volume: 100 });
  assert.ok(CHOICES.includes('nao'));
});
