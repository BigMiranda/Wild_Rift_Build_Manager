// docs/ao-vivo-obs.md: the championship draft of the OBS page.
import test from 'node:test';
import assert from 'node:assert/strict';
import { EACH, HOLD, buildsOf, damageOf, duelsOf, onStage, picksOf, previewsOf, recordOf, stageBoxes, teamsOf } from '../src/obsDraft.js';
import { emptyGame } from '../src/liveGame.js';
import { LATE, lateOf, layoutScene, newArea, readScene, screenOf } from '../src/obsScene.js';

const cross = (a, b) => a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h;
const all = { x: 0, y: 0, w: 1920, h: 1080 };

test('os não confirmados só vêm da leitura desta partida, e o jogo só atrasa fora da partida', () => {
  const reader = { ligado: true, jogo: 4, etapa: 'draft', nossas: [null, 'Lux'], previas: ['Nami'] };
  assert.deepEqual(previewsOf(reader, { id: 4 }), { ally: [null, 'Lux'], enemy: ['Nami'] });
  assert.equal(previewsOf(reader, { id: 5 }), null);
  assert.equal(previewsOf({ ...reader, ligado: false }, { id: 4 }), null);
  assert.deepEqual([lateOf(reader), lateOf({ ...reader, etapa: 'partida' }), lateOf({ ...reader, ligado: false }), lateOf(null)], [LATE, 0, 0, 0]);
});

test('o dano do campeão: três tipos que somam 100 e quanto dele é pela Vida do alvo', () => {
  const fact = { tipo: { fisico: 0.614, magico: 0.273, verdadeiro: 0.113 }, cresce: { fixa: 0.7, vida_max: 0.2, vida_atual_ou_perdida: 0.1 }, jogos: 12 };
  assert.deepEqual(damageOf(fact), { parts: [{ key: 'fisico', pct: 62 }, { key: 'magico', pct: 27 }, { key: 'verdadeiro', pct: 11 }], share: 30, matches: 12 });
  assert.deepEqual(damageOf({ tipo: { fisico: 1, magico: 0, verdadeiro: 0 } }), { parts: [{ key: 'fisico', pct: 100 }], share: 0, matches: null });
  assert.equal(damageOf({ tipo: null }), null);
  assert.equal(damageOf(undefined), null);
});

test('a câmera fechada fica guardada com as duas cenas do OBS', () => {
  const s = readScene({ ar: { censura: true }, censura: { cena: 'Sem voz' } });
  assert.deepEqual([s.ar.censura, s.censura], [true, { cena: 'Sem voz', normal: null }]);
  assert.equal(readScene(null).ar.censura, false);
});

function match(allies, enemies, last) {
  const g = { ...emptyGame(), allySide: 'vermelho', lastPick: last ?? null };
  allies.forEach(([c, lane], i) => { Object.assign(g.red.players[i], { champion: c, lane }); });
  enemies.forEach(([c, lane], i) => { Object.assign(g.blue.players[i], { champion: c, lane }); });
  return g;
}

test('a faixa e o palco não passam por cima da câmera, em nenhum canto', () => {
  assert.deepEqual(stageBoxes(all), { stage: { x: 0, y: 0, w: 1920, h: 756 }, strip: { x: 0, y: 756, w: 1920, h: 324 } });
  for (const canto of ['cima-esq', 'cima-dir', 'baixo-esq', 'baixo-dir']) {
    const scene = readScene({ draft: { camera: true, estilo: 'campeonato' }, livres: [newArea('Câmera', { id: 'camera', proporcao: 1, tamanho: 18, canto })] });
    const { areas, cover } = screenOf(scene, layoutScene(scene), 'draft');
    const { stage, strip } = stageBoxes(cover, areas);
    assert.equal(areas.length, 1);
    for (const b of [stage, strip]) { assert.equal(cross(b, areas[0]), false, canto); assert.ok(b.w >= 1500 || b.h >= 400, canto); }
    assert.equal(cross(stage, strip), false);
  }
  const s = readScene({ draft: { camera: false, estilo: 'campeonato' }, livres: [newArea('Câmera', { id: 'camera' })] });
  assert.deepEqual(screenOf(s, layoutScene(s), 'draft').areas, []);
  assert.equal(readScene({ draft: { estilo: 'outro' } }).draft.estilo, 'lados');
});

