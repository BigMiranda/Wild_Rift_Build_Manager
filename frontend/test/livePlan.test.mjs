import test from 'node:test';
import assert from 'node:assert/strict';

globalThis.localStorage ??= { getItem: () => null, setItem: () => {} };
const { emptyGame, addEvent, likelyLane, setClock } = await import('../src/liveGame.js');
const { addIf, buysOf, dropWay, factsOf, keepPlan, likelyNodes, loadoutNow, meIn, planAgainst, planNodes, putItem, readPlan, reduceBy, sameNodes, shapeOf, swapItem, treeSize, watchedItems, waysOf, withLoadout } = await import('../src/livePlan.js');
const { insertAt, newCondition, newStep, updateNode } = await import('../src/guideTree.js');

// o exemplo do usuário: Ornn contra Mordekaiser, Aperto e Rookern por padrão
const ROOKERN = 1, VAZIO = 2, ABISSAL = 3, CORACAO = 4, LIANDRY = 5, NATUREZA = 6, AMARANTO = 7, BOTAS = 8;
const items = [ROOKERN, VAZIO, ABISSAL, CORACAO, LIANDRY, NATUREZA, AMARANTO].map((id) => ({ id, name: `i${id}`, cost: 2800, section: 'aprimorado', tabs: [], components: [] }))
  .concat({ id: BOTAS, name: 'botas', cost: 1000, section: 'aprimorado', tabs: ['Botas'], components: [] });
const byId = new Map(items.map((i) => [i.id, i]));
const page = { keystone: 'Aperto dos Mortos-Vivos', primaryRunes: ['a', 'b', 'c'], secondaryRune: 'd' };

function match(nodes = null) {
  const g = emptyGame();
  Object.assign(g.blue.players[0], { champion: 'Ornn', lane: 'Barão' });
  Object.assign(g.blue.players[1], { champion: 'Pantheon', lane: 'Selva' });
  Object.assign(g.red.players[2], { champion: 'Mordekaiser', lane: 'Barão' });
  Object.assign(g.red.players[3], { champion: 'Orianna', lane: 'Meio' });
  g.plan = { me: 0, nodes: nodes ?? [], choice: {} };
  return g;
}
/** rookern > coração > ...; à frente: vazio > abissal; Liandry: natureza > amaranto. */
function plan() {
  let nodes = [newStep(null, 'runas', { runePage: page }), newStep(ROOKERN), newStep(CORACAO)];
  let r = addIf(nodes, null, 2, { type: 'ouro', value: 'frente' });
  const ahead = r.id;
  nodes = updateNode(r.nodes, ahead, (n) => ({ ...n, then: [newStep(VAZIO), newStep(ABISSAL)] }));
  r = addIf(nodes, null, 2, { type: 'item_adversario', itemId: LIANDRY });
  nodes = updateNode(r.nodes, r.id, (n) => ({ ...n, then: [newStep(NATUREZA), newStep(AMARANTO)] }));
  return { nodes, fork: r.fork, ahead, liandry: r.id };
}
const read = (g, p) => readPlan(p.nodes, factsOf(g, null, byId), g.plan.choice);
const order = (r) => r.items.map((x) => x.itemId);
const buy = (g, side, player, item) => addEvent(g, { kind: 'compra', side, player, item }, items);

test('o padrão vale enquanto nada diz o contrário, e a decisão aparece adiante', () => {
  const p = plan();
  const r = read(match(p.nodes), p);
  assert.deepEqual(order(r), [ROOKERN, CORACAO]);
  assert.equal(r.next.itemId, ROOKERN);
  assert.equal(r.decision.now, false);
  assert.equal(r.decision.why, 'padrao');
  assert.deepEqual(r.decision.ways.map((w) => buysOf(w)), [[VAZIO, ABISSAL], [NATUREZA, AMARANTO], [CORACAO]]);
  assert.equal(r.page.keystone, page.keystone);
});

