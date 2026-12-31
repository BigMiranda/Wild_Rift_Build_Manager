import { t } from '../../i18n.js';
import { BLUE, NO_BAN, bannedChampions, enemyOf, likelyLane, teamKey } from '../../liveGame.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import { Damage } from './ChampionshipDraft.jsx';
import { Loadout, Setup, stateOf, tile, Ways } from './pieces.jsx';
import '../../pages/obs.css';

/**
 * The draft over the whole scene (the game is covered): the two teams as they are being told in Ao vivo, the ally on the
 * left, their bans, and the last champion told, big in the middle and lit in its place. `shown` = the champions
 * on the phone's screen and not confirmed, by card, only the ones both teams see (obsDraft.previewsOf). `plan` = the user's plan (matchOf)
 * in the middle, instead of the last champion.
 */
export default function DraftView({ x = 0, y = 0, w, h, game, likely, shown, facts, plan = null }) {
  const ally = game?.allySide ?? BLUE;
  const last = game?.lastPick ?? null;
  const started = ['blue', 'red'].some((k) => game?.[k]?.players?.some((p) => p.champion) || bannedChampions(game?.[k]).length);
  // the unit: a hundredth of the height, less when the box is narrow for it
  const u = Math.min(h / 100, w / 150);
  const lit = (side, kind, name) => !!last && last.side === side && last.kind === kind && last.champion === name;
  const team = (side, end) => {
    const tm = game?.[teamKey(side)] ?? { players: [], bans: [] };
    const bans = Array.from({ length: Math.max(5, tm.bans?.length ?? 0) }, (_, i) => tm.bans?.[i] ?? null);
    return (
      <section className={`ob-d-team ${side}${end ? ' end' : ''}`}>
        <h2>{tm.name || t(`live.side.${side}`)}</h2>
        <ol className="ob-d-picks">
          {[0, 1, 2, 3, 4].map((i) => {
            const p = tm.players?.[i];
            const name = p?.champion;
            const maybe = name ? null : (end ? shown?.enemy : shown?.ally)?.[i];
            return (
              <li key={`${i}${name ?? maybe ?? ''}`} className={`${name ? 'in' : maybe ? 'maybe' : 'open'}${name && lit(side, 'pick', name) ? ' last' : ''}`}>
                {name ? <ChampionAvatar eager name={name} size={Math.round(12.5 * u)} /> : maybe ? <ChampionAvatar eager name={maybe} size={Math.round(12.5 * u)} /> : <i>{i + 1}</i>}
                {name && <p><strong>{name}</strong><small>{p.lane ?? likelyLane(likely, side, name)}</small><Loadout player={p} size={5.2 * u} /></p>}
                {maybe && <p><strong>{maybe}</strong><small>{t('draftv.maybe')}</small></p>}
              </li>
            );
          })}
        </ol>
        <div className="ob-d-bans">
          <span>{t('live.bans')}</span>
          {bans.map((b, i) => (
            <span key={i} className={`ob-d-ban${b && b !== NO_BAN ? ' in' : ''}${b && lit(side, 'ban', b) ? ' last' : ''}`}>{b && b !== NO_BAN ? <ChampionAvatar eager name={b} size={Math.round(5.6 * u)} /> : null}</span>
          ))}
        </div>
      </section>
    );
  };
  return (
    <div className="ob ob-draft" style={{ inset: 'auto', left: x, top: y, width: w, height: h, '--u': `${u}px` }}>
      {team(ally, false)}
      <div className="ob-d-last" aria-live="polite">
        {plan ? <Mine {...plan} u={u} /> : last ? (
          <div key={`${last.side}${last.kind}${last.champion}`} className={`${last.side} ${last.kind}`}>
            <span className="ob-d-face"><ChampionAvatar eager name={last.champion} size={Math.round(30 * u)} /></span>
            <strong>{last.champion}</strong>
            <small>{t(last.kind === 'ban' ? 'draftv.banned' : 'draftv.picked', { team: game[teamKey(last.side)]?.name || t(`live.side.${last.side}`) })}</small>
            {last.kind === 'pick' && <Damage fact={facts?.campeoes?.[last.champion]} u={u * 0.8} />}
          </div>
        ) : !started && <p>{t('draftv.waiting')}</p>}
      </div>
      {team(enemyOf(ally), true)}
    </div>
  );
}

/** The user's plan in the column between the teams: the loadout, the purchases in order and the decision ahead. */
function Mine({ me, read, load, name, u }) {
  return (
    <div className="ob-d-plan">
      <h3>{t('plan.title')}</h3>
      <Setup load={load} size={6.4 * u} />
      <span className="itens">{read.items.map((x) => tile(stateOf(read, x), x.itemId, 11.4 * u, x.id))}</span>
      {read.decision && <Ways decision={read.decision} name={name} size={5 * u} max={3} />}
      {!read.items.length && <p>{me.player.champion}</p>}
    </div>
  );
}
