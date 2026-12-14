import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import { openMatch } from './RealMatches.jsx';
import ItemImpactReport from '../components/ItemImpactReport.jsx';

const COMPS = ['fisica', 'mista', 'magica'];
const pct = (x, d = 0) => (x == null || Number.isNaN(x) ? '—' : `${(100 * x).toFixed(d)}%`);
/** A mean and its standard error in percentage points: "+12 ± 4". */
const pp = (v, sign = true) => {
  if (!v || v[0] == null || Number.isNaN(v[0])) return '—';
  const m = 100 * v[0];
  return `${sign && m > 0 ? '+' : ''}${m.toFixed(1)} ± ${(100 * v[1]).toFixed(1)}`;
};
/** Past two standard errors (and more than one value): the highlight. */
const strong = (v) => v && v[1] > 0 && Math.abs(v[0]) > 2 * v[1];

function Champ({ name }) {
  // "*" is the user, whatever champion it played
  if (name === '*') return <strong>{t('rr.you')}</strong>;
  return <span className="nowrap"><ChampionAvatar name={name} size={18} /> {name}</span>;
}

function MatchLinks({ ids }) {
  const shown = ids.slice(0, 6);
  return (
    <span className="small">
      {shown.map((id) => <button key={id} type="button" className="link" onClick={() => openMatch(id)}>#{id}</button>)}
      {ids.length > shown.length && <span className="muted"> +{ids.length - shown.length}</span>}
    </span>
  );
}

/** The pairs attacker -> victim: their part of the victim's damage taken against the even part. */
function PairTable({ rows, limit }) {
  if (!rows?.length) return <p className="muted small">{t('rr.noPairs')}</p>;
  return (
    <div className="table-wrap"><table className="data">
      <thead>
        <tr>
          <th className="l">{t('rr.attacker')}</th><th className="l">{t('rr.victim')}</th><th>{t('rr.n')}</th>
          <th title={t('rr.partHelp')}>{t('rr.part')}</th><th title={t('rr.evenHelp')}>{t('rr.even')}</th>
          <th title={t('rr.impactHelp')}>{t('rr.impact')}</th><th title={t('rr.preHelp')}>{t('rr.pre')}</th>
          <th>{t('rr.kills')}</th><th title={t('rr.winHelp')}>{t('rr.win')}</th><th className="l">{t('rr.matches')}</th>
        </tr>
      </thead>
      <tbody>
        {rows.slice(0, limit).map((r) => (
          <tr key={`${r.atacante}|${r.alvo}`}>
            <td className="l"><Champ name={r.atacante} /></td>
            <td className="l"><Champ name={r.alvo} /></td>
            <td>{r.n}</td>
            <td>{pct(r.parte_real[0])}</td>
            <td className="muted">{pct(r.esperado)}</td>
            <td className={strong(r.impacto) ? 'wp-best' : ''}>{pp(r.impacto)}</td>
            <td>{r.parte_pre ? pct(r.parte_pre[0]) : '—'}</td>
            <td>{r.abates[0].toFixed(1)}</td>
            <td>{pct(r.vitoria[0])}</td>
            <td className="l"><MatchLinks ids={r.partidas} /></td>
          </tr>
        ))}
      </tbody>
    </table></div>
  );
}

function Cell({ c }) {
  if (!c) return <td colSpan={3} className="muted">—</td>;
  return (
    <>
      <td>{c.n}</td>
      <td>{pct(c.vitoria[0])}</td>
      <td className={strong(c.passa_vs_classe) ? 'wp-best' : ''} title={`${t('rr.through')}: ${c.passa ? pct(c.passa[0]) : '—'}`}>
        {c.passa_vs_classe ? pp(c.passa_vs_classe) : '—'}
      </td>
    </>
  );
}

/**
 * Partidas › Relatórios: the real matches read together. Who weighed against whom (each attacker's part of each
 * victim's damage taken from champions, against the even part) and the builds against the enemy compositions (by the
 * enemy's damage type: how much of the damage got through, against the class, and victories). Association, not cause.
 */
export default function RealMatchReports() {
  const [all, setAll] = useState(false);
  const [account, setAccount] = useState('');
  const [r, setR] = useState(null);
  const [error, setError] = useState(null);
  const [filter, setFilter] = useState('');
  const [limit, setLimit] = useState(30);
  useEffect(() => {
    setR(null);
    setError(null);
    const acc = account ? `&conta=${encodeURIComponent(account)}` : '';
    api.get(`/api/partidas-reais/relatorios?todas=${all}${acc}`).then(setR).catch((e) => setError(e.message));
  }, [all, account]);
  const pairs = useMemo(() => {
    const f = filter.trim().toLowerCase();
    return (r?.pares ?? []).filter((x) => !f || x.atacante.toLowerCase().includes(f) || x.alvo.toLowerCase().includes(f));
  }, [r, filter]);

  return (
    <div className="main real-reports">
      <section className="panel">
        <h3>{t('rr.title')}</h3>
        <p className="muted small">{t('rr.help')}</p>
        <label className="small"><input type="checkbox" checked={all} onChange={(e) => setAll(e.target.checked)} /> {t('rr.includeUnchecked')}</label>
        {(r?.contas?.length ?? 0) > 1 && (
          <label className="small" style={{ marginLeft: 12 }}>{t('end.account')}{' '}
            <select value={account} onChange={(e) => setAccount(e.target.value)}>
              <option value="">{t('rr.allAccounts')}</option>
              {r.contas.map((a) => <option key={a} value={a}>{a === 'principal' ? t('end.mainAccount') : a}</option>)}
            </select>
          </label>
        )}
        {error && <div className="error">{error}</div>}
        {!r && !error && <p className="muted">{t('end.reading')}</p>}
        {r && <p className="small">{t('rr.count', { n: r.partidas })}</p>}
      </section>
      {r && (
        <>
          <ItemImpactReport data={r.impacto_itens} />
          <section className="panel">
            <h3>{t('rr.whoWeighed')}</h3>
            <p className="muted small">{t('rr.whoWeighedHelp')}</p>
            <h4>{t('rr.againstYou')}</h4>
            <PairTable rows={r.contra_voce} limit={15} />
            <h4>{t('rr.byYou')}</h4>
            <PairTable rows={r.voce_contra} limit={15} />
            <h4>{t('rr.allPairs', { n: r.ajustes.minimo_par })}</h4>
            <div className="row small">
              <input type="search" value={filter} placeholder={t('rr.filter')} onChange={(e) => setFilter(e.target.value)} />
              <span className="muted">{t('rr.pairCount', { n: pairs.length })}</span>
            </div>
            <PairTable rows={pairs} limit={limit} />
            {pairs.length > limit && <button type="button" onClick={() => setLimit((x) => x + 30)}>{t('rr.more')}</button>}
          </section>
          <section className="panel">
            <h3>{t('rr.buildsVsComps')}</h3>
            <p className="muted small">{t('rr.compsHelp', { f: pct(r.ajustes.fisica_min), m: pct(r.ajustes.magica_min) })}</p>
            <p className="small">{t('rr.yourComps')}: {COMPS.map((c) => `${t(`rr.comp.${c}`)} ${r.suas_composicoes?.[c] ?? 0}`).join(' · ')}</p>
            <h4>{t('rr.archetypes')}</h4>
            <p className="muted small">{t('rr.archetypesHelp')}</p>
            {(r.arquetipos ?? []).length === 0 ? <p className="muted small">{t('rr.none')}</p> : (
              <div className="table-wrap"><table className="data">
                <thead>
                  <tr><th className="l" rowSpan={2}>{t('rr.archetype')}</th>
                    {['todas', ...COMPS].map((c) => <th key={c} colSpan={3}>{c === 'todas' ? t('rr.allComps') : t(`rr.comp.${c}`)}</th>)}</tr>
                  <tr>{['todas', ...COMPS].flatMap((c) => [
                    <th key={`${c}n`}>{t('rr.n')}</th>, <th key={`${c}w`}>{t('rr.win')}</th>, <th key={`${c}p`} title={t('rr.vsClassHelp')}>{t('rr.vsClass')}</th>])}</tr>
                </thead>
                <tbody>
                  {r.arquetipos.map((a) => (
                    <tr key={a.arquetipo}>
                      <td className="l">{a.arquetipo}</td>
                      <Cell c={a.todas} />
                      {COMPS.map((c) => <Cell key={c} c={a.composicoes?.[c]} />)}
                    </tr>
                  ))}
                </tbody>
              </table></div>
            )}
            <h4>{t('rr.response')}</h4>
            {r.resposta?.correlacao == null ? <p className="muted small">{t('rr.none')}</p> : (
              <>
                <p className="small">{t('rr.responseText', { n: r.resposta.n, r: r.resposta.correlacao.toFixed(2), gold: r.ajustes.resistencia_min_ouro })}</p>
                <table className="data">
                  <thead><tr><th className="l" /><th>{t('rr.n')}</th><th>{t('rr.win')}</th><th title={t('rr.vsClassHelp')}>{t('rr.vsClass')}</th></tr></thead>
                  <tbody>
                    {['acompanhou', 'nao_acompanhou'].map((k) => (
                      <tr key={k}><td className="l">{t(`rr.${k}`)}</td><Cell c={r.resposta[k]} /></tr>
                    ))}
                  </tbody>
                </table>
                <p className="muted small">{t('rr.responseHelp', { d: pct(r.resposta.distancia_mediana) })}</p>
              </>
            )}
            <h4>{t('rr.items')}</h4>
            <p className="muted small">{t('rr.itemsHelp', { n: r.ajustes.minimo_item })}</p>
            {(r.itens ?? []).length === 0 ? <p className="muted small">{t('rr.none')}</p> : (
              <table className="data">
                <thead><tr><th className="l">{t('rr.item')}</th><th className="l">{t('rr.comp')}</th><th>{t('rr.n')}</th><th>{t('rr.win')}</th>
                  <th>{t('rr.through')}</th><th title={t('rr.vsClassHelp')}>{t('rr.vsClass')}</th></tr></thead>
                <tbody>
                  {r.itens.slice(0, 60).map((x) => (
                    <tr key={`${x.item}|${x.composicao}`}>
                      <td className="l">{x.item}</td>
                      <td className="l">{t(`rr.comp.${x.composicao}`)}</td>
                      <td>{x.n}</td>
                      <td>{pct(x.vitoria[0])}</td>
                      <td>{x.passa ? pct(x.passa[0]) : '—'}</td>
                      <td className={strong(x.passa_vs_classe) ? 'wp-best' : ''}>{pp(x.passa_vs_classe)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
            <p className="muted small">{t('rr.caution')}</p>
          </section>
        </>
      )}
    </div>
  );
}
