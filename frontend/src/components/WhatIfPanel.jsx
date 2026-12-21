import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { useTask } from '../tasks.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';

const MODES = ['time', 'duelo', 'partida'];
export const num = (v, d = 0) => (v == null ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: d }));
const PCT = (k) => k.includes('parcela_') || k.endsWith('.vida') || k.endsWith('.vitoria');
export const fmt = (k, v) => (v == null ? '—' : PCT(k) ? `${num(100 * v, 1)}%` : Math.abs(v) < 10 ? num(v, 2) : num(v));
export const fmtIc = (k, s) => (s?.ic ? `[${fmt(k, s.ic[0])}; ${fmt(k, s.ic[1])}]` : '');
/** The calibration's measure behind a key ("a1.parcela_dano" -> dano); null = no calibration. */
export const calibrated = (k) => {
  const m = k.split('.')[1] ?? '';
  if (m === 'vitoria') return 'vitoria';
  const base = m.replace('parcela_', '');
  return ['dano', 'sofrido', 'cura'].includes(base) ? base : null;
};

/**
 * Rodada 29, part 4: "e se" on a real match. Each player may get a variant (items, order, runes, spells, a saved build or
 * a guide read against this match); the mode, the seeds and the cost are shown before it runs; it runs as a job (the bell
 * follows it, a lost one resumes); the result compares each scenario with the real builds' simulation on the same seeds.
 */
