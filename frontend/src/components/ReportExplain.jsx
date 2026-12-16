import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { api } from '../api.js';
import { statLabel, t } from '../i18n.js';
import { statValue } from '../format.js';
import { navigateFrom } from '../router.js';
import { describeStats } from '../shopModel.js';
import { MEASURES, certainty, explainItemHist } from '../reportText.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { countedText } from './MatchBoard.jsx';
import { useDrawer } from './Drawer.jsx';
import ItemIcon from './ItemIcon.jsx';
import { loadCatalogs, when } from './RealMatchEditor.jsx';
import RichText from './RichText.jsx';
import { StatIcon, statColor } from './StatIcon.jsx';

/**
 * What the report's explanations need besides their own row: the whole report (the matches' lines, the glossary, the
 * items' history) and which matches it read (account, all). The drawer is rendered outside the report's tree, so
 * whatever opens in it carries this context along (`withReport`).
 */
export const ReportContext = createContext({ report: null, account: null, all: false });
const useReport = () => useContext(ReportContext);

function withReport(ctx, node) {
  return <ReportContext.Provider value={ctx}>{node}</ReportContext.Provider>;
}

/** The app's catalogs (items by name, runes, spells), loaded once per page. */
export function useCatalogs() {
  const [cat, setCat] = useState(null);
  useEffect(() => {
    let on = true;
    loadCatalogs().then((c) => on && setCat(c)).catch(() => {});
    return () => { on = false; };
  }, []);
  return cat;
}

/** An item by its picture: a click opens its sheet (over the drawer's content, with "← voltar"). */
export function ItemChip({ name, size = 28, label = false, count }) {
  const cat = useCatalogs();
  const ctx = useReport();
  const { push } = useDrawer();
  if (!name) return <span className="item-icon empty" style={{ width: size, height: size }} aria-hidden="true" />;
  const open = (e) => {
    e.stopPropagation();
    push({ title: name, render: () => withReport(ctx, <ItemSheet name={name} />) });
  };
  return (
    <button type="button" className="rt-item" title={t('rt.item.open', { x: name })} aria-label={name} onClick={open}>
      <ItemIcon id={cat?.itemId?.[name]} size={size} />
      {label && <span className="rt-item-name">{name}</span>}
      {count != null && <small className="rt-item-count">×{count}</small>}
    </button>
  );
}

/** The links to the matches behind a number: date, the user's champion and result; "← voltar" comes back here. */
export function MatchLinks({ ids, max = 12, compact = false }) {
  const { report } = useReport();
  const { close } = useDrawer();
  const [shown, setShown] = useState(max);
  if (!ids?.length) return null;
  const go = (id) => {
    close();
    navigateFrom(`/partidas/${id}`, undefined, t('rr.title'));
  };
  if (compact) {
    const x = report?.partidas_info?.[ids[0]] ?? {};
    return <button type="button" className="link small" onClick={() => go(ids[0])}>#{ids[0]} · {when(x.data_hora) ?? '—'}</button>;
  }
  return (
    <div className="rt-matches">
      <strong>{t('rt.matches', { n: ids.length })}</strong>
      <ul>
        {ids.slice(0, shown).map((id) => {
          const x = report?.partidas_info?.[id] ?? {};
          return (
            <li key={id}>
              <button type="button" className="link" onClick={() => go(id)}>
                #{id} · {t('rt.matchLabel', {
                  when: when(x.data_hora) ?? '—', champ: x.campeao ?? '—', res: x.venceu == null ? '—' : t(x.venceu ? 'rt.win' : 'rt.loss'),
                })}
              </button>
            </li>
          );
        })}
      </ul>
      {ids.length > shown && <button type="button" className="link small" onClick={() => setShown((s) => s + 24)}>{t('rb.more', { n: ids.length - shown })}</button>}
    </div>
  );
}

