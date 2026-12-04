import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';

const KEYS = ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5'];
const fmt = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR'));
/** '2026-11-30T23:51' -> '30/11/2026 23:51' (the match's own date, read from its history row). */
const when = (d) => (d ? `${d.slice(8, 10)}/${d.slice(5, 7)}/${d.slice(0, 4)} ${d.slice(11, 16)}` : null);

/** The risk warning of the collector (the prompt's text): the button only works with the box ticked, every session. */
function Warning({ onCancel, onGo }) {
  const [ok, setOk] = useState(false);
  return (
    <div className="modal-backdrop">
      <div className="modal end-warning" role="dialog" aria-modal="true">
        <h3>⚠ {t('end.warn.title')}</h3>
        <p>{t('end.warn.what')}</p>
        <ul>
          <li><b>{t('end.warn.tos')}</b></li>
          <li>{t('end.warn.usb')}</li>
          <li>{t('end.warn.never')}</li>
          <li>{t('end.warn.invasive')}</li>
        </ul>
        <label className="check"><input type="checkbox" checked={ok} onChange={(e) => setOk(e.target.checked)} />{t('end.warn.ack')}</label>
        <div className="row">
          <button onClick={onCancel}>{t('end.cancel')}</button>
          <button className="primary" disabled={!ok} onClick={onGo}>{t('end.collect')}</button>
        </div>
      </div>
    </div>
  );
}