test('o item do inimigo troca o ramo sozinho', () => {
  const p = plan();
  let g = buy(match(p.nodes), 'azul', 0, ROOKERN);
  assert.equal(read(g, p).decision.now, true, 'comprado o Rookern, a decisão é agora');
  g = buy(g, 'vermelho', 2, LIANDRY);
  const r = read(g, p);
  assert.deepEqual(order(r), [ROOKERN, NATUREZA, AMARANTO]);
  assert.equal(r.decision.why, 'fato');
  assert.equal(r.next.itemId, NATUREZA);
});

test('o ouro informado diz quem está na frente; o clique vale mais que tudo', () => {
  const p = plan();
  const g = match(p.nodes);
  g.blue.players[0].gold = 6000;
  g.red.players[2].gold = 4500;
  assert.deepEqual(order(read(g, p)), [ROOKERN, VAZIO, ABISSAL]);
  g.plan.choice = { [p.fork]: 'else' };
  const r = read(g, p);
  assert.deepEqual(order(r), [ROOKERN, CORACAO]);
  assert.equal(r.decision.why, 'mao');
});

test('uma diferença pequena de itens não é estar na frente', () => {
  const p = plan();
  const g = buy(buy(match(p.nodes), 'azul', 0, ROOKERN), 'vermelho', 2, NATUREZA);
  assert.equal(read(buy(g, 'azul', 0, BOTAS), p).decision.why, 'padrao');
});

test('o que eu compro diz em que ramo estou', () => {
  const p = plan();
  let g = buy(buy(match(p.nodes), 'azul', 0, ROOKERN), 'azul', 0, VAZIO);
  const r = read(g, p);
  assert.deepEqual(order(r), [ROOKERN, VAZIO, ABISSAL]);
  assert.equal(r.decision, null, 'a decisão já foi tomada');
  g = buy(g, 'azul', 0, ABISSAL);
  assert.equal(read(g, p).next, null);
  g = buy(g, 'azul', 0, BOTAS);
  assert.deepEqual(read(g, p).others, [BOTAS], 'o que não está no plano fica à parte');
});

test('a situação escrita só vale com o clique; o minuto vale pelo relógio', () => {
  const nodes = [newCondition({ type: 'situacao', value: 'ele não faz Liandry' }, [newStep(CORACAO)], [newStep(NATUREZA)])];
  const g = match(nodes);
  assert.deepEqual(order(read(g, { nodes })), [NATUREZA]);
  g.plan.choice = { [nodes[0].id]: nodes[0].id };
  assert.deepEqual(order(read(g, { nodes })), [CORACAO]);
  const late = [newCondition({ type: 'minuto', number: 12 }, [newStep(VAZIO)], [newStep(CORACAO)])];
  assert.deepEqual(order(read(match(late), { nodes: late })), [CORACAO]);
  assert.deepEqual(order(read(setClock(match(late), 13 * 60), { nodes: late })), [VAZIO]);
});

test('"E se" copia o padrão, com ids próprios, e tirar o caminho desfaz', () => {
  const nodes = [newStep(ROOKERN), newStep(CORACAO), newStep(AMARANTO)];
  const r = addIf(nodes, null, 1, { type: 'ouro', value: 'atras' });
  const ways = waysOf(r.nodes[1]);
  assert.deepEqual(ways.map((w) => buysOf(w)), [[CORACAO, AMARANTO], [CORACAO, AMARANTO]]);
  const ids = ways.flatMap((w) => w.steps.map((s) => s.id));
  assert.equal(new Set(ids).size, 4);
  assert.ok(sameNodes(dropWay(r.nodes, r.id), nodes));
  // um item posto num caminho só muda aquele caminho
  const more = insertAt(r.nodes, ways[0].addr, 0, newStep(VAZIO));
  assert.deepEqual(waysOf(more[1]).map((w) => w.steps.length), [3, 2]);
});

