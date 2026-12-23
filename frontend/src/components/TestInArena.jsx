import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { mmss } from '../format.js';
import { defaultBrain } from '../brainDefaults.js';
import { loadPage } from '../campeoes.js';
import { useEnemyRows } from './Enemies.jsx';

/** The ragdoll the build is tested on by default: 10000 health, 100/100, hitting once a second (so "in combat" starts). */
export const ATTACKING_DUMMY = {
  name: 'Boneco de pano', health: 10000, armor: 100, magicResist: 100, radius: 80, moveSpeed: 350, behavior: 'ataca',
  attackDamage: 100, spells: [], appliesEffects: false, hitEvery: 1, atMax: false,
};

const plan = () => ({ focus: 'nearest', order: [], shared: true, switchBelow: 0.25, chainCc: false });
const slot = (team, patch) => ({
  team, buildId: null, minute: null, x: null, y: null, target: null, followTeam: true, autoAbilities: true,
  priority: ['R', '3', '1', '2'], brain: defaultBrain('testar_na_arena'), activations: {}, ...patch,
});

/** Opens the arena on an unsaved scenario, playing as soon as it has run (the arena reads its saved state). */
export function openInArena(scenario) {
  try {
    localStorage.setItem('ornn-planner-arena', JSON.stringify(scenario));
    localStorage.setItem('ornn-planner-arena-tab', 'scenario');
    localStorage.setItem('ornn-planner-arena-autoplay', '1');
  } catch {
    /* storage unavailable: the arena opens as it was */
  }
  window.dispatchEvent(new CustomEvent('ornn-arena-load', { detail: scenario }));
  window.dispatchEvent(new CustomEvent('ornn-open-tab', { detail: 'arena' }));
}

/**
 * "Testar na Arena": the open build at the minute chosen, against the opponent picked next to the button — an enemy of
 * "Contra quem?" with its most common build (the first one by default), the attacking ragdoll, another saved build, or
 * a saved scenario (the build takes the slot of its champion). A build with changes goes as it is on the screen
 * (`build`), a saved one by its id. The arena opens on a new scenario that is not saved.
 */
export default function TestInArena({ build = null, buildId, buildName, minute, builds, compact = false, button = 'arenaTest.button', primary = false }) {
  const enemies = useEnemyRows().filter((e) => e.itens?.length);
  const [picked, setPicked] = useState(null);
  const gone = picked?.startsWith('e:') && !enemies.some((e) => `e:${e.codigo}` === picked);
  const opponent = !picked || gone ? (enemies[0] ? `e:${enemies[0].codigo}` : 'dummy') : picked;
  const [options, setOptions] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => {
    setOptions(null);
    if (!buildId) return undefined;
    let live = true;
    api.get(`/api/lab/test-options?buildId=${buildId}`).then((o) => { if (live) setOptions(o); })
      .catch(() => { if (live) setOptions({ scenarios: [] }); });
    return () => { live = false; };
  }, [buildId]);
  const at = minute == null ? null : Math.round(minute * 100) / 100;

  const go = async () => {
    setError(null);
    const mine = build ? { build: { ...build, id: null } } : { buildId };
    const me = slot(0, { ...mine, minute: at, x: 4600, y: 0 });
    const name = t('arenaTest.name', { build: buildName, time: at == null ? t('report.minuteAuto') : mmss(at) });
    try {
      if (opponent === 'dummy') {
        openInArena({ id: null, name, note: '', duration: 30, actions: [], teams: [plan(), plan()],
          fighters: [me, slot(1, { dummy: { ...ATTACKING_DUMMY }, x: 5400, y: 0, brain: 'script' })] });
        return;
      }
      const [kind, id, index] = opponent.split(':');
      if (kind === 'e') {
        const page = await loadPage(id);
        const other = page.caminhos[0]?.build;
        if (!other) throw new Error(t('cp.vsNone'));
        openInArena({ id: null, name: `${name} × ${page.nome}`, note: '', duration: 40, actions: [], teams: [plan(), plan()],
          fighters: [me, slot(1, { build: { ...other, id: null }, minute: at, x: 5400, y: 0 })] });
        return;
      }
      if (kind === 'b') {
        const other = builds.find((b) => b.id === Number(id));
        openInArena({ id: null, name: `${name} × ${other?.name ?? id}`, note: '', duration: 40, actions: [], teams: [plan(), plan()],
          fighters: [me, slot(1, { buildId: Number(id), minute: at, x: 5400, y: 0 })] });
        return;
      }
      const sc = await api.get(`/api/arena/scenarios/${id}`);
      const k = Number(index);
      openInArena({
        ...sc, id: null, name: `${sc.name} · ${buildName}`,
        fighters: sc.fighters.map((f, i) => (i === k ? { ...f, buildId: null, build: null, ...mine, minute: at, brain: defaultBrain('testar_na_arena') } : f)),
      });
    } catch (e) {
      setError(e.message);
    }
  };

  return (
    <span className={`test-arena${compact ? ' compact' : ''}`}>
      <select value={opponent} onChange={(e) => setPicked(e.target.value)} aria-label={t('arenaTest.opponent')}
        title={t('arenaTest.opponent')} disabled={!build && !buildId}>
        {enemies.length > 0 && (
          <optgroup label={t('cp.enemies')}>
            {enemies.map((c) => <option key={c.codigo} value={`e:${c.codigo}`}>{c.nome}</option>)}
          </optgroup>
        )}
        <option value="dummy">{t('arenaTest.dummy')}</option>
        {builds.some((b) => b.id !== buildId && b.unitCode !== 'RAGDOLL') && (
          <optgroup label={t('arenaTest.builds')}>
            {builds.filter((b) => b.id !== buildId && b.unitCode !== 'RAGDOLL').map((b) => (
              <option key={b.id} value={`b:${b.id}`}>{b.name} · {b.unitCode}</option>
            ))}
          </optgroup>
        )}
        {options?.scenarios?.length > 0 && (
          <optgroup label={t('arenaTest.scenarios')}>
            {options.scenarios.flatMap((s) => s.slots.map((sl) => (
              <option key={`${s.id}:${sl.index}`} value={`s:${s.id}:${sl.index}`}>
                {s.name}{s.slots.length > 1 ? ` · ${t('ptest.slot', { n: sl.index + 1, side: t(`report.team${sl.team}`) })}` : ''}
              </option>
            )))}
          </optgroup>
        )}
      </select>
      <button className={primary ? 'primary' : ''} onClick={go} disabled={!build && !buildId}
        title={t('arenaTest.title', { time: at == null ? t('report.minuteAuto') : mmss(at) })}>
        {t(button)}
      </button>
      {error && <small className="error">{error}</small>}
    </span>
  );
}
