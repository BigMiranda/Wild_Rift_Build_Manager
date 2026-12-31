import { useId } from 'react';
import { EVENT_SHAPES } from '../../eventShapes.js';
import { mmss, n0 } from '../../format.js';
import { t } from '../../i18n.js';
import { AFTER, apart, goldAt, momentAt, snap, tallyOf, weightiest } from '../../matchTimeline.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';
import './timeline.css';

const clock = (s) => mmss(s / 60);
const signed = (v) => `${v > 0 ? '+' : v < 0 ? '−' : ''}${n0(Math.abs(v))}`;
const short = (v) => (Math.abs(v) < 50 ? '0' : `${v > 0 ? '+' : v < 0 ? '−' : ''}${(Math.abs(v) / 1000).toLocaleString(undefined, { minimumFractionDigits: 1, maximumFractionDigits: 1 })}k`);
const team = (ours) => (ours ? 'nosso' : 'deles');
const KINDS = ['torre', 'arauto', 'dragao', 'barao', 'anciao'];
/** What the default panel says of the curve, the most telling first. */
const TELLING = ['virada', 'subida', 'melhor', 'salto', 'pico'];

/** One of the game's own symbols (the marks of its end chart), alone or inside another drawing. */
export function EventMark({ kind, size, x, y, className = '' }) {
  const path = <path d={EVENT_SHAPES[kind]} fillRule="evenodd" />;
  if (x == null) return <svg className={`tl-marca ${className}`} width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">{path}</svg>;
  return <g className={`tl-marca ${className}`} transform={`translate(${x - size / 2} ${y - size / 2}) scale(${size / 24})`}>{path}</g>;
}

/** The ticks of the gold axis from `low` to `top`: a round step, four or five lines. */
function ticksOf(low, top) {
  const step = [500, 1000, 2000, 5000, 10000].find((s) => (top - low) / s <= 5) ?? 20000;
  const out = [];
  for (let v = Math.ceil(low / step) * step; v <= top; v += step) if (v) out.push(v);
  return out;
}

/**
 * The match by the clock (docs/ao-vivo-analise.md): the gold difference, over it what each team took, under it the fights
 * and the user's finished items. The mouse (or the arrows) opens a moment: `pick` = 't' + its second, the same on the app and
 * on the stream. `line` = matchTimeline.timelineOf; `h` = the height it has to fill.
 */
