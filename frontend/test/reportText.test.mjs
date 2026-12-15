import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  certainty, tone, explainItemHist, explainDuel, explainPair, findings, findingText, luck, luckText, normalCdf, explainBuild,
} from '../src/reportText.js';

test('certainty reads the difference over its standard error', () => {
  assert.equal(certainty(0.076, 0.028).level, 'indicio');
  assert.equal(certainty(0.09, 0.028).level, 'forte');
  assert.equal(certainty(0.04, 0.028).level, 'fraco');
  assert.equal(certainty(0.01, 0.028).level, 'ruido');
  assert.equal(certainty(0.1, 0).level, 'sem_erro');
  assert.equal(certainty(0.1, 0.01, 3).few, true);
});

test('tone follows the measure direction past two errors', () => {
  assert.equal(tone(0.076, 0.028, true), 'good');
  assert.equal(tone(0.076, 0.028, false), 'bad');
  assert.equal(tone(0.05, 0.028, true), null);
});

test('an item cell becomes sentences: what was compared, the values, how sure, what to do', () => {
  const e = explainItemHist({
    item: 'Coração Congelado', metric: 'dano', dim: 'composicao', val: 'fisica',
    cell: { n: 12, efeito: [0.076, 0.028], portadores: 0.24 },
  });
  const text = e.lines.map((l) => l.text).join(' ');
  assert.match(e.title, /Coração Congelado/);
  assert.match(text, /12 jogadores com Coração Congelado/);
  assert.match(text, /dano do time inimigo era mais físico/);
  assert.match(text, /24%/);
  assert.match(text, /cerca de 16%/);
  assert.match(text, /7\.6 pontos percentuais a mais/);
  assert.match(text, /Indício/);
  assert.match(text, /Sinal a favor de Coração Congelado/);
});

test('defense reads lower as better', () => {
  const e = explainItemHist({ item: 'X', metric: 'passa', cell: { n: 20, efeito: [-0.1, 0.03], portadores: 0.5 } });
  assert.match(e.lines.map((l) => l.text).join(' '), /Sinal a favor de X/);
});

const duelRow = {
  meu: 'Ornn', deles: 'Darius', n: 6,
  medidas: {
    troca: { valor: [0.62, 0.04], n: 6, efeito: [0.12, 0.04] },
    abates: { valor: [-0.5, 0.4], n: 6, efeito: [-0.5, 0.4] },
  },
};

test('a lane duel reads against the even duel', () => {
  const e = explainDuel({ mine: 'campeao', theirs: 'campeao', row: duelRow, metric: 'troca' });
  const text = e.lines.map((l) => l.text).join(' ');
  assert.match(text, /6 duelos de rota \(Ornn contra Darius\), Ornn causou 62% do dano/);
  assert.match(text, /50%/);
  assert.match(text, /Bom confronto para Ornn contra Darius/);
});

test('an item in a lane duel reads against its class without it', () => {
  const row = { meu: 'Capa', deles: 'Lutador', n: 5, medidas: { troca: { valor: [0.6, 0.05], n: 5, sem: [0.45, 20], efeito: [0.15, 0.05] } } };
  const text = explainDuel({ mine: 'item', theirs: 'classe', row, metric: 'troca' }).lines.map((l) => l.text).join(' ');
  assert.match(text, /\(quem tinha Capa contra um Lutador\), quem tinha Capa causou 60%/);
  const mine = explainDuel({ mine: 'item', theirs: 'classe', row, metric: 'troca', who: 'voce' }).lines[0].text;
  assert.match(mine, /\(você com Capa contra um Lutador\), você causou 60%/);
  assert.match(text, /sem Capa, contra um Lutador: 45% \(20 duelos\)/);
  assert.match(text, /Capa ajudou contra um Lutador/);
});

test('a pair against the user names the threat', () => {
  const r = {
    atacante: 'Darius', alvo: '*', n: 7, parte_real: [0.32, 0.02], esperado: 0.2, impacto: [0.12, 0.03],
    parte_pre: [0.3, 0.02], abates: [1.2, 0.3], vitoria: [0.4, 0.2],
  };
  const text = explainPair(r).lines.map((l) => l.text).join(' ');
  assert.match(text, /Darius causou 32% de todo o dano que você sofreu/);
  assert.match(text, /seriam 20%/);
  assert.match(text, /12\.0 pontos percentuais acima/);
  assert.match(text, /maiores ameaças para você/);
});

