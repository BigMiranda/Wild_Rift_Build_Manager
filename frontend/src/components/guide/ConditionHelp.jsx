import { useEffect, useState } from 'react';
import { t } from '../../i18n.js';
import { lastExamples, loadExamples } from '../../guideExamples.js';
import { wayText } from '../../guideWords.js';
import { examplesOf, explain, explainCond, fits, hasExamples, kindOfType, reasons } from '../../conditionHelp.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';
import { Loadout, useProfiles } from './GuideMenus.jsx';

function useExamples() {
  const [state, setState] = useState({ list: lastExamples(), error: null });
  useEffect(() => {
    let live = true;
    loadExamples().then((list) => live && setState({ list, error: null }))
      .catch((e) => live && setState({ list: lastExamples() ?? [], error: lastExamples() ? null : e.message }));
    return () => { live = false; };
  }, []);
  return state;
}

const FIRST = 8;
/** The match's champions first, then the ones with runes of their own seen in matches, then by name. */
const sorted = (list, match) => [...list].sort((a, b) => Number(match.includes(b.campeao)) - Number(match.includes(a.campeao))
  || Number(b.previa?.runasDe === 'campeao') - Number(a.previa?.runasDe === 'campeao') || a.campeao.localeCompare(b.campeao));

/** One champion: why it fits, and its common build with runes and spells. */
function Example({ x, why, inMatch, itemName }) {
  const p = x.previa;
  return (
    <li className={`gh-champ${inMatch ? ' now' : ''}`}>
      <ChampionAvatar name={x.campeao} size={40} />
      <div>
        <b>{x.campeao}</b>{inMatch && <em>{t('gh.inMatch')}</em>}
        <small>{(x.rotas ?? []).join(' · ')}</small>
        {why.length > 0 && (
          <ul className="gh-why">
            {why.map((r, i) => (
              <li key={i}>
                {r.itemId != null && <ItemIcon id={r.itemId} size={20} />}
                <span><b>{r.label}</b>{r.where === 'item' && r.name && `: ${r.name}`}{r.where === 'habilidade' && r.name && `: ${r.name}`}{r.text && `${r.where === 'habilidade' ? ' · ' : ': '}${r.text}`}</span>
              </li>
            ))}
          </ul>
        )}
        {p && (
          <div className="gh-build">
            <small>{p.nome ? t('gh.build', { v: p.nome }) : t('gh.buildLikely')}</small>
            <span className="gh-items">{p.itens.map((id, i) => <span key={i} title={itemName(id)}><ItemIcon id={id} size={28} /></span>)}</span>
            <Loadout page={p.runePage} spells={p.feiticos} size={24} all />
            {p.runasDe === 'subclasse' && <small>{t('gh.runesPeers')}</small>}
          </div>
        )}
      </div>
    </li>
  );
}

function Champions({ list, cond, match, profiles, itemName, waiting }) {
  const [all, setAll] = useState(false);
  const order = sorted(list, match);
  return (
    <section className="gh-list">
      {list.length > 0 && <h4>{list.length === 1 ? t('gh.fits1') : t('gh.fits', { n: list.length })}</h4>}
      {list.length === 0 && <p className="gm-none">{t(waiting ? 'gh.profilesLater' : 'gh.noneFits')}</p>}
      <ul>{(all ? order : order.slice(0, FIRST)).map((x) => <Example key={x.campeao} x={x} why={cond ? reasons(cond, x, profiles) : []} inMatch={match.includes(x.campeao)} itemName={itemName} />)}</ul>
      {!all && order.length > FIRST && <button type="button" className="link" onClick={() => setAll(true)}>{t('gh.all', { n: order.length })}</button>}
    </section>
  );
}

const Waiting = ({ state }) => (state.error ? <p className="gd-error">{state.error}</p> : state.list ? null : <p className="gm-none">{t('gh.loading')}</p>);

/**
 * A way of a fork explained: what each value of its condition means, which champions fit it (the ones of the match being
 * read first) and why, each with a common build. `cond` null = "nos outros casos" of `chain`.
 */
export function WayHelp({ cond, chain, match = [], itemName }) {
  const state = useExamples();
  const profiles = useProfiles();
  const list = state.list ? examplesOf(cond, chain ?? [], state.list) : null;
  return (
    <div className="gh">
      {cond
        ? <dl>{explainCond(cond, profiles, itemName).map((e) => <div key={e.value}><dt>{e.title}</dt>{e.text && <dd>{e.text}</dd>}</div>)}</dl>
        : <p>{t('gh.else')} {chain.map((n) => wayText(n.cond, itemName)).join(' · ')}.</p>}
      {kindOfType(cond?.type) === 'poder' || cond?.type === 'se_demorar' || cond?.type === 'meu_pico' ? <p className="gm-none">{t('gh.powerNote')}</p> : null}
      {cond?.count > 1 && <p>{t('gh.count', { n: cond.count })}</p>}
      {cond && !hasExamples(cond) ? null : <Waiting state={state} />}
      {list && (cond ? hasExamples(cond) : chain.every((n) => hasExamples(n.cond))) && <Champions {...{ list, cond, match, profiles, itemName }} waiting={/_perfil$/.test(cond?.type ?? '') && !state.list.some((x) => x.perfil?.length)} />}
    </div>
  );
}

/** A block of the condition menu explained: every value with its text and some champions; a click opens the value's own. */
export function BlockHelp({ type, values, match, itemName, onOpen }) {
  const state = useExamples();
  const profiles = useProfiles();
  return (
    <div className="gh">
      {kindOfType(type) === 'poder' || type === 'se_demorar' || type === 'meu_pico' ? <p className="gm-none">{t('gh.powerNote')}</p> : null}
      <Waiting state={state} />
      <ul className="gh-values">
        {values.map((v) => {
          const e = explain(type, v, profiles);
          const cond = { type, value: v };
          const list = (state.list ?? []).filter((x) => fits(cond, x));
          return (
            <li key={v}>
              <button type="button" onClick={() => onOpen(cond, e.title)}>
                <b>{e.title}</b>
                {e.text && <span>{e.text}</span>}
                {hasExamples(cond) && state.list && (
                  <span className="gh-some">{sorted(list, match ?? []).slice(0, 7).map((x) => <ChampionAvatar key={x.campeao} name={x.campeao} size={24} />)}<small>{list.length > 7 ? `+${list.length - 7}` : list.length === 0 ? t('gh.none') : ''}</small></span>
                )}
              </button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
