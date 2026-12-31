import test from 'node:test';
import assert from 'node:assert/strict';
import { asPlan, asQuestions, forDraft, joinVariations, likeness, marked, newVariation, planGuide, possibleSigns, trueSigns } from '../src/planVariations.js';
import { draftAnswers } from '../src/guideShape.js';

const KNOWN = {
  Darius: { championClass: 'Lutador', damage: 'fisico', mechanics: ['cura'] }, Garen: { championClass: 'Lutador', damage: 'fisico', mechanics: [] },
  Ahri: { championClass: 'Mago', damage: 'magico', mechanics: [] }, Jinx: { championClass: 'Atirador', damage: 'fisico', mechanics: [] },
  Soraka: { championClass: 'Controlador', damage: 'magico', mechanics: ['cura'] }, Zed: { championClass: 'Assassino', damage: 'fisico', mechanics: [] },
  Vex: { championClass: 'Mago', damage: 'magico', mechanics: [] }, Lulu: { championClass: 'Controlador', damage: 'magico', mechanics: ['escudos'] },
  Teemo: { championClass: 'Mago', damage: 'magico', mechanics: [] },
};
const enemy = (n) => ({ champion: n, subclasses: [], items: [], ...KNOWN[n] });
/** As respostas de um draft, como o servidor as dá. */
const ask = (signs, adversario, inimigos) => draftAnswers(asQuestions(signs), { campeao: 'Ornn', adversario, inimigos }, enemy, {});
const FIRST = ['Darius', 'Zed', 'Ahri', 'Jinx', 'Soraka'];
const signsOf = (opponent, enemies) => { const p = possibleSigns({ opponent, enemies }); return trueSigns(p, ask(p, opponent, enemies)); };
const written = (contra = {}) => newVariation('Contra Darius', { items: [1, 2, 3] }, { em: '2026-12-30', venceu: false, sinais: marked(signsOf('Darius', FIRST)), ...contra });
const answersFor = (list, opponent, enemies) => ask(list.flatMap((x) => x.contra.sinais), opponent, enemies);

test('os sinais de um draft: o adversário, a classe dele e o que o time tem, cada assunto uma vez', () => {
  const ids = signsOf('Darius', FIRST).map((s) => s.id);
  assert.deepEqual(ids, ['adversario_campeao|Darius|1', 'adversario_rota|Lutador|1', 'inimigos_mecanica|cura|2',
    'inimigos_campeao|Zed|1', 'inimigos_campeao|Ahri|1', 'inimigos_campeao|Jinx|1', 'inimigos_campeao|Soraka|1']);
  assert.deepEqual(marked(signsOf('Darius', FIRST)).map((s) => s.type), ['adversario_campeao', 'adversario_rota', 'inimigos_mecanica'], 'os outros campeões começam desmarcados');
  assert.deepEqual(signsOf('Teemo', ['Teemo', 'Ahri', 'Vex', 'Soraka', 'Jinx']).filter((s) => s.type === 'inimigos_dano').map((s) => s.count), [4], 'só a contagem maior');
});

test('volta com o mesmo adversário, ou com metade dos sinais; nunca num draft que não parece', () => {
  const x = written();
  const fits = (o, e) => likeness(x, answersFor([x], o, e)).fits;
  assert.ok(fits('Darius', ['Darius']), 'o adversário sozinho basta');
  assert.ok(fits('Garen', ['Garen', 'Darius', 'Soraka', 'Zed', 'Ahri']), 'outro lutador e a mesma cura');
  assert.ok(!fits('Garen', ['Garen', 'Lulu', 'Zed', 'Ahri', 'Jinx']), 'só a classe é um de três');
  assert.ok(!fits('Teemo', ['Teemo', 'Lulu', 'Zed', 'Ahri', 'Jinx']));
  assert.ok(!likeness(x, {}).fits, 'draft vazio não lembra nada');
  assert.ok(!likeness({ ...x, contra: { ...x.contra, sinais: [] } }, {}).fits, 'sem sinal marcado, nunca');
});

test('a ordem: o mesmo adversário, depois os mais parecidos, depois a mais nova; sem itens não aparece', () => {
  const same = written();
  const older = written({ em: '2026-11-01', sinais: same.contra.sinais.slice(1) });
  const newer = written({ em: '2026-12-01', sinais: same.contra.sinais.slice(1) });
  const empty = { ...written(), nodes: [] };
  const list = [older, empty, newer, { id: 'solta', nome: 'solta', nodes: same.nodes }, same];
  assert.deepEqual(forDraft(list, answersFor([same], 'Darius', FIRST)).map((r) => r.x), [same, newer, older]);
});

test('guardar: troca as mostradas, tira as apagadas, e não toca no resto', () => {
  const [a, b, c] = ['a', 'b', 'c'].map((id) => ({ id, nome: id }));
  assert.deepEqual(joinVariations([a, b, c], [{ ...b, nome: 'B' }], ['c']).map((x) => x.nome), ['a', 'B']);
  assert.deepEqual(joinVariations(undefined, [a], []), [a]);
});

test('usar como plano: as runas do plano ficam quando a variação não tem as suas', () => {
  const page = (keystone) => ({ id: `r-${keystone}`, kind: 'decisao', decision: 'runas', runePage: { keystone } });
  const plan = [page('Aftershock'), { id: 'i', kind: 'decisao', itemId: 9 }];
  const kept = asPlan(plan, written());
  assert.deepEqual(kept.map((n) => n.itemId ?? n.runePage.keystone), ['Aftershock', 1, 2, 3]);
  const own = newVariation('x', { items: [1], page: { keystone: 'Conqueror' } }, {});
  assert.deepEqual(asPlan(plan, own).map((n) => n.itemId ?? n.runePage.keystone), ['Conqueror', 1]);
  assert.notEqual(asPlan(plan, own)[1].id, own.nodes[1].id, 'os passos do plano são cópias');
});

test('a guia dos planos é a do usuário, nunca a da IA', () => {
  assert.equal(planGuide([{ id: 1, name: 'Meus planos', origem: 'ia' }, { id: 2, name: 'Meus planos' }]).id, 2);
  assert.equal(planGuide(undefined), null);
});