export default function Timeline({ line, progress, moments = [], me, foe, u, w, h, pick, onPick }) {
  const id = useId();
  const left = 9 * u;
  const right = 3 * u;
  const over = line.objectives.length ? 10 * u : 2 * u;
  const fights = 7 * u;
  const bought = line.buys.length ? 8.5 * u : 0;
  // the curve takes what the rest leaves: the panel (22) and its gap (2), the minutes (4)
  const plot = h ? Math.max(18 * u, h - over - fights - bought - 28 * u) : 34 * u;
  const base = over + plot;
  const H = base + fights + 4 * u + bought;
  const x = (s) => left + ((w - left - right) * s) / line.end;
  // the scale goes from the worst to the best, so the curve takes the whole height; the zero is wherever it falls
  const pad = (v) => Math.max(500, v * 1.1);
  const top = pad(Math.max(...line.gold.map((p) => p.v)));
  const low = -pad(Math.max(...line.gold.map((p) => -p.v)));
  const y = (v) => over + ((top - v) / (top - low)) * plot;
  const zero = y(0);
  const path = line.gold.map((p, i) => `${i ? 'L' : 'M'}${x(p.t).toFixed(1)} ${y(p.v).toFixed(1)}`).join('');
  const area = `${path}L${x(line.gold.at(-1).t)} ${zero}L${x(line.gold[0].t)} ${zero}Z`;
  const at = pick?.startsWith('t') ? Number(pick.slice(1)) : null;
  const now = at == null ? null : momentAt(line, progress, at);
  const any = now && now.objectives.length + now.fights.length + now.buys.length > 0;
  const lit = (list, m) => (any ? (list.some((o) => o.t === m.t && o.kind === m.kind) ? ' aceso' : ' apagado') : '');
  const go = (s) => { if (`t${s}` !== pick) onPick(`t${s}`); };
  const second = (e) => {
    const r = e.currentTarget.getBoundingClientRect();
    return (((e.clientX - r.left) / r.width) * w - left) * (line.end / (w - left - right));
  };
  const keys = (e) => {
    const by = { ArrowRight: 1, ArrowLeft: -1 }[e.key];
    if (e.key === 'Escape' && pick) { e.stopPropagation(); onPick(null); return; }
    if (!by) return;
    e.preventDefault();
    e.stopPropagation();
    const stops = [...new Set([...line.objectives, ...line.fights, ...line.buys].map((o) => o.t))].sort((a, b) => a - b);
    const next = by > 0 ? stops.find((s) => s > (at ?? -1)) : [...stops].reverse().find((s) => s < (at ?? line.end + 1));
    if (next != null) go(next);
  };
  const acts = onPick ? { tabIndex: 0, onPointerMove: (e) => go(snap(line, second(e), (line.end * 1.6 * u) / w)), onKeyDown: keys } : {};
  return (
    <div className="tl" style={{ '--u': `${u}px` }}>
      <svg className="tl-svg" width={w} height={H} viewBox={`0 0 ${w} ${H}`} role="img" aria-label={t('tl.label')} {...acts}>
        <clipPath id={`${id}c`}><rect x="0" y="0" width={w} height={zero} /></clipPath><clipPath id={`${id}b`}><rect x="0" y={zero} width={w} height={H} /></clipPath>
        <rect className="fundo" x={left} y={over} width={w - left - right} height={plot} rx={u} />
        {Array.from({ length: Math.floor(line.end / 300) + 1 }, (_, i) => i * 300).map((s) => (
          <g key={s} className="grade"><line x1={x(s)} x2={x(s)} y1={over} y2={base + fights} /><text x={x(s)} y={base + fights + 3 * u} textAnchor="middle">{s / 60}′</text></g>
        ))}
        {ticksOf(low, top).map((v) => <g key={v} className="grade"><line x1={left} x2={w - right} y1={y(v)} y2={y(v)} /><text x={left - u} y={y(v) + 0.8 * u} textAnchor="end">{short(v).replace(/[.,]0k/, 'k')}</text></g>)}
        <path className="nossa" d={area} clipPath={`url(#${id}c)`} /><path className="deles" d={area} clipPath={`url(#${id}b)`} />
        <line className="zero" x1={left} x2={w - right} y1={zero} y2={zero} />
        {apart(line.objectives, x, 6.6 * u).map((o) => {
          const v = goldAt(line.gold, o.t);
          return (
            <g key={`${o.t}${o.kind}`} className={`tl-obj ${team(o.ours)}${lit(now?.objectives ?? [], o)}`}>
              <path className="haste" d={`M${o.at} ${7.4 * u}L${o.was} ${over}V${v == null ? zero : y(v)}`} />
              <EventMark kind={o.kind} size={6.4 * u} x={o.at} y={3.8 * u} />
            </g>
          );
        })}
        <path className="ouro" d={path} />
        {!now && line.checks.map((c) => (
          <g key={c.t} className="marco"><circle cx={x(c.t)} cy={y(c.v)} r={0.9 * u} /><text x={x(c.t)} y={y(c.v) + (c.v >= 0 ? -1.8 : 3.4) * u} textAnchor="middle">{short(c.v)}</text></g>
        ))}
        {apart(line.fights, x, 3.4 * u).sort((a, b) => b.big - a.big).map((f) => <g key={f.t} className={`tl-luta ${team(f.ours)}${lit(now?.fights ?? [], f)}`}><EventMark kind="luta" size={(f.big ? 5 : 3.2) * u} x={f.at} y={base + fights / 2} /></g>)}
        {apart(line.buys, x, 6.2 * u).map((b) => (
          <foreignObject key={`${b.t}${b.id}`} className={`tl-compra${lit(now?.buys ?? [], b)}`} x={b.at - 2.8 * u} y={base + fights + 4.6 * u} width={5.6 * u} height={5.6 * u}><ItemIcon eager id={b.id} size={Math.round(5.6 * u)} /></foreignObject>
        ))}
        {now && <g className="agora"><line x1={x(at)} x2={x(at)} y1={over - u} y2={base + fights} />{now.gold != null && <circle cx={x(at)} cy={y(now.gold)} r={1.2 * u} />}</g>}
      </svg>
      <div className="tl-painel">{now ? <Moment {...{ now, u, me, foe, onPick }} missing={line.boards.length > 0 && !now.board} /> : <Whole {...{ line, moments, u, onPick }} />}</div>
    </div>
  );
}

