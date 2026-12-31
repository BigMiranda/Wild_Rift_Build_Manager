import { useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { t } from '../../i18n.js';
import { factsOf, likelyNodes, loadoutNow, meIn, readPlan } from '../../livePlan.js';
import { bannedChampions, stageOf } from '../../liveGame.js';
import { picksOf, previewsOf } from '../../obsDraft.js';
import { stacksOf } from '../../matchAnalysis.js';
import { favorites } from '../../myMatches.js';
import { pauseDeck } from '../../pauseCards.js';
import LineParts from './LineParts.jsx';
import { numberLines } from './numberLines.js';
import { analysisBoxes, barShape, layoutScene, lateOf, linked, onAir, screenOf } from '../../obsScene.js';
import Analysis from './Analysis.jsx';
import { useBurn } from './Burn.jsx';
import Cameras, { GreenKey } from './Camera.jsx';
import ChampionshipDraft, { DraftStrip } from './ChampionshipDraft.jsx';
import DraftView from './DraftView.jsx';
import { Messages, useChat } from '../ChatPanel.jsx';
import { Clip } from '../Replays.jsx';
import PhoneScreen from '../PhoneScreen.jsx';
import Hammer from './Hammer.jsx';
import Objectives, { useObjectives } from './Objectives.jsx';
import { Pause, Ranks } from './OffAir.jsx';
import { Bar, Board, Square, Strip, Versus, Whole } from './pieces.jsx';
import Purchase from './Purchase.jsx';

/** What the pieces read of a match: the user, the plan's reading, the loadout and the items' names; null = not told who they are. */
export function matchOf(game, likely, byId) {
  const me = game ? meIn(game, likely) : null;
  if (!me) return null;
  const nodes = game.plan.nodes?.length ? game.plan.nodes : likelyNodes(me);
  const read = readPlan(nodes, factsOf(game, likely, byId), game.plan.choice);
  return { me, nodes, read, stacks: stacksOf(game.progress), load: loadoutNow(me, read), name: (id) => byId.get(id)?.name ?? '' };
}

/**
 * The whole scene, in px of its canvas: the background with its see-through areas, then the blocks. The page OBS shows and
 * the editor's preview are this same drawing. `sound`: this is the page on air, the one that makes the transitions' noise;
 * `test` (any new value) plays one now. `analysis` = the match looked back at, and `stage` what is open of it: { part, pick,
 * feed (the mouse), smooth, onPart, onPick }, the last two only where the user can click. `bought` = a purchase to try.
 * `tapped` (0-1): how loud the hammer is where this is not the page on air (the app's own ears).
 */
export default function SceneView({ scene, game, likely, byId, elos, mine, reader, facts, analysis, report, stage, bought = null, sound = false, tapped = 0, test = null }) {
  const id = useId();
  const plan = layoutScene(scene);
  const { w, h, game: hole } = plan;
  const { screen: shown, over } = useBurn(onAir(scene, game && stageOf(game), reader), scene.transicao, { w, h, sound, test });
  const { areas, blocks, game: open, cover } = screenOf(scene, plan, shown);
  const out = shown === 'fora';
  const own = linked(scene).map((a) => a.id);     // drawn by the app: no hole under them
  const holes = areas.filter((a) => !own.includes(a.id));
  const loading = (reader?.ligado && reader.etapa ? reader.etapa : game && stageOf(game)) === 'carregamento';
  const edited = useRecent(JSON.stringify([game?.id, game?.plan?.auto === false ? game.plan.nodes : null]), 12);
  const planning = shown === 'draft' && !!game && (loading || edited);
  const previews = previewsOf(reader, game);
  const m = out ? null : matchOf(game, likely, byId);
  const objectives = useObjectives(shown === 'partida' ? game : null, reader)?.list;
  const decided = blocks.some((b) => b.id === 'decisao' || (b.id === 'mapa' && scene.mapa.mostra === 'decisao'));
  const draw = (b) => {
    if (b.id === 'letreiro') return <Ticker {...b} lines={tickerLines(scene.letreiro, m, mine, byId)} pace={scene.letreiro.ritmo} />;
    if (b.id === 'chat') return <ChatBlock w={b.w} h={b.h} air={sound} />;
    if (out) return <Ranks w={b.w} h={b.h} account={(elos ?? []).find((x) => x.conta === scene.fora.conta) ?? elos?.[0]} queueing={scene.ar.fila} favorites={favoritesOf(scene.fora, mine, byId)} />;
    if (b.id === 'mapa' && scene.mapa.mostra === 'objetivos') return <Cover {...b} m={m} objectives={objectives} />;
    if (b.id === 'mapa' && scene.mapa.mostra !== 'decisao') return <Cover {...b} text={scene.mapa.mostra === 'frase' ? scene.mapa.frase : null} m={m} />;
    if (!m) return b.id === 'mapa' ? <Cover {...b} text={t('plan.obs.waiting')} /> : null;
    // the next decision is said once: in the column when there is one, else over the map
    if (b.id === 'mapa' && blocks.some((x) => x.id === 'decisao')) return <Cover {...b} m={m} objectives={objectives} />;
    if (b.id === 'mapa' || b.id === 'decisao') return <Square w={b.w} h={b.h} {...m} />;
    const shape = barShape(b.w, b.h);
    if (shape === 'largo') return <Board w={b.w} h={b.h} decided={decided} objectives={objectives} {...m} />;
    return shape === 'barra' ? <Bar w={b.w} h={b.h} decided={decided} objectives={objectives} {...m} /> : shape === 'pe' ? <Strip w={b.w} h={b.h} standing {...m} /> : <Whole w={b.w} h={b.h} {...m} />;
  };
  return (
    <div className="ob-cena" style={{ width: w, height: h }}>
      {scene.jogo.app && sound && <PhoneScreen volume={scene.jogo.volume / 100} late={lateOf(reader)} className="ob-fone" style={{ left: hole.x, top: hole.y, width: hole.w, height: hole.h }} label={t('fone.title')} />}
      <svg width={w} height={h} aria-hidden="true">
        <mask id={id}>
          <rect width={w} height={h} fill="#fff" />
          {[...(open ? [hole] : []), ...holes].map((a, i) => <rect key={i} x={a.x} y={a.y} width={a.w} height={a.h} fill="#000" />)}
        </mask>
        <rect className="ob-fundo" width={w} height={h} mask={`url(#${id})`} />
        <mask id={`${id}j`}>
          <rect width={w} height={h} fill="#fff" />
          {holes.map((a) => <rect key={a.id} x={a.x} y={a.y} width={a.w} height={a.h} fill="#000" />)}
        </mask>
        {open && <rect className="ob-moldura" x={hole.x} y={hole.y} width={hole.w} height={hole.h} mask={`url(#${id}j)`} />}
      </svg>
      {blocks.map((b) => (
        <div key={b.id} className={`ob-bloco ${b.id}`} style={{ left: b.x, top: b.y, width: b.w, height: b.h }}>{draw(b)}</div>
      ))}
      {shown === 'draft' && (scene.draft.estilo === 'campeonato'
        ? <ChampionshipDraft {...cover} {...{ areas, game, likely, facts, mine, byId, planning }} shown={previews} />
        : <DraftView {...cover} facts={facts} game={game} likely={likely} shown={previews} plan={planning ? matchOf(game, likely, byId) : null} />)}
      {shown === 'analise' && <LookBack {...{ cover, areas, analysis, stage, game, likely, byId, previews, w, h }} silent={sound && !scene.jogo.app} mouse={{ volume: scene.mouse.som ? scene.mouse.volume * (sound ? 1 : tapped) : 0, trail: scene.mouse.rastro }} collecting={!!reader?.coletando} />}
      {shown === 'pausa' && <Pause {...cover} until={scene.ar.ate} text={scene.pausa.frase} deck={scene.pausa.dados && pauseDeck(mine, report, scene.pausa.campeao).length ? { mine, report, champion: scene.pausa.campeao, byId } : null} />}
      {shown === 'partida' && scene.compra.on && <Purchase event={bought ?? reader?.compra} box={buyBox(blocks, hole)} byId={byId} volume={scene.compra.som && (sound || bought) ? scene.transicao.volume : 0} />}
      <GreenKey />
      <Cameras scene={scene} areas={areas} live={sound} closed={scene.ar.censura} />
      {scene.ar.censura && areas.filter((a) => !scene.livres.find((x) => x.id === a.id)?.recorte).map((a) => <Closed key={a.id} {...a} />)}
      {over}
      {areas.map((a) => <div key={a.id} className="ob-vao" style={{ left: a.x, top: a.y, width: a.w, height: a.h }} />)}
    </div>
  );
}

/** Over a camera while the user does not want to be seen. */
function Closed({ x, y, w, h }) {
  const s = Math.min(w, h) * 0.4;
  return (
    <div className="ob ob-fechada" style={{ inset: 'auto', left: x, top: y, width: w, height: h }}>
      <svg width={s} height={s} viewBox="0 0 24 24" aria-hidden="true"><path d="M3 7h11v10H3zM14 11l6-4v10l-6-4zM3 21 21 3" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinejoin="round" strokeLinecap="round" /></svg>
    </div>
  );
}

/** Where a purchase is hammered: the place already covered (the map), else the column, else a small card on the game's top. */
function buyBox(blocks, game) {
  const on = blocks.find((b) => b.id === 'mapa') ?? blocks.find((b) => b.id === 'decisao');
  if (on) return { x: on.x, y: on.y, w: on.w, h: on.h };
  const w = Math.round(game.w * 0.16);
  const x = Math.round(game.x + game.w * 0.3);
  // the game goes on behind a bar at its top: the card starts under it
  const y = Math.max(game.y, ...blocks.filter((b) => b.y <= game.y && b.x < x + w && b.x + b.w > x).map((b) => b.y + b.h));
  return { x, y, w, h: Math.round(w * 0.95) };
}

/** True for `seconds` after `key` changes (not when it first shows). */
function useRecent(key, seconds) {
  const last = useRef(key);
  const [on, setOn] = useState(false);
  useEffect(() => {
    if (last.current === key) return undefined;
    last.current = key;
    setOn(true);
    const timer = setTimeout(() => setOn(false), seconds * 1000);
    return () => clearTimeout(timer);
  }, [key, seconds]);
  return on;
}

/** The match that ended, with the next draft under it once it begins. */
function LookBack({ cover, areas, analysis, stage, game, likely, byId, previews, collecting, silent, mouse, w, h }) {
  if (!analysis?.jogo) return <div className="ob ob-pausa" style={{ '--u': `${h / 100}px` }}><p>{t('an.none')}</p></div>;
  const next = game && game.id !== analysis.jogo.id && ['blue', 'red'].some((k) => game[k].players.some((p) => p.champion) || bannedChampions(game[k]).length || previews && [...previews.ally, ...previews.enemy].some(Boolean));
  const boxes = analysisBoxes(cover, areas, next);
  return (
    <>
      <Analysis data={analysis} boxes={boxes} byId={byId} collecting={collecting} part={stage?.part} pick={stage?.pick} onPart={stage?.onPart} onPick={stage?.onPick} />
      {/* on the stream the video is only heard when the page is what gives it the game's sound */}
      {stage?.clip && <Clip clip={stage.clip} box={boxes.main} muted={silent} onEnd={stage.onClipEnd} />}
      {next && <DraftStrip box={boxes.strip} game={game} picks={picksOf(game, likely)} shown={previews} />}
      {stage?.feed && <Hammer feed={stage.feed} w={w} h={h} smooth={stage.smooth} {...mouse} />}
    </>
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

/** Both chats' newest messages; the oldest leave by the top. With none, nothing is on the stream, and the editor shows its place. */
function ChatBlock({ w, h, air }) {
  const { mensagens } = useChat();
  if (!mensagens.length) return air ? null : <div className="ob ob-chat vazio">{t('scene.p.chat')}</div>;
  return <div className="ob ob-chat" style={{ '--u': `${Math.min(w / 100, h / 60)}px` }}><Messages list={mensagens.slice(-25)} /></div>;
}

/** The map covered: a text, else the objectives' clocks, else who plays whom, else only closed. */
function Cover({ w, h, text, m, objectives }) {
  const u = Math.min(w, h) / 100;
  return (
    <div className="ob ob-quadro ob-wait" style={{ '--u': `${u}px` }}>
      {text ? <p>{text}</p> : objectives?.length ? <Objectives list={objectives} u={u} /> : m && <Versus me={m.me} size={34 * u} />}
    </div>
  );
}