test('no palco: o último por um tempo, depois todos em rodízio, e um banimento só enquanto é novidade', () => {
  const g = match([['Ornn', 'Barão'], ['Zoe', 'Meio']], [['Darius', 'Barão']], { side: 'azul', kind: 'pick', champion: 'Darius' });
  const picks = picksOf(g, null);
  const at = (s) => onStage(g, picks, s).pick.name;
  assert.deepEqual([at(0), at(HOLD - 1), at(HOLD), at(HOLD + EACH), at(HOLD + 2 * EACH)], ['Darius', 'Darius', 'Zoe', 'Ornn', 'Darius']);
  const b = { ...g, lastPick: { side: 'azul', kind: 'ban', champion: 'Yone' }, blue: { ...g.blue, bans: ['Yone'] } };
  assert.deepEqual(onStage(b, picks, 1), { ban: { side: 'azul', name: 'Yone' } });
  assert.equal(onStage(b, picks, HOLD).pick.name, 'Ornn');
  assert.deepEqual(onStage({ ...emptyGame(), lastPick: b.lastPick, blue: b.blue }, picksOf(emptyGame()), 99), { ban: { side: 'azul', name: 'Yone' } });
  assert.equal(onStage(emptyGame(), picksOf(emptyGame()), 0), null);
  // the last pick was undone: nobody is lost
  assert.equal(onStage({ ...g, lastPick: { side: 'azul', kind: 'pick', champion: 'Zed' } }, picks, 0).pick.name, 'Ornn');
});

test('a build contra este time: a troca, o motivo, e o que ela já tem', () => {
  const mage = { dano: 'magico', tem: ['cura'], classe: 'Mago', itens: [] };
  const facts = {
    regras: [{ chave: 'magico', aPartirDe: 3 }, { chave: 'cura', aPartirDe: 3 }],
    campeoes: {
      Ornn: { classe: 'Tanque', dano: 'magico', tem: [], origem: 'reais', builds: 130, nome: 'Tanque', itens: [{ id: 1 }, { id: 2, bota: true }],
        muda: [{ regra: 'magico', trocas: [{ sai: 2, entra: 20 }], jaTem: [] }, { regra: 'cura', trocas: [], jaTem: [1] }] },
      Ahri: mage, Zoe: mage, Lux: mage, Darius: { classe: 'Lutador', dano: 'misto', tem: [], itens: [] },
    },
  };
  const two = picksOf(match([['Ornn', 'Barão']], [['Ahri', 'Meio'], ['Zoe', 'Suporte']]), null);
  const early = buildsOf(two.ally[0], two, facts);
  assert.deepEqual([early.now.map((i) => i.id), early.reasons, early.whole], [[1, 2], [], false]);
  const picks = picksOf(match([['Ornn', 'Barão']], [['Ahri', 'Meio'], ['Zoe', 'Suporte'], ['Lux', null], ['Darius', 'Barão'], ['Norra', null]]), null);
  const b = buildsOf(picks.ally[0], picks, facts);
  assert.deepEqual([b.usual.map((i) => i.id), b.now], [[1, 2], [{ id: 1, from: null }, { id: 20, from: 2 }]]);
  assert.deepEqual(b.reasons, [{ rule: 'magico', count: 3, has: false }, { rule: 'cura', count: 3, has: true }]);
  assert.equal(b.whole, false, 'de um deles o app não sabe nada');
  assert.equal(buildsOf(picks.enemy[4], picks, facts), null);
  assert.equal(buildsOf(picks.ally[0], picks, undefined), null, 'as fichas ainda não chegaram');
  const teams = Object.fromEntries(teamsOf(picks, facts).map((r) => [r.trait, [r.ally, r.enemy]]));
  assert.deepEqual([teams.fisico, teams.frente], [[[], ['Darius']], [['Ornn'], []]]);
  assert.deepEqual(teams.magico[1], ['Ahri', 'Zoe', 'Lux', 'Darius'], 'dano misto conta nos dois');
  assert.deepEqual(duelsOf(picks).map((d) => [d.lane, d.ally?.name, d.enemy?.name]), [['Barão', 'Ornn', 'Darius'], ['Meio', undefined, 'Ahri'], ['Suporte', undefined, 'Zoe']]);
});

test('o meu retrospecto só com partidas suficientes', () => {
  const rows = Array.from({ length: 6 }, (_, i) => ({ campeao: 'Ornn', venceu: i < 4, inimigos: i < 5 ? ['Zed'] : ['Yone'] }));
  assert.deepEqual(recordOf(rows, 'Ornn', true), { n: 6, v: 4, d: 2 });
  assert.deepEqual(recordOf(rows, 'Zed', false), { n: 5, v: 4, d: 1 });
  assert.equal(recordOf(rows, 'Yone', false), null);
});
