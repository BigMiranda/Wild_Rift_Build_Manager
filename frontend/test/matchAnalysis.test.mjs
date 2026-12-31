// docs/ao-vivo-analise.md: the analysis after a match.
import test from 'node:test';
import assert from 'node:assert/strict';
import { curveOf, dealtOf, eventsOf, finalItems, highlightsOf, momentsOf, nextPart, numberCards, planVersus, purchasesOf, ready, stacksOf, sufferedOf, teamsOf, topsOf } from '../src/matchAnalysis.js';

const byId = new Map([[1, { id: 1, name: 'Coração de Aço', section: 'aprimorado', tabs: [] }], [2, { id: 2, name: 'Colete', section: 'basico', tabs: [] }], [3, { id: 3, name: 'Desespero', section: 'aprimorado', tabs: [] }], [4, { id: 4, name: 'Espinhos', section: 'aprimorado', tabs: [] }]]);
const byName = new Map([...byId.values()].map((i) => [i.name, i]));
const curve = (vs) => vs.map((v, m) => ({ m, v }));

test('as compras vêm do que foi visto na hora; o resto, de quando apareceu', () => {
  const progress = {
    compras: [{ t: 300, oque: 'comprou', itens: [2] }, { t: 700, oque: 'vendeu', itens: [2] }],
    loja: [{ t: 310, campeao: 'Ornn', itens: [2] }],
    quadros: [{ t: 600, nos: [{ campeao: 'Ornn', itens: [2, 1] }], eles: [{ campeao: 'Shen', itens: [3] }] }],
  };
  assert.deepEqual(purchasesOf(progress, 'Ornn', byId).map((x) => [x.t, x.id, x.kind, x.big, x.seen]), [[300, 2, 'comprou', false, false], [600, 1, 'comprou', true, true], [700, 2, 'vendeu', false, false]]);
  assert.deepEqual(purchasesOf(null, 'Ornn', byId), []);
});

test('o plano contra a build: o que saiu, o que ficou e o que entrou no lugar', () => {
  assert.deepEqual(planVersus([1, 3], [1, 4]), { plan: [{ id: 1, done: true }, { id: 3, done: false }], extra: [4], hits: 1 });
  const boots = new Map([[7, { id: 7 }], [8, { id: 8, components: [{ itemId: 7 }] }]]);
  assert.deepEqual(planVersus([7, 8], [8], boots), { plan: [{ id: 8, done: true }], extra: [], hits: 1 }, 'a bota e o aprimoramento dela são um item só');
  assert.deepEqual(planVersus([7], [8], boots), { plan: [{ id: 7, done: true }], extra: [], hits: 1 });
  const real = { eu: 'a1', jogadores: { a1: { itens: [{ nome: 'Espinhos' }, { nome: 'Coração de Aço' }, { nome: 'Colete' }] } } };
  assert.deepEqual(finalItems({ items: [1] }, real, byName, byId), [1, 4], 'a tela final vale; a ordem é a de compra');
  assert.deepEqual(finalItems({ items: [3, 1] }, null, byName, byId), [3, 1]);
});

test('os momentos da curva: melhor deles, virada, subida e pico', () => {
  const m = momentsOf(curve([0, -200, -800, -1500, -300, 900, 2500, 6000, 5000]), true);
  assert.deepEqual(m.map((x) => [x.kind, x.m, x.ours]), [['melhor', 3, false], ['subida', 3, true], ['virada', 5, true], ['salto', 7, true], ['pico', 7, true]]);
  assert.equal(m.find((x) => x.kind === 'subida').to, 7);
  const lost = momentsOf(curve([0, 1200, -100, -2000, -4000]), false);
  assert.deepEqual(lost.map((x) => [x.kind, x.ours]), [['melhor', true], ['subida', false], ['virada', false], ['salto', false], ['pico', false]]);
  assert.deepEqual(momentsOf(curve([0, 100, 50, 80]), true), [], 'partida parelha não tem momento');
  assert.deepEqual(momentsOf(curve([0, 1]), true), []);
});

test('a curva da tela final vale mais que a dos placares abertos', () => {
  const five = (g) => Array.from({ length: 5 }, () => ({ ouro: g }));
  const progress = { quadros: [{ t: 600, nos: five(5000), eles: five(4800) }, { t: 700, nos: five(5000), eles: [{ ouro: 1 }] }] };
  assert.deepEqual(curveOf(progress, null), { source: 'placar', gold: [{ m: 10, v: 1000 }], exp: [] });
  assert.equal(curveOf(progress, { curvas: { ouro: [[0, 0], [30, 1], [90, 3]], exp: [] } }).gold[2].m, 1.5);
  assert.equal(curveOf(null, null).source, null);
});

