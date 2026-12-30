import { useEffect, useRef, useState } from 'react';
import { t } from '../../i18n.js';
import { BLUE, NO_BAN, enemyOf, teamKey } from '../../liveGame.js';
import { buildsOf, duelsOf, onStage, picksOf, recordOf, stageBoxes, teamsOf } from '../../obsDraft.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';
import { matchOf } from './SceneView.jsx';
import { Loadout, Setup, Whole as PlanTree } from './pieces.jsx';
import '../../pages/obs.css';

/**
 * The draft as a championship shows it: picks and bans at the bottom, and above them what the app knows of one pick at a
 * time (the last one told, then the others by turns) beside the lanes and the two teams compared; `planning` = the user's
 * plan instead. `shown` as in DraftView.
 */
export default function ChampionshipDraft({ x, y, w, h, areas, game, likely, shown, facts, mine, byId, planning = false }) {
  const seconds = useSince(JSON.stringify([game?.id, game?.lastPick]));
  const { stage, strip } = stageBoxes({ x, y, w, h }, areas);
  const picks = picksOf(game, likely);
  const now = onStage(game, picks, seconds);
  const plan = planning ? matchOf(game, likely, byId) : null;
  const u = Math.min(h / 100, w / 178, stage.w / 140, strip.w / 140);
  const box = (b) => ({ inset: 'auto', left: b.x, top: b.y, width: b.w, height: b.h, '--u': `${u}px` });
  return (
    <>
      {plan ? <div className="ob ob-camp-plan" style={box(stage)}><PlanTree w={stage.w} h={stage.h} {...plan} /></div> : <div className="ob ob-camp" style={box(stage)}>
        {now?.pick ? <OnePick key={`${now.pick.side}${now.pick.name}`} {...{ pick: now.pick, picks, facts, likely, game, mine, byId, u }} />
          : now ? <Banned ban={now.ban} game={game} u={u} /> : <p className="ob-camp-wait">{t('draftv.waiting')}</p>}
        {(picks.ally.some(Boolean) || picks.enemy.some(Boolean)) && <Whole {...{ picks, facts, u }} />}
      </div>}
      <DraftStrip box={strip} {...{ game, picks, now: plan ? null : now, shown, u }} />
    </>
  );
}

/** Picks and bans in one strip: under the championship's stage, and under the analysis of the match before. */
export function DraftStrip({ box, game, picks, now = null, shown, u = Math.min(box.h / 30, box.w / 178) }) {
  const ally = game?.allySide ?? BLUE;
  return (
    <div className="ob ob-camp-strip" style={{ inset: 'auto', left: box.x, top: box.y, width: box.w, height: box.h, '--u': `${u}px` }}>
      <Team side={ally} {...{ game, picks: picks.ally, now, room: box.w, u }} />
      <Team side={enemyOf(ally)} end {...{ game, picks: picks.enemy, now, shown, room: box.w, u }} />
    </div>
  );
}

/** Whole seconds since `key` was last another one. */
function useSince(key) {
  const start = useRef([key, Date.now()]);
  const [, tick] = useState(0);
  if (start.current[0] !== key) start.current = [key, Date.now()];
  useEffect(() => {
    const timer = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(timer);
  }, []);
  return Math.floor((Date.now() - start.current[1]) / 1000);
}

const nameOf = (game, side) => game?.[teamKey(side)]?.name || t(`live.side.${side}`);

function Team({ side, end = false, game, picks, now, shown, room, u }) {
  const bans = game?.[teamKey(side)]?.bans ?? [];
  const last = game?.lastPick;
  const face = Math.round(Math.min(13 * u, (room / 10) * 0.76));
  return (
    <section className={`ob-camp-team ${side}${end ? ' end' : ''}`}>
      <header>
        <h2>{nameOf(game, side)}</h2>
        <span className="ob-d-bans">
          {Array.from({ length: Math.max(5, bans.length) }, (_, i) => bans[i]).map((b, i) => {
            const name = b && b !== NO_BAN ? b : null;
            return <span key={i} className={`ob-d-ban${name ? ' in' : ''}${name && last?.kind === 'ban' && last.side === side && last.champion === name ? ' last' : ''}`}>{name && <ChampionAvatar eager name={name} size={Math.round(5.6 * u)} />}</span>;
          })}
        </span>
      </header>
      <ol>
        {picks.map((p, i) => {
          const maybe = end && !p ? shown?.[i] : null;
          const name = p?.name ?? maybe;
          return (
            <li key={`${i}${name ?? ''}`} className={`${p ? 'in' : maybe ? 'maybe' : 'open'}${p && now?.pick === p ? ' now' : ''}`}>
              {name ? <ChampionAvatar eager name={name} size={face} /> : <i style={{ width: face, height: face }}>{i + 1}</i>}
              {p && <Loadout player={game[teamKey(side)].players[i]} size={Math.min(3.9 * u, (room / 10) * 0.19)} />}
              <strong>{name}</strong>
              <small>{maybe ? t('draftv.maybe') : p?.lane && t(`lane.${p.lane}`)}</small>
            </li>
          );
        })}
      </ol>
    </section>
  );
}

