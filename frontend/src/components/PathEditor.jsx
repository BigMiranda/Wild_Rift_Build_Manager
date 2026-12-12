import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';
import ItemIcon from './ItemIcon.jsx';
import { ChampionAvatar } from './ChampionAvatar.jsx';

const ABILITIES = ['1', '2', '3', 'R'];

/**
 * Rodada 29, part 2: the path of one player's build, as the user tells it: the order of the items, the minute each
 * closed (optional), the components bought on the way (from the item's recipe, as the shop) and the ability order
 * (optional). It starts from the saved path, else the suggestion (the progression's order, the gold clock's minutes),
 * marked as an estimate until the user changes or confirms it. The server refuses a path that does not end in the build
 * read (or corrected) and says what differs: correcting the reading is the icons' own button, never this.
 */
export default function PathEditor({ matchId, k, champion, saved, cat, onSaved, onClose }) {
  const [path, setPath] = useState(null);
  const [recipes, setRecipes] = useState({});
  const [source, setSource] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [skills, setSkills] = useState('');
  useEffect(() => {
    setError(null);
    api.get(`/api/partidas-reais/${matchId}/caminho/${k}/sugestao`).then((s) => {
      setRecipes(s.receitas ?? {});
      setSource(s.fonte_ordem);
      const start = saved?.caminho ?? s.caminho;
      const est = start.estimado ?? {};
      setPath({
        ...start,
        itens: (start.itens ?? []).map((x) => ({ ...x, componentes: x.componentes ?? [], minutoEst: !saved && est.minutos !== false && x.minuto != null })),
        estimado: { ordem: !saved && est.ordem !== false, minutos: !saved && est.minutos !== false },
      });
      setSkills((start.habilidades ?? []).join(' '));
    }).catch((e) => setError(e.message));
  }, [matchId, k, saved]);
  if (error && !path) return <div className="error">{error}</div>;
  if (!path) return <p className="muted small">{t('end.reading')}</p>;

  const items = path.itens;
  const set = (patch) => setPath({ ...path, ...patch });
  const move = (i, d) => {
    const j = i + d;
    if (j < 0 || j >= items.length) return;
    const next = [...items];
    [next[i], next[j]] = [next[j], next[i]];
    set({ itens: next, estimado: { ...path.estimado, ordem: false } });
  };
  const setStep = (i, patch) => set({ itens: items.map((x, n) => (n === i ? { ...x, ...patch } : x)) });
  const save = async () => {
    setBusy(true);
    setError(null);
    try {
      const abilities = skills.trim() ? skills.trim().toUpperCase().split(/[\s,;]+/).filter((x) => ABILITIES.includes(x)) : null;
      const body = {
        itens: items.map((x) => ({ nome: x.nome, minuto: x.minuto === '' || x.minuto == null ? null : Number(x.minuto), componentes: x.componentes, ...(x.minutoEst ? { minuto_estimado: true } : {}) })),
        runas: path.runas,
        feiticos: path.feiticos,
        ...(abilities?.length ? { habilidades: abilities } : {}),
        estimado: { ordem: !!path.estimado?.ordem, minutos: items.some((x) => x.minutoEst) },
      };
      await api.put(`/api/partidas-reais/${matchId}/caminho/${k}`, body);
      onSaved?.();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  const remove = async () => {
    setBusy(true);
    try {
      await api.del(`/api/partidas-reais/${matchId}/caminho/${k}`);
      onSaved?.();
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="path-editor">
      <div className="row small">
        <strong><ChampionAvatar name={champion} size={20} /> {champion} · {k}</strong>
        <span className="muted">{saved ? t('path.savedAt', { when: (saved.atualizado_em ?? saved.criado_em ?? '').replace('T', ' ') }) : t(`path.from.${source ?? 'leitura'}`)}</span>
        {path.estimado?.ordem && <span className="est-mark" title={t('path.estHelp')}>{t('path.estOrder')}</span>}
        <button type="button" className="link" onClick={onClose}>{t('real.close')}</button>
      </div>
      <p className="muted small">{t('path.help')}</p>
      <ol className="path-steps">
        {items.map((x, i) => (
          <li key={`${x.nome}-${i}`}>
            <span className="path-order">
              <button type="button" className="link" disabled={i === 0} onClick={() => move(i, -1)} title={t('path.up')}>▲</button>
              <button type="button" className="link" disabled={i === items.length - 1} onClick={() => move(i, 1)} title={t('path.down')}>▼</button>
            </span>
            {(x.componentes ?? []).map((c, n) => (
              <button key={`${c}-${n}`} type="button" className="path-part" title={t('path.removePart', { c })}
                onClick={() => setStep(i, { componentes: x.componentes.filter((_, m) => m !== n) })}>
                <ItemIcon id={cat?.itemId?.[c]} size={20} />
              </button>
            ))}
            {(recipes[x.nome] ?? []).length > 0 && (
              <select value="" onChange={(e) => e.target.value && setStep(i, { componentes: [...(x.componentes ?? []), e.target.value] })} title={t('path.addPart')}>
                <option value="">{t('path.addPartShort')}</option>
                {recipes[x.nome].map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            )}
            <span className="path-arrow">→</span>
            <ItemIcon id={cat?.itemId?.[x.nome]} size={28} />
            <span className="path-name">{x.nome}</span>
            <label className="field-inline small">{t('path.minute')}{' '}
              <input type="number" min={0} step={0.5} style={{ width: 64 }} value={x.minuto ?? ''}
                onChange={(e) => setStep(i, { minuto: e.target.value === '' ? null : Number(e.target.value), minutoEst: false })} />
            </label>
            {x.minutoEst && <span className="est-mark" title={t('path.estHelp')}>EST</span>}
          </li>
        ))}
      </ol>
      <label className="field-inline small">{t('path.skills')}{' '}
        <input value={skills} placeholder="1 3 2 R 1 1 R …" onChange={(e) => setSkills(e.target.value)} style={{ width: 220 }} />
      </label>
      <div className="row small">
        <button type="button" className="primary" disabled={busy} onClick={save}>{t('path.save')}</button>
        {(path.estimado?.ordem || items.some((x) => x.minutoEst)) && (
          <button type="button" disabled={busy} onClick={() => setPath({ ...path, estimado: { ordem: false, minutos: false }, itens: items.map((x) => ({ ...x, minutoEst: false })) })}
            title={t('path.confirmHelp')}>{t('path.confirm')}</button>
        )}
        {saved && <button type="button" className="link" disabled={busy} onClick={remove}>{t('path.remove')}</button>}
      </div>
      {error && <div className="error small">{error}</div>}
    </div>
  );
}

/**
 * The paths of the ten players of a match: whether each one has a path given (and whether it still ends in the build
 * read), and the editor of one at a time.
 */
export function MatchPaths({ m, cat, onSaved }) {
  const [open, setOpen] = useState(null);
  const players = m.jogadores ?? [];
  return (
    <div className="match-paths">
      <h4>{t('path.title')} <small className="muted">{t('path.titleHelp')}</small></h4>
      <ul className="small path-list">
        {players.map((p) => {
          const row = m.caminhos?.[p.jogador];
          const fixed = Object.values(m.equipamento?.[p.jogador]?.corrigido ?? {}).some(Boolean);
          return (
            <li key={p.jogador} className={p.jogador === m.meu ? 'rm-me' : ''}>
              <ChampionAvatar name={p.campeao} size={18} /> {p.campeao ?? '?'} <span className="muted">{p.jogador}</span>{' '}
              <span className="muted">· {fixed ? t('path.readFixed') : t('path.readOnly')}</span>{' '}
              {row ? (
                <span className={row.termina_na_lida ? 'path-ok' : 'path-bad'} title={(row.diferencas ?? []).join('\n')}>
                  · {row.termina_na_lida ? t('path.given') : t('path.stale')}
                </span>
              ) : <span className="muted">· {t('path.none')}</span>}{' '}
              <button type="button" className="link" onClick={() => setOpen(open === p.jogador ? null : p.jogador)}>
                {row ? t('path.edit') : t('path.give')}
              </button>
              {open === p.jogador && (
                <PathEditor matchId={m.partida.id} k={p.jogador} champion={p.campeao} saved={row} cat={cat}
                  onSaved={() => { setOpen(null); onSaved?.(); }} onClose={() => setOpen(null)} />
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}
