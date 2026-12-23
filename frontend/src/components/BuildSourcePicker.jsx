import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import ChampionPicker, { ChampionAvatar, loadChampions } from './ChampionPicker.jsx';
import ItemIcon from './ItemIcon.jsx';

const when = (s) => (s ? s.replace(/^(\d{4})-(\d\d)-(\d\d)T(\d\d:\d\d).*/, '$3/$2 $4') : '');

/**
 * The Arena's "Build de…": a champion's builds the app already knows, none saved: a real match's player (as "abrir em…"
 * gives it), the newest Discovery's kits and the natural progression's likeliest builds (GET /api/arena/fontes-build).
 * Picking one hands the build to the slot (its `build`, never stored with the scenario).
 */
export default function BuildSourcePicker({ champion, onPick, onClose }) {
  const [units, setUnits] = useState([]);
  const [code, setCode] = useState(null);
  const [data, setData] = useState(null);
  const [busy, setBusy] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    loadChampions().then((cs) => {
      const us = cs.map((c) => ({ code: c.code, name: c.nome })).sort((a, b) => a.name.localeCompare(b.name));
      setUnits(us);
      const start = us.find((u) => u.name === champion || u.code === champion) ?? us.find((u) => u.name === 'Ornn') ?? us[0];
      setCode(start?.code ?? null);
    }).catch(() => setUnits([]));
  }, [champion]);
  const name = useMemo(() => units.find((u) => u.code === code)?.name, [units, code]);

  useEffect(() => {
    if (!name) return;
    setData(null);
    setError(null);
    api.get(`/api/arena/fontes-build?campeao=${encodeURIComponent(name)}`).then(setData).catch((e) => setError(e.message));
  }, [name]);

  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);

  const pick = async (key, query) => {
    setBusy(key);
    setError(null);
    try {
      const b = await api.get(`/api/arena/fontes-build/build?campeao=${encodeURIComponent(name)}&${query}`);
      onPick(b);
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(null);
    }
  };

  const items = (ids) => <span className="build-src-items">{(ids ?? []).map((id, i) => <ItemIcon key={`${id}-${i}`} id={id} size={24} />)}</span>;

  return (
    <div className="prep-overlay build-src" role="dialog" aria-label={t('bsrc.title')}>
      <div className="prep-overlay-head">
        <button className="prep-back" onClick={onClose} aria-label={t('prep.back')}>
          <span aria-hidden="true">‹</span> {t('bsrc.title')}
        </button>
        {units.length > 0 && code && <ChampionPicker units={units} value={code} onChange={setCode} />}
        <small className="muted">{t('bsrc.note')}</small>
      </div>
      {error && <p className="error">{error}</p>}
      {!data && !error && <p className="muted">{t('bsrc.loading')}</p>}
      {data && (
        <div className="build-src-cols">
          <section>
            <h4>{t('bsrc.matches')} <small className="muted">{data.partidas.length || ''}</small></h4>
            {!data.partidas.length && <p className="muted small">{t('bsrc.noMatches', { name })}</p>}
            <ul className="build-src-list">
              {data.partidas.map((m) => {
                const key = `p${m.partida}${m.jogador}`;
                return (
                  <li key={key}>
                    <button disabled={busy != null} onClick={() => pick(key, `fonte=partida&partida=${m.partida}&jogador=${m.jogador}`)}>
                      <ChampionAvatar name={name} size={22} />
                      <span>{t('bsrc.match', { id: m.partida, when: when(m.data) })}</span>
                      {m.resultado && <span className={m.resultado === 'vitoria' ? 'good' : 'bad'}>{t(`bsrc.result.${m.resultado}`)}</span>}
                      <small className="muted">{m.voce ? t('bsrc.you') : m.colega ? t('col.follower') : m.jogador}{m.conta ? ` · ${m.conta}` : ''}</small>
                      {busy === key && <small className="muted">…</small>}
                    </button>
                  </li>
                );
              })}
            </ul>
          </section>
          <section>
            <h4>{t('bsrc.discovery')}</h4>
            {!data.descoberta.length && <p className="muted small">{t('bsrc.noDiscovery', { name })}</p>}
            <ul className="build-src-list">
              {data.descoberta.map((k) => (
                <li key={k.id}>
                  <button disabled={busy != null} onClick={() => pick(k.id, `fonte=descoberta&id=${encodeURIComponent(k.id)}`)} title={k.itens.join(' › ')}>
                    <span className="build-src-label">{k.rotulo}</span>
                    {items(k.ids)}
                    <small className="muted">{[k.nota != null ? t('bsrc.score', { n: k.nota }) : null, k.runa].filter(Boolean).join(' · ')}</small>
                    {busy === k.id && <small className="muted">…</small>}
                  </button>
                </li>
              ))}
            </ul>
          </section>
          <section>
            <h4>{t('bsrc.progression')}</h4>
            {!data.progressao.length && <p className="muted small">{t('bsrc.noProgression', { name })}</p>}
            <ul className="build-src-list">
              {data.progressao.map((k) => (
                <li key={k.id}>
                  <button disabled={busy != null} onClick={() => pick(`g${k.id}`, `fonte=progressao&id=${k.id}`)} title={k.itens.join(' › ')}>
                    <span className="build-src-label">{k.rotulo}</span>
                    {items(k.ids)}
                    {busy === `g${k.id}` && <small className="muted">…</small>}
                  </button>
                </li>
              ))}
            </ul>
          </section>
        </div>
      )}
    </div>
  );
}