/** The match as a whole: what each side took, and the moments that decided the gold. */
function Whole({ line, moments, u, onPick }) {
  const tally = tallyOf(line.objectives);
  const top = weightiest(line.objectives);
  const told = TELLING.map((k) => moments.find((m) => m.kind === k)).filter(Boolean).slice(0, top ? 2 : 3).sort((a, b) => a.m - b.m);
  const press = (s) => (onPick ? { onClick: () => onPick(`t${Math.round(s)}`) } : { disabled: true });
  return (
    <>
      {line.objectives.length > 0 && (
        <dl className="tl-placar">
          {['ours', 'theirs'].map((side) => (
            <div key={side} className={team(side === 'ours')}>
              <dt>{t(`tl.${side}`)}</dt>
              <dd>{KINDS.filter((k) => tally[side][k]).map((k) => <span key={k} title={t(`tl.${k}`)}><EventMark kind={k} size={5 * u} />{tally[side][k] > 1 && <b>{tally[side][k]}</b>}</span>)}{!Object.keys(tally[side]).length && '—'}</dd>
            </div>
          ))}
        </dl>
      )}
      <ul className="tl-momentos">
        {told.map((k) => <li key={k.kind} className={team(k.ours)}><button type="button" {...press(k.m * 60)}><b>{Math.floor(k.m)}′</b> {t(`an.m.${k.kind}.${k.ours ? 'nos' : 'eles'}`, { v: n0(k.v), to: Math.floor(k.to ?? 0) })}</button></li>)}
        {top && <li className={team(top.ours)}><button type="button" {...press(top.t)}><EventMark kind={top.kind} size={4 * u} /> {t(`tl.worth.${team(top.ours)}`, { what: t(`tl.${top.kind}`), at: clock(top.t), v: n0(Math.abs(top.gain)) })}</button></li>}
        {!told.length && !top && <li>{t('an.even')}</li>}
      </ul>
    </>
  );
}

/** A moment: the clock, the gold, what happened and how the ten were. */
function Moment({ now, u, me, foe, onPick, missing }) {
  const { board } = now;
  const known = now.fights.filter((f) => f.nos + f.eles > 0);
  return (
    <>
      <div className="tl-hora">
        <strong>{clock(now.t)}</strong>
        {now.score && <span className="abates"><b className="nosso">{now.score[0]}</b> × <b className="deles">{now.score[1]}</b></span>}
        {now.gold != null && <span className={now.gold >= 0 ? 'nosso' : 'deles'}><i /><b>{signed(now.gold)}</b> {t('tl.gold')}</span>}
        {now.gain != null && <span className={now.gain >= 0 ? 'nosso' : 'deles'}><i className="seta" /><b>{signed(now.gain)}</b> {t('tl.next', { m: AFTER / 60 })}</span>}
      </div>
      <ul className="tl-houve">
        {now.objectives.map((o) => <li key={`${o.t}${o.kind}`} className={team(o.ours)}><EventMark kind={o.kind} size={4.4 * u} />{t(`tl.took.${team(o.ours)}`, { what: t(`tl.${o.kind}`) })}</li>)}
        {(known.length ? known : now.fights.slice(0, 1)).map((f) => <li key={f.t} className={team(f.ours)}><EventMark kind="luta" size={3.8 * u} />{f.nos + f.eles ? t('tl.fight', { a: f.nos, b: f.eles }) : t(`tl.fight.${team(f.ours)}`)}</li>)}
        {now.buys.map((b) => <li key={b.id}><ItemIcon eager id={b.id} size={Math.round(4.4 * u)} />{t('tl.bought')}</li>)}
        {onPick && <li><button type="button" className="tl-volta" onClick={() => onPick(null)}>{t('tl.whole')}</button></li>}
      </ul>
      {missing && <p className="tl-sem">{t('tl.noBoard')}</p>}
      {board && (
        <div className="tl-dez">
          <small>{t('tl.board', { at: clock(board.t) })}</small>
          {['nos', 'eles'].map((side) => (
            <ul key={side} className={team(side === 'nos')}>
              {board[side].map((r, i) => (
                <li key={r.campeao ?? i} className={r.campeao && r.campeao === me ? 'eu' : r.campeao && r.campeao === foe ? 'rival' : ''}>
                  {r.campeao && <ChampionAvatar eager name={r.campeao} size={Math.round(5 * u)} />}
                  <b>{r.ouro == null ? '—' : short(r.ouro).slice(1)}</b>
                  <small>{r.kda?.join('/') ?? ''}</small>
                  <span className="itens">{(r.itens ?? []).map((i2, k) => <ItemIcon key={`${i2}${k}`} eager id={i2} size={Math.max(8, Math.round(2.05 * u))} />)}</span>
                </li>
              ))}
            </ul>
          ))}
        </div>
      )}
    </>
  );
}