test('the findings keep the strongest reading of each subject, the focus measures first', () => {
  const report = {
    impacto_itens: {
      itens: [
        { item: 'A', metricas: { vitoria: { geral: { n: 30, efeito: [0.2, 0.08] } }, dano: { geral: { n: 30, efeito: [0.05, 0.016] } } } },
        { item: 'B', metricas: { dano: { geral: { n: 30, efeito: [0.01, 0.02] } } } },
      ],
    },
    rota: { voce: { 'campeao|campeao': [duelRow] }, todos: {} },
    contra_voce: [],
  };
  const byWins = findings(report, { focus: ['vitoria'] });
  assert.equal(byWins[0].source, 'hist');
  assert.equal(byWins[0].metric, 'vitoria');
  assert.ok(!byWins.some((f) => f.item === 'B'));
  const byTrades = findings(report, { focus: ['troca'], scope: 'voce' });
  assert.equal(byTrades[0].source, 'rota');
  const { text, good } = findingText(byTrades[0]);
  assert.equal(good, true);
  assert.match(text, /Você de Ornn contra Darius: trocas de dano na rota 62% em 6 duelos/);
  // the user's own duels stay out of the list about every player
  assert.ok(!findings(report, { focus: ['troca'] }).some((f) => f.source === 'rota'));
});

test('a matchup seen fewer than three times is no finding', () => {
  const once = { ...duelRow, n: 1, medidas: { troca: { valor: [0.06, 0.2], n: 1, efeito: [-0.44, 0.2] } } };
  assert.equal(findings({ rota: { voce: { 'campeao|campeao': [once] } } }, { scope: 'voce' }).length, 0);
});

test('a duel and its mirror are one finding', () => {
  const mirror = { ...duelRow, meu: 'Darius', deles: 'Ornn', medidas: { troca: { valor: [0.38, 0.04], n: 6, efeito: [-0.12, 0.04] } } };
  const report = { rota: { todos: { 'campeao|campeao': [duelRow, mirror] } } };
  assert.equal(findings(report, { focus: ['troca'] }).filter((f) => f.metric === 'troca').length, 1);
});

test('luck is worked out: the chance of luck alone, the range and the cases still needed', () => {
  assert.ok(Math.abs(normalCdf(1.96) - 0.975) < 1e-4);
  assert.ok(Math.abs(normalCdf(-1) - 0.1587) < 1e-4);
  // 2.7 standard errors: about 0.7% by luck alone, a sign that some 10 more cases would make strong
  const l = luck(0.076, 0.028, 12);
  assert.ok(Math.abs(l.p - 0.0066) < 5e-4);
  assert.equal(l.verdict, 'muito');
  assert.equal(l.toStrong, 3);
  assert.ok(Math.abs(l.low - (0.076 - 1.96 * 0.028)) < 1e-9);
  // one standard error: luck one time in three, a range through zero, twelve more cases for a sign
  const w = luck(0.03, 0.03, 4);
  assert.equal(w.verdict, 'sorte');
  assert.equal(w.toSign, 12);
  const text = luckText(0.03, 0.03, 4, (e) => `${(100 * e).toFixed(1)} pp`);
  assert.match(text, /só a sorte daria um resultado tão longe do normal quanto este em 32% das vezes \(cerca de 1 em 3\)/);
  assert.match(text, /entre -2\.9 pp e 8\.9 pp/);
  assert.match(text, /passa pelo zero/);
  assert.match(text, /mais uns 12 casos \(hoje são 4\) a tornariam um indício/);
  assert.match(text, /Com só 4 casos/);
  assert.equal(luck(0.1, 0, 1), null);
});

test('every explanation names its matches, items and the classes it uses', () => {
  const duel = explainDuel({
    mine: 'arquetipo', theirs: 'classe', who: 'voce',
    row: { meu: 'Tanque', deles: 'Controlador', n: 5, partidas: [7, 9], medidas: { troca: { valor: [0.4, 0.05], n: 5, efeito: [-0.1, 0.05] } } },
    metric: 'troca',
  });
  assert.deepEqual(duel.matches, [7, 9]);
  assert.deepEqual(duel.terms, [{ kind: 'arquetipo', name: 'Tanque' }, { kind: 'classe', name: 'Controlador' }]);
  const item = explainItemHist({ item: 'Cajado', metric: 'dano', cell: { n: 6, efeito: [0.05, 0.02], portadores: 0.3, partidas: [3] } });
  assert.deepEqual(item.items, ['Cajado']);
  assert.deepEqual(item.matches, [3]);
});

test('a build row reads its wins against a coin and lists its items and matches', () => {
  const e = explainBuild({
    campeao: 'Ornn', nucleo: ['A', 'B'], bota: 'Botas', n: 16, vitoria: [0.75, 0.1],
    rota: { troca: [0.6, 0.04, 14] }, jogos: [{ partida: 5 }, { partida: 5 }, { partida: 8 }],
  }, 'voce');
  const text = e.lines.map((l) => l.text).join(' ');
  assert.match(text, /16 partidas suas de Ornn com A → B e Botas, você venceu 75%/);
  // 75% of 16 against a coin: 2 standard errors of 12.5 points
  assert.match(text, /Indício\. .* 4,6% das vezes/);
  assert.deepEqual(e.items, ['A', 'B', 'Botas']);
  assert.deepEqual(e.matches, [5, 8]);
});
