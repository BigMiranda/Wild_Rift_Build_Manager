import { useRef } from 'react';
import { t } from '../i18n.js';
import { useBuild } from '../buildContext.jsx';
import { useIndex } from '../campeoes.js';
import { navigate } from '../router.js';
import { CAIXA, PUBLIC } from '../publicMode.js';
import { mmss } from '../format.js';
import Fold from '../components/Fold.jsx';
import { EnemyBar, EnemyNumbers } from '../components/Enemies.jsx';
import { SignatureVersus } from '../components/Signature.jsx';
import RuneCompare from '../components/RuneCompare.jsx';
import Analysis, { CompareBuilds } from './Analysis.jsx';
import ChampionReport from './ChampionReport.jsx';
import {
  BuildFields, ChartSection, CompareItemsSection, EffectiveGoldSection, EffectivenessSection, ItemEffectsSection, PassivesSection,
  PrepSection, RelevanceSection, SequenceBar, ShopSection, SkillsSection, StatusSection, TimelineSection,
} from './Planner.jsx';

/**
 * The bench (docs/reconstrucao.md): the open build in four screens instead of nineteen. Each answers one question first
 * and keeps the details folded; `ver` is the detail an address asks for.
 */

/** What do I buy, and in which order: the order first, the comparison of items (once one is marked), then the shop. */
export function Purchases({ ver }) {
  const { draft, quick, setQuick, canCalculate } = useBuild();
  const box = useRef(null);
  // after the render that opens it
  const show = () => setTimeout(() => box.current?.scrollIntoView({ block: 'start' }), 60);
  return (
    <>
      <section className="panel bench-order">
        <SequenceBar onCompare={show} />
        {!quick && canCalculate && <button type="button" className="link bench-compare-open" onClick={() => { setQuick({ slot: null, ids: [] }); show(); }}>⇄ {t('bench.compareItems')}</button>}
      </section>
      {quick && <section className="panel bench-compare" ref={box}><CompareItemsSection /></section>}
      <ShopSection withSequence={false} onCompare={show} />
      <Fold title={t('bench.settings')} open={ver === 'ajustes'} note={t('bench.pace', { gold: draft.goldPerMin || '–', xp: draft.xpPerMin || '–' })}><BuildFields /></Fold>
      <Fold title={t('bench.effects')} open={ver === 'efeitos'}><ItemEffectsSection /></Fold>
      <Fold title={t('bench.timeline')} open={ver === 'tempo'}><TimelineSection /></Fold>
    </>
  );
}

/** What does it give me, at this minute, against whom. */
export function Numbers({ ver }) {
  const { point, draft, result } = useBuild();
  const { value } = useIndex();
  const damage = value?.campeoes.find((c) => c.codigo === draft.unitCode)?.dano ?? 'misto';
  if (!point) return <p className="muted">{t('timeline.needInputs')}</p>;
  return (
    <>
      {value && (
        <section className="panel">
          <EnemyBar />
          <h4>{t('cp.vs', { time: mmss(point.minute) })}</h4>
          <EnemyNumbers total={point.total} damage={damage} minute={point.minute} />
          <SignatureVersus code={draft.unitCode} total={point.total} minute={point.minute} prices={result?.statPrices} />
        </section>
      )}
      <StatusSection />
      <Fold title={t('bench.chart')} open={ver === 'grafico'}><ChartSection /></Fold>
      <Fold title={t('bench.worth')} open={ver === 'analise'}><Analysis /></Fold>
      <Fold title={t('bench.relevance')} open={ver === 'relevancia'}><RelevanceSection /></Fold>
      <Fold title={t('bench.gold')} open={ver === 'ouro'}><EffectiveGoldSection /></Fold>
      <Fold title={t('bench.passives')} open={ver === 'passivas'}><PassivesSection /></Fold>
      <Fold title={t('bench.effectiveness')} open={ver === 'efetividade'}><EffectivenessSection /></Fold>
    </>
  );
}

/** The rune page, the spells and the abilities. */
export function Kit({ ver }) {
  return (
    <>
      <PrepSection />
      <SkillsSection />
      <Fold title={t('bench.report')} open={ver === 'campeao'}><ChampionReport /></Fold>
    </>
  );
}

const COMPARE = [['itens', 'bench.items'], ['runas', 'bench.runes'], ['builds', 'bench.builds']];

/** One comparison place: items, rune pages or whole builds. */
export function Compare({ ver, params }) {
  const kinds = PUBLIC && !CAIXA ? COMPARE.filter(([k]) => k !== 'runas') : COMPARE;
  const on = kinds.some(([k]) => k === ver) ? ver : 'itens';
  return (
    <>
      <div className="seg" role="group" aria-label={t('sub.build.comparar')}>
        {kinds.map(([k, label]) => (
          <button key={k} type="button" aria-pressed={k === on} onClick={() => navigate('/build/comparar', { ...params, ver: k }, { replace: true })}>{t(label)}</button>
        ))}
      </div>
      {on === 'itens' && <><section className="panel bench-order"><SequenceBar /></section><CompareItemsSection /></>}
      {on === 'runas' && <RuneCompare />}
      {on === 'builds' && <CompareBuilds />}
    </>
  );
}
