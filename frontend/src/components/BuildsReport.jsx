import { useMemo, useState } from 'react';
import { t } from '../i18n.js';
import { explainBuild } from '../reportText.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { GearIcon } from './RealMatchEditor.jsx';
import { Explanation, ItemChip, MatchLinks, useCatalogs, useReportDrawer } from './ReportExplain.jsx';

const pct = (x) => (x == null || Number.isNaN(x) ? '—' : `${Math.round(100 * x)}%`);
const sign = (x, d = 1) => (x == null ? '—' : `${x > 0 ? '+' : ''}${x.toFixed(d)}`);

/** A rune page as icons: the keystone bigger, then the primary runes and the secondary one; the trees by name. */
function Runes({ page, cat, size = 22 }) {
  if (!page?.runas?.length) return <span className="muted">—</span>;
  const [key, ...rest] = page.runas;
  return (
    <span className="rb-runes" title={[page.arvore, page.arvore_secundaria].filter(Boolean).join(' + ')}>
      <span title={key ?? ''}><GearIcon kind="runas" name={key} size={size + 8} cat={cat} /></span>
      {rest.map((r, i) => <span key={i} title={r ?? ''}><GearIcon kind="runas" name={r} size={size} cat={cat} /></span>)}
    </span>
  );
}

function Spells({ list, cat, size = 22 }) {
  if (!list?.length) return <span className="muted">—</span>;
  return <span className="rb-spells">{list.map((s, i) => <span key={i} title={s ?? ''}><GearIcon kind="feiticos" name={s} size={size} cat={cat} /></span>)}</span>;
}

