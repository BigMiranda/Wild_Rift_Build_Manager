// Rodada 38: "Ler numa partida" in the box answers a guide's conditions as the server does (GuideService.answers): the
// cases written by the backend's GuideAnswersParityTest (guia-respostas.json).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { draftAnswers } from '../src/guideShape.js';

const doc = JSON.parse(fs.readFileSync(new URL('./guia-respostas.json', import.meta.url), 'utf8'));

test('the browser answers each condition as the server', () => {
  const byName = new Map(doc.enemies.map((e) => [e.champion, e]));
  const groups = Object.fromEntries(doc.groups.map((g) => [g.chave, g]));
  let n = 0;
  doc.cases.forEach((c, i) => {
    assert.deepEqual(draftAnswers(c.nodes, c.draft, (x) => byName.get(x), groups), c.answers, `caso ${i}`);
    n += Object.keys(c.answers).length;
  });
  assert.ok(n > 150);
});
