import { useEffect, useState } from 'react';
import { ProfileText, Rating } from './ProfileTags.jsx';
import { api } from '../api.js';
import { currentLang, t } from '../i18n.js';
import { ChampionAvatar } from './ChampionAvatar.jsx';
import { enemyOf, teamKey } from '../liveGame.js';

const cache = new Map();
const dec = (v) => (v == null ? '—' : Number(v).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR', { maximumFractionDigits: 1 }));

/** The measure behind one sentence, one click away: its source, fights or pairs, mean and interval, EST or measured. */
function Measure({ m }) {
  return (
    <span className="htp-measure">
      <b>{t(`htp.src.${m.fonte}`)}</b>
      {m.lutas != null && <> · {t(m.fonte === 'receita' ? 'htp.pairs' : 'htp.fights', { n: m.lutas })}</>}
      {m.media != null && <> · {t('htp.mean')} {dec(m.fonte === 'perfil' ? 100 * m.media : m.media)}{m.fonte === 'perfil' ? '%' : ''}</>}
      {m.baixo != null && m.alto != null && <> · {t('htp.interval', { low: dec(m.baixo), high: dec(m.alto) })}</>}
      {m.grupo && <> · {m.grupo}</>}
      {' · '}{m.est ? <span className="htp-est">EST</span> : <span className="good">{t('htp.measured')}</span>}
    </span>
  );
}

/**
 * Rodada 28, part 5: "Como jogar", per phase (lane, mid, late). Every sentence is a seed template filled with measured
 * numbers; a click on it shows the measure. `style` (a style key) or `keystone` pick the style, else the likeliest
 * ("provável"); `opponent` adds its profile and the recipe's responses against it.
 */
// Rodada 34, part 3: the plans' names and descriptions, asked once (an exit's rules are read in words)
let plansPromise = null;
function usePlans() {
  const [plans, setPlans] = useState({});
  useEffect(() => {
    plansPromise ??= api.get('/api/estilos/planos').then((l) => Object.fromEntries(l.map((p) => [p.chave, p]))).catch(() => ({}));
    let live = true;
    plansPromise.then((p) => live && setPlans(p));
    return () => { live = false; };
  }, []);
  return plans;
}

/** Rodada 34, part 3: an exit's tactical rules, in order, each with its plan's description. */
function ExitRules({ rules }) {
  const plans = usePlans();
  const en = currentLang() === 'en';
  return (
    <div className="htp-phase htp-rules">
      <h5>{t('g34.rulesTitle')}</h5>
      <ul>
        {rules.map((r, i) => {
          const p = plans[r.plano];
          const when = [r.de_minuto != null ? t('g34.rule.from', { m: r.de_minuto }) : '', r.ate_minuto != null ? t('g34.rule.until', { m: r.ate_minuto }) : '']
            .filter(Boolean).join(' ');
          return (
            <li key={i} className="htp-s">
              <b>{p ? (en ? p.nome_en ?? p.nome : p.nome) : r.plano}</b>{when ? ` ${when}` : ''}: {p ? (en ? p.descricao_en ?? p.descricao : p.descricao) : ''}
              {r.nota ? <small className="muted"> — {r.nota}</small> : null}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

export default function HowToPlayCard({ champion: name, unitCode, style, keystone, opponent, title, rules }) {
  // a build knows its champion by its unit code: its name is asked once
  const [fromCode, setFromCode] = useState(null);
  useEffect(() => {
    if (name || !unitCode || unitCode === 'RAGDOLL') return;
    api.get(`/api/champions/${unitCode}`).then((c) => setFromCode(c?.nome ?? null)).catch(() => setFromCode(null));
  }, [name, unitCode]);
  const champion = name ?? fromCode;
  const [card, setCard] = useState(null);
  const [error, setError] = useState(null);
  const [open, setOpen] = useState(null);
  const key = `${champion}|${style ?? ''}|${keystone ?? ''}|${opponent ?? ''}`;
  useEffect(() => {
    if (!champion) return;
    setError(null);
    setOpen(null);
    if (cache.has(key)) {
      setCard(cache.get(key));
      return;
    }
    setCard(null);
    const q = new URLSearchParams({ campeao: champion });
    if (style) q.set('estilo', style);
    if (keystone) q.set('essencial', keystone);
    if (opponent) q.set('oponente', opponent);
    api.get(`/api/como-jogar?${q}`).then((c) => { cache.set(key, c); setCard(c); }).catch((e) => setError(e.message));
  }, [key]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!champion) return null;
  const en = currentLang() === 'en';
  return (
    <div className="htp-card">
      <div className="htp-head">
        <ChampionAvatar name={champion} size={24} />
        <strong>{title ?? t('htp.title')}</strong>
        {card && <span className="muted small">{card.styleKey ? `${card.styleKey.split('|')[0]} · ` : ''}{card.styleName ?? '—'}{card.probable ? ` (${t('htp.probable')})` : ''}</span>}
        {card?.opponent && <span className="small">{t('htp.vs')} <ChampionAvatar name={card.opponent} size={18} /> {card.opponent}</span>}
      </div>
      {rules?.length > 0 && <ExitRules rules={rules} />}
      {error && <p className="error small">{error}</p>}
      {!card && !error && <p className="muted small">{t('end.reading')}</p>}
      {card && (
        <div className="htp-phases">
          {card.phases.map((p) => (
            <div key={p.key} className="htp-phase">
              <h5>{en ? p.nameEn : p.name}</h5>
              <ul>
                {p.sentences.map((s, i) => {
                  const id = `${p.key}${i}`;
                  return (
                    <li key={id} className={`htp-s ${s.kind}`}>
                      <button type="button" className="link htp-text" aria-expanded={open === id} title={t('htp.clickMeasure')}
                        onClick={() => setOpen(open === id ? null : id)}>{en ? s.textEn : s.text}</button>
                      {open === id && <Measure m={s.measure} />}
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </div>
      )}
      {card?.probable && <p className="muted small">{t('htp.probableHelp')}</p>}
    </div>
  );
}

/** The champion page's cards: one per style the effectiveness found viable (part 3), the likeliest first. */
export function ViableStyles({ champion }) {
  const [styles, setStyles] = useState(null);
  const [all, setAll] = useState([]);
  const [error, setError] = useState(null);
  useEffect(() => {
    if (!champion) return;
    setStyles(null);
    setError(null);
    api.get(`/api/perfis-ameaca?campeao=${encodeURIComponent(champion)}`)
      .then((d) => { setAll(d.styles ?? []); setStyles((d.styles ?? []).filter((s) => s.rating?.viable)); })
      .catch((e) => setError(e.message));
  }, [champion]);
  if (!champion) return null;
  const en = currentLang() === 'en';
  return (
    <div className="htp-viable">
      <h4>{t('htp.viable')}</h4>
      <p className="muted small">{t('htp.viableHelp')}</p>
      {error && <p className="error small">{error}</p>}
      {all.some((s) => s.fights > 0) && (
        // Rodada 28, part 7: every style with its effectiveness, probability, highlight (trap / bet) and profile by phase
        <table className="compact htp-styles">
          <thead><tr><th>{t('threat.col.style')}</th><th>{t('threat.col.eff')}</th><th>{t('threat.col.prob')}</th><th>{t('threat.col.profile')}</th></tr></thead>
          <tbody>
            {all.map((s) => (
              <tr key={s.style.key} className={s.rating?.viable ? '' : 'muted'}>
                <td>{s.style.name}{s.style.lane ? <small className="muted"> · {s.style.lane}</small> : null}</td>
                <td className="num"><Rating r={s.rating} /></td>
                <td className="num">{s.rating ? `${Math.round(100 * s.rating.probability)}%` : '—'}</td>
                <td>
                  {s.phases.length === 0 ? <span className="muted">{t('threat.none')}</span> : s.phases.map((p) => (
                    <div key={p.phase} className="small"><b>{en ? p.nameEn : p.name}:</b> <ProfileText phase={p} /></div>
                  ))}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {styles && !styles.length && <p className="muted small">{t('htp.noneViable')}</p>}
      {(styles ?? []).map((s) => <HowToPlayCard key={s.style.key} champion={champion} style={s.style.key} />)}
    </div>
  );
}

/** Draft e partida: the selected ally against the enemy of its lane. */
export function LiveHowToPlay({ game, selected }) {
  const p = selected ? game?.[teamKey(selected.side)]?.players?.[selected.index] : null;
  const enemy = selected ? game?.[teamKey(enemyOf(selected.side))] : null;
  if (!p?.champion) return <p className="muted small">{t('htp.pickAlly')}</p>;
  const rival = (enemy?.players ?? []).find((x) => x.champion && x.lane && x.lane === p.lane)?.champion;
  return <HowToPlayCard champion={p.champion} keystone={p.runes?.keystone} opponent={rival} />;
}
