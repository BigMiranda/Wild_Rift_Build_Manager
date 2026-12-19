import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { groupCases, iconBox, KEYS, matchCases } from '../readingCheck.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import MarkedShot from './MarkedShot.jsx';
import { ChampionEditor, GearIcon, SlotEditor, loadCatalogs, slotsFor, when } from './RealMatchEditor.jsx';

const parse = (s) => {
  if (s && typeof s === 'object') return s;
  try {
    return JSON.parse(s ?? '{}');
  } catch {
    return {};
  }
};
/** The game's screen the reader read for one icon, the icon's box outlined on it and enlarged beside the reading. */
function IconShot({ m, c }) {
  const at = iconBox(c.kind, c.k, Math.max(0, c.slot));
  if (!at) return null;
  const caption = t('review.region', { slot: c.slot + 1, kind: t(`review.kind.${c.kind}`), read: c.read ?? '—' });
  return <MarkedShot src={`/api/partidas-importadas/${m.id}/print/${at.print}.webp`} boxes={[{ box: at.box, caption }]} />;
}

/** The fix of one case: the champion's options, or the slot's correction beside the game's own screen of that player. */
function CaseFix({ c, m, cat, onDone, onClose }) {
  const [error, setError] = useState(null);
  const players = Object.fromEntries((m.jogadores ?? []).map((p) => [`${p.lado}${p.n}`, p]));
  const p = players[c.k];
  const run = async (fn) => {
    setError(null);
    try {
      await fn();
      onDone();
    } catch (e) {
      setError(e.message);
    }
  };
  const pick = (campeao) => run(() => api.put(`/api/partidas-importadas/${m.id}/jogador/${c.k}`, { campeao }));
  const saveFix = (kind, names) => run(() => {
    const all = { ...(m.anotacao?.correcoes ?? {}) };
    all[c.k] = { ...(all[c.k] ?? {}), [kind]: names };
    return api.put(`/api/partidas-importadas/${m.id}/anotacao`, { correcoes: all });
  });
  const slots = c.kind !== 'campeao' ? slotsFor(parse(p?.medidas), m.anotacao?.correcoes?.[c.k]?.[c.kind], c.kind, cat) : null;
  return (
    <div className="review-fix">
      <div className="row small">
        <strong>{when(m.data_hora) ?? m.pasta}</strong>
        <span className="muted">{c.k}{p?.campeao ? ` · ${p.campeao}` : ''}</span>
        <span className="muted">{t(`review.reason.${c.kind === 'campeao' ? 'campeao' : 'icone'}.${c.reason}`)}</span>
        <button type="button" className="link" onClick={onClose}>✕</button>
      </div>
      {c.kind === 'campeao' ? (
        <>
          <ChampionEditor k={c.k} m={m} champ={p?.campeao} cat={cat} me={m.meu_indice ? `${m.meu_lado ?? 'a'}${m.meu_indice}` : null}
            onPick={pick} onMe={() => run(() => api.put(`/api/partidas-importadas/${m.id}/resumo`, { meu: c.k }))} onClose={onClose} />
          {p?.campeao && <button type="button" onClick={() => pick(p.campeao)}>{t('review.itIsRight', { name: p.campeao })}</button>}
        </>
      ) : (
        <div className="review-gear">
          <IconShot m={m} c={c} />
          <div>
            <SlotEditor key={`${c.partida}${c.k}${c.kind}${c.slot}`} kind={c.kind} slot={Math.max(0, c.slot)} slots={slots} cat={cat}
              fixed={!!m.anotacao?.correcoes?.[c.k]?.[c.kind]} onApply={(names) => saveFix(c.kind, names)}
              onReset={() => saveFix(c.kind, null)} onClose={onClose} />
            <button type="button" onClick={() => saveFix(c.kind, slots.map((s) => s.name ?? null))}>{t('review.readIsRight')}</button>
          </div>
        </div>
      )}
      {error && <div className="error">{error}</div>}
    </div>
  );
}

/**
 * The check of the real matches' readings (Partidas › Lista). A match whose ten champions the reader recognized is
 * already confirmed (backend ImportedMatchService.recognized); the panel shows only with a match waiting, and opens on
 * its champions not recognized: naming the last one confirms the match. The doubtful icons of those matches are one
 * click away, side by side by what was read. The button confirms the waiting matches that have the ten names.
 */
