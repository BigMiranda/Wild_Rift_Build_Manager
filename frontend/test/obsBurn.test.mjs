import test from 'node:test';
import assert from 'node:assert/strict';
import { pourTrail } from '../src/components/obs/sparks.js';

const { CHOICES, COVER, HOLD, KINDS, kindFor, makeBurn, paintBurn, soundOf, TAPS, tapSound, TOTAL } = await import('../src/obsBurn.js');
const { NAME_MAX, readScene, SCREENS } = await import('../src/obsScene.js');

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

test('a batidinha do mouse é curta, não estoura e vem mais baixa que a transição', () => {
  const s = tapSound(8000);
  assert.ok(s.length <= 0.6 * 8000 && s.every((v) => Math.abs(v) <= 0.901));
  assert.ok(Math.max(...s.slice(-400).map(Math.abs)) < 0.05);
  // macia: sobe em alguns milissegundos em vez de estalar, e nenhuma sai igual à anterior
  const fine = tapSound(44100);
  const top = (from, to) => Math.max(...fine.slice(from * 44.1, to * 44.1).map(Math.abs));
  assert.ok(top(0, 1) < 0.2 * top(0, 40), `${top(0, 1)} de ${top(0, 40)}`);
  assert.equal(new Set(Array.from({ length: TAPS }, (_, i) => tapSound(8000, i).join())).size, TAPS);
  const scene = readScene({});
  assert.ok(scene.mouse.som && scene.mouse.volume < scene.transicao.volume);
  assert.deepEqual(readScene({ mouse: { som: false, volume: 300 } }).mouse, { som: false, rastro: true, volume: 100 });
});

test('uma transição para cada tela, ou a escolhida; a cena antiga ganha a padrão', () => {
  for (const s of SCREENS) assert.ok(KINDS.includes(kindFor('variar', s)), s);
  assert.equal(kindFor('metal', 'draft'), 'metal');
  assert.deepEqual(readScene({}).transicao, { tipo: 'variar', som: true, volume: 50, nome: '' });
  assert.deepEqual(readScene({ transicao: { tipo: 'x', som: false, volume: 900 } }).transicao, { tipo: 'variar', som: false, volume: 100, nome: '' });
  // o nome no meio do fogo é o que o usuário escreveu, até o tamanho que cabe
  assert.equal(readScene({ transicao: { nome: 'Forja' } }).transicao.nome, 'Forja');
  assert.equal(readScene({ transicao: { nome: 'x'.repeat(80) } }).transicao.nome.length, NAME_MAX);
  assert.ok(CHOICES.includes('nao'));
});

test('o rastro de lava é curto por mais que o mouse corra, e esfria sozinho', () => {
  const g = new Proxy({}, { get: () => () => {}, set: () => true });
  const drops = [];
  const long = () => drops.slice(1).reduce((s, d, i) => s + Math.hypot(d.x - drops[i].x, d.y - drops[i].y), 0);
  for (let i = 0; i < 30; i++) { pourTrail(g, drops, i * 47, (i % 3) * 20, 1 / 60); assert.ok(long() <= 90.001, `${long()}`); }
  assert.ok(long() > 80);
  let hot = true;
  for (let i = 0; i < 30 && hot; i++) hot = pourTrail(g, drops, 29 * 47, 40, 1 / 60);
  assert.equal(hot, false);
});