test('trocar por um item que já está na lista troca os dois de lugar; pôr traz ele para cá', () => {
  const l = [newStep(ROOKERN), newStep(BOTAS), newStep(AMARANTO)];
  const ids = (nodes) => nodes.map((n) => n.itemId);
  assert.deepEqual(ids(swapItem(l, l[1].id, AMARANTO)), [ROOKERN, AMARANTO, BOTAS]);
  assert.deepEqual(ids(swapItem(l, l[1].id, VAZIO)), [ROOKERN, VAZIO, AMARANTO]);
  assert.deepEqual(ids(putItem(l, null, 1, AMARANTO)), [ROOKERN, AMARANTO, BOTAS]);
});

test('o mesmo componente duas vezes: cada um conta uma compra, e o item pronto diz que os dele foram comprados', () => {
  const PEDRA = 50;
  const recipe = (id) => (id === AMARANTO ? [PEDRA, PEDRA] : id === VAZIO ? [PEDRA] : []);
  let nodes = [newStep(ROOKERN)];
  nodes = putItem(nodes, null, 1, PEDRA, false);
  nodes = putItem(nodes, null, 2, PEDRA, false);
  nodes = [...nodes, newStep(AMARANTO), newStep(PEDRA), newStep(VAZIO)];
  const got = (mine, parts = []) => readPlan(nodes, { mine, parts, recipe }).items.map((x) => (x.bought ? 1 : 0)).join('');
  assert.deepEqual(nodes.map((n) => n.itemId), [ROOKERN, PEDRA, PEDRA, AMARANTO, PEDRA, VAZIO]);
  assert.equal(got([ROOKERN], [PEDRA]), '110000', 'só uma das duas');
  assert.equal(got([ROOKERN], [PEDRA, PEDRA]), '111000');
  assert.equal(got([ROOKERN, AMARANTO]), '111100');
  assert.equal(got([ROOKERN, AMARANTO], [PEDRA]), '111110');
  assert.equal(got([VAZIO]), '000011', 'a peça mais perto do item feito é a dele');
  const sold = [newStep(ROOKERN), newStep(undefined, 'venda', { sells: ROOKERN }), newStep(VAZIO)];
  assert.deepEqual(readPlan(sold, { mine: [VAZIO], recipe }).items.map((x) => x.bought), [true, true], 'vendido no caminho');
  assert.equal(readPlan(sold, { mine: [], recipe }).next.itemId, ROOKERN);
  assert.deepEqual(planNodes(sold).map((n) => n.decision), ['item', 'venda', 'item']);
});

test('eu e o adversário: a rota informada, senão a provável', () => {
  const g = match([]);
  g.red.players[2].lane = null;
  assert.equal(meIn(g, null).opponent, null);
  const likely = { azul: [], vermelho: [null, null, { champion: 'Mordekaiser', lane: 'Barão' }] };
  assert.equal(meIn(g, likely).opponent.player.champion, 'Mordekaiser');
  g.plan = null;
  assert.equal(meIn(g, likely), null);
});

test('as runas: as informadas, senão as do plano, senão as prováveis', () => {
  const p = plan();
  const g = match(p.nodes);
  const card = { runePage: { keystone: 'Suserano do Gelo' }, spells: ['Flash', 'Teleporte'] };
  const likely = { azul: [card] };
  const now = () => loadoutNow(meIn(g, likely), read(g, p));
  assert.equal(now().page.keystone, page.keystone);
  assert.deepEqual(now().spells, ['Flash', 'Teleporte']);
  g.blue.players[0].runes = { keystone: 'Conquistador', primaryRunes: [null, null, null] };
  assert.equal(now().page.keystone, 'Conquistador');
  const like = { player: {}, card: { ...card, items: [{ itemId: ROOKERN }] } };
  assert.deepEqual(likelyNodes(like).map((n) => n.decision), ['runas', 'feiticos', 'item']);
  const told = { runes: { keystone: 'Conquistador', primaryRunes: ['a', 'b', 'c'] }, spells: ['Flash', 'Incendiar'] };
  const mine = likelyNodes({ ...like, player: told });
  assert.equal(mine[0].runePage.keystone, 'Conquistador', 'o que foi informado da partida vale mais que o provável');
  assert.deepEqual(mine[1].spells, ['Flash', 'Incendiar']);
  const start = likelyNodes(like);
  const kept = withLoadout(start, readPlan(start, { mine: [], foes: [] }), loadoutNow({ ...like, player: told }, null));
  assert.deepEqual([kept[0].runePage.keystone, kept[1].spells[1], kept[2].itemId], ['Conquistador', 'Incendiar', ROOKERN]);
});

