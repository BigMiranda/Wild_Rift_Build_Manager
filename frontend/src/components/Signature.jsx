import { useState } from 'react';
import { api } from '../api.js';
import { damageCut, n0 } from '../format.js';
import { currentLang, t } from '../i18n.js';
import { MINUTES, SURVIVAL, TYPES, answers, bestDefense, closes, damagePhrases, measuredAt, order, parts, pressure, standing, survivalPhrases, typed, withBuild } from '../signature.js';
import { useEnemies, useIndex, useLoaded } from '../campeoes.js';
import ItemIcon from './ItemIcon.jsx';

const kept = new Map();

const read = (s) => ({ ...s, minutos: Object.fromEntries(Object.entries(s.minutos).map(([m, x]) => [m, typed(x, s.real)])) });

/** A champion's signature, with the damage type of the real matches (null = not measured: the screens leave it out). */
function loadSignature(code) {
  if (!kept.has(code)) kept.set(code, api.get(`/api/assinaturas/${code}`).then(read).catch(() => { kept.delete(code); return null; }));
  return kept.get(code);
}
const useSignatures = (codes) => useLoaded(() => Promise.all(codes.map(loadSignature)), codes.length ? codes.join(',') : null).value;

/** Shares that add up to 100: one bar, with the name and the number of each part under it. */
function ShareBar({ shares, keys, label }) {
  const list = parts(shares, keys);
  const says = list.map((p) => `${t(`sig.part.${p.key}`)} ${p.pct}%`).join(', ');
  return (
    <figure className="sig-share">
      <div className="sig-bar" role="img" aria-label={`${label}: ${says}`}>
        {list.filter((p) => p.pct > 0).map((p) => <span key={p.key} className={`sig-${p.key}`} style={{ flexGrow: p.pct }} title={`${t(`sig.part.${p.key}`)}: ${p.pct}%`} />)}
      </div>
      <figcaption>
        {list.filter((p) => p.pct > 0).map((p) => <span key={p.key}><i className={`sig-${p.key}`} aria-hidden="true" />{t(`sig.part.${p.key}`)} <strong>{p.pct}%</strong></span>)}
      </figcaption>
    </figure>
  );
}

const sentence = (list) => {
  const s = list.map((p) => t(`sig.say.${p.k}`, { pct: p.pct })).join('; ');
  return `${s.charAt(0).toUpperCase()}${s.slice(1)}.`;
};

function Order({ side, title, help, minute, ids, itemsById, readItem }) {
  const items = order(side, ids, itemsById);
  if (items.length < 2) return null;
  return (
    <>
      <h4>{t(title)}</h4>
      <ol className="sig-order">
        {items.map((i) => <li key={i.id}><button type="button" onClick={() => readItem(i.id)}><ItemIcon id={i.id} size={32} /><span>{i.name}</span></button></li>)}
      </ol>
      <p className="muted small">{t(help, { m: minute, n: side.contra })}</p>
    </>
  );
}

/** What a stacking item of the build gave by the end of the real matches (one that always fills up says nothing). */
function Stacks({ ids, itemsById }) {
  const { value } = useLoaded(() => api.get('/api/assinaturas/acumulos').catch(() => ({})), 'acumulos');
  const found = ids.map((id) => itemsById.get(id)?.name).filter((n) => value?.[n] && value[n].atras !== value[n].na_frente);
  return found.map((name) => {
    const s = value[name];
    return (
      <div key={name}>
        <h4>{t('sig.stacks', { item: name })}</h4>
        <dl className="cp-stats">
          {[['behind', s.atras], ['even', s.igual], ['ahead', s.na_frente]].map(([k, v]) => <div key={k}><dt>{t(`sig.${k}`)}</dt><dd>{n0(v)}</dd></div>)}
        </dl>
        <p className="muted small">
          {t(s.rotulo === 'Vida ganha' ? 'sig.stacksUnit' : 'sig.stacksUnitOther')}. {t('sig.stacksBase', { n: s.jogos })}
          {s.minhas ? ` ${t('sig.stacksMine', { n: s.minhas.jogos, v: n0(s.minhas.mediana) })}` : ''}
        </p>
      </div>
    );
  });
}

