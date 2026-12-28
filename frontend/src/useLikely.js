import { useEffect, useState } from 'react';
import { api } from './api.js';
import { BLUE, RED, teamKey } from './liveGame.js';

/** The ten cards' likely lane, spells, runes and build (POST /api/draft/provaveis), asked again when a pick, a lane or a purchase changes. */
export function useLikely(game) {
  const [data, setData] = useState(null);
  const key = game ? JSON.stringify([BLUE, RED].map((s) => game[teamKey(s)].players.map((p) => [p.champion, p.lane, p.lanes, p.items, p.components]))) : null;
  useEffect(() => {
    if (!key) return undefined;
    let live = true;
    const timer = setTimeout(() => {
      api.post('/api/draft/provaveis', { ...game, plan: null }).then((d) => live && setData(d)).catch(() => {});   // a help: without it the cards show only what was told
    }, 150);
    return () => { live = false; clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);
  return data;
}