test('abates e lutas pelos números do topo da tela', () => {
  const e = eventsOf({ pontos: [{ t: 60, kda: [0, 0, 0], abates: [0, 0] }, { t: 300, kda: [1, 0, 0], abates: [1, 0] }, { t: 900, abates: [3, 1] }, { t: 915, kda: [1, 1, 1], abates: [4, 2] }] });
  assert.deepEqual(e.mine, [{ t: 300, k: 1, d: 0, a: 0 }, { t: 915, k: 0, d: 1, a: 1 }]);
  assert.deepEqual(e.fights, [{ t: 900, nos: 3, eles: 2 }]);
});

test('o dano parado e os destaques só com número lido', () => {
  const ally = (n, extra) => ({ campeao: `C${n}`, causou: 10000, ouro: 10000, bruto: 20000, sofreu: 15000, participacao: 40, ...extra });
  const real = { eu: 'a1', jogadores: { a1: ally(1, { bruto: 90000, sofreu: 34000, causou: 40000, ouro: 14000, participacao: 53, por: [{ campeao: 'Shen', valor: 60000 }, { campeao: 'Lux', valor: 30000 }] }), a2: ally(2), a3: ally(3), i1: ally(9) },
    numeros: { itens: [{ nome: 'Desespero', numeros: [3387, 6823], rotulos: [{ tipo: 'dano' }, { tipo: 'cura' }] }], runas: [] } };
  assert.equal(Math.round(sufferedOf(real).share * 100), 62);
  const k = highlightsOf({ real, versus: planVersus([1], [1]), moments: [], events: null });
  assert.deepEqual(k.map((x) => x.k), ['plano.tudo', 'parou', 'bateu', 'frente', 'rendeu', 'participou.mais', 'item.cura']);
  assert.equal(k[2].vars.p, 67);
  assert.deepEqual(highlightsOf({ real: null, versus: null, moments: [], events: null }), []);
  assert.deepEqual(teamsOf(real).ally.map((p) => Math.round(p.barrou)), [62, 25, 25], 'quanto a defesa de cada um segurou');
  assert.equal(Math.round(topsOf(real).barrou), 62);
  assert.equal(ready('dano', real), true);
  assert.equal(ready('dano', null), false);
  assert.equal(nextPart('build', null), 'curva', 'sem a coleta, pula o que ainda não tem número');
  assert.equal(nextPart('build', real), 'numeros');
  assert.equal(nextPart('destaques', real), 'build');
});

test('cada item com o que o jogo contou e a estimativa; o que não tem nenhum dos dois fica de fora', () => {
  const cards = numberCards({ numeros: {
    itens: [{ nome: 'Desespero', numeros: [3387, null], rotulos: [{ rotulo: 'Dano' }, { rotulo: 'Cura' }] }, { nome: 'Colete', numeros: [], rotulos: [] }, { nome: 'Capa', numeros: [], rotulos: [] }],
    runas: [{ nome: 'Demolir', numeros: [4562], rotulos: [] }], estimativas: { Colete: [{ oque: 'armadura', valor: 900 }] } } });
  assert.deepEqual(cards.map((c) => [c.kind, c.nome, c.linhas.length, c.estimativas.length]), [['i', 'Desespero', 1, 0], ['i', 'Colete', 0, 1], ['r', 'Demolir', 1, 0]]);
  assert.deepEqual(numberCards(null), []);
});

test('o dano causado por tipo, só quando as partes somam o total', () => {
  const real = (extra) => ({ eu: 'a1', jogadores: { a1: { causou: 40000, em: [{ campeao: 'Lux', valor: 10000 }, { campeao: 'Shen', valor: 30000 }], ...extra } } });
  assert.deepEqual(dealtOf(real({ tipos: { fisico: 10000, magico: 29000, verdadeiro: 1000 } })).em.map((x) => x.campeao), ['Shen', 'Lux']);
  assert.deepEqual(dealtOf(real({ tipos: null })), { total: 40000, tipos: null, em: [] });
  assert.equal(dealtOf(null), null);
});

test('os acúmulos: o último lido na partida, e o das telas finais quando chega', () => {
  const progress = { acumulos: [{ t: 300, item: 7, valor: 32, certo: true }, { t: 900, item: 7, valor: 109, certo: false }] };
  assert.deepEqual(stacksOf(progress).get(7), { valor: 109, certo: false });
  const real = { eu: 'a1', jogadores: { a1: { itens: [{ nome: 'Coração de Aço', acumulos: 1109 }, { nome: 'Botas', acumulos: null }] } } };
  assert.deepEqual([...stacksOf(progress, real, new Map([['Coração de Aço', { id: 7 }], ['Botas', { id: 8 }]]))], [[7, { valor: 1109, certo: true }]]);
  assert.equal(stacksOf(null).size, 0);
});