function Banned({ ban, game, u }) {
  return (
    <section className={`ob-camp-ban ob-d-last ${ban.side}`} aria-live="polite">
      <div key={ban.name} className={`${ban.side} ban`}>
        <span className="ob-d-face"><ChampionAvatar eager name={ban.name} size={Math.round(26 * u)} /></span>
        <strong>{ban.name}</strong>
        <small>{t('draftv.banned', { team: nameOf(game, ban.side) })}</small>
      </div>
    </section>
  );
}

/** One pick: who it plays against, the runes and spells real players take, the build most used and the one for these enemies. */
function OnePick({ pick, picks, facts, likely, game, mine, byId, u }) {
  const card = likely?.[pick.side]?.[pick.index];
  const b = buildsOf(pick, picks, facts);
  const m = matchOf(game, likely, byId);
  const me = m?.me.side === pick.side && m.me.index === pick.index;
  const ally = picks.ally.includes(pick);
  const foe = (ally ? picks.enemy : picks.ally).find((p) => p && p.lane && p.lane === pick.lane);
  const record = me || !ally ? recordOf(mine, pick.name, me) : null;
  const f = facts?.campeoes?.[pick.name];
  // the user's own plan, once they wrote one, wins over what the app would say
  const plan = me && game.plan?.auto === false && m.read.items.length ? m.read.items.map((x) => ({ id: x.itemId, from: null })) : null;
  const size = Math.round(9.2 * u);
  const load = me ? m.load : card && { page: card.runePage, spells: card.spells };
  return (
    <section className={`ob-camp-one ${pick.side}`} aria-live="polite">
      <header>
        <ChampionAvatar eager name={pick.name} size={Math.round(18 * u)} />
        <div>
          <h3>{pick.name}</h3>
          <p>{[pick.lane && t(`lane.${pick.lane}`), f?.classe && t(`class.${f.classe}`)].filter(Boolean).join(' · ')}</p>
          {load && <Setup load={load} size={6 * u} />}
        </div>
        {foe && <p className="ob-camp-foe"><small>{t('camp.against')}</small><ChampionAvatar eager name={foe.name} size={Math.round(10 * u)} /><strong>{foe.name}</strong></p>}
      </header>
      {b && (
        <div className="ob-camp-build">
          <h4>{t('camp.usual')} <small>{t(b.origin === 'reais' ? 'camp.builds' : 'camp.like', { n: b.builds, name: b.name })}</small></h4>
          <Items list={b.usual.map((id) => ({ id }))} size={size} />
        </div>
      )}
      {plan ? (
        <div className="ob-camp-build now"><h4>{t('plan.title')}</h4><Items list={plan} size={size} /></div>
      ) : b && (b.reasons.length > 0 || b.whole) && (
        <div className="ob-camp-build now">
          <h4>{t('camp.now')} <small>{b.reasons.length ? b.reasons.map((r) => t(`camp.r.${r.rule}${r.has ? '.has' : ''}`, { n: r.count })).join(' · ') : t('camp.same')}</small></h4>
          {b.now.some((i) => i.from) && <Items list={b.now} size={size} />}
        </div>
      )}
      {record && <p className="ob-camp-record">{t(me ? 'camp.mine' : 'camp.met', { name: pick.name, ...record })}</p>}
    </section>
  );
}

const Items = ({ list, size }) => <span className="ob-camp-items">{list.map((i, k) => <span key={`${k}${i.id}`} className={`ob-item${i.from ? ' next' : ''}`}><ItemIcon eager id={i.id} size={size} /></span>)}</span>;

/** The lanes face to face, and what each team has more of. */
function Whole({ picks, facts, u }) {
  const faces = (list) => <span>{list.map((n) => <ChampionAvatar eager key={n} name={n} size={Math.round(4.2 * u)} />)}</span>;
  const one = (p) => (p ? <ChampionAvatar eager name={p.name} size={Math.round(5.2 * u)} /> : <i />);
  const rows = teamsOf(picks, facts).filter((r) => r.ally.length || r.enemy.length);
  return (
    <aside className="ob-camp-all">
      <h4>{t('camp.lanes')}</h4>
      <ul className="lanes">{duelsOf(picks).map((d) => <li key={d.lane}><span>{one(d.ally)}</span><b>{t(`lane.${d.lane}`)}</b><span>{one(d.enemy)}</span></li>)}</ul>
      {rows.length > 0 && <h4>{t('camp.teams')}</h4>}
      <ul>{rows.map((r) => <li key={r.trait}>{faces(r.ally)}<b>{t(`camp.t.${r.trait}`)}</b>{faces(r.enemy)}</li>)}</ul>
    </aside>
  );
}
