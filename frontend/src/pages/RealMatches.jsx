import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { navigate, openInNewTab, wantsNewTab } from '../router.js';
import RouteLink from '../components/RouteLink.jsx';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import { KEYS, when } from '../components/RealMatchEditor.jsx';
import ReadingReview from '../components/ReadingReview.jsx';

/** The match screen last opened (the sub tab "Partida" goes back to it). */
export const LAST_MATCH = 'ornn-planner-last-real-match';
export const lastMatch = () => {
  try {
    const v = Number(localStorage.getItem(LAST_MATCH));
    return Number.isFinite(v) && v > 0 ? v : null;
  } catch {
    return null;
  }
};
export const openMatch = (id) => navigate(`/partidas/${id}`);

const STATES = ['a_confirmar', 'a_conferir', 'confirmada'];
const COLUMNS = [
  { key: 'data', get: (m) => m.data_hora ?? m.coletado_em ?? '' },
  { key: 'resultado', get: (m) => m.resultado ?? '' },
  { key: 'meu', get: (m) => m.meu_campeao ?? '' },
  { key: 'tipo', get: (m) => m.tipo ?? '' },
  { key: 'patch', get: (m) => m.patch ?? '' },
  { key: 'duracao', get: (m) => m.duracao ?? -1 },
  { key: 'estado', get: (m) => STATES.indexOf(m.estado ?? 'confirmada') },
];

/**
 * Rodada 29, part 1: the real matches (Partidas › Lista), filtered by my champion or any player's, result, type,
 * patch, date and state, ordered by any column; a row opens the match screen.
 */
/** The elo of each account (the collector captures the profile's season screen at the start of each collection). */
function AccountRanks() {
  const [data, setData] = useState(null);
  const [names, setNames] = useState({});
  const [error, setError] = useState(null);
  const load = () => api.get('/api/partidas-reais/elo').then(setData).catch((e) => setError(e.message));
  useEffect(() => { load(); }, []);
  if (!data && !error) return null;
  const accounts = Object.entries(data?.contas ?? {}).sort(([a], [b]) => (a !== 'principal') - (b !== 'principal') || a.localeCompare(b));
  const name = async (label) => {
    try {
      await api.post('/api/partidas-reais/elo/nomear', { de: label, para: names[label] });
      load();
    } catch (e) { setError(e.message); }
  };
  const queue = (r, q) => r && (
    <div className="rank-queue">
      <b>{t(`elo.${q}`)}</b> {r.rotulo ?? '—'}
      <span className="muted"> · {r.pontos ?? '—'} {t(q === 'ranqueada' ? 'elo.marks' : 'elo.points')} · {t('elo.games', { n: r.partidas ?? '—', pct: r.vitorias_pct ?? '—' })}</span>
    </div>
  );
  return (
    <section className="panel">
      <h3>{t('elo.title')}</h3>
      {error && <div className="error">{error}</div>}
      {!accounts.length && <p className="muted small">{t('elo.none')}</p>}
      <div className="row rank-accounts">
        {accounts.map(([acc, a]) => {
          const now = a.atual ?? {};
          const when = (now.ranqueada ?? now.lendaria)?.coletado_em;
          const past = (a.historico ?? []).filter((r) => r.fila === 'ranqueada');
          return (
            <div key={acc} className="rank-account">
              <div><b>{acc === 'principal' ? t('end.mainAccount') : acc}</b> <small className="muted">{(now.ranqueada ?? now.lendaria)?.temporada} · {t('elo.at', { quando: when?.slice(0, 16).replace('T', ' ') })}</small></div>
              {queue(now.ranqueada, 'ranqueada')}
              {queue(now.lendaria, 'lendaria')}
              {past.length > 1 && (
                <details className="small"><summary>{t('elo.history', { n: past.length })}</summary>
                  <table className="data"><tbody>
                    {(a.historico ?? []).map((r) => (
                      <tr key={r.id}><td>{r.coletado_em?.slice(0, 16).replace('T', ' ')}</td><td>{t(`elo.${r.fila}`)}</td><td>{r.rotulo}</td><td>{r.pontos}</td><td>{t('elo.games', { n: r.partidas ?? '—', pct: r.vitorias_pct ?? '—' })}</td></tr>
                    ))}
                  </tbody></table>
                </details>
              )}
            </div>
          );
        })}
      </div>
      {(data?.sem_nome ?? []).length > 0 && (
        <div className="small">
          <p>{t('elo.unnamed')}</p>
          {data.sem_nome.map((label) => (
            <div key={label} className="row">
              <img src={`/api/partidas-reais/elo/rotulo/${label}`} alt={label} style={{ maxHeight: 40 }} />
              <input placeholder={t('elo.namePlaceholder')} value={names[label] ?? ''} onChange={(e) => setNames({ ...names, [label]: e.target.value })} />
              <button type="button" disabled={!(names[label] ?? '').trim()} onClick={() => name(label)}>{t('elo.name')}</button>
            </div>
          ))}
        </div>
      )}
    </section>
  );
}