/** The champion's page: how it deals damage and how it stays alive, at the measured minute closest to the page's. */
export function SignatureBlock({ code, minute, ids, itemsById, readItem }) {
  const sig = useSignatures([code])?.[0];
  const [picked, setPicked] = useState(null);
  if (!sig) return null;
  const at = picked ?? measuredAt(minute);
  const s = sig.minutos[at];
  if (!s) return null;
  const sides = [sig.defesa, sig.duelo].filter(Boolean);
  const orders = [[sig.defesa, 'sig.orderDefense'], [sig.duelo, 'sig.orderDuel']].filter(([x]) => x?.confirmada && order(x, ids, itemsById).length > 1);
  return (
    <section className="cp-block">
      <div className="spread">
        <h3>{t('sig.title')}</h3>
        <div className="seg" role="group" aria-label={t('cp.at')}>
          {MINUTES.map((m) => <button key={m} type="button" aria-pressed={m === at} onClick={() => setPicked(m)}>{m}:00</button>)}
        </div>
      </div>
      <h4>{t('sig.damage')}</h4>
      <ShareBar shares={s.tipo} keys={TYPES} label={t('sig.damage')} />
      <p>{sentence(damagePhrases(s))}</p>
      <p className="sig-ans"><strong>{t('sig.answers')}:</strong> {answers(s).map((k) => t(`sig.ans.${k}`)).join(' ')}</p>
      <p className="muted small">{sig.real ? t('sig.baseReal', { n: sig.real.jogos }) : t('sig.baseType')}</p>
      <h4>{t('sig.survival')}</h4>
      <ShareBar shares={s.sobrevive} keys={SURVIVAL} label={t('sig.survival')} />
      <p>{sentence(survivalPhrases(s))}</p>
      <p className="muted small">{t('sig.base', { m: at })}</p>
      {orders.map(([side, k]) => <Order key={k} side={side} title={k} help={`${k}Help`} minute={sig.minuto_dos_itens} ids={ids} itemsById={itemsById} readItem={readItem} />)}
      {sides.length > 0 && !sides.some((x) => x.confirmada) && <p className="muted small">{t('sig.noOrder')}</p>}
      <Stacks ids={ids} itemsById={itemsById} />
    </section>
  );
}

/** The bench: the open build under the enemies' focus, what weighs most and what the next gold holds best. */
export function SignatureVersus({ code, total, minute, prices }) {
  const enemies = useEnemies();
  const { value: index } = useIndex();
  const all = useSignatures(enemies.length ? [code, ...enemies] : []);
  if (!all?.[0] || !total || !prices) return null;
  const at = measuredAt(minute);
  const foes = all.slice(1).map((s) => s?.minutos[at]).filter(Boolean);
  if (!foes.length || !all[0].minutos[at]) return null;
  const cut = { fisico: damageCut(total, 'physical').total, magico: damageCut(total, 'magic').total };
  const me = withBuild(all[0].minutos[at], total, cut);
  const gains = closes(foes, me, { vida: prices['Max Health'], armadura: prices.Armor, rm: prices['Magic Resistance'] });
  const best = bestDefense(gains);
  const name = (k) => t(`sig.def.${k}`);
  const missing = enemies.filter((c, i) => !all[i + 1]?.minutos[at]).map((c) => index?.campeoes.find((x) => x.codigo === c)?.nome ?? c);
  const seconds = standing(foes, me);
  return (
    <div className="sig-vs">
      <h4>{t(foes.length === 1 ? 'sig.vsTitle1' : 'sig.vsTitle', { n: foes.length })}</h4>
      <p className="sig-secs">{t('sig.seconds', { s: seconds.toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR', { maximumFractionDigits: seconds < 10 ? 1 : 0 }) })}</p>
      <h4>{t('sig.whatHits')}</h4>
      <ShareBar shares={pressure(foes, me)} keys={TYPES} label={t('sig.whatHits')} />
      <h4>{t('sig.next')}</h4>
      <dl className="cp-stats">
        {Object.entries(gains).map(([k, v]) => <div key={k}><dt>{name(k)}</dt><dd>{t('sig.gain', { pct: Math.round(100 * (v - 1)) })}</dd></div>)}
      </dl>
      <p>{t(best.same ? 'sig.same' : 'sig.best', { a: name(best.best), b: name(best.second).toLowerCase() })}</p>
      <p className="muted small">{t('sig.vsBase', { m: at })}{missing.length ? ` ${t('sig.vsMissing', { names: missing.join(', ') })}` : ''}</p>
    </div>
  );
}
