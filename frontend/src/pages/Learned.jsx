import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';

const ROLES = ['barao', 'selva', 'meio', 'dupla', 'suporte'];
const f2 = (v) => (v == null || Number.isNaN(v) ? '—' : Number(v).toFixed(2).replace('.', ','));
const pct = (v) => (v == null ? '—' : `${(v * 100).toFixed(1).replace('.', ',')}%`);

/** The correlation of each role, or a dash. */
function Corr({ lane }) {
  if (!lane) return <span className="muted">—</span>;
  return <span title={t('learn.cal.n', { n: lane.campeoes })}>{f2(lane.correlacao)} <small className="muted">({lane.campeoes})</small></span>;
}

function Calibration({ cal, history }) {
  if (!cal) return <p className="muted">{t('learn.none')}</p>;
  return (
    <>
      <table className="data">
        <thead><tr><th className="l">{t('learn.cal.when')}</th>{ROLES.map((r) => <th key={r}>{t(`learn.role.${r}`)}</th>)}</tr></thead>
        <tbody>
          {(history ?? []).map((h) => (
            <tr key={h.data}><td className="l">{h.data?.slice(0, 16).replace('T', ' ')}</td>
              {ROLES.map((r) => <td key={r}><Corr lane={h.porFuncao?.[r]} /></td>)}</tr>
          ))}
        </tbody>
      </table>
      <h4>{t('learn.cal.suspects')}</h4>
      {!(cal.suspeitas ?? []).length ? <p className="muted">{t('learn.cal.noSuspects')}</p> : (
        <table className="data">
          <thead><tr><th className="l">{t('learn.cal.champion')}</th><th>{t('learn.cal.role')}</th><th>{t('learn.cal.sim')}</th>
            <th>{t('learn.cal.real')}</th><th>{t('learn.cal.gap')}</th><th className="l">{t('learn.cal.causes')}</th></tr></thead>
          <tbody>
            {cal.suspeitas.map((s) => (
              <tr key={`${s.campeao}|${s.funcao}`}>
                <td className="l">{s.campeao}</td><td>{t(`learn.role.${s.funcao}`)}</td><td>{pct(s.simulado)}</td><td>{pct(s.real)}</td>
                <td>{f2(s.discordancia)}</td><td className="l">{(s.causas ?? []).join(', ') || '—'}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <p className="muted small">{cal.buildsDaFonte}</p>
    </>
  );
}

function Criteria({ crit, seed }) {
  const names = crit?.medidas ?? seed?.medidas ?? [];
  return (
    <table className="data">
      <thead><tr><th className="l">{t('learn.crit.role')}</th>{names.map((n) => <th key={n}>{t(`learn.m.${n}`)}</th>)}
        <th>{t('learn.crit.uses')}</th><th>{t('learn.crit.errors')}</th></tr></thead>
      <tbody>
        {ROLES.flatMap((r) => {
          const c = crit?.[r];
          const seedW = c?.seed ?? names.map((n) => seed?.pesos?.[r]?.[n] ?? 0);
          const rows = [(
            <tr key={`${r}s`}><td className="l">{t(`learn.role.${r}`)} · {t('learn.crit.seed')}</td>
              {seedW.map((w, i) => <td key={i}>{f2(w)}</td>)}
              <td rowSpan={c?.aprendido ? 2 : 1}><b>{c?.usa === 'aprendido' ? t('learn.crit.learned') : t('learn.crit.seed')}</b></td>
              <td rowSpan={c?.aprendido ? 2 : 1} className="small">
                {c?.aprendido ? t('learn.crit.err', { l: f2(c.erroAprendido), s: f2(c.erroSeed), m: f2(c.erroMedia) }) : (c?.motivo ?? t('learn.none'))}
              </td></tr>
          )];
          if (c?.aprendido) {
            rows.push(<tr key={`${r}a`}><td className="l">{t(`learn.role.${r}`)} · {t('learn.crit.learned')}</td>
              {c.aprendido.map((w, i) => <td key={i}>{f2(w)}</td>)}</tr>);
          }
          return rows;
        })}
      </tbody>
    </table>
  );
}

function Styles({ st, onRename }) {
  const [names, setNames] = useState({});
  if (!st?.grupos) return <p className="muted">{st?.motivo ?? t('learn.none')}</p>;
  const k = st.grupos.length;
  return (
    <>
      <p className="small">{t('learn.st.k', { k, n: st.lutas })}</p>
      <table className="data">
        <thead><tr><th>#</th><th className="l">{t('learn.st.name')}</th><th className="l">{t('learn.st.suggested')}</th><th>{t('learn.st.fights')}</th></tr></thead>
        <tbody>
          {st.grupos.map((g) => (
            <tr key={g.grupo}><td>{g.grupo}</td>
              <td className="l"><input value={names[g.grupo] ?? g.nome} onChange={(e) => setNames({ ...names, [g.grupo]: e.target.value })} /></td>
              <td className="l muted">{g.sugerido}</td><td>{g.lutas}</td></tr>
          ))}
        </tbody>
      </table>
      <button onClick={() => onRename(Object.fromEntries(st.grupos.map((g) => [g.grupo, names[g.grupo] ?? g.nome])))}>{t('learn.st.save')}</button>
      <h4>{t('learn.st.matrix')}</h4>
      <table className="data">
        <thead><tr><th className="l">{t('learn.st.requested')}</th>{st.grupos.map((g) => <th key={g.grupo}>{g.nome}</th>)}</tr></thead>
        <tbody>
          {Object.entries(st.matriz ?? {}).map(([s, counts]) => (
            <tr key={s}><td className="l">{s}{(st.naoAprendidos ?? []).includes(s) ? ` ⚠ ${t('learn.st.notLearned')}` : ''}</td>
              {Array.from({ length: k }, (_, i) => <td key={i}>{counts[i] ?? 0}</td>)}</tr>
          ))}
        </tbody>
      </table>
    </>
  );
}

function Surrogate({ sur, guided }) {
  if (!sur?.itens) return <p className="muted">{sur?.motivo ?? t('learn.none')}</p>;
  const best = Object.entries(sur.itens).sort((a, b) => b[1] - a[1]);
  return (
    <>
      <p className="small">{t('learn.sur.err', { e: f2(sur.erro), m: f2(sur.erroMedia), n: sur.lutas })}</p>
      <div className="row" style={{ gap: 24, alignItems: 'flex-start' }}>
        <div><h4>{t('learn.sur.top')}</h4><ol>{best.slice(0, 8).map(([n, v]) => <li key={n}>{n} <small className="muted">{f2(v)}</small></li>)}</ol></div>
        <div><h4>{t('learn.sur.bottom')}</h4><ol>{best.slice(-8).reverse().map(([n, v]) => <li key={n}>{n} <small className="muted">{f2(v)}</small></li>)}</ol></div>
      </div>
      <h4>{t('learn.sur.purposes')}</h4>
      {!(sur.propositos ?? []).length ? <p className="muted">{t('learn.none')}</p> : (
        <ul>{sur.propositos.map((p, i) => (
          <li key={i}>{p.itens.join(', ') || '—'} <small className="muted">· {Object.entries(p.campeoes).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([c]) => c).join(', ')}</small></li>
        ))}</ul>
      )}
      <p className="muted small">{guided ? t('learn.sur.guided', guided) : t('learn.sur.guidedTodo')}</p>
    </>
  );
}

/** Rodada 21.b: Admin › O que o sistema aprendeu. */
export default function Learned() {
  const [s, setS] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const load = () => api.get('/api/aprendizado').then(setS).catch((e) => setError(e.message));
  useEffect(() => { load(); }, []);
  const relearn = () => {
    setBusy(true);
    api.post('/api/aprendizado/reaprender').then(setS).catch((e) => setError(e.message)).finally(() => setBusy(false));
  };
  const rename = (names) => api.put('/api/aprendizado/estilos/nomes', names).then(setS).catch((e) => setError(e.message));
  const a = s?.amostras;
  return (
    <div className="main learned">
      <h2>{t('learn.title')}</h2>
      <p className="muted">{t('learn.intro')}</p>
      {error && <div className="error">{error}</div>}
      <section className="panel">
        <div className="row" style={{ gap: 12, alignItems: 'center' }}>
          <button onClick={relearn} disabled={busy}>{busy ? t('learn.busy') : t('learn.relearn')}</button>
          <span className="muted small">{s?.atualizado ? t('learn.when', { d: s.atualizado.slice(0, 16).replace('T', ' ') }) : t('learn.never')}</span>
          {a && <span className="small">{t('learn.data', { f: a.fights, m: a.matches, w: a.waiting, d: a.dropped, share: Math.round(a.fightShare * 100) })}</span>}
        </div>
      </section>
      <section className="panel"><h3>{t('learn.cal.title')}</h3><p className="muted small">{t('learn.cal.help')}</p>
        <Calibration cal={s?.calibracao} history={s?.historico} /></section>
      <section className="panel"><h3>{t('learn.crit.title')}</h3><p className="muted small">{t('learn.crit.help')}</p>
        <Criteria crit={s?.criterios} seed={s?.seed} /></section>
      <section className="panel"><h3>{t('learn.st.title')}</h3><p className="muted small">{t('learn.st.help')}</p>
        <Styles st={s?.estilos} onRename={rename} /></section>
      <section className="panel"><h3>{t('learn.sur.title')}</h3><p className="muted small">{t('learn.sur.help')}</p>
        <Surrogate sur={s?.substituto} guided={s?.busca_guiada} /></section>
    </div>
  );
}
