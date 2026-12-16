import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { VIEWS } from './MatchBoard.jsx';

/**
 * A misreading of the match screen, corrected and reported (backend ReadingReports): a player's K / D / A, a Dados
 * cell, or the numbers the Item / Rune tabs show for one item or rune. Beside it the game's own screen of that place,
 * to check against. "Corrigir" sends the right value (applied at once, the read one kept); "Só denunciar" marks the
 * place without one. Either way the screens are kept apart so the reader can learn from them after the collector
 * deletes the match's.
 */

const num = (v) => (v === '' || v == null ? null : Number(String(v).replace(/\./g, '').replace(',', '.')));
const show = (v) => (v == null ? '' : String(v));

/** The game's screens a place is seen on (names the backend serves for a match). */
export function screensOf(spot) {
  if (spot.tipo === 'kda') return ['01-placar', '10-dados-2-dano_causado', '10-dados-3-dano_sofrido'];
  if (spot.tipo === 'celula') return [`10-dados-${VIEWS.indexOf(spot.visao)}-${spot.visao}`];
  return [`${spot.aba === 'runas' ? '20-runa' : '30-item'}-${spot.k}`];
}

/** Whether two reports are about the same place. */
export const samePlace = (a, b) => a.jogador === b.jogador && a.tipo === b.tipo
  && (a.tipo !== 'celula' || (a.visao === b.visao && a.coluna === b.coluna))
  && (a.tipo !== 'numeros' || (a.aba === b.aba && Number(a.linha) === Number(b.linha)));

