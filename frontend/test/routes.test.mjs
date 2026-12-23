// docs/reconstrucao.md: the places, and every address of before opening the one that took it.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { LAB_GROUPS, PLACES, makeHash, readAddress } from '../src/routes.js';

const local = (h) => readAddress(h, PLACES.local);
const caixa = (h) => readAddress(h, PLACES.caixa);

test('um endereço novo abre a própria tela, com registro e parâmetros', () => {
  assert.deepEqual(local('#/campeoes/ORNN'), { sup: 'campeoes', sub: 'campeao', id: 'ORNN', params: {}, path: '/campeoes/ORNN' });
  assert.deepEqual(local('#/partidas/12?aba=itens'), { sup: 'partidas', sub: 'partida', id: 12, params: { aba: 'itens' }, path: '/partidas/12' });
  assert.equal(local(makeHash('/build/numeros', { build: 12, vazio: '' })).params.build, '12');
  assert.equal(local('#/build').path, '/build/compras');
  assert.equal(local('').path, '/campeoes/lista');
  assert.equal(local('#/nao/existe').path, '/campeoes/lista');
  assert.equal(local('#/campeoes/campeao').path, '/campeoes/lista', 'a página do campeão precisa do campeão');
});

test('todo endereço de antes da reconstrução abre uma tela que existe, e não a inicial', () => {
  const antes = {
    builds: ['lista', 'sobre'],
    build: ['loja', 'sequencia', 'grafico', 'status', 'comparar-itens', 'comparar-runas', 'runas', 'habilidades', 'guias'],
    relatorios: ['analise', 'campeao', 'efetividade', 'casos-reais', 'estilos', 'vitoria', 'relevancia', 'ouro', 'ranking', 'comparar-builds'],
    simulacoes: ['arena', 'laboratorio', 'partida', 'calculadora', 'descoberta', 'atlas', 'draft'],
    partidas: ['lista', 'relatorios'],
    admin: ['catalogo', 'fichas', 'efetividade', 'campanhas', 'trilhos', 'aprendizado', 'patches', 'recebidos', 'sobre'],
  };
  for (const [sup, subs] of Object.entries(antes)) {
    for (const sub of subs) {
      const r = local(`#/${sup}/${sub}?build=3`);
      assert.notEqual(r.sup, 'campeoes', `${sup}/${sub}`);
      assert.ok(PLACES.local[r.sup].includes(r.sub));
      assert.equal(r.params.build, '3');
    }
  }
  assert.deepEqual(local('#/relatorios/ouro?build=3').params, { ver: 'ouro', build: '3' });
  assert.equal(local('#arena').path, '/arena/luta');
});

test('os endereços da caixa: os antigos e os do app', () => {
  assert.equal(caixa('#/guia/ORNN').path, '/campeoes/ORNN');
  assert.equal(caixa('#/build/KAISA/kaisa-ao_acertar?min=15').path, '/campeoes/KAISA');
  assert.equal(caixa('#/minhas').path, '/build/minhas');
  assert.equal(caixa('#/sobre').path, '/laboratorio/sobre');
  assert.equal(caixa('#/simulacoes/draft').path, '/laboratorio/draft');
  assert.equal(local('#/laboratorio/draft').path, '/partidas/draft');
  assert.equal(caixa('#/partidas/12').path, '/campeoes/lista', 'o site não tem partidas');
});

test('toda tela do Laboratório está num grupo', () => {
  const grouped = new Set(LAB_GROUPS.flatMap(([, subs]) => subs));
  for (const places of Object.values(PLACES)) {
    for (const sub of places.laboratorio) assert.ok(sub === 'inicio' || grouped.has(sub), sub);
  }
});
