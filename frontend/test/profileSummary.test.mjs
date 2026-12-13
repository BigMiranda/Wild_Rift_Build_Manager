import { test } from 'node:test';
import assert from 'node:assert/strict';
import { teamSummary, filterOptions, passes } from '../src/profileSummary.js';

const label = (key, name) => ({ key, name, nameEn: key });
const tag = (dmg, labels, extra = {}) => ({
  lanes: { name: 'Rotas', nameEn: 'Lanes', damageType: dmg, labels: labels.map((k) => label(k, k.replace(/_/g, ' '))) },
  phases: [{ phase: 'meio', name: 'Meio', damageType: dmg, labels: (extra.mid ?? []).map((k) => label(k, k)) }],
  styles: extra.styles ?? [],
});

test('the team summary counts the damage mix and the shared labels by phase', () => {
  const team = [
    tag('físico', ['contato_repetitivo'], { mid: ['iniciador'] }),
    tag('físico + mágico', ['contato_repetitivo', 'sustento'], { mid: ['iniciador'] }),
    tag('mágico', ['cutucada']),
    null,
    tag('físico', ['explosao']),
  ];
  const s = teamSummary(team);
  assert.deepEqual(s.map((p) => p.phase), ['rotas', 'meio']);
  const lanes = s[0];
  assert.equal(lanes.n, 4);
  assert.equal(lanes.physical, 3);
  assert.equal(lanes.magic, 2);
  assert.deepEqual(lanes.labels.map((l) => [l.key, l.count]), [['contato_repetitivo', 2]]);
  assert.deepEqual(s[1].labels.map((l) => [l.key, l.count]), [['iniciador', 2]]);
});

test('the filters read the lane labels and the viable styles', () => {
  const a = tag('físico', ['contato_repetitivo'], { styles: [
    { purpose: 'duelista', purposeName: 'Duelista', plan: 'troca_longa', planName: 'Troca longa', viable: true },
    { purpose: 'tanque', purposeName: 'Tanque', plan: 'segurar', planName: 'Segurar', viable: false },
  ] });
  assert.equal(passes(a, {}), true);
  assert.equal(passes(a, { label: 'contato_repetitivo' }), true);
  assert.equal(passes(a, { label: 'cutucada' }), false);
  assert.equal(passes(a, { plan: 'troca_longa' }), true);
  assert.equal(passes(a, { plan: 'segurar' }), false, 'only viable styles count when there is one');
  assert.equal(passes(null, { plan: 'segurar' }), false);
  const o = filterOptions({ A: a });
  assert.deepEqual(o.labels, [['contato_repetitivo', 'contato repetitivo']]);
  assert.deepEqual(o.plans.map((p) => p[0]), ['segurar', 'troca_longa']);
});
