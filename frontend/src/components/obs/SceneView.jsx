import { useId, useLayoutEffect, useRef, useState } from 'react';
import { t } from '../../i18n.js';
import { factsOf, likelyNodes, loadoutNow, meIn, readPlan } from '../../livePlan.js';
import { stageOf } from '../../liveGame.js';
import { favorites } from '../../myMatches.js';
import LineParts from './LineParts.jsx';
import { numberLines } from './numberLines.js';
import { barShape, layoutScene, onAir, screenOf } from '../../obsScene.js';
import { useBurn } from './Burn.jsx';
import ChampionshipDraft from './ChampionshipDraft.jsx';
import DraftView from './DraftView.jsx';
import { Pause, Ranks } from './OffAir.jsx';
import { Bar, Board, Square, Strip, Versus, Whole } from './pieces.jsx';

/** What the pieces read of a match: the user, the plan's reading, the loadout and the items' names; null = not told who they are. */
export function matchOf(game, likely, byId) {
  const me = game ? meIn(game, likely) : null;
  if (!me) return null;
  const nodes = game.plan.nodes?.length ? game.plan.nodes : likelyNodes(me);
  const read = readPlan(nodes, factsOf(game, likely, byId), game.plan.choice);
  return { me, nodes, read, load: loadoutNow(me, read), name: (id) => byId.get(id)?.name ?? '' };
}

/**
 * The whole scene, in px of its canvas: the background with its see-through areas, then the blocks. The page OBS shows and
 * the editor's preview are this same drawing. `sound`: this is the page on air, the one that makes the transitions' noise;
 * `test` (any new value) plays one now.
 */
export default function SceneView({ scene, game, likely, byId, elos, mine, reader, facts, sound = false, test = null }) {
  const id = useId();
  const plan = layoutScene(scene);
  const { w, h, game: hole } = plan;
  const { screen: shown, over } = useBurn(onAir(scene, game && stageOf(game), reader), scene.transicao, { w, h, sound, test });
  const { areas, blocks, game: open, cover } = screenOf(scene, plan, shown);
  const out = shown === 'fora';
  const previews = reader?.ligado && reader.jogo === game?.id ? reader.previas : null;
  const m = out ? null : matchOf(game, likely, byId);
  const decided = blocks.some((b) => b.id === 'decisao' || (b.id === 'mapa' && scene.mapa.mostra === 'decisao'));
  const draw = (b) => {
    if (b.id === 'letreiro') return <Ticker {...b} lines={tickerLines(scene.letreiro, m, mine, byId)} pace={scene.letreiro.ritmo} />;
    if (out) return <Ranks w={b.w} h={b.h} account={(elos ?? []).find((x) => x.conta === scene.fora.conta) ?? elos?.[0]} queueing={scene.ar.fila} favorites={favoritesOf(scene.fora, mine, byId)} />;
    if (b.id === 'mapa' && scene.mapa.mostra !== 'decisao') return <Cover {...b} text={scene.mapa.mostra === 'frase' ? scene.mapa.frase : null} m={m} />;
    if (!m) return b.id === 'mapa' ? <Cover {...b} text={t('plan.obs.waiting')} /> : null;
    // the next decision is said once: in the column when there is one, else over the map
    if (b.id === 'mapa' && blocks.some((x) => x.id === 'decisao')) return <Cover {...b} m={m} />;
    if (b.id === 'mapa' || b.id === 'decisao') return <Square w={b.w} h={b.h} {...m} />;
    const shape = barShape(b.w, b.h);
    if (shape === 'largo') return <Board w={b.w} h={b.h} decided={decided} {...m} />;
    return shape === 'barra' ? <Bar w={b.w} h={b.h} decided={decided} {...m} /> : shape === 'pe' ? <Strip w={b.w} h={b.h} standing {...m} /> : <Whole w={b.w} h={b.h} {...m} />;
  };
  return (
    <div className="ob-cena" style={{ width: w, height: h }}>
      <svg width={w} height={h} aria-hidden="true">
        <mask id={id}>
          <rect width={w} height={h} fill="#fff" />
          {[...(open ? [hole] : []), ...areas].map((a, i) => <rect key={i} x={a.x} y={a.y} width={a.w} height={a.h} fill="#000" />)}
        </mask>
        <rect className="ob-fundo" width={w} height={h} mask={`url(#${id})`} />
        <mask id={`${id}j`}>
          <rect width={w} height={h} fill="#fff" />
          {areas.map((a) => <rect key={a.id} x={a.x} y={a.y} width={a.w} height={a.h} fill="#000" />)}
        </mask>
        {open && <rect className="ob-moldura" x={hole.x} y={hole.y} width={hole.w} height={hole.h} mask={`url(#${id}j)`} />}
      </svg>
      {blocks.map((b) => (
        <div key={b.id} className={`ob-bloco ${b.id}`} style={{ left: b.x, top: b.y, width: b.w, height: b.h }}>{draw(b)}</div>
      ))}
      {shown === 'draft' && (scene.draft.estilo === 'campeonato'
        ? <ChampionshipDraft {...cover} {...{ areas, game, likely, facts, mine, byId }} shown={previews} />
        : <DraftView {...cover} game={game} likely={likely} shown={previews} />)}
      {shown === 'pausa' && <Pause {...cover} until={scene.ar.ate} text={scene.pausa.frase} />}
      {over}
      {areas.map((a) => <div key={a.id} className="ob-vao" style={{ left: a.x, top: a.y, width: a.w, height: a.h }} />)}
    </div>
  );
}

