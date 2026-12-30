import test from 'node:test';
import assert from 'node:assert/strict';

const { chosen, favorites, insights, lastCollection, usualChampion } = await import('../src/myMatches.js');
const { readScene } = await import('../src/obsScene.js');
const { t } = await import('../src/i18n.js');
const { numberLines } = await import('../src/components/obs/numberLines.js');

const row = (id, extra = {}) => ({
  id, data: `2026-12-${String(id).padStart(2, '0')}T20:00`, coleta: '2026-12-01T10:00:00', campeao: 'Ornn', venceu: true, minutos: 20,
  itens: [1, 2], bota: 9, runa: 'Aperto', acumulos: {}, sofrido: 30000, evitado: 50000, participacao: 50, inimigos: ['Darius'], ...extra,
});
const many = (n, make = () => ({})) => Array.from({ length: n }, (_, i) => row(i + 1, make(i)));
const by = (list, k) => list.find((x) => x.k === k);
const TODAS = { quais: 'todas', campeao: null, fora: [] };

test('itens favoritos: os que mais partidas tiveram, só as últimas do campeão', () => {
  const rows = [...many(40, () => ({ itens: [7] })), ...many(30, (i) => ({ itens: i < 20 ? [1, 2, 3] : [1, 4], bota: i < 16 ? 9 : 8 })), ...many(3, () => ({ campeao: 'Shen', itens: [5] }))];
  assert.equal(usualChampion(rows), 'Ornn');
  assert.deepEqual(favorites(rows, null), { champion: 'Ornn', matches: 30, items: [1, 2, 3], boots: 9 });
  assert.deepEqual(favorites(rows, null, 5).items, [1, 2, 3, 4], 'o item que ele largou não volta');
  assert.deepEqual(favorites(rows, null, 3, (id) => (id === 1 || id === 2 ? ['g'] : [])).items, [1, 3, 4], 'dois que a loja não deixa juntos');
  assert.deepEqual(favorites(rows, 'Shen').items, [5]);
  assert.equal(favorites(rows, 'Jinx'), null);
  assert.equal(favorites([], null), null);
});

test('a última coleta junta as contas coletadas em seguida, e só elas', () => {
  const rows = [row(1), row(2, { coleta: '2026-12-27T15:56:00' }), row(3, { coleta: '2026-12-27T17:20:00' }), row(4, { coleta: null })];
  assert.deepEqual(lastCollection(rows).map((r) => r.id), [2, 3]);
  assert.deepEqual(lastCollection([]), []);
  assert.deepEqual(chosen(rows, { quais: 'coleta', campeao: 'todos' }).rows.length, 2);
});

test('as frases contam o que aconteceu, de Ornn ou de todos', () => {
  const rows = [...many(12, (i) => ({ venceu: i % 3 !== 0 })), ...many(6, () => ({ campeao: 'Shen', venceu: false }))];
  const ornn = insights(rows, { ...TODAS, campeao: 'Ornn' });
  assert.deepEqual(by(ornn, 'saldo'), { k: 'saldo', champion: 'Ornn', n: 12, v: 8, d: 4, pct: 67 });
  assert.deepEqual(by(ornn, 'item').lista, [{ item: 1, valor: 100 }, { item: 2, valor: 100 }]);
  assert.deepEqual(by(ornn, 'itensVitoria').lista[0], { item: 1, valor: 67 });
  assert.deepEqual([by(insights(rows, { ...TODAS, campeao: 'todos' }), 'saldo').n, by(insights(rows, { ...TODAS, campeao: 'todos' }), 'saldo').champion], [18, null]);
  assert.deepEqual(insights(rows.slice(0, 4), TODAS), [], 'poucas partidas não dizem nada');
});

test('um item só é elogiado quando a sorte sozinha raramente faria aquilo', () => {
  const luck = many(24, (i) => ({ itens: i % 2 ? [1] : [2], venceu: i % 4 < 2 || i === 2 }));
  assert.equal(by(insights(luck, TODAS), 'itemBom'), undefined);
  const real = many(40, (i) => ({ itens: i % 2 ? [1] : [2], venceu: i % 2 === 1 || i % 8 === 0 }));
  assert.deepEqual([by(insights(real, TODAS), 'itemBom').item, by(insights(real, TODAS), 'itemBom').sem], [1, 25]);
});

