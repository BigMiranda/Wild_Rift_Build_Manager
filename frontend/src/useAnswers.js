import { useEffect, useState } from 'react';
import { api } from './api.js';
import { asQuestions } from './planVariations.js';

/** What a draft answers to signs (planVariations.js): { sign id: yes / no }; null = not answered yet. `draft` null = nothing to ask. */
export function useAnswers(signs, draft) {
  const [answers, setAnswers] = useState(null);
  const key = draft && signs.length ? JSON.stringify([signs.map((s) => s.id), draft]) : null;
  useEffect(() => {
    if (!key) { setAnswers(null); return undefined; }
    let live = true;
    api.post('/api/guides/respostas', { guide: { nodes: asQuestions(signs) }, draft }).then((a) => live && setAnswers(a ?? {})).catch(() => live && setAnswers({}));
    return () => { live = false; };
  }, [key]); // eslint-disable-line react-hooks/exhaustive-deps
  return answers;
}

/** The draft of a followed match, as the guides are asked about it. `me` = livePlan.meIn. */
export function draftOf(game, me, ally, foe) {
  if (!me) return null;
  const names = (team, not) => team.players.filter((p, i) => p.champion && i !== not).map((p) => p.champion);
  return { campeao: me.player.champion, inimigos: names(foe), adversario: me.opponent?.player.champion ?? null, aliados: names(ally, me.index), rota: me.lane };
}