/** A read folder: the Geral view's numbers, the champions to confirm, the result. */
function Confirm({ folder, data, champions, onSaved }) {
  const [champs, setChamps] = useState({});
  const [result, setResult] = useState('');
  const [me, setMe] = useState('a1');
  const [error, setError] = useState(null);
  const geral = data?.dados?.geral ?? {};
  const cols = geral.a1?.map((c) => c.coluna) ?? [];
  const save = async () => {
    try {
      await api.post('/api/partidas-importadas', { pasta: folder, campeoes: champs, resultado: result || null, meuLado: me[0], meuIndice: Number(me.slice(1)) });
      onSaved();
    } catch (e) {
      setError(e.message);
    }
  };
  return (
    <div className="end-confirm">
      {data.avisos?.length > 0 && <p className="small muted">{data.avisos.join(' · ')}</p>}
      <datalist id="end-champions">{champions.map((c) => <option key={c} value={c} />)}</datalist>
      <table className="data small">
        <thead><tr><th>#</th><th className="l">{t('end.champion')}</th>{cols.map((c) => <th key={c}>{c}</th>)}</tr></thead>
        <tbody>
          {KEYS.map((k) => (
            <tr key={k} className={k === me ? 'active' : ''}>
              <td><label className="inline"><input type="radio" name="me" checked={k === me} onChange={() => setMe(k)} title={t('end.me')} />{k}</label></td>
              <td className="l"><input list="end-champions" value={champs[k] ?? ''} onChange={(e) => setChamps({ ...champs, [k]: e.target.value })} placeholder={t('end.confirm')} /></td>
              {(geral[k] ?? []).map((c, i) => <td key={i} title={`${c.texto} (${Math.round(100 * c.confianca)}%)`}>{fmt(c.valor)}{c.pct != null ? ` · ${c.pct}%` : ''}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
      {data.graficos?.ouro && <p className="small">{t('end.goldCurve')}: {data.graficos.ouro.pontos.map((v) => fmt(v)).join(' → ')}</p>}
      <div className="row">
        <select value={result} onChange={(e) => setResult(e.target.value)}>
          <option value="">{t('end.result')}</option><option value="vitoria">{t('end.win')}</option><option value="derrota">{t('end.loss')}</option>
        </select>
        <button className="primary" disabled={KEYS.some((k) => !champs[k])} onClick={save}>{t('end.save')}</button>
        <small className="muted">{t('end.saveHelp')}</small>
      </div>
      {error && <div className="error">{error}</div>}
    </div>
  );
}

/**
 * Rodada 23, part 4: Draft e partida › Fim da partida. Send the end-of-match screenshots, or collect them from the phone
 * (the collector, after the risk warning); read, confirm the champions and the result, save. The profile link is kept
 * in the user's own folder (never in the database).
 */
export default function LiveEndPanel() {
  const [folders, setFolders] = useState([]);
  const [open, setOpen] = useState(null);
  const [data, setData] = useState(null);
  const [imported, setImported] = useState([]);
  const [filter, setFilter] = useState({ campeao: '', resultado: '', tipo: '' });
  const [champions, setChampions] = useState([]);
  const [warning, setWarning] = useState(false);
  const [check, setCheck] = useState(null);
  const [job, setJob] = useState(null);
  const [config, setConfig] = useState(null);
  const [savedConfig, setSavedConfig] = useState(null);
  const [limit, setLimit] = useState(5);
  // also the older matches not collected yet: goes down the whole list, skipping the collected ones
  const [history, setHistory] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const collecting = job?.state === 'rodando';
  // the types seen (Ranqueadas, Ranqueadas Lendárias...): each queue has its own levels, so the list filters by it
  const types = [...new Set(folders.map((f) => f.tipo).filter(Boolean))].sort();
  useTask('coletor', collecting, { label: t('end.task'), path: '/simulacoes/draft' });

  const reload = () => {
    api.get('/api/partidas-importadas/pastas').then(setFolders).catch((e) => setError(e.message));
    api.get(`/api/partidas-importadas?campeao=${encodeURIComponent(filter.campeao)}&resultado=${filter.resultado}&tipo=${encodeURIComponent(filter.tipo)}`).then(setImported).catch(() => {});
  };
  useEffect(() => {
    reload();
    api.get('/api/champions/profiles').then((ps) => setChampions(ps.map((p) => p.name).sort())).catch(() => {});
    api.get('/api/partidas-importadas/config').then((c) => { setConfig(c); setSavedConfig(c); }).catch(() => {});
    return () => clearInterval(timer.current);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  useEffect(() => { reload(); /* eslint-disable-line react-hooks/exhaustive-deps */ }, [filter]);

  const openFolder = async (f, again = false) => {
    setBusy(true);
    setError(null);
    try {
      setOpen(f.pasta);
      setData(await api.post('/api/partidas-importadas/ler', { pasta: f.pasta, deNovo: again }));
      reload();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const upload = async (files) => {
    if (!files?.length) return;
    const form = new FormData();
    [...files].forEach((f) => form.append('arquivos', f));
    setBusy(true);
    setError(null);
    try {
      const res = await fetch('/api/partidas-importadas/enviar', { method: 'POST', body: form });
      if (!res.ok) throw new Error((await res.json().catch(() => ({}))).message ?? res.statusText);
      const d = await res.json();
      setData(d);
      setOpen(`capturas/enviadas/${d.pasta}`);
      reload();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const startCollect = async () => {
    setWarning(false);
    setError(null);
    try {
      // a link typed but not saved yet: the collector reads it from the file, so save it first
      if (configDirty) await saveConfig();
      const c = await api.get('/api/partidas-importadas/coletor/verificar');
      setCheck(c);
      if (!c.ok) return;
      const j = await api.post('/api/partidas-importadas/coletor', { entendoOsRiscos: true, limite: Number(limit) || 5, historico: history });
      setJob(j);
      clearInterval(timer.current);
      timer.current = setInterval(async () => {
        const now = await api.get(`/api/partidas-importadas/coletor/${j.id}`);
        setJob(now);
        if (now.state !== 'rodando') {
          clearInterval(timer.current);
          reload();
        }
      }, 2000);
    } catch (e) {
      setError(e.message);
    }
  };
  const configDirty = !!config && !!savedConfig && ((config.link_perfil ?? '').trim() !== (savedConfig.link_perfil ?? '').trim()
    || (config.retencao_dias ?? null) !== (savedConfig.retencao_dias ?? null));
  const saveConfig = async () => {
    const c = await api.put('/api/partidas-importadas/config', config);
    setConfig(c);
    setSavedConfig(c);
  };
  const saveConfigClick = () => saveConfig().catch((e) => setError(e.message));

  return (
    <section className="panel live-end">
      <details>
        <summary><b>{t('end.title')}</b> <small className="muted">{t('end.help')}</small></summary>
        {error && <div className="error">{error}</div>}
        <div className="row">
          <label className="field">{t('end.send')}
            <input type="file" multiple accept="image/*" disabled={busy} onChange={(e) => upload(e.target.files)} />
          </label>
          <label className="field">{t('end.limit')}
            <input type="number" min={1} max={30} value={limit} onChange={(e) => setLimit(e.target.value)} style={{ width: 60 }} />
          </label>
          <label className="field small" title={t('end.historyHelp')}>
            <input type="checkbox" checked={history} onChange={(e) => setHistory(e.target.checked)} /> {t('end.history')}
          </label>
          <button disabled={collecting} onClick={() => setWarning(true)}>📱 {t('end.collect')}</button>
          {collecting && <button onClick={() => api.post(`/api/partidas-importadas/coletor/${job.id}/parar`)}>{t('rc.stop')}</button>}
        </div>
        {check && !check.ok && <div className="error">{t('end.missing')}: {check.falta.join('; ')}</div>}
        {job && <pre className="end-log small">{job.log.slice(-8).join('\n')}{job.error ? `\n${job.error}` : ''}</pre>}
        {config && (
          <div className="row small">
            <label className="field">{t('end.link')}
              <input value={config.link_perfil ?? ''} onChange={(e) => setConfig({ ...config, link_perfil: e.target.value })} style={{ width: 360 }} />
            </label>
            <label className="field">{t('end.retention')}
              <input type="number" min={1} value={config.retencao_dias ?? 60} onChange={(e) => setConfig({ ...config, retencao_dias: Number(e.target.value) })} style={{ width: 70 }} />
            </label>
            <button onClick={saveConfigClick} disabled={!configDirty}>{t('end.saveConfig')}</button>
            {configDirty && <small className="muted">{t('end.unsaved')}</small>}
            <small className="muted">{t('end.linkWhere', { path: config.caminho })}</small>
          </div>
        )}
        <h4>{t('end.folders')}</h4>
        <ul className="small">
          {folders.map((f) => (
            <li key={f.pasta}>
              <button className="link" onClick={() => openFolder(f)}>{when(f.data_hora) ?? f.pasta.split('/').pop()}</button>
              {' '}<span className="muted">{f.tipo ? `${f.tipo} · ` : ''}{t(`end.origin.${f.origem}`)} · {f.lida ? t('end.read') : t('end.unread')}{f.importada ? ` · ${t('end.imported')}` : ''}{f.repetida ? ` · ${t('end.repeated')}` : ''}</span>
              {f.lida && <button className="link" onClick={() => openFolder(f, true)}>{t('end.readAgain')}</button>}
            </li>
          ))}
        </ul>
        {busy && <p className="muted">{t('end.reading')}</p>}
        {open && data && <Confirm folder={open} data={data} champions={champions} onSaved={() => { setOpen(null); setData(null); reload(); }} />}
        <h4>{t('end.importedTitle')}</h4>
        <div className="row small">
          <input list="end-champions" placeholder={t('end.champion')} value={filter.campeao} onChange={(e) => setFilter({ ...filter, campeao: e.target.value })} />
          <select value={filter.resultado} onChange={(e) => setFilter({ ...filter, resultado: e.target.value })}>
            <option value="">{t('end.result')}</option><option value="vitoria">{t('end.win')}</option><option value="derrota">{t('end.loss')}</option>
          </select>
          <select value={filter.tipo} onChange={(e) => setFilter({ ...filter, tipo: e.target.value })}>
            <option value="">{t('end.type')}</option>
            {types.map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
        </div>
        <ul className="small">
          {imported.map((m) => <li key={m.id}>{when(m.data_hora) ?? m.coletado_em?.slice(0, 16).replace('T', ' ')}{m.tipo ? ` · ${m.tipo}` : ''} · {m.resultado ? t(`end.${m.resultado === 'vitoria' ? 'win' : 'loss'}`) : '—'} · {m.aliados} × {m.inimigos}</li>)}
        </ul>
      </details>
      {warning && <Warning onCancel={() => setWarning(false)} onGo={startCollect} />}
    </section>
  );
}
