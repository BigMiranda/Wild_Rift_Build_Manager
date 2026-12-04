import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { OutOfNormal } from './WinFactorsPanel.jsx';

export const KEYS = ['a1', 'a2', 'a3', 'a4', 'a5', 'i1', 'i2', 'i3', 'i4', 'i5'];
const SCALE5 = [1, 2, 3, 4, 5];
const IMPACT = [-2, -1, 0, 1, 2];
const KINDS = ['habilidade', 'item', 'runa', 'feitico'];
const PHASES = ['rota', 'objetivo', 'luta'];
const BUILD_CASES = ['vendeu_tudo', 'trocou', 'alternava'];
/** '2026-11-30T23:51' -> '30/11/2026 23:51'. */
export const when = (d) => (d ? `${d.slice(8, 10)}/${d.slice(5, 7)}/${d.slice(0, 4)} ${d.slice(11, 16)}` : null);

// the catalogs the form picks from, loaded once per page
let catalogs = null;
function loadCatalogs() {
  if (!catalogs) {
    catalogs = Promise.all([api.get('/api/champions'), api.get('/api/items'), api.get('/api/runes')]).then(([champs, items, runes]) => ({
      champions: champs.map((c) => c.nome).sort(),
      abilities: Object.fromEntries(champs.map((c) => [c.nome, c.habilidades ?? []])),
      items: [...new Set(items.map((i) => i.name))].sort(),
      runes: [...new Set([...(runes.keystones ?? []), ...(runes.runes ?? [])].map((r) => r.name))].sort(),
      spells: (runes.spells ?? []).map((s) => s.name).sort(),
    })).catch((e) => { catalogs = null; throw e; });
  }
  return catalogs;
}

/** "a1 · Ornn" */
const who = (k, champs) => `${k}${champs[k] ? ` · ${champs[k]}` : ''}`;

/**
 * Rodada 24, part 1: the user's form of a real match: the lane opponent, the lane phase, each champion's impact in the
 * team fights, the key moments (who used what, on whom, what it prevented) and the builds hidden or swapped.
 */
