import { useLayoutEffect, useMemo, useRef } from 'react';
import { mmss, n0 } from '../../format.js';
import { t } from '../../i18n.js';
import { findRune, runeIcon } from '../../runes.js';
import { curveOf, dealtOf, eventsOf, finalItems, highlightsOf, MEASURES, momentsOf, numberCards, PARTS, PERCENT, planVersus, purchasesOf, ready, stacksOf, sufferedOf, teamsOf, topsOf, TYPES } from '../../matchAnalysis.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';
import { statColor, StatIcon } from '../StatIcon.jsx';
import { countedValue } from '../MatchBoard.jsx';
import { Gathered } from './pieces.jsx';
import { matchOf } from './SceneView.jsx';
import '../../pages/obs.css';

const clock = (s) => mmss(s / 60);

/** Everything the parts draw, worked out once for each version of the match. */
export function useAnalysis(data, byId) {
  return useMemo(() => {
    if (!data?.jogo) return null;
    const { jogo: game, provaveis: likely, real } = data;
    const m = matchOf(game, likely, byId);
    if (!m) return { game, real, m: null };
    const byName = new Map([...byId.values()].map((i) => [i.name, i]));
    const made = finalItems(m.me.player, real, byName, byId);
    const versus = planVersus(m.read.items.map((x) => x.itemId), made, byId);
    const curve = curveOf(game.progress, real);
    const won = real?.venceu ?? game.progress?.venceu ?? null;
    const moments = momentsOf(curve.gold, won);
    const events = eventsOf(game.progress);
    return {
      game, real, m, byName, made, versus, curve, won, moments, events,
      buys: purchasesOf(game.progress, m.me.player.champion, byId),
      stacks: stacksOf(game.progress, real, byName), dealt: dealtOf(real), hit: sufferedOf(real), tops: topsOf(real), teams: teamsOf(real), says: highlightsOf({ real, versus, moments, events }),
    };
  }, [data, byId]);
}

/**
 * The match that ended, a part at a time (docs/ao-vivo-analise.md): the app and the OBS page draw this same thing, in the
 * places given (obsScene.analysisBoxes). `onPart` / `onPick` only in the app.
 */
export default function Analysis({ data, boxes, byId, part, pick, collecting, onPart, onPick }) {
  const a = useAnalysis(data, byId);
  if (!a) return null;
  const { main, side } = boxes;
  const u = Math.min(main.h / 100, main.w / 150);
  const at = (b, unit) => ({ inset: 'auto', left: b.x, top: b.y, width: b.w, height: b.h, '--u': `${unit}px` });
  const open = PARTS.includes(part) ? part : 'build';
  const Part = VIEWS[open];
  const props = { a, byId, u, w: main.w, pick, onPick, collecting };
  return (
    <>
      <section className={`ob ob-analise${side ? '' : ' so'}`} style={at(main, u)}>
        {!side && <Short a={a} u={u} />}
        <nav>{PARTS.map((k) => <button key={k} type="button" className={k === open ? 'on' : ready(k, a.real) ? '' : 'sem'} aria-current={k === open} onClick={() => onPart?.(k)}>{t(`an.${k}`)}</button>)}</nav>
        <div className={`ob-an-parte ${open}`} key={open}>
          <Fit w={main.w} h={main.h}>{!a.m ? <Empty text={t('an.noMe')} /> : ready(open, a.real) ? <Part {...props} /> : <Empty text={t(collecting ? 'an.collecting' : 'an.notYet')} busy={collecting} />}</Fit>
        </div>
      </section>
      {side && <section className="ob ob-an-lado" style={at(side, Math.min(side.w / 46, side.h / 60))}><Short a={a} u={Math.min(side.w / 46, side.h / 60)} tall /></section>}
    </>
  );
}

