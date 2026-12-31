import test from 'node:test';
import assert from 'node:assert/strict';
import { apart, goldAt, momentAt, realOfCharts, snap, tallyOf, timelineOf, weightiest } from '../src/matchTimeline.js';

const real = { eventos: {
  objetivos: [{ t: 384, lado: 'eles', oque: 'dragao' }, { t: 799, lado: 'nos', oque: 'barao' }, { t: 1100, lado: 'nos', oque: 'dragao' }],
  lutas: [{ t: 60, lado: 'nos', grande: false }, { t: 380, lado: 'eles', grande: true }] } };
const curve = [[0, 0], [300, -1000], [600, -500], [900, 2500], [1100, 3000]].map(([s, v]) => ({ m: s / 60, v }));
const progress = {
  pontos: [{ t: 10, abates: [0, 0] }, { t: 62, abates: [1, 0] }, { t: 384, abates: [1, 2] }, { t: 400, abates: [2, 3] }],
  quadros: [{ t: 3, nos: [{}], eles: [{}] }, { t: 420, nos: [{ campeao: 'Ornn' }], eles: [{}] }] };
const line = timelineOf({ curve, real, progress, buys: [{ t: 500, id: 7, big: true, kind: 'comprou' }, { t: 510, id: 8, big: false, kind: 'comprou' }, { t: 520, id: 7, big: true, kind: 'vendeu' }] });

test('o ouro entre dois pontos e o que veio depois do objetivo', () => {
  assert.equal(goldAt(line.gold, 150), -500);
  assert.equal(goldAt(line.gold, 5000), null);
  assert.equal(Math.round(line.objectives[1].gain), 1058, 'dois minutos depois do Barão');
  assert.equal(line.objectives[2].gain, null, 'a partida acabou antes');
  assert.deepEqual(weightiest(line.objectives), line.objectives[1]);
  assert.equal(weightiest(line.objectives, 5000), null);
  assert.deepEqual(line.checks.map((c) => c.v), [-1000, -500, 2500]);
});

test('os combates são as marcas do jogo, com os abates vistos ao vivo', () => {
  assert.deepEqual(line.fights.map((f) => [f.t, f.ours, f.big, f.nos, f.eles]), [[60, true, false, 1, 0], [380, false, true, 1, 3]]);
  const live = timelineOf({ curve, real: null, progress });
  assert.deepEqual(live.fights.map((f) => [f.t, f.ours, f.nos, f.eles]), [[62, true, 1, 0], [384, false, 1, 3]], 'sem a coleta, só os abates');
  assert.deepEqual(live.objectives, []);
});

test('um momento: o que houve perto, o placar de abates e os dez', () => {
  assert.deepEqual(line.buys.map((b) => b.id), [7]);
  assert.equal(snap(line, 392, 15), 384);
  assert.equal(snap(line, 700, 15), 700);
  assert.equal(snap(line, 9999, 15), 1100);
  const m = momentAt(line, progress, 384);
  assert.deepEqual([m.objectives.length, m.fights.length, m.score, m.board.off], [1, 1, [1, 2], 36]);
  assert.equal(momentAt(line, progress, 60).board, null, 'nenhum placar aberto perto');
  assert.deepEqual(tallyOf(line.objectives), { ours: { barao: 1, dragao: 1 }, theirs: { dragao: 1 } });
});

test('marcas juntas se afastam sem sair de perto', () => {
  const got = apart([{ t: 10 }, { t: 11 }, { t: 12 }, { t: 50 }], (t) => t, 6);
  assert.deepEqual(got.map((x) => x.at), [5, 11, 17, 50]);
  assert.deepEqual(got.map((x) => x.was), [10, 11, 12, 50]);
});

test('os gráficos guardados: com o segundo de cada ponto, ou os antigos de minuto em minuto', () => {
  assert.deepEqual(realOfCharts({ ouro: { pontos: [0, 5, 9] } }).curvas.ouro, [[0, 0], [30, 5], [90, 9]]);
  assert.deepEqual(realOfCharts({ ouro: { pontos: [0], curva: [[0, 0], [60, 5]] } }).curvas.ouro, [[0, 0], [60, 5]]);
  assert.equal(realOfCharts(null).eventos, null);
});