function ChampList({ list }) {
  if (!list?.length) return <p className="muted small">{t('rt.term.none')}</p>;
  return (
    <p className="rt-champs">
      {list.map(([name, n]) => <span key={name} className="nowrap"><ChampionAvatar name={name} size={20} /> {name} <small className="muted">×{n}</small></span>)}
    </p>
  );
}

/** A class or build archetype named by the report, explained: what it means and what of these matches falls in it. */
export function Term({ kind, name, open = false }) {
  const { report } = useReport();
  const g = report?.builds?.glossario;
  const own = kind === 'classe' ? g?.classes?.[name] : g?.arquetipos?.[name];
  const defKey = kind === 'classe' ? `rt.term.cls.${name}` : `rt.term.arq.${name}`;
  return (
    <details className="rt-term" open={open}>
      <summary>{t(`rt.term.title.${kind}`, { x: name })}</summary>
      <p className="small muted">{t(kind === 'classe' ? 'rt.term.classIntro' : 'rt.term.archIntro')}</p>
      {t(defKey) !== defKey && <p className="small">{t(defKey)}</p>}
      <h5>{t(kind === 'classe' ? 'rt.term.champsClass' : 'rt.term.champsArch')}</h5>
      <ChampList list={own?.campeoes} />
      {kind === 'arquetipo' && own && (
        <>
          <h5>{t('rt.term.itemsArch')}</h5>
          <p className="rt-icons">{own.itens.map(([it, n]) => <ItemChip key={it} name={it} count={n} />)}</p>
          <h5>{t('rt.term.coresArch')}</h5>
          <ul className="rt-cores">
            {own.nucleos.map((c, i) => (
              <li key={i}><ItemChip name={c.nucleo[0]} /> → <ItemChip name={c.nucleo[1] || null} /> <small className="muted">×{c.n}</small></li>
            ))}
          </ul>
        </>
      )}
    </details>
  );
}

/** A class or archetype name that opens its explanation (Term) in the drawer. */
export function TermLink({ kind, name }) {
  const { open } = useDrawer();
  const ctx = useReport();
  if (!name) return null;
  return (
    <button type="button" className="link" onClick={(e) => {
      e.stopPropagation();
      open({ title: t(`rt.term.title.${kind}`, { x: name }), render: () => withReport(ctx, <div className="rt-explain"><Term kind={kind} name={name} open /></div>) });
    }}>{name}</button>
  );
}

/** One explanation of reportText.js: its items by picture, labelled paragraphs, the words it uses, its matches. */
export function Explanation({ e }) {
  return (
    <div className="rt-explain">
      {e.items?.length > 0 && <p className="rt-icons">{e.items.map((it) => <ItemChip key={it} name={it} size={36} label />)}</p>}
      {e.lines.map((l, i) => (
        <p key={i}><strong>{l.label}.</strong> {l.text}</p>
      ))}
      {(e.terms ?? []).map((x) => <Term key={`${x.kind}|${x.name}`} kind={x.kind} name={x.name} />)}
      <MatchLinks ids={e.matches} />
    </div>
  );
}

/** Opens an explanation ({title, lines, items?, terms?, matches?}) in the side drawer; a cell's click calls it. */
export function useExplain() {
  const { open } = useDrawer();
  const ctx = useReport();
  return useCallback((e) => {
    if (e) open({ title: e.title, render: () => withReport(ctx, <Explanation e={e} />) });
  }, [open, ctx]);
}

/** Opens any content of the report in the drawer, with the report's context. */
export function useReportDrawer() {
  const { open } = useDrawer();
  const ctx = useReport();
  return useCallback((title, node) => open({ title, render: () => withReport(ctx, node) }), [open, ctx]);
}

/** The same, over what the drawer shows (an explanation opened from an item's sheet). */
function usePushExplain() {
  const { push } = useDrawer();
  const ctx = useReport();
  return useCallback((e) => {
    if (e) push({ title: e.title, render: () => withReport(ctx, <Explanation e={e} />) });
  }, [push, ctx]);
}

