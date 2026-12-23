import { t } from '../i18n.js';
import { mmss, statLabel, statValue } from '../format.js';
import { useBuild } from '../buildContext.jsx';
import { navigate } from '../router.js';
import { CAIXA, PUBLIC } from '../publicMode.js';
import { useDrawer } from './Drawer.jsx';
import ChampionPicker, { ChampionAvatar } from './ChampionPicker.jsx';
import InventorySlots from './InventorySlots.jsx';
import MinuteInput from './MinuteInput.jsx';
import TestInArena from './TestInArena.jsx';
import Conditionals from './Conditionals.jsx';
import { ItemReader } from './BuildDock.jsx';
import { StatIcon } from './StatIcon.jsx';

/** The stats always in sight while the build changes. */
const STRIP = ['Max Health', 'Armor', 'Magic Resistance', 'Attack Damage', 'Ability Power', 'Ability Haste', '% Attack Speed'];

/**
 * The bench's header, over its four screens: the champion, the build's name and "Salvar", what is held at the minute,
 * the minute itself and the stats it gives, so a change anywhere shows here at once.
 */
export default function BuildHeader() {
  const b = useBuild();
  const { open } = useDrawer();
  if (!b?.draft) return null;
  const { draft, dirty, update, save, point, moment, setSelectedMinute, selectedMinute, itemsById, builds, condOverride, meta, result, payload } = b;
  const unit = meta.units?.find((u) => u.code === draft.unitCode);
  const ids = (point?.contributions ?? []).filter((c) => !c.rune).map((c) => c.itemId);
  const end = result?.series?.length ? result.series[result.series.length - 1].minute : null;
  const readItem = (id) => open({ title: itemsById.get(id)?.name ?? '', render: () => <ItemReaderLive id={id} /> });
  const unsaved = dirty || condOverride || draft.id == null;
  return (
    <div className="build-header" role="region" aria-label={t('header.label')}>
      <div className="bh-row">
        {!PUBLIC || CAIXA ? (
          <button type="button" className="bh-champ" onClick={() => navigate(`/campeoes/${draft.unitCode}`)} disabled={draft.unitCode === 'RAGDOLL'}
            title={t('bench.page', { name: unit?.name ?? '' })} aria-label={t('bench.page', { name: unit?.name ?? '' })}>
            <ChampionAvatar name={unit?.name ?? draft.unitCode} size={40} />
          </button>
        ) : <ChampionAvatar name={unit?.name ?? draft.unitCode} size={40} />}
        <span className="bh-title">
          <input className="bh-name" value={draft.name} aria-label={t('build.name')} onChange={(e) => update({ name: e.target.value })} />
          <ChampionPicker units={meta.units} value={draft.unitCode} onChange={(unitCode) => update({ unitCode })} />
        </span>
        <InventorySlots ids={ids} itemsById={itemsById} size={32} onPick={readItem} />
        <span className="bh-buttons">
          <button className={condOverride ? 'on' : ''} title={condOverride ? t('cond.changedHelp') : undefined}
            onClick={() => open({ title: t('cond.title'), render: () => <Conditionals /> })}>{t(condOverride ? 'cond.changed' : 'header.conditionals')}</button>
          {(!PUBLIC || CAIXA) && draft.unitCode !== 'RAGDOLL' && (
            <TestInArena compact build={unsaved ? payload : null} buildId={draft.id} buildName={draft.name} minute={point?.minute ?? null} builds={builds} />
          )}
          <button className="primary" onClick={save} disabled={!unsaved}>{t('bench.save')}</button>
        </span>
      </div>
      {point && (
        <div className="bh-row bh-now">
          <label className="bh-minute" title={t('header.minuteHelp')}>
            <span>{t('cp.at')}</span>
            <MinuteInput value={selectedMinute} onChange={setSelectedMinute} placeholder={moment != null ? mmss(moment) : '—'} />
            <input type="range" min="0" max={end ?? 30} step="0.5" value={moment ?? end ?? 0} aria-label={t('cp.at')} aria-valuetext={moment != null ? mmss(moment) : ''}
              onChange={(e) => setSelectedMinute(Number(e.target.value))} />
            <small>{t('cp.level', { n: point.level })}</small>
          </label>
          <ul className="bh-stats">
            {STRIP.filter((s) => (point.total[s] ?? 0) > 0.05).map((s) => (
              <li key={s} title={statLabel(s)}><StatIcon stat={s} size={14} /><span className="sr">{statLabel(s)}</span>{statValue(s, point.total[s])}</li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}

/** The item reader in the drawer, following the open build's minute. */
export function ItemReaderLive({ id }) {
  const { itemsById, point, result, passiveValues } = useBuild();
  const item = itemsById.get(id);
  if (!item) return null;
  return (
    <ItemReader item={item} point={point} onClose={null}
      overlay={point ? passiveValues.overlayAt('active', point.minute) : undefined} prices={result?.statPrices} />
  );
}