test('uma guia vira plano: o draft decide as bifurcações dele, e o que vem depois entra em cada caminho', () => {
  const vs = newCondition({ type: 'adversario_classe', value: 'x' }, [newStep(VAZIO)], [newStep(ROOKERN)]);
  const gold = newCondition({ type: 'ouro', value: 'frente' }, [newStep(ABISSAL)], [newStep(CORACAO)]);
  const got = planNodes(reduceBy([vs, gold, { id: 'n', kind: 'decisao', decision: 'estilo', note: 'x' }, newStep(AMARANTO)], { [vs.id]: false }));
  assert.equal(got.length, 2);
  assert.equal(got[0].itemId, ROOKERN);
  assert.deepEqual(waysOf(got[1]).map((w) => buysOf(w)), [[ABISSAL, AMARANTO], [CORACAO, AMARANTO]]);
});

test('guardar: um caminho por adversário, trocado quando se guarda de novo', () => {
  const p = plan();
  let guide = keepPlan([], 'Mordekaiser', p.nodes);
  assert.ok(sameNodes(planAgainst(guide, 'mordekaiser').steps, p.nodes));
  guide = keepPlan(guide, 'Darius', [newStep(CORACAO)]);
  guide = keepPlan(guide, 'Mordekaiser', [newStep(ROOKERN)]);
  assert.deepEqual(waysOf(guide[0]).slice(0, 2).map((w) => [w.cond.value, buysOf(w)]).sort(), [['Darius', [CORACAO]], ['Mordekaiser', [ROOKERN]]]);
  assert.equal(guide.length, 1);
  guide = keepPlan(guide, null, [newStep(AMARANTO)]);
  assert.ok(planAgainst(guide, 'Darius'), 'sem adversário só o padrão muda');
  assert.deepEqual(buysOf({ steps: waysOf(guide[0]).find((w) => w.cond?.value === 'Darius').steps }), [CORACAO]);
  assert.equal(planAgainst(guide, 'Garen'), null);
});

test('a página do OBS: o formato pelo tamanho, e o tamanho da árvore', () => {
  assert.deepEqual([[1920, 1080], [400, 400], [1200, 150], [150, 900], [420, 380], [1280, 720]].map(([w, h]) => shapeOf(w, h)),
    ['tela', 'quadro', 'faixa', 'coluna', 'quadro', 'tela']);
  const p = plan();
  assert.deepEqual(treeSize(p.nodes), { cols: 3, rows: 3 });
  assert.deepEqual(watchedItems(p.nodes), [LIANDRY]);
});

// ---------------------------------------------------------------- posições, arrastar e hipóteses
const { kindOf, moveTo, slotsOf, stepsTo } = await import('../src/guideTree.js');
const { dragItem, looseToWay, mergeLoose, newLoose, wayToLoose } = await import('../src/livePlan.js');
const ids = (l) => l.map((n) => n.itemId ?? n.cond?.type ?? n.decision);

test('cada compra diz a posição: item completo, bota e componente', () => {
  const comp = { id: 50, section: 'componente', tabs: [] };
  const map = new Map([...byId, [50, comp]]);
  assert.equal(kindOf(comp), 'componente');
  assert.deepEqual(slotsOf([ROOKERN, 50, BOTAS, VAZIO, 50, ABISSAL], map).map((s) => `${s.kind[0]}${s.n ?? ''}`), ['i1', 'c2', 'b', 'i2', 'c3', 'i3']);
});