/** A clickable table cell: Enter or a click opens its explanation. */
export function ExplainCell({ className = '', title, onExplain, children, colSpan }) {
  return (
    <td className={`rt-click ${className}`} title={title} colSpan={colSpan} tabIndex={0} onClick={onExplain}
      onKeyDown={(ev) => { if (ev.key === 'Enter') onExplain(); }}>
      {children}
    </td>
  );
}

const n0 = (v) => (v == null ? '—' : Math.round(v).toLocaleString('pt-BR'));
// the item's reading over a report's matches, per account and item
const sheetCache = new Map();

/**
 * An item's sheet in the report: the shop's description, then over the report's matches the mean gold of its stats
 * against its price (what the passive must be worth for the item to pay), what the stats did (EST), the holders
 * against the same class without it (the history) and who held it, each with its match.
 */
/** A mean ± its standard error, as the game would write it ("%" kept, seconds as minutes:seconds). */
function countedMean(ms, unit) {
  if (!ms) return '—';
  const f = (v) => (unit === 'segundos' ? `${Math.floor(v / 60)}:${String(Math.round(v % 60)).padStart(2, '0')}`
    : `${Number(v).toLocaleString('pt-BR', { maximumFractionDigits: 1 })}${unit === '%' ? '%' : ''}`);
  return `${f(ms[0])} ± ${f(ms[1])}`;
}