/** The favorite items beside the ranks, as chosen for the screen out of a match; null = none. */
export const favoritesOf = (fora, mine, byId) => (fora.favoritos === 'nao' ? null
  : favorites(mine ?? [], fora.campeao, fora.favoritos === 'cinco' ? 5 : 3, (id) => byId.get(id)?.exclusiveGroups ?? []));

/** The user's lines, what their matches say ({ text, parts }), and what the match says by itself. */
function tickerLines(l, m, mine, byId) {
  const own = [...l.frases.map((x) => x.trim()).filter(Boolean), ...(l.numeros.on ? numberLines(mine, l.numeros, byId).filter((x) => !x.off) : [])];
  if (!l.partida || !m) return own;
  const { me, read, load, name } = m;
  return [
    ...own,
    me.opponent ? `${me.player.champion} × ${me.opponent.player.champion}` : me.player.champion,
    load.page?.keystone && `${t('scene.t.rune')}: ${load.page.keystone}`,
    read.next ? `${t('plan.next')}: ${name(read.next.itemId)}` : read.items.length > 0 && t('plan.done'),
  ].filter(Boolean);
}

/** Lines (words, or words and pictures) going by for ever: the group is repeated as many times as it takes to fill the width. */
function Ticker({ w, h, lines, pace }) {
  const one = useRef(null);
  const [len, setLen] = useState(0);
  const text = lines.map((x) => x.text ?? x).join('|');
  useLayoutEffect(() => { setLen(one.current?.offsetWidth ?? 0); }, [text, h]);
  if (!lines.length) return null;
  const copies = len ? Math.ceil(w / len) + 1 : 1;
  const group = (k) => <span key={k} ref={k === 0 ? one : undefined} aria-hidden={k > 0}>{lines.map((x, i) => <b key={i}><LineParts parts={x.parts ?? x} size={Math.round(h * 0.7)} /><i /></b>)}</span>;
  return (
    <div className="ob ob-letreiro" style={{ fontSize: h * 0.46 }}>
      <p style={len ? { '--len': `${-len}px`, animationDuration: `${len / Math.max(10, pace)}s` } : undefined}>{Array.from({ length: copies }, (_, k) => group(k))}</p>
    </div>
  );
}

/** The map covered: a text, else who plays whom, else only closed. */
function Cover({ w, h, text, m }) {
  const u = Math.min(w, h) / 100;
  return (
    <div className="ob ob-quadro ob-wait" style={{ '--u': `${u}px` }}>
      {text ? <p>{text}</p> : m && <Versus me={m.me} size={34 * u} />}
    </div>
  );
}
