// docs/reconstrucao.md: the champion's page. The build for the enemies chosen, and the damage that gets through.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { adaptPath, enemiesOf, holds, myMatches, search, through, withItems } from '../src/championPage.js';

const rules = [{ chave: 'magico', aPartirDe: 3 }, { chave: 'cura', aPartirDe: 3 }];
const path = {
  itens: [{ id: 1, nucleo: true }, { id: 2, bota: true }, { id: 3 }],
  muda: [
    { regra: 'magico', trocas: [{ sai: 2, entra: 20 }, { sai: 3, entra: 30 }], jaTem: [] },
    { regra: 'cura', trocas: [{ sai: 3, entra: 40 }], jaTem: [] },
  ],
};
const mage = { dano: 'magico', tem: ['cura'], classe: 'Mago' };
const adc = { dano: 'fisico', tem: [], classe: 'Atirador' };

test('a build só muda a partir do número de inimigos da regra', () => {
  assert.deepEqual(adaptPath(path, rules, [mage, mage, adc]).items.map((i) => i.id), [1, 2, 3]);
  const r = adaptPath(path, rules, [mage, mage, mage, adc, adc]);
  assert.deepEqual(r.items.map((i) => i.id), [1, 20, 30]);
  assert.equal(r.items[1].from, 2);
  assert.equal(r.items[1].bota, true, 'uma bota entra no lugar de uma bota');
  assert.deepEqual(r.active.map((a) => [a.rule, a.swaps.length]), [['magico', 2], ['cura', 0]], 'o lugar já trocado não troca de novo');
  assert.deepEqual(path.itens.map((i) => i.id), [1, 2, 3], 'o caminho não muda');
  assert.deepEqual(withItems({ name: 'x', steps: [] }, r.items).steps.map((s) => s.itemId), [1, 20, 30]);
});

test('uma regra que a tela não conhece não muda nada', () => {
  const p = { ...path, muda: [{ regra: 'nova', trocas: [{ sai: 1, entra: 9 }] }] };
  assert.deepEqual(adaptPath(p, [{ chave: 'nova', aPartirDe: 1 }], [mage]).items.map((i) => i.id), [1, 2, 3]);
});

test('o que passa: penetração em % antes da fixa, como na luta', () => {
  const me = { 'Max Health': 3000, Armor: 100, 'Magic Resistance': 50 };
  assert.equal(through({}, me, 'fisico'), 0.5);
  assert.equal(through({ '% Armor Penetration': 40, 'Armor Penetration': 10 }, me, 'fisico'), 100 / 150);
  assert.equal(through({ 'Magic Penetration': 200 }, me, 'magico'), 1, 'a penetração não deixa a resistência negativa');
  assert.equal(through({}, me, 'misto'), (0.5 + 100 / 150) / 2);
  assert.equal(holds({}, me, 'fisico'), 6000);
});

test('as minhas partidas do campeão, a mais nova primeiro, e o time inimigo de qualquer lado', () => {
  const m = (id, champ, resultado, data) => ({ id, meu_campeao: champ, resultado, data_hora: data, meu_lado: 'a', campeoes: { a1: champ, i1: 'X', i2: 'Y' } });
  const r = myMatches([m(1, 'Ornn', 'vitoria', '2026-01-01'), m(2, 'Ornn', 'derrota', '2026-02-01'), m(3, 'Zed', 'vitoria', '2026-03-01'),
    { ...m(4, 'Ornn', 'vitoria', '2026-04-01'), colega: 1 }], 'Ornn'); // a de um colega não é minha
  assert.deepEqual([r.all, r.wins, r.losses, r.last.map((x) => x.id)], [2, 1, 1, [2, 1]]);
  assert.deepEqual(enemiesOf(r.last[0]), ['X', 'Y']);
  assert.deepEqual(enemiesOf({ ...r.last[0], meu_lado: 'i' }), ['Ornn']);
});

test('a busca ignora acento e apóstrofo, e quem começa pelo texto vem antes', () => {
  const list = [{ nome: "Bel'Veth", rotas: ['Selva'] }, { nome: 'Velkoz', rotas: ['Meio'] }, { nome: "K'Sante", rotas: ['Barão'] }];
  assert.deepEqual(search(list, 'vel', null).map((c) => c.nome), ['Velkoz']);
  assert.deepEqual(search(list, 'ksan', null).map((c) => c.nome), ["K'Sante"]);
  assert.deepEqual(search(list, 've', null).map((c) => c.nome), ['Velkoz', "Bel'Veth"]);
  assert.deepEqual(search(list, '', 'Selva').map((c) => c.nome), ["Bel'Veth"]);
});