export function ItemSheet({ name }) {
  const cat = useCatalogs();
  const { report, account, all } = useReport();
  const explain = usePushExplain();
  const key = `${all}|${account ?? ''}|${name}`;
  const [data, setData] = useState(() => sheetCache.get(key) ?? null);
  const [error, setError] = useState(null);
  useEffect(() => {
    if (sheetCache.has(key)) {
      setData(sheetCache.get(key));
      return;
    }
    setData(null);
    setError(null);
    const acc = account ? `&conta=${encodeURIComponent(account)}` : '';
    api.get(`/api/partidas-reais/relatorios/item?nome=${encodeURIComponent(name)}&todas=${all}${acc}`)
      .then((d) => { sheetCache.set(key, d); setData(d); }).catch((e) => setError(e.message));
  }, [key]);
  const it = cat?.byName?.[name];
  const { flat } = describeStats(it ?? { stats: [] });
  const hist = (report?.impacto_itens?.itens ?? []).find((x) => x.item === name);
  const gold = data?.ouro_status?.[0];
  // the number over the item's icon (health gained...) first, then the Item tab's numbers
  const countedRows = [...(data?.icone ? [{ ...data.icone, i: 'icone', rotulo: data.icone.rotulo ?? t('gm.iconCount') }] : []), ...(data?.contou ?? [])];
  const cost = data?.custo ?? it?.cost;
  return (
    <div className="rt-explain rt-sheet">
      <header className="row" style={{ gap: 10, alignItems: 'center' }}>
        <ItemIcon id={it?.id ?? data?.id} size={56} />
        <div>
          <strong>{name}</strong>
          {cost != null && <div className="gold">{t('rt.item.cost', { n: n0(cost) })}</div>}
        </div>
      </header>
      {it && (
        <div className="detail-block">
          <ul className="stat-list">
            {flat.map((s, i) => <li key={i} style={{ color: statColor(s.type) }}><StatIcon stat={s.type} />+{statValue(s.type, s.value)} {statLabel(s.type)}</li>)}
          </ul>
          {(it.passives ?? []).map((p, i) => <p className="passive" key={i}>{p.name && <span className="passive-name">{p.name}: </span>}<RichText text={p.text} /></p>)}
        </div>
      )}
      <h4>{t('rt.item.inMatches')}</h4>
      {!data && !error && <p className="muted small">{t('rt.item.loading')}</p>}
      {error && <p className="error small">{error}</p>}
      {data && data.n === 0 && <p className="muted small">{t('rt.item.noData')}</p>}
      {data && data.n > 0 && (
        <>
          {gold != null && cost > 0 && (
            <>
              <p>{t('rt.item.gold', { gold: n0(gold), eff: n0(data.eficiencia_ouro?.[0]), cost: n0(cost), n: data.n })}</p>
              <p>{gold < cost ? t('rt.item.passiveNeed', { gap: n0(cost - gold) }) : t('rt.item.passiveFree')}</p>
            </>
          )}
          <h5 title={t('ic.countedHelp')}>{t('ic.counted')}</h5>
          {countedRows.length ? (
            <>
              <table className="small rt-counted">
                <thead><tr><th /><th>{t('ic.perMatch')}</th><th>{t('ic.perMin')}</th><th>{t('ic.perGold')}</th></tr></thead>
                <tbody>
                  {countedRows.map((c) => (
                    <tr key={c.i}>
                      <td title={c.i === 'icone' ? t('gm.iconCountHelp') : undefined}>{c.rotulo ?? `#${c.i + 1}`} <small className="muted">({t('ic.counts', { n: c.n })})</small></td>
                      <td>{countedMean(c.media, c.unidade)}</td>
                      <td>{c.por_minuto ? countedMean(c.por_minuto) : '—'}</td>
                      <td>{c.por_mil_ouro ? countedMean(c.por_mil_ouro) : '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {data.estimado_mesmas && <p className="muted small">{t('ic.countedVsEst', { v: `${n0(data.estimado_mesmas[0])} ± ${n0(data.estimado_mesmas[1])}` })}</p>}
            </>
          ) : <p className="muted small">{t('ic.noCounted')}</p>}
          {Object.keys(data.estimativas ?? {}).length > 0 && (
            <>
              <h5>{t('rt.item.est')}</h5>
              <ul className="small">
                {Object.entries(data.estimativas).map(([k, v]) => <li key={k}>{t(`gm.est.${k}`, { n: n0(v[0]) })} <small className="muted">({v[2]})</small></li>)}
              </ul>
              {data.dano_por_mil && <p className="small">{t('rt.item.perThousand', { n: n0(data.dano_por_mil[0]) })}</p>}
              <p className="muted small">{t('rt.item.estHelp')}</p>
            </>
          )}
        </>
      )}
      {hist && (
        <>
          <h5>{t('rt.item.history')}</h5>
          <ul className="small">
            {Object.entries(hist.metricas ?? {}).filter(([, m]) => m.geral?.efeito).map(([metric, m]) => {
              const [e, se] = m.geral.efeito;
              return (
                <li key={metric}>
                  <button type="button" className="link" onClick={() => explain(explainItemHist({ item: name, metric, cell: m.geral }))}>
                    {t(`rt.find.metric.${metric}`)}: {MEASURES.hist[metric].effect(e)} ({t(`rt.cert.short.${certainty(e, se, m.geral.n).level}`)}, {m.geral.n})
                  </button>
                </li>
              );
            })}
          </ul>
        </>
      )}
      {data?.jogos?.length > 0 && (
        <>
          <h5>{t('rt.item.holders')}</h5>
          <ul className="small">
            {data.jogos.slice(0, 12).map((g) => (
              <li key={`${g.partida}|${g.jogador}`}>
                <ChampionAvatar name={g.campeao} size={18} /> {t('rt.item.holderLine', { champ: g.campeao, eff: g.eficiencia_ouro ?? '—', dmg: n0(g.dano_estimado) })}
                {g.icone != null && <small className="muted"> · {data.icone?.rotulo ?? t('gm.iconCount')}: {n0(g.icone)}</small>}
                {g.contou && <small className="muted"> · {t('ic.counted').toLowerCase()}: {countedText(g.contou, data.contou_rotulos)}</small>}
              </li>
            ))}
          </ul>
          <MatchLinks ids={[...new Set(data.jogos.map((g) => g.partida))]} />
        </>
      )}
    </div>
  );
}