export default function WhatIfPanel({ m, cat, seed: initial, onUsePath }) {
  const id = m.partida.id;
  const players = (m.jogadores ?? []).filter((p) => p.campeao);
  const [modo, setModo] = useState('time');
  const [sementes, setSementes] = useState(6);
  const [minutos, setMinutos] = useState('6 10 15');
  const [jogador, setJogador] = useState(m.meu ?? 'a1');
  const [changes, setChanges] = useState(initial?.variantes ?? initial ?? {});
  const [open, setOpen] = useState(null);
  const [estimate, setEstimate] = useState(null);
  const [list, setList] = useState([]);
  const [shown, setShown] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [builds, setBuilds] = useState([]);
  const [codes, setCodes] = useState({});
  const [guides, setGuides] = useState({});

  useEffect(() => {
    if (!initial) return;
    // Rodada 34, part 7: a seed may also bring the mode, the minutes and the player (a guide's lane comparison)
    if (initial.variantes) {
      setChanges(initial.variantes);
      if (initial.modo) setModo(initial.modo);
      if (initial.minutos) setMinutos(initial.minutos.join(' '));
      if (initial.jogador) setJogador(initial.jogador);
    } else setChanges(initial);
  }, [initial]);
  useEffect(() => {
    api.get('/api/builds').then(setBuilds).catch(() => {});
    api.get('/api/champions').then((cs) => setCodes(Object.fromEntries(cs.map((c) => [c.nome, c.code ?? c.codigo])))).catch(() => {});
  }, []);
  const reload = () => api.get(`/api/partidas-reais/${id}/e-se`).then(setList).catch((e) => setError(e.message));
  useEffect(() => { reload(); }, [id]);
  const runningRow = list.find((s) => s.estado === 'rodando');
  useTask(`e-se-${id}`, !!runningRow, { label: t('wi.task', { id }), done: runningRow?.feitas, total: runningRow?.total, path: `/partidas/${id}` });
  useEffect(() => {
    if (!runningRow) return undefined;
    const timer = setInterval(() => {
      reload();
      if (shown?.id === runningRow.id) api.get(`/api/partidas-reais/e-se/${runningRow.id}`).then(setShown).catch(() => {});
    }, 2000);
    return () => clearInterval(timer);
  }, [runningRow?.id, runningRow?.feitas]);

  const request = () => ({
    modo,
    sementes: Number(sementes) || 6,
    minutos: minutos.split(/[\s,;]+/).map(Number).filter((x) => x > 0),
    jogador,
    variantes: Object.fromEntries(Object.entries(changes).filter(([, c]) => c && Object.keys(c).length)),
  });
  const act = async (fn) => {
    setBusy(true);
    setError(null);
    try {
      await fn();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const doEstimate = () => act(async () => setEstimate(await api.post(`/api/partidas-reais/${id}/e-se/estimativa`, request())));
  const doRun = () => act(async () => {
    const row = await api.post(`/api/partidas-reais/${id}/e-se`, request());
    setEstimate(null);
    setShown(row);
    reload();
  });
  const show = (sid) => act(async () => setShown(await api.get(`/api/partidas-reais/e-se/${sid}`)));
  const post = (sid, what) => act(async () => { await api.post(`/api/partidas-reais/e-se/${sid}/${what}`); reload(); });
  const rename = (s) => act(async () => {
    const nome = window.prompt(t('wi.namePrompt'), s.nome ?? '');
    if (nome == null) return;
    await api.put(`/api/partidas-reais/e-se/${s.id}/nome`, { nome });
    reload();
  });
  const remove = (sid) => act(async () => {
    if (!window.confirm(t('wi.deleteConfirm'))) return;
    await api.del(`/api/partidas-reais/e-se/${sid}`);
    if (shown?.id === sid) setShown(null);
    reload();
  });
  const asPath = (sid, k) => act(async () => { await api.post(`/api/partidas-reais/e-se/${sid}/caminho/${k}`); onUsePath?.(); });
  const loadRequest = (s) => {
    const q = s.pedido ?? {};
    setModo(q.modo ?? 'time');
    setSementes(q.sementes ?? 6);
    setMinutos((q.minutos ?? [6, 10, 15]).join(' '));
    if (q.jogador) setJogador(q.jogador);
    setChanges(q.variantes ?? {});
  };

  const setChange = (k, patch) => setChanges((all) => {
    const next = { ...(all[k] ?? {}), ...patch };
    Object.keys(next).forEach((x) => next[x] == null && delete next[x]);
    return { ...all, [k]: next };
  });
  const loadGuides = (champion) => {
    const code = codes[champion];
    if (!code || guides[champion]) return;
    api.get(`/api/guides?unit=${encodeURIComponent(code)}`).then((g) => setGuides((all) => ({ ...all, [champion]: g }))).catch(() => {});
  };

  return (
    <div className="what-if">
      <p className="muted small">{t('wi.help')}</p>
      <div className="row small">
        <label className="field-inline">{t('wi.mode')}{' '}
          <select value={modo} onChange={(e) => setModo(e.target.value)}>
            {MODES.map((x) => <option key={x} value={x}>{t(`wi.mode.${x}`)}</option>)}
          </select>
        </label>
        <label className="field-inline">{t('wi.seeds')}{' '}
          <input type="number" min={1} max={40} value={sementes} style={{ width: 56 }} onChange={(e) => setSementes(e.target.value)} />
        </label>
        {modo === 'duelo' && (
          <>
            <label className="field-inline">{t('wi.duelPlayer')}{' '}
              <select value={jogador} onChange={(e) => setJogador(e.target.value)}>
                {players.map((p) => <option key={p.jogador} value={p.jogador}>{p.campeao} · {p.jogador}</option>)}
              </select>
            </label>
            <label className="field-inline">{t('wi.minutes')}{' '}
              <input value={minutos} style={{ width: 90 }} onChange={(e) => setMinutos(e.target.value)} />
            </label>
          </>
        )}
      </div>
      <p className="muted small">{t(`wi.modeHelp.${modo}`)}</p>
      <table className="data rm-table small">
        <thead><tr><th>{t('wi.player')}</th><th>{t('wi.read')}</th><th>{t('wi.variant')}</th><th /></tr></thead>
        <tbody>
          {players.map((p) => {
            const gear = m.equipamento?.[p.jogador] ?? {};
            const c = changes[p.jogador] ?? {};
            const changed = Object.keys(c).length > 0;
            return [
              <tr key={p.jogador} className={p.jogador === m.meu ? 'rm-me' : ''}>
                <td><ChampionAvatar name={p.campeao} size={18} /> {p.campeao} <span className="muted">{p.jogador}</span></td>
                <td className="muted">{(gear.itens ?? []).join(', ')}</td>
                <td>{changed ? describe(c, builds, guides[p.campeao]) : <span className="muted">—</span>}</td>
                <td>
                  <button type="button" className="link" onClick={() => { setOpen(open === p.jogador ? null : p.jogador); loadGuides(p.campeao); }}>
                    {changed ? t('wi.edit') : t('wi.change')}
                  </button>
                  {changed && <button type="button" className="link" onClick={() => setChanges((all) => ({ ...all, [p.jogador]: undefined }))}>{t('wi.clear')}</button>}
                </td>
              </tr>,
              open === p.jogador && (
                <tr key={`${p.jogador}-edit`}>
                  <td colSpan={4}>
                    <VariantEditor gear={gear} c={c} cat={cat} set={(patch) => setChange(p.jogador, patch)}
                      builds={builds.filter((b) => b.unitCode && b.unitCode === codes[p.campeao])} guides={guides[p.campeao] ?? []} />
                  </td>
                </tr>
              ),
            ];
          })}
        </tbody>
      </table>
      <div className="row small">
        <button type="button" disabled={busy} onClick={doEstimate}>{t('wi.estimate')}</button>
        {estimate && (
          <>
            <span>{t('wi.estimated', { n: estimate.simulacoes, k: estimate.por_semente, s: estimate.segundos, each: num(estimate.segundos_por_simulacao, 1) })}</span>
            <button type="button" className="primary" disabled={busy || !!runningRow} onClick={doRun}>{t('wi.run')}</button>
          </>
        )}
        {error && <span className="error">{error}</span>}
      </div>

      <h4>{t('wi.list')}</h4>
      {list.length === 0 ? <p className="muted small">{t('wi.none')}</p> : (
        <table className="data rm-table small">
          <thead><tr><th>{t('wi.when')}</th><th>{t('wi.name')}</th><th>{t('wi.mode')}</th><th>{t('wi.state')}</th><th /></tr></thead>
          <tbody>
            {list.map((s) => (
              <tr key={s.id} className={shown?.id === s.id ? 'rm-me' : ''}>
                <td>{(s.criado_em ?? '').replace('T', ' ').slice(0, 16)}</td>
                <td>{s.nome ?? <span className="muted">{t('wi.unnamed')}</span>}</td>
                <td>{t(`wi.mode.${s.pedido?.modo ?? 'time'}`)} · {Object.keys(s.pedido?.variantes ?? {}).join(', ')}</td>
                <td>{t(`wi.state.${s.estado}`)} {s.estado !== 'pronta' && `${s.feitas}/${s.total}`}{s.erro && <span className="error"> {s.erro}</span>}</td>
                <td>
                  {s.estado === 'pronta' && <button type="button" className="link" onClick={() => show(s.id)}>{t('wi.open')}</button>}
                  {s.estado === 'rodando' && <button type="button" className="link" onClick={() => post(s.id, 'cancelar')}>{t('wi.cancel')}</button>}
                  {['interrompida', 'cancelada', 'erro'].includes(s.estado) && <button type="button" className="link" onClick={() => post(s.id, 'retomar')}>{t('wi.resume')}</button>}
                  <button type="button" className="link" onClick={() => loadRequest(s)}>{t('wi.reuse')}</button>
                  <button type="button" className="link" onClick={() => rename(s)}>{t('wi.keep')}</button>
                  <button type="button" className="link" onClick={() => remove(s.id)}>{t('wi.delete')}</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {shown?.resultado && <WhatIfResult s={shown} m={m} onAsPath={asPath} />}
    </div>
  );
}

/** One line of a variant, in words. */
function describe(c, builds, guides) {
  const parts = [];
  if (c.build) parts.push(`${t('wi.build')}: ${builds.find((b) => b.id === Number(c.build))?.name ?? `#${c.build}`}`);
  if (c.guia) parts.push(`${t('wi.guide')}: ${(guides ?? []).find((g) => g.id === Number(c.guia))?.name ?? `#${c.guia}`}`);
  if (c.itens) parts.push(`${t('wi.items')}: ${c.itens.join(', ')}`);
  if (c.ordem) parts.push(`${t('wi.order')}: ${c.ordem.join(' → ')}`);
  if (c.runas) parts.push(`${t('wi.runes')}: ${c.runas.join(', ')}`);
  if (c.feiticos) parts.push(`${t('wi.spells')}: ${c.feiticos.join(', ')}`);
  return parts.join(' · ');
}

/** A player's variant: its items, their order, runes and spells, or a saved build, or a guide. */
function VariantEditor({ gear, c, cat, set, builds, guides }) {
  const readItems = gear.itens ?? [];
  const items = c.itens ?? readItems;
  const order = c.ordem ?? items;
  const runes = c.runas ?? gear.runas ?? [];
  const spells = c.feiticos ?? gear.feiticos ?? [];
  const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
  const setItems = (next) => set({ itens: same(next, readItems) ? null : next, ordem: null });
  const move = (i, d) => {
    const j = i + d;
    if (j < 0 || j >= order.length) return;
    const next = [...order];
    [next[i], next[j]] = [next[j], next[i]];
    set({ ordem: next });
  };
  return (
    <div className="variant-editor small">
      <div className="row">
        <label className="field-inline">{t('wi.build')}{' '}
          <select value={c.build ?? ''} onChange={(e) => set({ build: e.target.value ? Number(e.target.value) : null, guia: null })}>
            <option value="">—</option>
            {builds.map((b) => <option key={b.id} value={b.id}>{b.name}</option>)}
          </select>
        </label>
        <label className="field-inline">{t('wi.guide')}{' '}
          <select value={c.guia ?? ''} onChange={(e) => set({ guia: e.target.value ? Number(e.target.value) : null, build: null })}>
            <option value="">—</option>
            {guides.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
          </select>
        </label>
        <span className="muted">{t('wi.buildHelp')}</span>
      </div>
      {!c.build && !c.guia && (
        <>
          <div className="row">
            <strong>{t('wi.items')}</strong>
            {Array.from({ length: 6 }, (_, i) => (
              <select key={i} value={items[i] ?? ''} onChange={(e) => {
                const next = [...items];
                next[i] = e.target.value;
                setItems(next.filter(Boolean));
              }}>
                <option value="">—</option>
                {(cat?.items ?? []).map((n) => <option key={n} value={n}>{n}</option>)}
              </select>
            ))}
          </div>
          <div className="row">
            <strong>{t('wi.order')}</strong>
            {order.map((n, i) => (
              <span key={`${n}-${i}`} className="wi-order">
                <button type="button" className="link" disabled={i === 0} onClick={() => move(i, -1)}>◀</button>
                {n}
                <button type="button" className="link" disabled={i === order.length - 1} onClick={() => move(i, 1)}>▶</button>
              </span>
            ))}
            {c.ordem && <button type="button" className="link" onClick={() => set({ ordem: null })}>{t('wi.clear')}</button>}
          </div>
        </>
      )}
      <div className="row">
        <strong>{t('wi.runes')}</strong>
        {Array.from({ length: 5 }, (_, i) => (
          <select key={i} value={runes[i] ?? ''} onChange={(e) => {
            const next = [...runes];
            next[i] = e.target.value || null;
            set({ runas: same(next, gear.runas) ? null : next });
          }}>
            <option value="">—</option>
            {(cat?.runas ?? []).map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        ))}
      </div>
      <div className="row">
        <strong>{t('wi.spells')}</strong>
        {[0, 1].map((i) => (
          <select key={i} value={spells[i] ?? ''} onChange={(e) => {
            const next = [...spells];
            next[i] = e.target.value;
            set({ feiticos: same(next, gear.feiticos) ? null : next });
          }}>
            <option value="">—</option>
            {(cat?.feiticos ?? []).map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        ))}
      </div>
    </div>
  );
}

/** A finished simulation: each variant against the real builds' simulation (Δ by seed), the real numbers alongside. */
function WhatIfResult({ s, m, onAsPath }) {
  const r = s.resultado;
  const [all, setAll] = useState(false);
  const scenarios = r.cenarios ?? [];
  const real = scenarios.find((x) => x.chave === 'real');
  const changed = Object.keys(r.mudancas ?? {});
  const keys = useMemo(() => {
    const ks = Object.keys(real?.medidas ?? {});
    return ks.filter((k) => all || k.startsWith('lado.') || changed.some((c) => k.startsWith(`${c}.`)) || (r.jogador && k.startsWith(`${r.jogador}.`)));
  }, [real, all, changed.join()]);
  const champ = (k) => (m.jogadores ?? []).find((p) => p.jogador === k.split('.')[0])?.campeao;
  const follows = r.acompanha ?? {};
  return (
    <div className="wi-result">
      <h4>{s.nome ?? t('wi.result')} <small className="muted">{t(`wi.mode.${r.modo}`)} · {t('wi.seedsN', { n: r.sementes })}</small></h4>
      <p className="warn small">{r.aviso}</p>
      {follows.fonte == null
        ? <p className="muted small">{t('wi.noCalibration')}</p>
        : <p className="muted small">{t('wi.calibration', { src: follows.fonte, when: (follows.criado_em ?? '').replace('T', ' ').slice(0, 16) })}</p>}
      <ul className="small">
        {Object.entries(r.mudancas ?? {}).map(([k, d]) => (
          <li key={k}><strong>{k}</strong> {champ(`${k}.`)}: {d.fonte ? `${d.fonte} · ` : ''}{(d.itens ?? []).join(', ')}
            {d.quando?.length ? <span className="muted"> ({t('wi.branch')}: {d.quando.join('; ')})</span> : d.fonte?.startsWith('guia') ? <span className="muted"> ({t('wi.core')})</span> : null}
            {d.runas && <span className="muted"> · {d.runas.join(', ')}</span>}
            {d.feiticos && <span className="muted"> · {d.feiticos.join(', ')}</span>}
            {d.ordem && !d.fonte && <button type="button" className="link" onClick={() => onAsPath(s.id, k)} title={t('wi.asPathHelp')}>{t('wi.asPath')}</button>}
          </li>
        ))}
      </ul>
      <label className="small"><input type="checkbox" checked={all} onChange={(e) => setAll(e.target.checked)} /> {t('wi.allPlayers')}</label>
      <div className="table-scroll">
        <table className="data rm-table small">
          <thead>
            <tr>
              <th>{t('wi.measure')}</th>
              <th>{t('wi.realSim')}</th>
              {scenarios.filter((x) => x.chave !== 'real').map((x) => <th key={x.chave}>{x.chave === 'juntos' ? t('wi.together') : t('wi.alone', { k: x.chave.slice(3) })} (Δ)</th>)}
              <th>{t('wi.realGame')}</th>
            </tr>
          </thead>
          <tbody>
            {keys.map((k) => {
              const cal = calibrated(k);
              const notFollowed = cal && follows.fonte != null && follows[cal] === false;
              return (
                <tr key={k}>
                  <td>{k.startsWith('lado.') ? t('wi.side') : `${champ(k) ?? ''} ${k.split('.')[0]}`} · {t(`wi.m.${k.split('.')[1]}`)}
                    {!cal && <span className="muted" title={t('wi.noCalHelp')}> ·</span>}</td>
                  <td>{fmt(k, real.medidas[k]?.media)} <span className="muted">{fmtIc(k, real.medidas[k])}</span></td>
                  {scenarios.filter((x) => x.chave !== 'real').map((x) => {
                    const d = x.delta?.[k];
                    const sure = d?.ic && (d.ic[0] > 0 || d.ic[1] < 0);
                    return (
                      <td key={x.chave} className={sure ? (d.media > 0 ? 'wi-up' : 'wi-down') : ''}>
                        {fmt(k, x.medidas[k]?.media)} <strong>({d?.media > 0 ? '+' : ''}{fmt(k, d?.media)})</strong>{' '}
                        <span className="muted">{fmtIc(k, d)}</span>
                        {notFollowed && <span className="warn" title={t('wi.notFollowedHelp')}> ⚠</span>}
                      </td>
                    );
                  })}
                  <td>{fmt(k, r.real?.[k])}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <p className="muted small">{t('wi.legend')}</p>
    </div>
  );
}