export default function ReadingReview({ rows, onChanged }) {
  const waiting = useMemo(() => (rows ?? []).filter((r) => (r.estado ?? 'confirmada') !== 'confirmada'), [rows]);
  const pending = useMemo(() => waiting.map((r) => r.id), [waiting]);
  const ready = useMemo(() => waiting.filter((r) => KEYS.every((k) => r.campeoes?.[k])).map((r) => r.id), [waiting]);
  const [matches, setMatches] = useState({});
  const [cat, setCat] = useState(null);
  const [open, setOpen] = useState(null);   // a case
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(null);
  const [error, setError] = useState(null);
  const [icons, setIcons] = useState(false);   // also the icons read with doubt
  useEffect(() => { loadCatalogs().then(setCat).catch(() => {}); }, []);
  const loadOne = (id) => api.get(`/api/partidas-importadas/${id}`).then((m) => setMatches((x) => ({ ...x, [id]: m })));
  useEffect(() => {
    pending.forEach((id) => { if (!matches[id]) loadOne(id).catch((e) => setError(e.message)); });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pending.join(',')]);
  const cases = useMemo(() => pending.flatMap((id) => (matches[id] ? matchCases(matches[id], cat) : [])), [pending, matches, cat]);
  const champions = useMemo(() => cases.filter((c) => c.kind === 'campeao'), [cases]);
  const doubts = cases.length - champions.length;
  const groups = useMemo(() => [...groupCases(champions), ...(icons ? groupCases(cases.filter((c) => c.kind !== 'campeao')) : [])],
    [cases, champions, icons]);
  if (!pending.length && !done) return null;

  const confirmAll = async () => {
    setBusy(true);
    setError(null);
    try {
      const r = await api.post('/api/partidas-importadas/confirmar-todas', { ids: ready });
      setDone(r);
      setOpen(null);
      onChanged?.();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const loaded = pending.filter((id) => matches[id]).length;
  const face = (c, i) => {
    const m = matches[c.partida];
    const on = open && open.partida === c.partida && open.k === c.k && open.kind === c.kind && open.slot === c.slot;
    return (
      <button key={i} type="button" className={`review-face${on ? ' on' : ''}`} onClick={() => setOpen(on ? null : c)}
        title={`${when(c.data_hora) ?? ''} · ${c.k}${c.campeao ? ` · ${c.campeao}` : ''}${c.distancia != null ? ` · ${t('review.distance', { d: c.distancia })}` : ''}`}>
        {c.kind === 'campeao'
          ? (m?.retratos?.[c.k] ? <img src={m.retratos[c.k]} alt="" width={44} height={44} loading="lazy" /> : <ChampionAvatar name={c.campeao} size={44} />)
          : <><ChampionAvatar name={c.campeao} size={26} /><small>{when(c.data_hora)?.slice(0, 5)}</small></>}
      </button>
    );
  };
  return (
    <section className="panel reading-review">
      <div className="row">
        <h4>{t('review.title')}</h4>
        <small className="muted">{t('review.count', { n: pending.length })}{loaded === pending.length && champions.length ? ` · ${t('review.cases', { n: champions.length })}` : ''}</small>
        {ready.length > 0 && <button type="button" className="primary" disabled={busy} onClick={confirmAll} title={t('review.confirmHelp')}>{t('review.confirm', { n: ready.length })}</button>}
        {doubts > 0 && <button type="button" className="link" onClick={() => setIcons(!icons)}>{icons ? t('review.hide') : t('review.show', { n: doubts })}</button>}
      </div>
      <p className="muted small">{t('review.help')}</p>
      {done && <p className="good small">{t('review.done', { n: done.confirmadas?.length ?? 0 })}{Object.keys(done.faltando ?? {}).length ? ` ${t('review.missing', { n: Object.keys(done.faltando).length })}` : ''}</p>}
      {error && <div className="error">{error}</div>}
      {loaded < pending.length && <p className="muted small">{t('review.loading', { n: loaded, total: pending.length })}</p>}
      {pending.length > 0 && loaded === pending.length && !champions.length && <p className="good small">{t('review.none')}</p>}
      {groups.length > 0 && (
        <div className="review-groups">
          {groups.map((g) => (
            <div key={g.key} className={`review-group ${g.kind}`}>
              <div className="review-group-head">
                {g.kind === 'campeao'
                  ? <>{g.name ? <ChampionAvatar name={g.name} size={22} /> : null} <strong>{g.name ?? t('review.noChampion')}</strong></>
                  : <><GearIcon kind={g.kind} name={g.cases[0].reason === 'conflito' ? g.cases[0].read.split(' + ')[0] : g.name} size={22} cat={cat} /> <strong>{g.name}</strong></>}
                <small className="muted"> ×{g.cases.length} · {t(`review.reason.${g.kind === 'campeao' ? 'campeao' : 'icone'}.${g.cases[0].reason}`)}</small>
              </div>
              <div className="review-faces">{g.cases.map(face)}</div>
            </div>
          ))}
        </div>
      )}
      {open && matches[open.partida] && (
        <CaseFix c={open} m={matches[open.partida]} cat={cat} onClose={() => setOpen(null)}
          onDone={() => { const id = open.partida; setOpen(null); loadOne(id).then(() => onChanged?.()).catch((e) => setError(e.message)); }} />
      )}
    </section>
  );
}