/** A part taller than its place is drawn smaller: it never runs over the tabs above it. */
function Fit({ w, h, children }) {
  const ref = useRef(null);
  useLayoutEffect(() => {
    const el = ref.current;
    el.style.zoom = 1;
    // a smaller drawing is also wider, so its lines break less: a few steps settle it
    for (let k = 0, zoom = 1; k < 4 && el.getBoundingClientRect().height > el.parentElement.getBoundingClientRect().height + 1; k++) {
      zoom *= Math.max(0.5, Math.sqrt(el.parentElement.getBoundingClientRect().height / el.getBoundingClientRect().height)) * 0.99;
      el.style.zoom = zoom;
    }
  }, [children, w, h]);
  return <div className="ob-an-cabe" ref={ref}>{children}</div>;
}

/** The app's estimate of what the item's stats did, each number in its stat's symbol and colour. */
const ESTIMATED = { armadura: 'Armor', resistencia_magica: 'Magic Resistance', vida: 'Max Health', dano_ataque: 'Attack Damage', poder_habilidade: 'Ability Power' };
const Estimates = ({ of, size }) => of.length > 0 && (
  <p className="estimado">≈ {of.map((e) => <span key={e.oque} title={t(`an.e.${e.oque}`)} style={{ color: statColor(ESTIMATED[e.oque]) }}><StatIcon stat={ESTIMATED[e.oque]} size={size} /><b>{n0(e.valor)}</b></span>)}</p>
);

const Empty = ({ text, busy }) => <p className={`ob-an-vazio${busy ? ' indo' : ''}`}>{text}</p>;

/** The match in short: who against whom, how it ended, the numbers on the top of the game's screen. */
function Short({ a, u, tall = false }) {
  const { m, won, game } = a;
  if (!m) return null;
  const p = m.me.player;
  const foe = m.me.opponent?.player;
  const last = game.progress?.pontos?.at(-1);
  const kda = p.kills != null ? [p.kills, p.deaths, p.assists] : [...(game.progress?.pontos ?? [])].reverse().find((x) => x.kda)?.kda;
  const kills = [...(game.progress?.pontos ?? [])].reverse().find((x) => x.abates)?.abates;
  return (
    <header className={`ob-an-curto${tall ? ' alto' : ''}`}>
      <span className="quem"><ChampionAvatar eager name={p.champion} size={Math.round((tall ? 15 : 11) * u)} />{foe && <><i>×</i><ChampionAvatar eager name={foe.champion} size={Math.round((tall ? 11 : 8) * u)} /></>}</span>
      {won != null && <strong className={won ? 'venceu' : 'perdeu'}>{t(won ? 'an.won' : 'an.lost')}</strong>}
      <span className="dados">
        {kda && <b>{kda.join('/')}</b>}
        {kills && <span>{t('an.kills', { a: kills[0], b: kills[1] })}</span>}
        {last?.t > 60 && <span>{clock(last.t)}</span>}
      </span>
    </header>
  );
}

const on = (pick, id) => (pick === id ? ' escolhido' : pick ? ' outro' : '');
const press = (onPick, pick, id) => (onPick ? { role: 'button', tabIndex: 0, onClick: () => onPick(pick === id ? null : id), onKeyDown: (e) => { if (e.key === 'Enter') onPick(pick === id ? null : id); } } : {});

