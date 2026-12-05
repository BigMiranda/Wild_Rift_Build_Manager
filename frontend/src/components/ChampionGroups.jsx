import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { loadCatalogs, when } from './RealMatchEditor.jsx';

const SHOWN = 8;

/** One group of the same portrait: its faces, the suggestion, any champion, and the members to leave out. */
function Group({ g, cat, onConfirm }) {
  const [value, setValue] = useState(g.campeao ?? '');
  const [out, setOut] = useState(() => new Set());
  const [all, setAll] = useState(false);
  const [busy, setBusy] = useState(false);
  const ok = cat?.champions.includes(value);
  const members = g.membros.filter((x) => !out.has(`${x.partida}/${x.jogador}`));
  const confirm = async (c) => {
    setBusy(true);
    try {
      await onConfirm(c, members);
    } finally {
      setBusy(false);
    }
  };
  const flip = (x) => {
    const k = `${x.partida}/${x.jogador}`;
    const next = new Set(out);
    if (next.has(k)) next.delete(k); else next.add(k);
    setOut(next);
  };
  const faces = all ? g.membros : g.membros.slice(0, SHOWN);
  return (
    <div className={`champ-group${g.fonte === 'confirmado' ? ' known' : ''}`}>
      <div className="champ-group-faces">
        {faces.map((x) => {
          const k = `${x.partida}/${x.jogador}`;
          return (
            <button key={k} type="button" className={`champ-group-face${out.has(k) ? ' out' : ''}`} onClick={() => flip(x)}
              title={`${when(x.data_hora) ?? ''} · ${x.jogador}${x.campeao ? ` · ${x.campeao}` : ''} — ${t(out.has(k) ? 'real.grp.putBack' : 'real.grp.leaveOut')}`}>
              <img src={x.retrato} alt="" width={44} height={44} loading="lazy" />
            </button>
          );
        })}
        {g.membros.length > SHOWN && (
          <button type="button" className="link small" onClick={() => setAll(!all)}>
            {all ? t('real.grp.less') : t('real.grp.more', { n: g.membros.length - SHOWN })}
          </button>
        )}
      </div>
      <div className="champ-group-pick">
        <span className="champ-group-count">×{members.length}</span>
        {g.opcoes.map((o) => (
          <button key={o.campeao} type="button" className={`chip real-option ${value === o.campeao ? 'on' : ''}`}
            title={t('real.grp.dist', { d: o.distancia, src: t(`real.grp.src.${o.fonte}`) })} onClick={() => setValue(o.campeao)}>
            <ChampionAvatar name={o.campeao} size={20} /> {o.campeao}
            {o.fonte === 'confirmado' && o.distancia <= 0.3 && <small className="good"> ✓</small>}
          </button>
        ))}
      </div>
      <div className="champ-group-pick">
        <input list="real-champions" value={value} placeholder={t('end.confirm')} onChange={(e) => setValue(e.target.value)}
          onKeyDown={(e) => e.key === 'Enter' && ok && members.length && confirm(value)} />
        <button type="button" className="primary" disabled={!ok || busy || !members.length} onClick={() => confirm(value)}>
          {t('real.grp.confirm', { n: members.length })}
        </button>
      </div>
      {g.fonte && <small className="muted">{t(`real.grp.why.${g.fonte}`)}</small>}
    </div>
  );
}

/**
 * Rodada 24 (review): every player whose champion is not confirmed yet, in every imported match, in groups of the same
 * portrait (the same champion with the same skin): one confirmation names the whole group, in every match it is in,
 * and teaches the reader that skin. A face that does not belong is left out with a click.
 */
export default function ChampionGroups({ onChanged, onClose }) {
  const [data, setData] = useState(null);
  const [cat, setCat] = useState(null);
  const [error, setError] = useState(null);
  const [done, setDone] = useState(0);
  const [bulk, setBulk] = useState(false);
  const load = () => {
    setError(null);
    return api.get('/api/partidas-importadas/retratos/grupos').then(setData).catch((e) => setError(e.message));
  };
  useEffect(() => {
    load();
    loadCatalogs().then(setCat).catch(() => {});
  }, []);
  const send = (campeao, members) => api.post('/api/partidas-importadas/retratos/confirmar', {
    campeao, membros: members.map((x) => ({ partida: x.partida, jogador: x.jogador })),
  });
  const confirm = async (campeao, members, g) => {
    try {
      await send(campeao, members);
      setDone((n) => n + members.length);
      // the confirmed faces leave; the ones left out stay as a group of their own
      setData((d) => ({
        ...d,
        grupos: d.grupos.map((x) => (x === g ? { ...x, membros: x.membros.filter((y) => !members.includes(y)), campeao: null, fonte: null } : x))
          .filter((x) => x.membros.length),
      }));
      onChanged?.();
    } catch (e) {
      setError(e.message);
    }
  };
  const known = (data?.grupos ?? []).filter((g) => g.fonte === 'confirmado');
  const confirmKnown = async () => {
    setBulk(true);
    try {
      for (const g of known) {
        await send(g.campeao, g.membros);
        setDone((n) => n + g.membros.length);
      }
      onChanged?.();
      await load();
    } catch (e) {
      setError(e.message);
    } finally {
      setBulk(false);
    }
  };
  const left = (data?.grupos ?? []).reduce((n, g) => n + g.membros.length, 0);
  return (
    <div className="champ-groups">
      <div className="row">
        <h4>{t('real.grp.title')}</h4>
        <small className="muted">{data ? t('real.grp.count', { n: left, g: data.grupos.length, c: data.confirmados }) : t('real.grp.loading')}</small>
        {done > 0 && <small className="good">{t('real.grp.done', { n: done })}</small>}
        {known.length > 0 && (
          <button type="button" disabled={bulk} title={t('real.grp.knownHelp')} onClick={confirmKnown}>
            {t('real.grp.known', { g: known.length, n: known.reduce((n, g) => n + g.membros.length, 0) })}
          </button>
        )}
        <button type="button" className="link" onClick={load}>{t('real.grp.reload')}</button>
        <button type="button" className="link" onClick={onClose}>{t('real.close')}</button>
      </div>
      <p className="muted small">{t('real.grp.help')}</p>
      {error && <div className="error">{error}</div>}
      <datalist id="real-champions">{(cat?.champions ?? []).map((c) => <option key={c} value={c} />)}</datalist>
      {data && data.grupos.length === 0 && <p className="good small">{t('real.grp.none')}</p>}
      <div className="champ-group-grid">
        {(data?.grupos ?? []).map((g) => (
          <Group key={`${g.membros[0].partida}/${g.membros[0].jogador}/${g.membros.length}`} g={g} cat={cat} onConfirm={(c, members) => confirm(c, members, g)} />
        ))}
      </div>
    </div>
  );
}
