import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import { groupCases, iconBox, matchCases } from '../readingCheck.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { ChampionEditor, GearIcon, SlotEditor, loadCatalogs, slotsFor, when } from './RealMatchEditor.jsx';

const parse = (s) => {
  if (s && typeof s === 'object') return s;
  try {
    return JSON.parse(s ?? '{}');
  } catch {
    return {};
  }
};
const ZOOM = 120;   // the enlarged crop's height, px

/**
 * The game's screen the reader read for one icon, with the icon's box outlined on it, and that box enlarged beside the
 * reading: what exactly is being classified.
 */
function IconShot({ m, c }) {
  const at = iconBox(c.kind, c.k, Math.max(0, c.slot));
  if (!at) return null;
  const src = `/api/partidas-importadas/${m.id}/print/${at.print}.webp`;
  const { x, y, w, h } = at.box;
  // a margin around the box, so the icon's edge shows
  const pad = 0.6;
  const z = { x: x - w * pad, y: y - h * pad, w: w * (1 + 2 * pad), h: h * (1 + 2 * pad) };
  const zw = (ZOOM * z.w * 2756) / (z.h * 1268);
  const pct = (v) => `${(v * 100).toFixed(3)}%`;
  return (
    <div className="review-shot">
      <div className="review-print-wrap">
        <img className="review-print" src={src} alt="" loading="lazy" />
        <span className="review-box" style={{ left: pct(x), top: pct(y), width: pct(w), height: pct(h) }} />
      </div>
      <div className="review-zoom-row">
        <span className="review-zoom" style={{ width: zw, height: ZOOM, backgroundImage: `url(${src})`,
          backgroundSize: `${zw / z.w}px ${ZOOM / z.h}px`, backgroundPosition: `${(-z.x * zw) / z.w}px ${(-z.y * ZOOM) / z.h}px` }}>
          <span className="review-box" style={{ left: pct(pad / (1 + 2 * pad)), top: pct(pad / (1 + 2 * pad)), width: pct(1 / (1 + 2 * pad)), height: pct(1 / (1 + 2 * pad)) }} />
        </span>
        <small className="muted">{t('review.region', { slot: c.slot + 1, kind: t(`review.kind.${c.kind}`), read: c.read ?? '—' })}</small>
      </div>
    </div>
  );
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
 * The general confirmation of the real matches' readings (Partidas › Lista): no match asks for its own; one button
 * confirms every match waiting, as read and with the fixes made. Before it, only the cases that do not fit are shown,
 * side by side with the others read the same way (the unsure portraits of one champion together, the doubtful icons of
 * one item together), each a click away from its fix against the game's own screen of that player.
 */
export default function ReadingReview({ rows, onChanged }) {
  const pending = useMemo(() => (rows ?? []).filter((r) => (r.estado ?? 'confirmada') !== 'confirmada').map((r) => r.id), [rows]);
  const [matches, setMatches] = useState({});
  const [cat, setCat] = useState(null);
  const [open, setOpen] = useState(null);   // a case
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(null);
  const [error, setError] = useState(null);
  const [show, setShow] = useState(false);
  useEffect(() => { loadCatalogs().then(setCat).catch(() => {}); }, []);
  const loadOne = (id) => api.get(`/api/partidas-importadas/${id}`).then((m) => setMatches((x) => ({ ...x, [id]: m })));
  useEffect(() => {
    if (!show) return;
    pending.forEach((id) => { if (!matches[id]) loadOne(id).catch((e) => setError(e.message)); });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [show, pending.join(',')]);
  const cases = useMemo(() => pending.flatMap((id) => (matches[id] ? matchCases(matches[id], cat) : [])), [pending, matches, cat]);
  const groups = useMemo(() => groupCases(cases), [cases]);
  if (!pending.length && !done) return null;

  const confirmAll = async () => {
    setBusy(true);
    setError(null);
    try {
      const r = await api.post('/api/partidas-importadas/confirmar-todas', { ids: pending });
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
        <small className="muted">{t('review.count', { n: pending.length })}{show && loaded === pending.length ? ` · ${t('review.cases', { n: cases.length })}` : ''}</small>
        {pending.length > 0 && <button type="button" className="primary" disabled={busy} onClick={confirmAll} title={t('review.confirmHelp')}>{t('review.confirm', { n: pending.length })}</button>}
        {pending.length > 0 && <button type="button" className="link" onClick={() => setShow(!show)}>{show ? t('review.hide') : t('review.show')}</button>}
      </div>
      <p className="muted small">{t('review.help')}</p>
      {done && <p className="good small">{t('review.done', { n: done.confirmadas?.length ?? 0 })}{Object.keys(done.faltando ?? {}).length ? ` ${t('review.missing', { n: Object.keys(done.faltando).length })}` : ''}</p>}
      {error && <div className="error">{error}</div>}
      {show && loaded < pending.length && <p className="muted small">{t('review.loading', { n: loaded, total: pending.length })}</p>}
      {show && loaded === pending.length && !groups.length && <p className="good small">{t('review.none')}</p>}
      {show && (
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
      {show && open && matches[open.partida] && (
        <CaseFix c={open} m={matches[open.partida]} cat={cat} onClose={() => setOpen(null)}
          onDone={() => { const id = open.partida; setOpen(null); loadOne(id).then(() => onChanged?.()).catch((e) => setError(e.message)); }} />
      )}
    </section>
  );
}
