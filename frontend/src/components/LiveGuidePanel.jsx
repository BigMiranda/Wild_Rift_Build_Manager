import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { teamKey } from '../liveGame.js';
import GuideCore from './GuideCore.jsx';
import ItemIcon from './ItemIcon.jsx';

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
    if (!guideId) return;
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
      <p className="small muted">{t('live.guideHelp')}</p>
      {out && <GuideCore shape={out.forma} itemName={itemName} />}
      {out?.caminhos?.length === 1 && (
        <p className="small">{t('live.guideOne')} <span className="step-row">{out.caminhos[0].ordem.map((id) => <ItemIcon key={id} id={id} size={20} />)}</span></p>
      )}
    </section>
  );
}
