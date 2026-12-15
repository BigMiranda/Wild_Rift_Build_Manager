import { useMemo, useState } from 'react';
import { t } from '../i18n.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { MEASURES, explainDuel, tone } from '../reportText.js';
import { ExplainCell, ItemChip, TermLink, useExplain } from './ReportExplain.jsx';
import { openMatch } from '../pages/RealMatches.jsx';

const MINE = ['campeao', 'classe', 'arquetipo', 'item'];
const THEIRS = ['campeao', 'classe', 'arquetipo'];
const COLS = ['troca', 'abates', 'ouro', 'vitoria'];

function Side({ kind, name, ids }) {
  if (kind === 'campeao') return <span className="nowrap"><ChampionAvatar name={name} size={18} /> {name}</span>;
  if (kind === 'item') return <span className="nowrap"><ItemChip name={name} size={28} /> <small>{name}</small></span>;
  return <TermLink kind={kind} name={name} />;
}

/**
 * Partidas › Relatórios, the lane duels: what one side brought (champion, class, build, item) against what its lane
 * opponent brought, on four measures from that side; the user's own duels or every player's. Each cell opens its
 * explanation; a column's header sorts by how far its cells are from even (z), strongest first.
 */
export default function LaneDuels({ data, itemIds }) {
  const [mine, setMine] = useState('campeao');
  const [theirs, setTheirs] = useState('campeao');
  const [who, setWho] = useState('voce');
  const [filter, setFilter] = useState('');
  const [sort, setSort] = useState(null);
  const [limit, setLimit] = useState(40);
  const explain = useExplain();
  const rows = useMemo(() => {
    const f = filter.trim().toLowerCase();
    const out = (data?.[who]?.[`${mine}|${theirs}`] ?? [])
      .filter((r) => !f || r.meu.toLowerCase().includes(f) || r.deles.toLowerCase().includes(f));
    if (!sort) return out;
    const z = (r) => {
      const e = r.medidas[sort]?.efeito;
      return e && e[1] > 0 ? (MEASURES.rota[sort].up ? 1 : -1) * e[0] / e[1] : -Infinity;
    };
    return [...out].sort((a, b) => z(b) - z(a));
  }, [data, who, mine, theirs, filter, sort]);
  if (!data) return null;

  return (
    <section className="panel">
      <h3>{t('rr.lane.title')}</h3>
      <p className="muted small">{t('rr.lane.help', { n: data.duelos, m: data.seus_duelos })}</p>
      <div className="row small" style={{ gap: 10, flexWrap: 'wrap' }}>
        <label>{t('rr.lane.mine')}{' '}
          <select value={mine} onChange={(e) => setMine(e.target.value)}>
            {MINE.map((k) => <option key={k} value={k}>{t(`rr.lane.kind.${k}`)}</option>)}
          </select>
        </label>
        <label>{t('rr.lane.theirs')}{' '}
          <select value={theirs} onChange={(e) => setTheirs(e.target.value)}>
            {THEIRS.map((k) => <option key={k} value={k}>{t(`rr.lane.kind.${k}`)}</option>)}
          </select>
        </label>
        {['voce', 'todos'].map((w) => (
          <label key={w}><input type="radio" checked={who === w} onChange={() => setWho(w)} /> {t(`rr.lane.who.${w}`)}</label>
        ))}
        <input type="search" value={filter} placeholder={t('rr.lane.filter')} onChange={(e) => setFilter(e.target.value)} />
        <span className="muted">{t('rr.lane.count', { n: rows.length })}</span>
      </div>
      {rows.length === 0 ? <p className="muted small">{t('rr.none')}</p> : (
        <div className="table-wrap"><table className="data ii-table">
          <thead>
            <tr>
              <th className="l">{t(`rr.lane.kind.${mine}`)}</th>
              <th className="l">{t('rr.lane.theirs')} ({t(`rr.lane.kind.${theirs}`)})</th>
              <th>{t('rr.n')}</th>
              {COLS.map((c) => (
                <th key={c} title={t(`rr.lane.colHelp.${c}`)} className="rt-click" onClick={() => setSort(sort === c ? null : c)}>
                  {t(`rr.lane.col.${c}`)}{sort === c ? ' ▾' : ''}
                </th>
              ))}
              <th className="l">{t('rr.matches')}</th>
            </tr>
          </thead>
          <tbody>
            {rows.slice(0, limit).map((r) => (
              <tr key={`${r.meu}|${r.deles}`}>
                <td className="l"><Side kind={mine} name={r.meu} ids={itemIds} /></td>
                <td className="l"><Side kind={theirs} name={r.deles} /></td>
                <td>{r.n}</td>
                {COLS.map((c) => {
                  const m = r.medidas[c];
                  if (!m) return <td key={c} className="muted">·</td>;
                  const v = m.efeito ? tone(m.efeito[0], m.efeito[1], MEASURES.rota[c].up) : null;
                  const title = m.sem ? t('rr.lane.withoutTitle', { v: MEASURES.rota[c].value(m.sem[0]), n: m.sem[1] }) : t(`rr.lane.colHelp.${c}`);
                  return (
                    <ExplainCell key={c} className={`ii-cell${v ? ` ${v}` : ''}`} title={title}
                      onExplain={() => explain(explainDuel({ mine, theirs, row: r, metric: c, who }))}>
                      {MEASURES.rota[c].value(m.valor[0])}
                    </ExplainCell>
                  );
                })}
                <td className="l small">
                  {r.partidas.slice(0, 5).map((id) => <button key={id} type="button" className="link" onClick={() => openMatch(id)}>#{id}</button>)}
                  {r.partidas.length > 5 && <span className="muted"> +{r.partidas.length - 5}</span>}
                </td>
              </tr>
            ))}
          </tbody>
        </table></div>
      )}
      {rows.length > limit && <button type="button" onClick={() => setLimit((n) => n + 40)}>{t('rr.more')}</button>}
      <p className="muted small">{t('rr.lane.legend')}</p>
    </section>
  );
}