test('arrastar: na mesma lista, entre caminhos e sem repetir o item no destino', () => {
  const list = [newStep(ROOKERN), newStep(VAZIO), newStep(ABISSAL)];
  assert.deepEqual(ids(moveTo(list, list[0].id, null, 3)), [VAZIO, ABISSAL, ROOKERN]);
  assert.deepEqual(ids(moveTo(list, list[2].id, null, 0)), [ABISSAL, ROOKERN, VAZIO]);
  assert.equal(moveTo(list, list[1].id, null, 1), list, 'soltar no próprio lugar não muda nada');
  assert.equal(moveTo(list, list[1].id, null, 2), list);
  const p = plan();
  const coracao = p.nodes.find((n) => n.itemId === ROOKERN);
  const out = dragItem(p.nodes, coracao.id, { id: p.liandry, side: 'then' }, 1);
  assert.equal(out.some((n) => n.itemId === ROOKERN), false, 'saiu do tronco');
  assert.deepEqual(ids(stepsTo(out, { id: p.liandry, side: 'then' }, 9, {})).slice(-3), [NATUREZA, ROOKERN, AMARANTO]);
  const twice = dragItem([newStep(VAZIO), ...list], list[1].id, null, 4);
  assert.deepEqual(ids(twice), [ROOKERN, ABISSAL, VAZIO]);
});

test('hipótese solta vira caminho sem motivo, que só vale com um clique', () => {
  const p = plan();
  const solta = newLoose('ideia', [CORACAO, NATUREZA]);
  const r = looseToWay(p.nodes, solta);
  const g = match(r.nodes);
  assert.deepEqual(order(readPlan(r.nodes, factsOf(g, null, byId), {})), order(read(g, p)), 'sozinha não muda o plano');
  const chosen = readPlan(r.nodes, factsOf(g, null, byId), { [r.fork]: r.id });
  assert.deepEqual(order(chosen), [CORACAO, NATUREZA]);
  assert.equal(chosen.page.keystone, page.keystone, 'as runas do plano continuam antes dela');
  const way = waysOf(r.nodes.find((n) => n.id === r.fork)).find((w) => w.id === r.id);
  assert.deepEqual(ids(wayToLoose(way, 'volta').nodes), [CORACAO, NATUREZA]);
});

test('a hipótese guardada no guia troca a de mesmo id e some se ficar vazia', () => {
  const a = newLoose('a', [ROOKERN]);
  const b = newLoose('b', [VAZIO]);
  assert.deepEqual(mergeLoose([a, b], [{ ...a, nome: 'a2' }, newLoose('vazia')]).map((x) => x.nome), ['b', 'a2']);
});

test('a rota provável de quem já foi escolhido, com lugares ainda vazios antes dele', () => {
  const likely = { azul: [null, null, { champion: 'Lucian', lane: 'Dragão' }, null, null] };   // os lugares vazios vêm nulos
  assert.deepEqual([likelyLane(likely, 'azul', 'Lucian'), likelyLane(likely, 'azul', 'Zed'), likelyLane(likely, 'vermelho', 'Zed'), likelyLane(null, 'azul', 'Zed')], ['Dragão', null, null, null]);
});

test('o plano que volta do servidor, sem os campos vazios, é o mesmo plano', () => {
  const sent = [{ id: 'a', kind: 'decisao', decision: 'runas', itemId: null, runePage: { keystone: 'Conquistador' } }, { id: 'b', kind: 'decisao', decision: 'item', itemId: ROOKERN }];
  const back = [{ id: 'c', kind: 'decisao', decision: 'runas', runePage: { keystone: 'Conquistador' } }, { id: 'd', kind: 'decisao', decision: 'item', itemId: ROOKERN }];
  assert.ok(sameNodes(sent, back));   // senão o Ao vivo o salvava de novo sem parar
  assert.ok(!sameNodes(sent, [back[0], { ...back[1], itemId: VAZIO }]));
});
