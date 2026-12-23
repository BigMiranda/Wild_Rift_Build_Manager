import { t } from '../i18n.js';
import { mmss, n0 } from '../format.js';
import { MAX_ENEMIES, setEnemies, toggleEnemy, useEnemies, useEnemyStats, useIndex } from '../campeoes.js';
import { holds, through } from '../championPage.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { ChampionSearch, ChampionToggles } from './ChampionBrowser.jsx';
import { useDrawer } from './Drawer.jsx';

/** The enemies' rows of the grid's index, in the order they were picked. */
export function useEnemyRows() {
  const codes = useEnemies();
  const { value } = useIndex();
  const by = new Map((value?.campeoes ?? []).map((c) => [c.codigo, c]));
  return codes.map((c) => by.get(c)).filter(Boolean);
}

function EnemyDrawer() {
  const { value } = useIndex();
  const codes = useEnemies();
  const { close } = useDrawer();
  if (!value) return <p className="muted">{t('app.loading')}</p>;
  return (
    <>
      <div className="spread en-count">
        <span role="status">{t('cp.enemiesCount', { n: codes.length })}</span>
        <button type="button" className="primary" onClick={close}>{t('cp.done')}</button>
      </div>
      <ChampionSearch list={value.campeoes} onEnter={(c) => toggleEnemy(c.codigo)}>
        {(list) => <ChampionToggles list={list} picked={codes} max={MAX_ENEMIES} onToggle={toggleEnemy} />}
      </ChampionSearch>
    </>
  );
}

/** "Contra quem?": five places; the same team for the champion's page and the bench. */
export function EnemyBar({ help = true }) {
  const rows = useEnemyRows();
  const { open } = useDrawer();
  const pick = () => open({ title: t('cp.enemies'), render: () => <EnemyDrawer /> });
  return (
    <div className="en-bar">
      <div className="en-title">
        <h3>{t('cp.enemies')}</h3>
        {help && rows.length === 0 && <span className="muted">{t('cp.enemiesHelp')}</span>}
      </div>
      <div className="en-slots">
        {rows.map((c) => (
          <button key={c.codigo} type="button" className={`en-slot dmg-${c.dano}`} title={t('cp.remove', { name: c.nome })}
            aria-label={t('cp.remove', { name: c.nome })} onClick={() => toggleEnemy(c.codigo)}>
            <ChampionAvatar name={c.nome} size={44} />
          </button>
        ))}
        {rows.length < MAX_ENEMIES && <button type="button" className="en-add" onClick={pick}>{rows.length ? '+' : t('cp.enemiesAdd')}</button>}
        {rows.length > 0 && <button type="button" className="link" onClick={() => setEnemies([])}>{t('cp.enemiesClear')}</button>}
      </div>
    </div>
  );
}

/** What each side takes from the other, by the sheet at the minute: `total` is my build's, `damage` my damage's type. */
export function EnemyNumbers({ total, damage, minute }) {
  const codes = useEnemies();
  const foes = useEnemyStats(codes, minute);
  if (!total) return null;
  if (codes.length === 0) return <p className="muted">{t('cp.vsPick')}</p>;
  if (foes.length === 0) return <p className="muted">{t('app.loading')}</p>;
  return (
    <>
      <div className="table-wrap">
        <table className="vs-table">
          <thead>
            <tr>
              <th scope="col">{t('cp.enemy')}</th>
              <th scope="col">{t('cp.vsYou')}</th>
              <th scope="col">{t('cp.vsYouHolds')}</th>
              <th scope="col">{t('cp.vsIt')}</th>
              <th scope="col">{t('cp.vsItHolds')}</th>
            </tr>
          </thead>
          <tbody>
            {foes.map((f) => (
              <tr key={f.page.codigo}>
                <th scope="row">
                  <span className="vs-who">
                    <ChampionAvatar name={f.page.nome} size={36} />
                    <span>{f.page.nome}<small className={`dmg dmg-${f.page.dano}`}>{t(`cp.damage.${f.page.dano}`)}</small></span>
                  </span>
                </th>
                {!f.total && <td colSpan="4" className="muted">{t('cp.vsNone')}</td>}
                {f.total && <><td data-label={t('cp.vsYou')}>{n0(100 * through(f.total, total, f.page.dano))}</td>
                <td data-label={t('cp.vsYouHolds')}><strong>{n0(holds(f.total, total, f.page.dano))}</strong></td>
                <td data-label={t('cp.vsIt')}>{n0(100 * through(total, f.total, damage))}</td>
                <td data-label={t('cp.vsItHolds')}><strong>{n0(holds(total, f.total, damage))}</strong></td></>}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="muted small">{t('cp.vsHelp', { time: mmss(minute) })}</p>
    </>
  );
}