test('uma leitura errada não vira recorde', () => {
  const rows = many(10, (i) => ({ sofrido: i === 4 ? 900000 : 30000 + i }));
  assert.equal(by(insights(rows, TODAS), 'sofrido').max, 30009);
});

test('a frase escrita inteira, e a desligada continua na lista do editor', () => {
  const lines = numberLines(many(10, (i) => ({ acumulos: { 1: 700 + i } })), { ...TODAS, fora: ['duracao'] }, new Map([[1, { name: 'Coração de Aço' }]]));
  assert.ok(lines.length >= 8);
  for (const x of lines) assert.ok(!/[{}]|undefined|my\./.test(x.text), x.text);
  assert.equal(lines.find((x) => x.k === 'duracao').off, true);
  assert.equal(lines[0].text, t('my.saldo', { quem: 'Ornn', pct: 100, n: 10, v: 10, d: 0 }));
});

test('a cena guardada antes não fala das partidas até ligar, e mostra 3 favoritos', () => {
  const s = readScene({ letreiro: { frases: ['oi'] }, fora: { conta: 'smurf' } });
  assert.deepEqual(s.letreiro.numeros, { on: false, quais: 'todas', campeao: null, fora: [] });
  assert.deepEqual(s.fora, { conta: 'smurf', favoritos: 'tres', campeao: null });
  assert.deepEqual(readScene(s), s);
});

test('o que o jogo contou por item: média por partida, sem leitura absurda e só com partidas bastantes', () => {
  const rows = many(12, (i) => ({ contou: { 1: { dano: i === 3 ? 90000 : 1000 + i }, 2: { dano: 2000, mitigado: 500 }, ...(i < 4 ? { 7: { dano: 9000 } } : {}) } }));
  const out = insights(rows, TODAS);
  assert.deepEqual(by(out, 'contouDano').lista, [{ item: 2, valor: 2000 }, { item: 1, valor: 1006 }]);
  assert.deepEqual([by(out, 'recordeItem').item, by(out, 'recordeItem').max], [2, 2000]);
  assert.deepEqual(by(out, 'contouBloqueado').lista, [{ item: 2, valor: 500 }]);
  assert.equal(by(out, 'contouCura'), undefined);
  const lost = many(12, (i) => ({ contou: { 1: { anticura: i < 6 ? 300 : null }, 2: { anticura: i < 11 ? 200 : null } } }));
  assert.deepEqual(by(insights(lost, TODAS), 'contouAnticura').lista, [{ item: 2, valor: 200 }], 'número perdido em muitas partidas não entra');
});

test('compro mais contra um tipo de dano só quando passa da sorte', () => {
  const rows = many(40, (i) => ({ golpes: i % 2 ? 'magica' : 'fisica', itens: i % 2 ? [1, 5] : [1, 6], bota: 9 }));
  const out = insights(rows, TODAS);
  assert.deepEqual(by(out, 'contraMagica').lista, [{ item: 5, valor: 100 }]);
  assert.deepEqual(by(out, 'contraFisica').lista, [{ item: 6, valor: 100 }]);
  assert.equal(by(insights(rows.map((r) => ({ ...r, itens: [1] })), TODAS), 'contraMagica'), undefined);
});

test('itens, campeões e runas viram figuras, com a frase inteira guardada em palavras', () => {
  const lines = numberLines(many(12, () => ({ contou: { 1: { dano: 1500 } } })), TODAS, new Map([[1, { name: 'Coração de Aço' }], [2, { name: 'Desespero Eterno' }], [9, { name: 'Bota' }]]));
  const top = by(lines, 'item');
  assert.deepEqual(top.parts.filter((p) => p.item).map((p) => p.item), [1, 2]);
  assert.match(top.text, /Coração de Aço 100%, Desespero Eterno 100%/);
  assert.ok(!top.parts.some((p) => typeof p === 'string' && /Coração/.test(p)));
  assert.equal(by(lines, 'presa').parts.find((p) => p.campeao).campeao, 'Darius');
  assert.equal(by(lines, 'runa').parts.find((p) => p.runa).runa, 'Aperto');
  assert.ok(lines.every((x) => !x.text.includes('\u0001')));
});