function MatchForm({ id, form, champs, cat, onSaved }) {
  const [f, setF] = useState(form ?? {});
  const [saved, setSaved] = useState(true);
  const [error, setError] = useState(null);
  useEffect(() => { setF(form ?? {}); setSaved(true); }, [id, form]);
  const set = (patch) => { setF({ ...f, ...patch }); setSaved(false); };
  const moments = f.momentos ?? [];
  const setMoment = (i, patch) => set({ momentos: moments.map((m, k) => (k === i ? { ...m, ...patch } : m)) });
  const builds = f.builds ?? {};
  const setBuild = (k, patch) => {
    const next = { ...builds, [k]: { ...(builds[k] ?? {}), ...patch } };
    if (!next[k].caso) delete next[k];
    set({ builds: next });
  };
  const namesOf = (m) => {
    if (m.tipo === 'habilidade') return cat?.abilities[champs[m.quem]] ?? [];
    if (m.tipo === 'item') return cat?.items ?? [];
    if (m.tipo === 'runa') return cat?.runes ?? [];
    if (m.tipo === 'feitico') return cat?.spells ?? [];
    return [];
  };
  const save = async () => {
    try {
      setError(null);
      await api.put(`/api/partidas-importadas/${id}/anotacao`, f);
      setSaved(true);
      onSaved?.();
    } catch (e) {
      setError(e.message);
    }
  };
  const opp = f.oponente_rota ?? {};
  const lane = f.fase_rotas ?? {};
  return (
    <div className="real-form">
      <h4>{t('real.form')}</h4>
      <div className="row small">
        <label className="field">{t('real.laneOpp')}
          <select value={opp.jogador ?? ''} onChange={(e) => set({ oponente_rota: { ...opp, jogador: e.target.value || null } })}>
            <option value="">—</option>
            {KEYS.filter((k) => k[0] === 'i').map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
          </select>
        </label>
        <label className="field">{t('real.skill')}
          <select value={opp.habilidade ?? ''} onChange={(e) => set({ oponente_rota: { ...opp, habilidade: e.target.value ? Number(e.target.value) : null } })}>
            <option value="">—</option>{SCALE5.map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        </label>
        <label className="field">{t('real.laneHard')}
          <select value={lane.dificuldade ?? ''} onChange={(e) => set({ fase_rotas: { ...lane, dificuldade: e.target.value ? Number(e.target.value) : null } })}>
            <option value="">—</option>{SCALE5.map((n) => <option key={n} value={n}>{n}</option>)}
          </select>
        </label>
        <label className="field grow">{t('real.laneNote')}
          <input value={lane.nota ?? ''} onChange={(e) => set({ fase_rotas: { ...lane, nota: e.target.value } })} />
        </label>
      </div>

      <h5>{t('real.impact')} <small className="muted">{t('real.impactHelp')}</small></h5>
      <div className="real-impact small">
        {KEYS.map((k) => (
          <label key={k} className="field">{who(k, champs)}
            <select value={f.impacto?.[k] ?? ''} onChange={(e) => set({ impacto: { ...(f.impacto ?? {}), [k]: e.target.value === '' ? undefined : Number(e.target.value) } })}>
              <option value="">—</option>{IMPACT.map((n) => <option key={n} value={n}>{n > 0 ? `+${n}` : n}</option>)}
            </select>
          </label>
        ))}
      </div>

      <h5>{t('real.moments')} <small className="muted">{t('real.momentsHelp')}</small></h5>
      {moments.map((m, i) => {
        const list = `real-names-${id}-${i}`;
        return (
          <div key={i} className="row small real-moment">
            <select value={m.quem ?? ''} onChange={(e) => setMoment(i, { quem: e.target.value || null })} aria-label={t('real.who')}>
              <option value="">{t('real.who')}</option>{KEYS.map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
            </select>
            <select value={m.tipo ?? ''} onChange={(e) => setMoment(i, { tipo: e.target.value || null, nome: '' })} aria-label={t('real.kind')}>
              <option value="">{t('real.kind')}</option>{KINDS.map((k) => <option key={k} value={k}>{t(`real.kind.${k}`)}</option>)}
            </select>
            <datalist id={list}>{namesOf(m).map((n) => <option key={n} value={n} />)}</datalist>
            <input list={list} value={m.nome ?? ''} placeholder={t('real.what')} onChange={(e) => setMoment(i, { nome: e.target.value })} />
            <select multiple value={m.alvos ?? []} title={t('real.targets')} className="real-targets"
              onChange={(e) => setMoment(i, { alvos: [...e.target.selectedOptions].map((o) => o.value) })}>
              {KEYS.map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
            </select>
            <input value={m.impediu ?? ''} placeholder={t('real.prevented')} onChange={(e) => setMoment(i, { impediu: e.target.value })} />
            <select value={m.fase ?? ''} onChange={(e) => setMoment(i, { fase: e.target.value || null })} aria-label={t('real.phase')}>
              <option value="">{t('real.phase')}</option>{PHASES.map((k) => <option key={k} value={k}>{t(`real.phase.${k}`)}</option>)}
            </select>
            <input value={m.nota ?? ''} placeholder={t('real.note')} onChange={(e) => setMoment(i, { nota: e.target.value })} />
            <button type="button" className="link" onClick={() => set({ momentos: moments.filter((_, k) => k !== i) })}>✕</button>
          </div>
        );
      })}
      <button type="button" onClick={() => set({ momentos: [...moments, { fase: 'luta' }] })}>+ {t('real.addMoment')}</button>

      <h5>{t('real.builds')} <small className="muted">{t('real.buildsHelp')}</small></h5>
      <datalist id={`real-items-${id}`}>{(cat?.items ?? []).map((n) => <option key={n} value={n} />)}</datalist>
      {KEYS.filter((k) => builds[k]).map((k) => {
        const b = builds[k];
        return (
          <div key={k} className="row small real-build">
            <span className="real-build-who">{who(k, champs)}</span>
            <select value={b.caso ?? ''} onChange={(e) => setBuild(k, { caso: e.target.value || null })}>
              <option value="">{t('real.build.none')}</option>
              {BUILD_CASES.map((c) => <option key={c} value={c}>{t(`real.build.${c}`)}</option>)}
            </select>
            <input list={`real-items-${id}`} className="grow" value={(b.itens ?? []).join(', ')} placeholder={t('real.build.items')}
              title={t('real.build.itemsHelp')}
              onChange={(e) => setBuild(k, { itens: e.target.value.split(',').map((x) => x.trim()).filter((x, i, a) => x || i === a.length - 1) })} />
            {b.caso === 'alternava' && (
              <>
                <input list={`real-items-${id}`} value={b.entrava ?? ''} placeholder={t('real.build.in')} onChange={(e) => setBuild(k, { entrava: e.target.value })} />
                <input list={`real-items-${id}`} value={b.no_lugar_de ?? ''} placeholder={t('real.build.instead')} onChange={(e) => setBuild(k, { no_lugar_de: e.target.value })} />
              </>
            )}
          </div>
        );
      })}
      <select value="" onChange={(e) => e.target.value && setBuild(e.target.value, { caso: 'trocou' })} aria-label={t('real.build.add')}>
        <option value="">+ {t('real.build.add')}</option>
        {KEYS.filter((k) => !builds[k]).map((k) => <option key={k} value={k}>{who(k, champs)}</option>)}
      </select>
      <div className="row">
        <button className="primary" disabled={saved} onClick={save}>{t('real.saveForm')}</button>
        {!saved && <small className="muted">{t('end.unsaved2')}</small>}
        {error && <span className="error">{error}</span>}
      </div>
    </div>
  );
}

/**
 * Rodada 24, part 1: an imported match opened: the ten portraits (cropped from the Dados view) beside the champion
 * fields, pre-filled with the reader's suggestions (the closest confirmed portrait or the default icon) and their
 * options; the result and the user read from the scoreboard; the patch from the calendar. Saving confirms it (the
 * filled champions become references for the next matches); the user's form below.
 */
export default function RealMatchEditor({ id, onClose, onSaved, games = [] }) {
  const [m, setM] = useState(null);
  const [champs, setChamps] = useState({});
  const [result, setResult] = useState('');
  const [me, setMe] = useState('a1');
  const [patch, setPatch] = useState('');
  const [patchTouched, setPatchTouched] = useState(false);
  const [note, setNote] = useState('');
  const [cat, setCat] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  const load = async () => {
    const x = await api.get(`/api/partidas-importadas/${id}`);
    setM(x);
    setChamps(Object.fromEntries(x.jogadores.map((p) => [`${p.lado}${p.n}`, p.campeao ?? ''])));
    setResult(x.resultado ?? '');
    setMe(x.meu_indice ? `${x.meu_lado ?? 'a'}${x.meu_indice}` : '');
    setPatch(x.patch ?? '');
    setPatchTouched(false);
    setNote(x.nota ?? '');
  };
  useEffect(() => {
    setError(null);
    load().catch((e) => setError(e.message));
    loadCatalogs().then(setCat).catch(() => {});
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);

  const [geral, gear] = useMemo(() => {
    const out = {};
    const eq = {};
    for (const p of m?.jogadores ?? []) {
      try {
        const x = JSON.parse(p.medidas ?? '{}');
        out[`${p.lado}${p.n}`] = x.geral ?? {};
        eq[`${p.lado}${p.n}`] = x.equipamento ?? null;
      } catch { out[`${p.lado}${p.n}`] = {}; }
    }
    return [out, eq];
  }, [m]);
  if (error) return <div className="error">{error}</div>;
  if (!m) return <p className="muted">{t('end.reading')}</p>;
  const cols = Object.keys(geral.a1 ?? {});
  const filled = KEYS.filter((k) => champs[k]?.trim()).length;

  const save = async () => {
    setBusy(true);
    setError(null);
    try {
      await api.post('/api/partidas-importadas', {
        pasta: m.pasta, campeoes: champs, resultado: result || null, meuLado: me ? me[0] : 'a', meuIndice: me ? Number(me.slice(1)) : null,
        nota: note || null, patch: patchTouched || m.patch_manual ? (patch || null) : null, confirmar: true,
      });
      await load();
      onSaved?.();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const link = async (value) => {
    await api.put(`/api/partidas-importadas/${id}/vinculo`, { liveGameId: value ? Number(value) : null });
    await load();
    onSaved?.();
  };

  return (
    <div className="real-match">
      <div className="row">
        <strong>{when(m.data_hora) ?? m.pasta}</strong>
        <span className="muted small">{m.tipo ?? ''}{m.patch ? ` · ${m.patch}` : ''}</span>
        <span className={`real-state ${m.estado}`}>{t(`real.state.${m.estado ?? 'confirmada'}`)}</span>
        <button className="link" onClick={onClose}>{t('real.close')}</button>
      </div>
      <datalist id="real-champions">{(cat?.champions ?? []).map((c) => <option key={c} value={c} />)}</datalist>
      <div className="real-scroll">
      <table className="data small real-players">
        <thead><tr><th>#</th><th /><th className="l">{t('end.champion')}</th><th className="l">{t('real.options')}</th>{cols.map((c) => <th key={c} className="real-col" title={c}>{c}</th>)}<th className="l">{t('real.loadout')}</th></tr></thead>
        <tbody>
          {KEYS.map((k) => {
            const sug = m.sugestoes?.[k];
            return (
              <tr key={k} className={k === me ? 'active' : ''}>
                <td><label className="inline"><input type="radio" name={`me-${id}`} checked={k === me} onChange={() => setMe(k)} title={t('end.me')} disabled={k[0] !== 'a'} />{k}</label></td>
                <td>{m.retratos?.[k] ? <img className="real-portrait" src={m.retratos[k]} alt={k} width={44} height={44} /> : null}</td>
                <td className="l">
                  <input list="real-champions" value={champs[k] ?? ''} placeholder={t('end.confirm')}
                    className={sug?.campeao && champs[k] === sug.campeao && m.estado !== 'confirmada' ? 'suggested' : ''}
                    onChange={(e) => setChamps({ ...champs, [k]: e.target.value })} />
                </td>
                <td className="l">
                  {(sug?.opcoes ?? []).map((o) => (
                    <button key={o.campeao} type="button" className={`chip ${champs[k] === o.campeao ? 'on' : ''}`}
                      title={t('real.distance', { d: o.distancia, src: t(`real.src.${o.fonte}`) })}
                      onClick={() => setChamps({ ...champs, [k]: o.campeao })}>{o.campeao} <small>{o.distancia}</small></button>
                  ))}
                </td>
                {cols.map((c) => <td key={c}>{geral[k]?.[c]?.valor != null ? Number(geral[k][c].valor).toLocaleString('pt-BR') : '—'}{geral[k]?.[c]?.pct != null ? ` · ${geral[k][c].pct}%` : ''}</td>)}
                <td className="l real-gear">{gear[k] ? (
                  <>
                    <div>{(gear[k].itens ?? []).map((i) => i.nome).join(', ') || '—'}</div>
                    <div className="muted">{(gear[k].runas ?? []).map((r) => r?.nome ?? '?').join(', ')}{gear[k].feiticos ? ` · ${gear[k].feiticos.map((f) => f?.nome ?? '?').join(', ')}` : ''}</div>
                  </>
                ) : <span className="muted">—</span>}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
      </div>
      <div className="row small">
        <select value={result} onChange={(e) => setResult(e.target.value)} aria-label={t('end.result')}>
          <option value="">{t('end.result')}</option><option value="vitoria">{t('end.win')}</option><option value="derrota">{t('end.loss')}</option>
        </select>
        <label className="field">{t('real.patch')}
          <select value={patch} onChange={(e) => { setPatch(e.target.value); setPatchTouched(true); }}>
            <option value="">—</option>
            {(m.patches ?? []).map((p) => <option key={p} value={p}>{p}{p === m.patch_calendario ? ` (${t('real.byDate')})` : ''}</option>)}
          </select>
        </label>
        <label className="field">{t('real.followed')}
          <select value={m.live_game_id ?? ''} onChange={(e) => link(e.target.value)}>
            <option value="">{t('real.noFollowed')}</option>
            {games.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}
          </select>
        </label>
        <input value={note} placeholder={t('real.note')} onChange={(e) => setNote(e.target.value)} />
        <button className="primary" disabled={busy} onClick={save}>{t('real.confirm', { n: filled })}</button>
      </div>
      <p className="muted small">{t('real.confirmHelp')}</p>
      <OutOfNormal id={id} />
      {error && <div className="error">{error}</div>}
      <MatchForm id={id} form={m.anotacao} champs={champs} cat={cat} onSaved={onSaved} />
    </div>
  );
}