export default function RealMatches() {
  const [rows, setRows] = useState(null);
  const [error, setError] = useState(null);
  const [f, setF] = useState({ meu: '', qualquer: '', resultado: '', tipo: '', patch: '', de: '', ate: '', estado: '', conta: '' });
  const [order, setOrder] = useState({ key: 'data', desc: true });
  const load = () => api.get('/api/partidas-reais').then(setRows).catch((e) => setError(e.message));
  useEffect(() => { load(); }, []);

  const all = rows ?? [];
  const champions = useMemo(() => [...new Set(all.flatMap((m) => Object.values(m.campeoes ?? {}).filter(Boolean)))].sort(), [rows]);
  const types = useMemo(() => [...new Set(all.map((m) => m.tipo).filter(Boolean))].sort(), [rows]);
  const patches = useMemo(() => [...new Set(all.map((m) => m.patch).filter(Boolean))].sort(), [rows]);
  const accounts = useMemo(() => [...new Set(all.map((m) => m.conta ?? 'principal'))].sort((a, b) => (a !== 'principal') - (b !== 'principal') || a.localeCompare(b)), [rows]);
  const anyFriend = all.some((m) => m.colega);
  // "=name" is one account; own / friends are the two kinds
  const ofAccount = (m) => !f.conta || (f.conta === 'own' ? !m.colega : f.conta === 'friends' ? !!m.colega : `=${m.conta ?? 'principal'}` === f.conta);
  const has = (m, c) => Object.values(m.campeoes ?? {}).some((x) => x && x.toLowerCase() === c.toLowerCase());
  const shown = all.filter((m) => (!f.meu || (m.meu_campeao ?? '').toLowerCase() === f.meu.toLowerCase())
    && (!f.qualquer || has(m, f.qualquer))
    && (!f.resultado || m.resultado === f.resultado)
    && (!f.tipo || m.tipo === f.tipo)
    && (!f.patch || m.patch === f.patch)
    && ofAccount(m)
    && (!f.estado || (m.estado ?? 'confirmada') === f.estado)
    && (!f.de || (m.data_hora ?? '') >= f.de)
    && (!f.ate || (m.data_hora ?? '').slice(0, 10) <= f.ate));
  const col = COLUMNS.find((c) => c.key === order.key) ?? COLUMNS[0];
  const sorted = [...shown].sort((a, b) => {
    const x = col.get(a);
    const y = col.get(b);
    const c = typeof x === 'number' && typeof y === 'number' ? x - y : String(x).localeCompare(String(y));
    return order.desc ? -c : c;
  });
  const head = (key) => (
    <th key={key} className="sortable" onClick={() => setOrder({ key, desc: order.key === key ? !order.desc : key === 'data' })}>
      {t(`rm.col.${key}`)}{order.key === key ? (order.desc ? ' ▾' : ' ▴') : ''}
    </th>
  );
  const set = (patch) => setF({ ...f, ...patch });

  return (
    <div className="main real-matches">
      <AccountRanks />
      {rows && <ReadingReview rows={rows} onChanged={load} />}
      <section className="panel">
        <h3>{t('rm.listTitle')} <small className="muted">{rows ? t('rm.listCount', { n: sorted.length, total: all.length }) : ''}</small></h3>
        <p className="muted small">{t('rm.listHelp')}</p>
        {error && <div className="error">{error}</div>}
        <div className="row small rm-filters">
          <datalist id="rm-champions">{champions.map((c) => <option key={c} value={c} />)}</datalist>
          <input list="rm-champions" placeholder={t('rm.f.mine')} value={f.meu} onChange={(e) => set({ meu: e.target.value })} />
          <input list="rm-champions" placeholder={t('rm.f.any')} value={f.qualquer} onChange={(e) => set({ qualquer: e.target.value })} />
          <select value={f.resultado} onChange={(e) => set({ resultado: e.target.value })}>
            <option value="">{t('end.result')}</option><option value="vitoria">{t('end.win')}</option><option value="derrota">{t('end.loss')}</option>
          </select>
          <select value={f.tipo} onChange={(e) => set({ tipo: e.target.value })}>
            <option value="">{t('end.type')}</option>{types.map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
          <select value={f.patch} onChange={(e) => set({ patch: e.target.value })}>
            <option value="">{t('real.patch')}</option>{patches.map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
          {accounts.length > 1 && (
            <select value={f.conta} onChange={(e) => set({ conta: e.target.value })}>
              <option value="">{t('rm.f.account')}</option>
              {anyFriend && <option value="own">{t('rm.f.own')}</option>}
              {anyFriend && <option value="friends">{t('rm.f.friends')}</option>}
              {accounts.map((a) => <option key={a} value={`=${a}`}>{a === 'principal' ? t('end.mainAccount') : a}</option>)}
            </select>
          )}
          <select value={f.estado} onChange={(e) => set({ estado: e.target.value })}>
            <option value="">{t('real.state')}</option>{STATES.map((k) => <option key={k} value={k}>{t(`real.state.${k}`)}</option>)}
          </select>
          <label className="field-inline">{t('rm.f.from')} <input type="date" value={f.de} onChange={(e) => set({ de: e.target.value })} /></label>
          <label className="field-inline">{t('rm.f.to')} <input type="date" value={f.ate} onChange={(e) => set({ ate: e.target.value })} /></label>
          <button type="button" className="link" onClick={() => setF({ meu: '', qualquer: '', resultado: '', tipo: '', patch: '', de: '', ate: '', estado: '', conta: '' })}>{t('rm.f.clear')}</button>
        </div>
        {rows && (
          <table className="data rm-table">
            <thead><tr>{COLUMNS.map((c) => head(c.key))}<th>{t('rm.col.times')}</th><th /></tr></thead>
            <tbody>
              {sorted.map((m) => (
                <tr key={m.id} className="clickable" onClick={(e) => (wantsNewTab(e) ? openInNewTab(`/partidas/${m.id}`) : openMatch(m.id))}
                  onAuxClick={(e) => { if (e.button === 1) openInNewTab(`/partidas/${m.id}`); }}>
                  <td><RouteLink to={`/partidas/${m.id}`}>{when(m.data_hora) ?? m.coletado_em?.slice(0, 16).replace('T', ' ')}</RouteLink></td>
                  <td><span className={`real-list-result ${m.resultado ?? ''}`}>{m.resultado ? t(`end.${m.resultado === 'vitoria' ? 'win' : 'loss'}`) : '—'}</span></td>
                  <td>{m.meu_campeao ? <><ChampionAvatar name={m.meu_campeao} size={20} /> {m.meu_campeao}</> : '—'}{m.conta && <small className="tag" title={t(m.colega ? 'col.tagHelp' : 'end.account')}> {m.conta}{m.colega ? ` · ${t('col.tag')}` : ''}</small>}{m.elo?.rotulo && <small className="tag rank-tag" title={t('elo.matchHelp', { quando: m.elo.coletado_em?.slice(0, 16).replace('T', ' ') })}> {m.elo.rotulo}</small>}</td>
                  <td>{m.tipo ?? '—'}</td>
                  <td>{m.patch ?? '—'}</td>
                  <td>{m.duracao != null ? t('rm.minutes', { n: m.duracao }) : '—'}</td>
                  <td><span className={`real-state ${m.estado ?? 'confirmada'}`}>{t(`real.state.${m.estado ?? 'confirmada'}`)}</span></td>
                  <td className="real-list-team">
                    {KEYS.slice(0, 5).map((k) => <ChampionAvatar key={k} name={m.campeoes?.[k]} size={18} />)}
                    <span className="muted"> × </span>
                    {KEYS.slice(5).map((k) => <ChampionAvatar key={k} name={m.campeoes?.[k]} size={18} />)}
                  </td>
                  <td className="muted small">
                    {[m.anotada ? t('real.annotated') : null, m.detalhes ? t('rm.hasDetails', { n: m.detalhes }) : null,
                      m.simulacoes ? t('rm.hasSims', { n: m.simulacoes }) : null, m.live_game_id ? t('real.linked') : null].filter(Boolean).join(' · ')}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {rows && !all.length && <p className="muted">{t('rm.none')}</p>}
      </section>
    </div>
  );
}
