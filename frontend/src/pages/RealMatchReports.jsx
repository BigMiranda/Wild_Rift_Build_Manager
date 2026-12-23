import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { ChampionAvatar } from '../components/ChampionAvatar.jsx';
import RouteLink from '../components/RouteLink.jsx';
import Fold from '../components/Fold.jsx';
import WinFactorsPanel from '../components/WinFactorsPanel.jsx';
import CalibrationPanel from '../components/CalibrationPanel.jsx';
import ItemImpactReport from '../components/ItemImpactReport.jsx';
import LaneDuels from '../components/LaneDuels.jsx';
import BuildsReport from '../components/BuildsReport.jsx';
import { ExplainCell, ItemChip, ReportContext, useExplain } from '../components/ReportExplain.jsx';
import { explainArchetype, explainFinding, explainPair, findingText, findings } from '../reportText.js';

const COMPS = ['fisica', 'mista', 'magica'];
const pct = (x, d = 0) => (x == null || Number.isNaN(x) ? '—' : `${(100 * x).toFixed(d)}%`);
/** A mean and its standard error in percentage points: "+12 ± 4". */
const pp = (v, sign = true, error = false) => {
  if (!v || v[0] == null || Number.isNaN(v[0])) return '—';
  const m = 100 * v[0];
  return `${sign && m > 0 ? '+' : ''}${m.toFixed(1)} pp${error ? ` ± ${(100 * v[1]).toFixed(1)}` : ''}`;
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
      {shown.map((id) => <RouteLink key={id} to={`/partidas/${id}`}>#{id}</RouteLink>)}
      {ids.length > shown.length && <span className="muted"> +{ids.length - shown.length}</span>}
    </span>
  );
}

/** The pairs attacker -> victim: their part of the victim's damage taken against the even part. */
function PairTable({ rows, limit }) {
  const explain = useExplain();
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
            <ExplainCell className={strong(r.impacto) ? 'wp-best' : ''} title={t('rr.clickHint')} onExplain={() => explain(explainPair(r))}>
              {pp(r.impacto, true, false)}
            </ExplainCell>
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

/** n, victories and "damage through vs class" of a build in a composition; the last one opens its explanation. */
function Cell({ c, name, comp }) {
  const explain = useExplain();
  if (!c) return <td colSpan={3} className="muted">—</td>;
  const v = c.passa_vs_classe;
  // lower is better: past two errors below the class is good
  const cls = strong(v) ? (v[0] < 0 ? 'ii-cell good' : 'ii-cell bad') : '';
  return (
    <>
      <td>{c.n}</td>
      <td>{pct(c.vitoria[0])}</td>
      {v ? (
        <ExplainCell className={cls} title={t('rr.clickHint')} onExplain={() => explain(explainArchetype({ name, comp, c }))}>{pp(v)}</ExplainCell>
      ) : <td>—</td>}
    </>
  );
}

/** The account's strongest readings in one sentence each; a click opens the full explanation. */
function FindingList({ list }) {
  const explain = useExplain();
  if (list.length === 0) return <p className="muted small">{t('rr.noFindings')}</p>;
  return (
    <ul className="rt-findings">
      {list.map((f, i) => {
        const { text, good } = findingText(f);
        const item = f.source === 'hist' ? f.item : f.source === 'rota' && f.mine === 'item' ? f.row.meu : null;
        return (
          <li key={i}>
            {item && <ItemChip name={item} size={26} />}
            <button type="button" className="link rt-finding" onClick={() => explain(explainFinding(f))}>
              <span className={`ii-cell ${good ? 'good' : 'bad'}`}>{good ? '▲' : '▼'}</span> {text}
            </button>
          </li>
        );
      })}
    </ul>
  );
}

function Findings({ r }) {
  const focus = r.ajustes?.foco ?? [];
  const mine = useMemo(() => findings(r, { focus, scope: 'voce', limit: 6 }), [r]);
  const all = useMemo(() => findings(r, { focus, scope: 'todos', limit: 8 }), [r]);
  return (
    <section className="panel">
      <h3>{t('rr.findings')}</h3>
      <p className="muted small">{t('rr.findingsHelp')}</p>
      <h4>{t('rr.findingsYou')}</h4>
      <FindingList list={mine} />
      <h4>{t('rr.findingsAll')}</h4>
      <FindingList list={all} />
    </section>
  );
}

/**
 * Partidas › Relatórios: the real matches read together. Who weighed against whom (each attacker's part of each
 * victim's damage taken from champions, against the even part) and the builds against the enemy compositions (by the
 * enemy's damage type: how much of the damage got through, against the class, and victories). Association, not cause.
 */
export default function RealMatchReports({ ver }) {
  const [all, setAll] = useState(false);
  const [account, setAccount] = useState('principal');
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
  const [accounts, setAccounts] = useState([]);
  const focusKey = `rr.focus.${account || 'juntas'}`;
  const [friends, setFriends] = useState([]);
  useEffect(() => {
    if (r?.contas) setAccounts(r.contas);
    if (r?.colegas) setFriends(r.colegas);
  }, [r]);
  const accountName = (a) => {
    const k = `rr.acc.${a || 'juntas'}`;
    return t(k) === k ? a : t(k);
  };
  const itemIds = useMemo(() => {
    const out = {};
    (r?.impacto_itens?.itens ?? []).forEach((x) => { out[x.item] = x.id; });
    return out;
  }, [r]);
  const ctx = useMemo(() => ({ report: r, account, all }), [r, account, all]);
  const pairs = useMemo(() => {
    const f = filter.trim().toLowerCase();
    return (r?.pares ?? []).filter((x) => !f || x.atacante.toLowerCase().includes(f) || x.alvo.toLowerCase().includes(f));
  }, [r, filter]);

  return (
    <ReportContext.Provider value={ctx}>
    <div className="main real-reports">
      <section className="panel">
        <h3>{t('rr.title')}</h3>
        <p className="muted small">{t('rr.help')}</p>
        <label className="small"><input type="checkbox" checked={all} onChange={(e) => setAll(e.target.checked)} /> {t('rr.includeUnchecked')}</label>
        {(accounts.length > 1 || friends.length > 0) && (
          <div className="row" style={{ gap: 6, margin: '6px 0' }}>
            {[...accounts, ...(accounts.length > 1 ? [''] : []), ...(friends.length ? ['*', ...friends] : [])].map((a) => (
              <button key={a || 'juntas'} type="button" className={account === a ? 'primary' : ''} onClick={() => setAccount(a)}>
                {accountName(a)}
              </button>
            ))}
          </div>
        )}
        {friends.includes(account) && <p className="small">{t('rr.friendTab', { name: account })}</p>}
        {t(focusKey) !== focusKey && !friends.includes(account) && <p className="small">{t(focusKey)}</p>}
        {error && <div className="error">{error}</div>}
        {!r && !error && <p className="muted">{t('end.reading')}</p>}
        {r && <p className="small">{t('rr.count', { n: r.partidas })}</p>}
      </section>
      {r && (
        <>
          <Findings r={r} />
          <BuildsReport data={r.builds} />
          <ItemImpactReport data={r.impacto_itens} account={account} focus={r.ajustes?.foco} />
          <LaneDuels data={r.rota} itemIds={itemIds} />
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
                      <Cell c={a.todas} name={a.arquetipo} />
                      {COMPS.map((c) => <Cell key={c} c={a.composicoes?.[c]} name={a.arquetipo} comp={c} />)}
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
                      <tr key={k}><td className="l">{t(`rr.${k}`)}</td><Cell c={r.resposta[k]} name={t(`rt.arch.name.${k}`)} /></tr>
                    ))}
                  </tbody>
                </table>
                <p className="muted small">{t('rr.responseHelp', { d: pct(r.resposta.distancia_mediana) })}</p>
              </>
            )}
            <p className="muted small">{t('rr.caution')}</p>
          </section>
        </>
      )}
      <Fold title={t('win.title')} open={ver === 'vitoria'}><WinFactorsPanel /></Fold>
      <Fold title={t('calib.title')} open={ver === 'calibracao'}><CalibrationPanel /></Fold>
    </div>
    </ReportContext.Provider>
  );
}
