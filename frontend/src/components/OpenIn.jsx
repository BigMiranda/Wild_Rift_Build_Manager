import { useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { navigateFrom } from '../router.js';
import { useBuild } from '../buildContext.jsx';

/** The simulated match's setup key (pages/Match.jsx reads it on mount; the event reaches it when mounted). */
export const MATCH_STORE = 'ornn-planner-match';

/**
 * Rodada 29, part 3: a real match's player opened elsewhere. The Arena gets the player against its real lane opponent or
 * the match's 5 x 5 (the calibration's fight); the simulated match gets the ten seats with the match's builds; the
 * planner opens the player's build as a draft (not in the list: "Salvar" keeps it, private, with its origin in the note).
 */
export default function OpenIn({ m }) {
  const { openDraft } = useBuild();
  const [who, setWho] = useState(m.meu ?? 'a1');
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);
  const id = m.partida.id;
  const players = (m.jogadores ?? []).filter((p) => p.campeao);

  const run = async (kind, fn) => {
    setBusy(kind);
    setError(null);
    try {
      await fn();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(null);
    }
  };
  const arena = (modo) => run(`arena-${modo}`, async () => {
    const sc = await api.get(`/api/partidas-reais/${id}/arena/${who}?modo=${modo}`);
    try {
      localStorage.setItem('ornn-planner-arena', JSON.stringify(sc));
      localStorage.setItem('ornn-planner-arena-tab', 'scenario');
    } catch {
      /* session only */
    }
    window.dispatchEvent(new CustomEvent('ornn-arena-load', { detail: sc }));
    navigateFrom('/simulacoes/arena', null, t('back.match', { id }));
  });
  const match = () => run('match', async () => {
    const s = await api.get(`/api/partidas-reais/${id}/simulada`);
    if (!s.jogam_azul || !s.jogam_vermelho) {
      const out = s.seats.filter((x) => !x.joga).map((x) => x.label.split(' · ')[0]);
      throw new Error(t('rm.open.noPlayable', { list: out.join(', ') }));
    }
    const setup = { origin: id, limit: s.limit, seats: s.seats };
    try {
      const saved = JSON.parse(localStorage.getItem(MATCH_STORE) ?? 'null') ?? {};
      localStorage.setItem(MATCH_STORE, JSON.stringify({ ...saved, inline: setup, limit: s.limit }));
    } catch {
      /* session only */
    }
    window.dispatchEvent(new CustomEvent('ornn-match-load', { detail: setup }));
    navigateFrom('/simulacoes/partida', null, t('back.match', { id }));
  });
  const planner = () => run('planner', async () => {
    const r = await api.get(`/api/partidas-reais/${id}/build/${who}`);
    if (openDraft(r.build)) navigateFrom('/build/grafico', null, t('back.match', { id }));
  });

  return (
    <div className="rm-open row small">
      <strong>{t('rm.open.title')}</strong>
      <select value={who} onChange={(e) => setWho(e.target.value)} aria-label={t('rm.open.player')}>
        {players.map((p) => <option key={p.jogador} value={p.jogador}>{p.campeao} · {p.jogador}{p.jogador === m.meu ? ` (${m.partida?.colega ? m.partida.conta : t('rm.open.me')})` : ''}</option>)}
      </select>
      <button type="button" disabled={!!busy} onClick={() => arena('duelo')} title={t('rm.open.duelHelp')}>{t('rm.open.duel')}</button>
      <button type="button" disabled={!!busy} onClick={() => arena('time')} title={t('rm.open.teamHelp')}>{t('rm.open.team')}</button>
      <button type="button" disabled={!!busy} onClick={match} title={t('rm.open.matchHelp')}>{t('rm.open.match')}</button>
      <button type="button" disabled={!!busy} onClick={planner} title={t('rm.open.plannerHelp')}>{t('rm.open.planner')}</button>
      {busy && <span className="muted">{t('end.reading')}</span>}
      {error && <span className="error">{error}</span>}
    </div>
  );
}