/** The plan above, what came out under it, and the purchases by the minute. */
function Build({ a, byId, u, pick, onPick }) {
  const { versus, made, buys, m } = a;
  const size = Math.round(11 * u);
  const out = new Set(versus.extra);
  const name = pick?.startsWith('i') ? byId.get(Number(pick.slice(1))) : null;
  const tile = (id, cls, stack) => <span key={id} className={`ob-item ${cls}${on(pick, `i${id}`)}`} {...press(onPick, pick, `i${id}`)}><ItemIcon eager id={id} size={size} /><Gathered stack={stack} size={size} /></span>;
  const end = Math.max(60, ...buys.map((b) => b.t), a.game.progress?.pontos?.at(-1)?.t ?? 0);
  return (
    <>
      <div className="ob-an-linhas">
        <div><h4>{t('an.plan')}</h4><span className="itens">{versus.plan.map((x) => tile(x.id, x.done ? 'feito' : 'faltou'))}</span></div>
        <div><h4>{t('an.made')}</h4><span className="itens">{made.length ? made.map((id) => tile(id, out.has(id) ? 'novo' : 'feito', a.stacks.get(id))) : <small>{t('an.noItems')}</small>}</span></div>
      </div>
      <p className="ob-an-frase">{name ? itemLine(name, a) : versus.plan.length > 0 && made.length > 0 && t('an.follow', { n: versus.hits, m: versus.plan.length })}</p>
      {buys.length > 0 ? (
        <div className="ob-an-tempo">
          <h4>{t('an.buys')}</h4>
          <ol>
            {spread(buys, end).map((b) => (
              <li key={`${b.t}${b.id}${b.kind}`} className={`${b.kind}${b.big ? ' grande' : ''}${b.row ? ' baixo' : ''}`} style={{ left: `${b.at}%` }}>
                <ItemIcon eager id={b.id} size={Math.round((b.big ? 8 : 5) * u)} /><small>{b.seen ? `≤${clock(b.t)}` : clock(b.t)}</small>
              </li>
            ))}
          </ol>
        </div>
      ) : <p className="ob-an-frase fraca">{t('an.noBuys', { name: m.me.player.champion })}</p>}
    </>
  );
}

/** Each purchase's place in the line (%), on the second row when it would cover the one before it. */
function spread(buys, end) {
  const free = [-99, -99];
  return buys.map((b) => {
    const at = 2 + (94 * b.t) / end;
    const wide = b.big ? 7.5 : 5;
    const row = at - free[0] >= 0 ? 0 : at - free[1] >= 0 ? 1 : free[0] <= free[1] ? 0 : 1;
    const x = Math.min(96, Math.max(at, free[row]));
    free[row] = x + wide;
    return { ...b, at: x, row };
  });
}

/** What an item gave, by the game's own count when there is one. */
function itemLine(item, a) {
  const c = a.real?.numeros?.itens?.find((i) => i.nome === item.name);
  const said = (c?.numeros ?? []).map((v, k) => v != null && `${c.rotulos?.[k]?.rotulo ?? ''} ${countedValue(v, c.rotulos?.[k])}`.trim()).filter(Boolean);
  return [item.name, ...said].join(' · ');
}

function Numbers({ a, u, pick, onPick }) {
  const card = ({ kind, ...x }) => {
    const item = kind === 'i' ? a.byName.get(x.nome) : null;
    const rune = kind === 'r' ? findRune(x.nome) : null;
    const id = `${kind}${item?.id ?? x.nome}`;
    const size = Math.round(10 * u);
    return (
      <li key={id} className={on(pick, id)} {...press(onPick, pick, id)}>
        {item ? <ItemIcon eager id={item.id} size={size} /> : rune && <img src={runeIcon(rune)} alt="" width={size} height={size} />}
        <div><h4>{x.nome}</h4>{x.linhas.map((l, k) => <p key={k} className={l.label?.tipo}><b>{countedValue(l.v, l.label)}</b> {l.label?.rotulo}</p>)}<Estimates of={x.estimativas} size={Math.round(3.2 * u)} /></div>
      </li>
    );
  };
  const cards = numberCards(a.real);
  const kinds = Object.keys(ESTIMATED).filter((k) => cards.some((c) => c.estimativas.some((e) => e.oque === k)));
  return (
    <>
      <ul className="ob-an-numeros">{cards.map(card)}</ul>
      {kinds.length > 0 && <p className="ob-an-estimativa">{kinds.map((k) => <span key={k} style={{ color: statColor(ESTIMATED[k]) }}><StatIcon stat={ESTIMATED[k]} size={Math.round(3 * u)} /> {t(`an.e.${k}`)}</span>)}<small>{t('an.estimated')}</small></p>}
    </>
  );
}

