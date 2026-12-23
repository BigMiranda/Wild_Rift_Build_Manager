import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import RealMatchEditor, { KEYS, when } from './RealMatchEditor.jsx';
import { navigate, navigateFrom } from '../router.js';
import ChampionGroups from './ChampionGroups.jsx';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import WinFactorsPanel from './WinFactorsPanel.jsx';
import CalibrationPanel from './CalibrationPanel.jsx';
import Colleagues, { linkIn } from './Colleagues.jsx';

const fmt = (v) => (v == null ? '—' : Number(v).toLocaleString('pt-BR'));

/** The risk warning of the collector (the prompt's text): the button only works with the box ticked, every session. */
function Warning({ friends, onCancel, onGo }) {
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
          {friends && <li>{t('end.warn.friends')}</li>}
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
export default function LiveEndPanel({ onOpenGame, startOpen = false }) {
  const [folders, setFolders] = useState([]);
  const [open, setOpen] = useState(null);
  const [data, setData] = useState(null);
  const [imported, setImported] = useState([]);
  const [filter, setFilter] = useState({ campeao: '', resultado: '', tipo: '', patch: '', estado: '' });
  const [editing, setEditing] = useState(null);
  const [grouping, setGrouping] = useState(false);
  const [games, setGames] = useState([]);
  // bumped when a job ends (the batch import retrains): the win factors reload
  const [trained, setTrained] = useState(0);
  const [champions, setChampions] = useState([]);
  const [warning, setWarning] = useState(false);
  const [check, setCheck] = useState(null);
  const [job, setJob] = useState(null);
  const [config, setConfig] = useState(null);
  const [savedConfig, setSavedConfig] = useState(null);
  const [limit, setLimit] = useState(5);
  // also the older matches not collected yet: goes down the whole list, skipping the collected ones
  const [history, setHistory] = useState(true);
  const [oldest, setOldest] = useState(false);
  const [chosen, setChosen] = useState(['principal']);
  const [tips, setTips] = useState('');
  const [everyType, setEveryType] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const timer = useRef(null);
  const collecting = job?.state === 'rodando';
  // the patches seen, for the filter
  const patches = [...new Set(imported.map((m) => m.patch).filter(Boolean))].sort();
  const shown = imported.filter((m) => !filter.estado || (m.fonte === 'importada' && (m.estado ?? 'confirmada') === filter.estado));
  const pending = imported.filter((m) => m.fonte === 'importada' && m.estado && m.estado !== 'confirmada').length;
  // the types seen (Ranqueadas, Ranqueadas Lendárias...): each queue has its own levels, so the list filters by it
  const types = [...new Set(folders.map((f) => f.tipo).filter(Boolean))].sort();
  useTask('coletor', collecting, { label: t('end.task'), path: '/simulacoes/draft' });

  const reload = () => {
    api.get('/api/partidas-importadas/pastas').then(setFolders).catch((e) => setError(e.message));
    api.get(`/api/partidas-importadas/reais?campeao=${encodeURIComponent(filter.campeao)}&resultado=${filter.resultado}&tipo=${encodeURIComponent(filter.tipo)}&patch=${encodeURIComponent(filter.patch)}`)
      .then(setImported).catch(() => {});
    api.get('/api/draft/jogos').then(setGames).catch(() => {});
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
      follow(await api.post('/api/partidas-importadas/coletor', { entendoOsRiscos: true, limite: Number(limit) || 5, historico: history, contas: picked, maisAntigas: oldest, dicas: tips || null, todosOsTipos: everyType }));
    } catch (e) {
      setError(e.message);
    }
  };
  /** A job of the backend (the collector, the batch import): its log every 2 s until it ends. */
  const follow = (j) => {
    setJob(j);
    clearInterval(timer.current);
    timer.current = setInterval(async () => {
      const now = await api.get(`/api/partidas-importadas/coletor/${j.id}`);
      setJob(now);
      if (now.state !== 'rodando') {
        clearInterval(timer.current);
        reload();
        setTrained((n) => n + 1);
      }
    }, 2000);
  };
  const importAll = async (again = false) => {
    setError(null);
    try {
      follow(await api.post('/api/partidas-importadas/importar-tudo', { deNovo: again }));
    } catch (e) {
      setError(e.message);
    }
  };
  const unimported = folders.filter((f) => f.lida && !f.importada && !f.repetida).length;
  // the user's other accounts (name -> profile link); the screen edits the smurf's, the file may hold more
  const linkOf = (c, name) => linkIn(c?.contas, name);
  const friends = Object.keys(savedConfig?.colegas ?? {}).filter((n) => linkIn(savedConfig.colegas, n)).sort((a, b) => a.localeCompare(b));
  const accounts = ['principal', ...Object.keys(config?.contas ?? {}).filter((n) => linkOf(config, n)), ...friends];
  const picked = accounts.filter((a) => chosen.includes(a));
  const pick = (a, on) => setChosen(on ? [...chosen, a] : chosen.filter((x) => x !== a));
  const configDirty = !!config && !!savedConfig && ((config.link_perfil ?? '').trim() !== (savedConfig.link_perfil ?? '').trim()
    || (config.retencao_dias ?? null) !== (savedConfig.retencao_dias ?? null) || linkOf(config, 'smurf') !== linkOf(savedConfig, 'smurf'));
  const saveConfig = async () => {
    const c = await api.put('/api/partidas-importadas/config', config);
    setConfig(c);
    setSavedConfig(c);
  };
  /** The colleagues' links saved at once, apart from the fields being typed (which stay as they are). */
  const saveFriends = async (part) => {
    const c = await api.put('/api/partidas-importadas/config', { ...savedConfig, ...part });
    setSavedConfig(c);
    setConfig((now) => ({ ...now, colegas: c.colegas }));
  };
  const reloadConfig = () => api.get('/api/partidas-importadas/config').then((c) => {
    setSavedConfig(c);
    setConfig((now) => ({ ...now, colegas: c.colegas }));
  }).catch(() => {});
  const saveConfigClick = () => saveConfig().catch((e) => setError(e.message));

  return (
    <section className="panel live-end">
      <details open={startOpen || undefined}>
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
          <label className="field small" title={t('end.oldestHelp')}>
            <input type="checkbox" checked={oldest} onChange={(e) => setOldest(e.target.checked)} /> {t('end.oldest')}
          </label>
          <label className="field small" title={t('end.everyTypeHelp')}>
            <input type="checkbox" checked={everyType} onChange={(e) => setEveryType(e.target.checked)} /> {t('end.everyType')}
          </label>
          <label className="field small" title={t('end.tipsHelp')}>{t('end.tips')}
            <select value={tips} onChange={(e) => setTips(e.target.value)}>
              {['', 'uteis', 'essenciais', 'nenhuma'].map((k) => <option key={k} value={k}>{t(`end.tips.${k || 'auto'}`)}</option>)}
            </select>
          </label>
          {accounts.length > 1 && (
            <fieldset className="end-accounts small" title={t('end.accountsHelp')}>
              <legend>{t('end.accounts')}</legend>
              {accounts.map((a) => (
                <label key={a} className="check">
                  <input type="checkbox" checked={picked.includes(a)} onChange={(e) => pick(a, e.target.checked)} />
                  {a === 'principal' ? t('end.mainAccount') : a}{friends.includes(a) && <small className="muted"> {t('col.tag')}</small>}
                </label>
              ))}
              <button type="button" className="link" onClick={() => setChosen(accounts)}>{t('end.accountsAll')}</button>
            </fieldset>
          )}
          <button disabled={collecting || !picked.length} onClick={() => setWarning(true)}>📱 {t('end.collect')}</button>
          <button disabled={collecting || unimported === 0} onClick={() => importAll(false)} title={t('real.importAllHelp')}>{t('real.importAll', { n: unimported })}</button>
          <button disabled={collecting || imported.length === 0} onClick={() => importAll(true)} title={t('real.rereadHelp')}>{t('real.reread')}</button>
          {collecting && <button onClick={() => api.post(`/api/partidas-importadas/coletor/${job.id}/parar`)}>{t('rc.stop')}</button>}
        </div>
        {check && !check.ok && <div className="error">{t('end.missing')}: {check.falta.join('; ')}</div>}
        {job && <pre className="end-log small">{job.log.slice(-8).join('\n')}{job.error ? `\n${job.error}` : ''}</pre>}
        {config && (
          <div className="row small">
            <label className="field">{t('end.link')}
              <input value={config.link_perfil ?? ''} onChange={(e) => setConfig({ ...config, link_perfil: e.target.value })} style={{ width: 360 }} />
            </label>
            <label className="field" title={t('end.smurfHelp')}>{t('end.smurfLink')}
              <input value={linkOf(config, 'smurf')} onChange={(e) => setConfig({ ...config, contas: { ...(config.contas ?? {}), smurf: e.target.value } })} style={{ width: 280 }} />
            </label>
            <label className="field">{t('end.retention')}
              <input type="number" min={1} value={config.retencao_dias ?? 60} onChange={(e) => setConfig({ ...config, retencao_dias: Number(e.target.value) })} style={{ width: 70 }} />
            </label>
            <button onClick={saveConfigClick} disabled={!configDirty}>{t('end.saveConfig')}</button>
            {configDirty && <small className="muted">{t('end.unsaved')}</small>}
            <small className="muted">{t('end.linkWhere', { path: config.caminho })}</small>
          </div>
        )}
        {config && <Colleagues config={savedConfig} busy={collecting} onConfig={saveFriends} onChanged={() => { reload(); reloadConfig(); }} />}
        <h4>{t('end.folders')}</h4>
        <details className="small">
        <summary>{t('real.foldersCount', { n: folders.length, u: unimported })}</summary>
        <ul className="small">
          {folders.map((f) => (
            <li key={f.pasta}>
              <button className="link" onClick={() => (f.importada ? setEditing(f.importada) : openFolder(f))}>{when(f.data_hora) ?? f.pasta.split('/').pop()}</button>
              {' '}<span className="muted">{f.colega ? `${f.conta} · ` : ''}{f.tipo ? `${f.tipo} · ` : ''}{t(`end.origin.${f.origem}`)} · {f.lida ? t('end.read') : t('end.unread')}{f.importada ? ` · ${t('end.imported')}` : ''}{f.repetida ? ` · ${t('end.repeated')}` : ''}</span>
              {f.lida && <button className="link" onClick={() => openFolder(f, true)}>{t('end.readAgain')}</button>}
            </li>
          ))}
        </ul>
        </details>
        {busy && <p className="muted">{t('end.reading')}</p>}
        {open && data && <Confirm folder={open} data={data} champions={champions} onSaved={() => { setOpen(null); setData(null); reload(); }} />}
        <div className="row">
          <h4>{t('real.title')} <small className="muted">{t('real.count', { n: imported.length, p: pending })}</small></h4>
          <button type="button" className={grouping ? '' : 'primary'} disabled={grouping} title={t('real.grp.openHelp')}
            onClick={() => { setGrouping(true); setEditing(null); }}>{t('real.grp.open')}</button>
          <button type="button" className="link" onClick={() => navigate('/partidas/lista')} title={t('rm.openListHelp')}>{t('rm.openList')}</button>
        </div>
        {grouping && <ChampionGroups onChanged={reload} onClose={() => setGrouping(false)} />}
        <div className="row small">
          <input list="end-champions" placeholder={t('end.champion')} value={filter.campeao} onChange={(e) => setFilter({ ...filter, campeao: e.target.value })} />
          <select value={filter.resultado} onChange={(e) => setFilter({ ...filter, resultado: e.target.value })}>
            <option value="">{t('end.result')}</option><option value="vitoria">{t('end.win')}</option><option value="derrota">{t('end.loss')}</option>
          </select>
          <select value={filter.tipo} onChange={(e) => setFilter({ ...filter, tipo: e.target.value })}>
            <option value="">{t('end.type')}</option>
            {types.map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
          <select value={filter.patch} onChange={(e) => setFilter({ ...filter, patch: e.target.value })}>
            <option value="">{t('real.patch')}</option>
            {patches.map((k) => <option key={k} value={k}>{k}</option>)}
          </select>
          <select value={filter.estado} onChange={(e) => setFilter({ ...filter, estado: e.target.value })}>
            <option value="">{t('real.state')}</option>
            {['a_confirmar', 'a_conferir', 'confirmada'].map((k) => <option key={k} value={k}>{t(`real.state.${k}`)}</option>)}
          </select>
        </div>
        {editing && !grouping && <RealMatchEditor id={editing} games={games} onClose={() => setEditing(null)} onSaved={reload}
          onOpenScreen={(id) => navigateFrom(`/partidas/${id}`, null, t('back.draft'))} />}
        <ul className="small real-list">
          {shown.map((m) => (
            <li key={m.fonte === 'importada' ? `p${m.id}` : `g${m.live_game_id}`} className={m.fonte === 'importada' && m.id === editing ? 'active' : ''}>
              <button className="link" onClick={() => (m.fonte === 'importada' ? (setEditing(m.id), setGrouping(false)) : onOpenGame?.(m.live_game_id))}>
                {when(m.data_hora) ?? m.coletado_em?.slice(0, 16).replace('T', ' ') ?? m.nome}
              </button>
              {m.fonte === 'importada' ? (
                <>
                  {' '}<span className={`real-state ${m.estado ?? 'confirmada'}`}>{t(`real.state.${m.estado ?? 'confirmada'}`)}</span>
                  {' '}{m.colega ? <><small className="tag" title={t('col.tagHelp')}>{m.conta} · {t('col.tag')}</small>{' '}</> : null}<span className="muted">{m.tipo ? `${m.tipo} · ` : ''}{m.patch ? `${m.patch} · ` : ''}</span>
                  <span className={`real-list-result ${m.resultado ?? ''}`}>{m.resultado ? t(`end.${m.resultado === 'vitoria' ? 'win' : 'loss'}`) : '—'}</span>
                  {m.meu_campeao ? ` · ${m.meu_campeao}` : ''}{' '}
                  <span className="real-list-team" title={`${m.aliados} × ${m.inimigos}`}>
                    {String(m.aliados ?? '').split(', ').map((c, i) => <ChampionAvatar key={`a${i}`} name={c === '?' ? null : c} size={18} />)}
                    <span className="muted"> × </span>
                    {String(m.inimigos ?? '').split(', ').map((c, i) => <ChampionAvatar key={`i${i}`} name={c === '?' ? null : c} size={18} />)}
                  </span>
                  {m.anotada ? ` · ${t('real.annotated')}` : ''}{m.live_game_id ? ` · ${t('real.linked')}` : ''}
                </>
              ) : (
                <> <span className="real-state followed">{t('real.followedMark')}</span> <span className="muted">{m.nome} · {m.aliados} × {m.inimigos}</span></>
              )}
            </li>
          ))}
        </ul>
        <WinFactorsPanel tipo={filter.tipo} patch={filter.patch} version={trained} />
        <CalibrationPanel />
      </details>
      {warning && <Warning friends={picked.some((a) => friends.includes(a))} onCancel={() => setWarning(false)} onGo={startCollect} />}
    </section>
  );
}