/** The whole build of each match of a row: the six items in order, runes, spells, the lane numbers, the match. */
function Games({ row, cat }) {
  return (
    <div className="rb-games">
      <h4>{t('rb.games')}</h4>
      <ul>
        {row.jogos.map((g) => (
          <li key={`${g.partida}|${g.jogador}`} className={g.venceu ? 'rb-win' : 'rb-loss'}>
            <div className="row" style={{ gap: 6, alignItems: 'center', flexWrap: 'wrap' }}>
              <ChampionAvatar name={g.campeao} size={26} />
              <strong>{g.campeao}</strong>
              <small className="muted">{t(g.venceu ? 'rt.win' : 'rt.loss')}{g.voce ? ` · ${t('rt.youObj')}` : ''}</small>
            </div>
            <div className="row" style={{ gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
              <span className="rt-icons">{g.itens.map((it, i) => <ItemChip key={i} name={it} size={30} />)}</span>
              <Runes page={g} cat={cat} size={18} />
              <Spells list={g.feiticos} cat={cat} size={20} />
              {g.rota?.troca != null && <small className="muted">{t('rb.col.trade')} {pct(g.rota.troca)} · {t('rb.col.kills')} {sign(g.rota.abates, 0)} · {t('rb.col.gold')} {sign(g.rota.ouro, 0)}</small>}
            </div>
            <MatchLinks ids={[g.partida]} compact />
          </li>
        ))}
      </ul>
    </div>
  );
}

/**
 * Partidas › Relatórios, the builds as played: the core (the first two items), boots, the most common 3rd and 4th
 * items, runes and spells, by champion or by core, the user's own or every player's; a row opens what it says and the
 * whole build of each of its matches.
 */
export default function BuildsReport({ data }) {
  const [who, setWho] = useState('voce');
  const [group, setGroup] = useState('campeao');
  const [filter, setFilter] = useState('');
  const [limit, setLimit] = useState(30);
  const cat = useCatalogs();
  const openIn = useReportDrawer();
  const rows = useMemo(() => {
    const f = filter.trim().toLowerCase();
    return (data?.[who]?.[group] ?? []).filter((r) => !f || [r.campeao, ...(r.campeoes ?? []).map((c) => c[0]), ...(r.nucleo ?? []), r.bota]
      .some((x) => x && x.toLowerCase().includes(f)));
  }, [data, who, group, filter]);
  if (!data) return null;
  const show = (r) => {
    const e = explainBuild(r, who);
    openIn(e.title, <><Explanation e={{ ...e, matches: [] }} /><Games row={r} cat={cat} /></>);
  };
  return (
    <section className="panel">
      <h3>{t('rb.title')}</h3>
      <p className="muted small">{t('rb.help')}</p>
      <div className="row small" style={{ gap: 12, flexWrap: 'wrap' }}>
        {['voce', 'todos'].map((w) => (
          <label key={w}><input type="radio" checked={who === w} onChange={() => setWho(w)} /> {t(`rb.scope.${w}`, { n: w === 'voce' ? data.seus : data.jogadores })}</label>
        ))}
        <span className="muted">|</span>
        {['campeao', 'nucleo'].map((g) => (
          <label key={g}><input type="radio" checked={group === g} onChange={() => setGroup(g)} /> {t(`rb.group.${g}`)}</label>
        ))}
        <input type="search" value={filter} placeholder={t('rb.filter')} onChange={(e) => setFilter(e.target.value)} />
      </div>
      {rows.length === 0 ? <p className="muted small">{t('rb.none', { n: who === 'voce' ? 1 : data.minimo })}</p> : (
        <div className="table-wrap"><table className="data rb-table">
          <thead>
            <tr>
              <th className="l">{t('rb.col.champ')}</th><th className="l">{t('rb.col.core')}</th><th>{t('rb.col.boots')}</th>
              <th className="l">{t('rb.col.next')}</th><th className="l">{t('rb.col.runes')}</th><th>{t('rb.col.spells')}</th>
              <th>{t('rb.col.n')}</th><th>{t('rb.col.win')}</th>
              <th title={t('rb.colHelp.trade')}>{t('rb.col.trade')}</th><th title={t('rb.colHelp.kills')}>{t('rb.col.kills')}</th>
              <th title={t('rb.colHelp.gold')}>{t('rb.col.gold')}</th>
            </tr>
          </thead>
          <tbody>
            {rows.slice(0, limit).map((r, i) => (
              <tr key={i} className="rt-click" tabIndex={0} onClick={() => show(r)} onKeyDown={(e) => { if (e.key === 'Enter') show(r); }} title={t('rr.clickHint')}>
                <td className="l">
                  {r.campeao ? <span className="nowrap"><ChampionAvatar name={r.campeao} size={26} /> {r.campeao}</span>
                    : <span className="rb-champs">{r.campeoes.slice(0, 4).map(([c, n]) => <span key={c} title={`${c} ×${n}`}><ChampionAvatar name={c} size={22} /></span>)}</span>}
                </td>
                <td className="l nowrap"><ItemChip name={r.nucleo[0]} size={34} /> <span className="muted">→</span> <ItemChip name={r.nucleo[1]} size={34} /></td>
                <td><ItemChip name={r.bota} size={28} /></td>
                <td className="l nowrap">{r.terceiro_quarto.map(([it, n]) => <ItemChip key={it} name={it} size={24} count={n} />)}</td>
                <td className="l nowrap"><Runes page={r.paginas[0]} cat={cat} /> {r.paginas[0] && r.paginas[0].n < r.n && <small className="muted">×{r.paginas[0].n}</small>}</td>
                <td className="nowrap"><Spells list={r.feiticos[0]?.feiticos} cat={cat} /></td>
                <td>{r.n}</td>
                <td>{pct(r.vitoria[0])}</td>
                <td>{r.rota.troca ? pct(r.rota.troca[0]) : '—'}</td>
                <td>{r.rota.abates ? sign(r.rota.abates[0]) : '—'}</td>
                <td>{r.rota.ouro ? sign(r.rota.ouro[0], 0) : '—'}</td>
              </tr>
            ))}
          </tbody>
        </table></div>
      )}
      {rows.length > limit && <button type="button" onClick={() => setLimit((x) => x + 30)}>{t('rb.more', { n: rows.length - limit })}</button>}
    </section>
  );
}