/** The gold difference by the minute, with its moments; the experience behind it, in its own scale. */
function Curve({ a, u, w, pick, onPick }) {
  const { gold, exp, source } = a.curve;
  if (gold.length < 2) return <Empty text={t('an.noCurve')} />;
  const W = w - 12 * u;
  const H = 54 * u;
  const last = Math.max(gold.at(-1).m, exp.at(-1)?.m ?? 0);
  const top = Math.max(1000, ...gold.map((p) => Math.abs(p.v)));
  const topX = Math.max(1, ...exp.map((p) => Math.abs(p.v)));
  const x = (m) => 8 * u + ((W - 10 * u) * m) / last;
  const y = (v, max = top) => H / 2 - (v / max) * (H / 2 - 5 * u);
  const line = (ps, max) => ps.map((p, i) => `${i ? 'L' : 'M'}${x(p.m).toFixed(1)} ${y(p.v, max).toFixed(1)}`).join('');
  const area = `${line(gold)}L${x(gold.at(-1).m)} ${H / 2}L${x(gold[0].m)} ${H / 2}Z`;
  const chosen = a.moments.find((k) => `m${k.kind}` === pick) ?? null;
  return (
    <>
      <svg className="ob-an-curva" width={W} height={H} role="img" aria-label={t('an.curva')}>
        <clipPath id="an-cima"><rect x="0" y="0" width={W} height={H / 2} /></clipPath><clipPath id="an-baixo"><rect x="0" y={H / 2} width={W} height={H / 2} /></clipPath>
        <path className="nossa" d={area} clipPath="url(#an-cima)" /><path className="deles" d={area} clipPath="url(#an-baixo)" />
        <line className="zero" x1={x(0)} x2={x(last)} y1={H / 2} y2={H / 2} />
        {[top, -top].map((v) => <text key={v} x={x(0) - u} y={y(v) + u} textAnchor="end">{n0(Math.abs(v) / 1000)}k</text>)}
        {Array.from({ length: Math.floor(last / 5) + 1 }, (_, i) => <text key={i} x={x(i * 5)} y={H - u * 0.4} textAnchor="middle">{i * 5}′</text>)}
        {exp.length > 1 && <path className="exp" d={line(exp, topX)} />}
        <path className="ouro" d={line(gold)} />
        {a.events.fights.map((f) => f.t / 60 <= last && <circle key={f.t} className={f.nos >= f.eles ? 'boa' : 'ruim'} cx={x(f.t / 60)} cy={H / 2} r={u * (0.8 + 0.25 * (f.nos + f.eles))}><title>{f.nos}-{f.eles}</title></circle>)}
        {a.moments.map((k) => {
          const p = gold.find((g) => g.m === k.m);
          return <g key={k.kind} className={`momento ${k.ours ? 'nosso' : 'delas'}${on(pick, `m${k.kind}`)}`}><line x1={x(k.m)} x2={x(k.m)} y1={4 * u} y2={H - 4 * u} /><circle cx={x(k.m)} cy={y(p?.v ?? 0)} r={1.1 * u} /></g>;
        })}
      </svg>
      <p className="ob-an-legenda"><span className="ouro">{t('an.gold')}</span>{exp.length > 1 && <span className="exp">{t('an.exp')}</span>}{source === 'placar' && <span>{t('an.byBoards')}</span>}</p>
      <ul className="ob-an-momentos">
        {a.moments.map((k) => (
          <li key={k.kind} className={`${k.ours ? 'nosso' : 'delas'}${on(chosen && `m${chosen.kind}`, `m${k.kind}`)}`} {...press(onPick, pick, `m${k.kind}`)}>
            <b>{Math.floor(k.m)}′</b> <span>{t(`an.m.${k.kind}.${k.ours ? 'nos' : 'eles'}`, { v: n0(k.v), to: Math.floor(k.to ?? 0) })}</span>
          </li>
        ))}
        {!a.moments.length && <li>{t('an.even')}</li>}
      </ul>
    </>
  );
}

/** A bar split by the kind of damage, `wide` % of its place. */
const Kinds = ({ of, wide }) => <span className="barra" style={{ width: `${wide}%` }}>{TYPES.map((k) => of[k] > 0 && <i key={k} className={k} style={{ flexGrow: of[k] }} />)}</span>;
const KindNames = () => <p className="ob-an-legenda">{TYPES.map((k) => <span key={k} className={k}>{t(`an.${k}`)}</span>)}</p>;