export default function ReadingFix({ m, spot, champ, onClose, onSaved }) {
  const id = m.partida?.id;
  const lido = spot.lido ?? {};
  const [kda, setKda] = useState({ abates: show(lido.kills), mortes: show(lido.deaths), assistencias: show(lido.assists) });
  const [cell, setCell] = useState({ valor: show(lido.valor), pct: show(lido.pct) });
  const [nums, setNums] = useState(Array.isArray(lido) ? lido.map((v) => show(v)).join(' ; ') : '');
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const place = { jogador: spot.k, tipo: spot.tipo, visao: spot.visao, coluna: spot.coluna, aba: spot.aba, linha: spot.linha };
  const earlier = (m.anotacao?.denuncias ?? []).map((r, i) => ({ r, i })).filter(({ r }) => samePlace(r, place));
  useEffect(() => {
    const esc = (e) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', esc);
    return () => window.removeEventListener('keydown', esc);
  }, [onClose]);

  const right = () => {
    if (spot.tipo === 'kda') return { abates: num(kda.abates), mortes: num(kda.mortes), assistencias: num(kda.assistencias) };
    if (spot.tipo === 'celula') return { valor: num(cell.valor), pct: num(cell.pct) };
    return nums.split(/[;\s]+/).filter(Boolean).map((v) => (v === '?' ? null : num(v)));
  };
  const read = spot.tipo === 'kda' ? { abates: lido.kills, mortes: lido.deaths, assistencias: lido.assists } : lido;
  const send = async (withValue) => {
    setBusy(true);
    setError(null);
    try {
      const certo = withValue ? right() : null;
      if (withValue && (Array.isArray(certo) ? certo.some((v) => v != null && Number.isNaN(v)) : Object.values(certo).some((v) => v != null && Number.isNaN(v)))) {
        throw new Error(t('fix.notNumber'));
      }
      await api.post(`/api/partidas-importadas/${id}/denuncia`, { ...place, nome: spot.nome, lido: read, certo, nota: note || null });
      onSaved();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const undo = async (i) => {
    setBusy(true);
    setError(null);
    try {
      const list = (m.anotacao?.denuncias ?? []).filter((_, j) => j !== i);
      await api.put(`/api/partidas-importadas/${id}/anotacao`, { denuncias: list });
      onSaved();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const field = (label, value, set) => (
    <label className="fix-field">{label}<input type="text" inputMode="decimal" value={value} onChange={(e) => set(e.target.value)} /></label>
  );
  const where = spot.tipo === 'kda' ? t('fix.where.kda') : spot.tipo === 'celula' ? `${t(`rm.view.${spot.visao}`)} › ${spot.coluna}` : `${t(`fix.tab.${spot.aba}`)} › ${spot.nome ?? `#${Number(spot.linha) + 1}`}`;
  return (
    <div className="gm-modal" role="dialog" aria-modal="true" onClick={onClose}>
      <div className="gm-detail reading-fix" onClick={(e) => e.stopPropagation()}>
        <header className="gm-detail-head">
          <span />
          <div>
            <h3>{t('fix.title')}</h3>
            <small className="muted">{champ ?? spot.k} · {where}</small>
          </div>
          <button type="button" className="link" onClick={onClose} aria-label={t('real.close')}>✕</button>
        </header>
        <p className="small">{t('fix.read')}: <b>{spot.tipo === 'kda' ? `${show(lido.kills) || '?'} / ${show(lido.deaths) || '?'} / ${show(lido.assists) || '?'}`
          : spot.tipo === 'celula' ? `${show(lido.valor) || '—'}${lido.pct != null ? ` (${lido.pct}%)` : ''}` : (Array.isArray(lido) ? lido.map((v) => (v == null ? '?' : v)).join(' · ') : '—')}</b></p>
        <div className="fix-fields">
          {spot.tipo === 'kda' && <>{field(t('fix.kills'), kda.abates, (v) => setKda({ ...kda, abates: v }))}{field(t('fix.deaths'), kda.mortes, (v) => setKda({ ...kda, mortes: v }))}{field(t('fix.assists'), kda.assistencias, (v) => setKda({ ...kda, assistencias: v }))}</>}
          {spot.tipo === 'celula' && <>{field(t('fix.value'), cell.valor, (v) => setCell({ ...cell, valor: v }))}{field(t('fix.pct'), cell.pct, (v) => setCell({ ...cell, pct: v }))}</>}
          {spot.tipo === 'numeros' && <label className="fix-field wide">{t('fix.numbers')}<input type="text" value={nums} onChange={(e) => setNums(e.target.value)} placeholder="2719 ; 5815" /></label>}
        </div>
        <label className="fix-field wide">{t('fix.note')}<input type="text" value={note} onChange={(e) => setNote(e.target.value)} placeholder={t('fix.notePh')} /></label>
        <div className="row">
          <button type="button" className="primary" disabled={busy} onClick={() => send(true)}>{t('fix.correct')}</button>
          <button type="button" disabled={busy} onClick={() => send(false)} title={t('fix.onlyHelp')}>{t('fix.only')}</button>
        </div>
        {error && <p className="error small">{error}</p>}
        <p className="muted small">{t('fix.help')}</p>
        {earlier.length > 0 && (
          <ul className="small fix-earlier">
            {earlier.map(({ r, i }) => (
              <li key={i}>
                {r.em?.slice(0, 10)} · {r.certo ? t('fix.wasFixed', { v: JSON.stringify(r.certo) }) : t('fix.wasReported')}{r.nota ? ` · ${r.nota}` : ''}
                {' '}<button type="button" className="link" disabled={busy} onClick={() => undo(i)}>{t('fix.undo')}</button>
              </li>
            ))}
          </ul>
        )}
        <div className="fix-prints">
          {screensOf(spot).map((s) => (
            <a key={s} href={`/api/partidas-importadas/${id}/print/${s}.webp`} target="_blank" rel="noreferrer">
              <img src={`/api/partidas-importadas/${id}/print/${s}.webp`} alt={s} loading="lazy" onError={(e) => { e.currentTarget.parentElement.style.display = 'none'; }} />
            </a>
          ))}
        </div>
      </div>
    </div>
  );
}
