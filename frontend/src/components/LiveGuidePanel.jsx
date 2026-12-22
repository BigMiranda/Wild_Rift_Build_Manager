import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { teamKey } from '../liveGame.js';
import GuideCore from './GuideCore.jsx';
import ItemIcon from './ItemIcon.jsx';
import { CAIXA } from '../publicMode.js';
import { chainOf, choicesOf, isCond, wayOf } from '../guideTree.js';
import { findRune, findSpell, runeIcon, spellIcon } from '../runes.js';

/**
 * Rodada 38: the path a match takes through a guide, up to the first fork the draft does not answer: the steps on it, and
 * how many ways are left after it (the game decides them: gold, minute, items).
 */
export function pathUntilOpen(nodes, answers) {
  const choice = choicesOf(nodes, answers);
  const steps = [];
  let open = null;
  const walk = (list) => {
    for (const n of list ?? []) {
      if (open) return;
      if (!isCond(n)) {
        steps.push(n);
        continue;
      }
      if (!(n.id in choice)) {
        open = { ways: chainOf(n).length + 1, cond: n.cond };
        return;
      }
      const chain = chainOf(n);
      const way = wayOf(n, choice);
      walk(way === 'else' ? chain.at(-1).otherwise : chain.find((x) => x.id === way)?.then);
    }
  };
  walk(nodes);
  return { steps, open };
}

/** The box's reading: the guide's own tree answered by the draft in the browser (POST /api/guides/respostas). */
function BoxGuidePath({ guide, draft, itemName }) {
  const [read, setRead] = useState(null);
  const key = JSON.stringify([guide?.id, draft]);
  useEffect(() => {
    let live = true;
    setRead(null);
    if (!guide?.nodes) return undefined;
    api.post('/api/guides/respostas', { guide: { unitCode: guide.unitCode, nodes: guide.nodes }, draft })
      .then((a) => live && setRead(pathUntilOpen(guide.nodes, a ?? {})))
      .catch(() => live && setRead(pathUntilOpen(guide.nodes, {})));
    return () => { live = false; };
  }, [key]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!read) return null;
  return (
    <div className="live-guide-path">
      <span className="step-row">
        {read.steps.map((n, i) => {
          if (n.decision === 'runas') {
            const r = findRune(n.runePage?.keystone);
            return r ? <img key={i} src={runeIcon(r)} alt={r.name} title={r.name} width={22} height={22} /> : null;
          }
          if (n.decision === 'feiticos') {
            return (n.spells ?? []).map((s) => {
              const sp = findSpell(s);
              return sp ? <img key={`${i}${s}`} src={spellIcon(sp)} alt={sp.name} title={sp.name} width={22} height={22} /> : null;
            });
          }
          if (n.itemId != null) return <ItemIcon key={i} id={n.itemId} size={22} title={itemName(n.itemId)} />;
          return n.note ? <small key={i} className="muted">{n.note}</small> : null;
        })}
      </span>
      {read.open
        ? <p className="small muted">{t('live.guideOpen', { n: read.open.ways })}</p>
        : <p className="small">{t('live.guideWhole')}</p>}
    </div>
  );
}

const LANE_NAMES = { barao: 'Barão', selva: 'Selva', meio: 'Meio', dragao: 'Dragão', dupla: 'Dragão', suporte: 'Suporte' };
const laneName = (l) => (l ? LANE_NAMES[l] ?? l : null);

/**
 * Rodada 22, parts 3 and 4: in Draft e partida, the guide of an ally read with what the user tells. The guide is reduced
 * to the branches of this match (the enemy champions, the lane opponent, the lane decide their conditions); what the game
 * decides later (gold, minute, finished items) stays as branches.
 */
export default function LiveGuidePanel({ game, ally, enemy, selected, profiles, items, minute }) {
  const players = game?.[teamKey(ally)]?.players ?? [];
  const pick = selected && selected.side === ally ? players[selected.index] : players.find((p) => p.champion);
  const champion = pick?.champion;
  const code = profiles.find((p) => p.name === champion)?.code;
  const [guides, setGuides] = useState([]);
  const [guideId, setGuideId] = useState(null);
  const [out, setOut] = useState(null);
  const enemies = (game?.[teamKey(enemy)]?.players ?? []).filter((p) => p.champion);
  const opponent = enemies.find((p) => pick?.lane && p.lane === pick.lane)?.champion ?? null;

  useEffect(() => {
    setGuides([]);
    setGuideId(null);
    if (!code) return;
    api.get(`/api/guides?unit=${encodeURIComponent(code)}`).then((g) => {
      setGuides(g);
      setGuideId(g[0]?.id ?? null);
    }).catch(() => setGuides([]));
  }, [code]);

  const enemyKey = enemies.map((p) => p.champion).join(',');
  useEffect(() => {
    setOut(null);
    if (!guideId || CAIXA) return;
    api.post('/api/guides/reduzir', {
      guideId,
      draft: { inimigos: enemies.map((p) => p.champion), adversario: opponent, rota: laneName(pick?.lane), minuto: minute ?? 0 },
    }).then(setOut).catch(() => setOut(null));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [guideId, enemyKey, opponent, pick?.lane]);

  if (!champion || !guides.length) return null;
  const itemName = (id) => items.find((i) => i.id === id)?.name ?? `item ${id}`;
  return (
    <section className="panel live-guide">
      <h4>{t('live.guide', { name: champion })}
        {guides.length > 1 && (
          <select value={guideId ?? ''} onChange={(e) => setGuideId(Number(e.target.value))} style={{ marginLeft: 8 }}>
            {guides.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
          </select>
        )}
      </h4>
      <p className="small muted">{t(CAIXA ? 'live.guideHelpBox' : 'live.guideHelp')}</p>
      {CAIXA && (
        <BoxGuidePath guide={guides.find((g) => g.id === guideId)} itemName={itemName}
          draft={{ inimigos: enemies.map((p) => p.champion), adversario: opponent, rota: laneName(pick?.lane), minuto: minute ?? 0 }} />
      )}
      {out && <GuideCore shape={out.forma} itemName={itemName} />}
      {out?.caminhos?.length === 1 && (
        <p className="small">{t('live.guideOne')} <span className="step-row">{out.caminhos[0].ordem.map((id) => <ItemIcon key={id} id={id} size={20} />)}</span></p>
      )}
    </section>
  );
}