/** What came at the user, what their build stopped and who sent it; beside it, what they dealt, to whom and of which kind. */
function Damage({ a, u, pick, onPick }) {
  const { hit, dealt } = a;
  const list = (title, rows) => {
    const top = Math.max(1, ...rows.map((x) => x.valor));
    return rows.length > 0 && (
      <div>
        <h4>{title}</h4>
        <ul>
          {rows.map((x) => (
            <li key={x.campeao} className={on(pick, `c${x.campeao}`)} {...press(onPick, pick, `c${x.campeao}`)}>
              <ChampionAvatar eager name={x.campeao} size={Math.round(8 * u)} />
              <Kinds of={x} wide={(52 * x.valor) / top} />
              <b>{n0(x.valor)}</b>
            </li>
          ))}
        </ul>
      </div>
    );
  };
  return (
    <div className="ob-an-dano">
      <div className="total">
        <p><b>{n0(hit.raw)}</b>{t('an.raw')}</p>
        <div className="barra"><i className="parou" style={{ width: `${hit.share * 100}%` }} /><i className="passou" /></div>
        <p className="bom"><b>{Math.round(hit.share * 100)}%</b>{t('an.stopped', { n: n0(hit.stopped) })}</p>
        <p><b>{n0(hit.taken)}</b>{t('an.taken')}</p>
      </div>
      {(hit.by.length > 0 || dealt?.em.length > 0) && (
        <div className="quem">
          <div className="lados">{list(t('an.by'), hit.by)}{dealt && list(t('an.to'), dealt.em)}</div>
          <KindNames />
        </div>
      )}
    </div>
  );
}

/** The ten side by side, each number against the biggest of the match. */
function Team({ a, u, pick, onPick }) {
  const { teams, tops, real } = a;
  const rows = (list, side) => list.map((p) => (
    <tr key={p.k} className={`${side}${p.k === real.eu ? ' eu' : ''}${on(pick, `c${p.campeao}`)}`} {...press(onPick, pick, `c${p.campeao}`)}>
      <th scope="row"><ChampionAvatar eager name={p.campeao} size={Math.round(4.9 * u)} /> {p.campeao}</th>
      {MEASURES.map((k) => <td key={k} className={p[k] === tops[k] ? 'maior' : ''}><i style={{ width: `${(100 * (p[k] ?? 0)) / tops[k]}%` }} />{k === 'causou' && p.tipos && <Kinds of={p.tipos} wide={(100 * p.causou) / tops.causou} />}<b>{p[k] == null ? '—' : PERCENT.includes(k) ? `${Math.round(p[k])}%` : n0(p[k])}</b></td>)}
    </tr>
  ));
  return (
    <>
    <table className="ob-an-time">
      <thead><tr><th aria-label={t('live.edit')} />{MEASURES.map((k) => <th key={k} scope="col">{t(`an.c.${k}`)}</th>)}</tr></thead>
      <tbody>{rows(teams.ally, 'nos')}</tbody><tbody>{rows(teams.enemy, 'eles')}</tbody>
    </table>
    <KindNames />
    </>
  );
}

function Highlights({ a, u }) {
  if (!a.says.length) return <Empty text={t('an.notYet')} />;
  return (
    <ul className="ob-an-destaques">
      {a.says.slice(0, 7).map((x, i) => {
        const item = x.itemName && a.byName.get(x.itemName);
        const vars = Object.fromEntries(Object.entries(x.vars).map(([k, v]) => [k, typeof v === 'number' && v >= 1000 ? n0(v) : v]));
        return (
          <li key={x.k} style={{ '--i': i }}>
            {x.champion ? <ChampionAvatar eager name={x.champion} size={Math.round(7 * u)} /> : item ? <ItemIcon eager id={item.id} size={Math.round(7 * u)} /> : <i />}
            <span>{t(`an.d.${x.k}`, vars)}</span>
          </li>
        );
      })}
    </ul>
  );
}

const VIEWS = { build: Build, numeros: Numbers, curva: Curve, dano: Damage, time: Team, destaques: Highlights };
