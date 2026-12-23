import { useEffect, useState } from 'react';
import { t } from '../../i18n.js';
import { lastExamples, loadExamples } from '../../guideExamples.js';
import { damageName, fullText, wayText } from '../../guideWords.js';
import { loadoutOn, subjectOf } from '../../guideTree.js';
import { almost, asked, common, examplesOf, explain, explainCond, fits, funnel, hasExamples, kindOfType, reasons, sideOf, sideOfBranch, together } from '../../conditionHelp.js';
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

/** `why(x)`: the reasons shown beside a champion; `title` null = how many fit. */
function Champions({ list, why, title, match, itemName, waiting }) {
  const [all, setAll] = useState(false);
  const order = sorted(list, match);
  return (
    <section className="gh-list">
      {list.length > 0 && title !== false && <h4>{title ?? (list.length === 1 ? t('gh.fits1') : t('gh.fits', { n: list.length }))}</h4>}
      {list.length === 0 && <p className="gm-none">{t(waiting ? 'gh.profilesLater' : 'gh.noneFits')}</p>}
      <ul>{(all ? order : order.slice(0, FIRST)).map((x) => <Example key={x.campeao} x={x} why={why(x)} inMatch={match.includes(x.campeao)} itemName={itemName} />)}</ul>
      {!all && order.length > FIRST && <button type="button" className="link" onClick={() => setAll(true)}>{t('gh.all', { n: order.length })}</button>}
    </section>
  );
}

const Waiting = ({ state }) => (state.error ? <p className="gd-error">{state.error}</p> : state.list ? null : <p className="gm-none">{t('gh.loading')}</p>);

const profilesPending = (conds, list) => conds.some((c) => /_perfil$/.test(c?.type ?? '')) && !list.some((x) => x.perfil?.length);

/** The branch from the start down to the way open: each decision, what it means and how many champions are still left. */
function BranchSteps({ rows, profiles, itemName, onOpen }) {
  return (
    <section className="gh-branch">
      <h4>{t('gh.br.title')}</h4>
      <ol>
        {rows.map((b, i) => {
          const about = b.cond ?? b.not[0];
          const name = b.cond ? fullText(b.cond, itemName) : `${t(`g.subj.${subjectOf(about)}`)}: ${t('g.otherwise')}`;
          const body = (
            <>
              <b>{name}</b>
              {b.cond && explainCond(b.cond, profiles, itemName).map((e) => e.text && <span key={e.value}>{e.text}</span>)}
              {b.not.length > 0 && <span>{t('gh.br.not', { v: b.not.map((c) => wayText(c, itemName)).join(' · ') })}</span>}
              {b.left != null && <small>{t(b.left === 1 ? 'gh.br.left1' : 'gh.br.left', { n: b.left })}</small>}
            </>
          );
          const last = i === rows.length - 1;
          return <li key={i} className={last ? 'on' : undefined} aria-current={last ? 'step' : undefined}>{last || !onOpen ? <div>{body}</div> : <button type="button" onClick={() => onOpen(i)}>{body}</button>}</li>;
        })}
      </ol>
    </section>
  );
}

/** What the champions of a branch have in common: their damage and the items most of their builds carry. */
function Common({ list, itemName }) {
  const c = common(list);
  return (
    <div className="gh-common">
      <p>{t('gh.br.damage')} {c.damage.map(([d, n]) => `${damageName(d)} (${n})`).join(' · ')}</p>
      {c.items.length > 0 && <p>{t('gh.br.items')} <span className="gh-items">{c.items.map(([id, n]) => <span key={id} title={`${itemName(id)}: ${n}/${c.builds}`}><ItemIcon id={id} size={28} /></span>)}</span></p>}
    </div>
  );
}

/** The champions that answer the whole branch alone; with none, the ones a single part away. */
function Together({ branch, side, list, match, profiles, itemName }) {
  const { yes, apart } = asked(branch, side);
  const all = together(branch, side, list);
  const near = all.length ? [] : almost(branch, side, list);
  const why = (x) => yes.filter((c) => fits(c, x)).flatMap((c) => reasons(c, x, profiles));
  return (
    <section className="gh-together">
      <h4>{all.length === 0 ? t('gh.br.none') : all.length === 1 ? t('gh.br.all1') : t('gh.br.all', { n: all.length })}</h4>
      {apart && <p className="gm-none">{t('gh.br.apart')}</p>}
      {all.length > 1 && <Common list={all} itemName={itemName} />}
      {all.length > 0 && <Champions {...{ list: all, why, title: false, match, itemName }} />}
      {near.length > 0 && (
        <>
          <h5>{t('gh.br.near')}</h5>
          <ul className="gh-near">
            {near.sort((a, b) => a.x.campeao.localeCompare(b.x.campeao)).slice(0, 12).map(({ x, missing }) => (
              <li key={x.campeao}><ChampionAvatar name={x.campeao} size={28} /><span><b>{x.campeao}</b> <small>{t('gh.br.lacks', { v: wayText({ ...missing, count: 1 }, itemName) })}</small></span></li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}

/** What the guide buys on the path that goes through the branch. */
function Buys({ steps, itemName }) {
  const ids = steps.filter((n) => n.itemId != null && n.decision !== 'venda').map((n) => n.itemId);
  const { page, spells } = loadoutOn(steps);
  if (!ids.length && !page && !spells) return null;
  return (
    <section className="gh-build">
      <h4>{t('gh.br.buys')}</h4>
      {ids.length > 0 && <span className="gh-items">{ids.map((id, i) => <span key={i} title={itemName(id)}><ItemIcon id={id} size={28} /></span>)}</span>}
      {(page || spells) && <Loadout page={page} spells={spells} size={24} all />}
    </section>
  );
}

/**
 * A way of a fork explained: what each value of its condition means, then the whole branch it hangs from (`branch`,
 * guideTree.branchAt: this way last) with the champions that answer all of it, and the ones that fit this way alone.
 * The last way without a condition is "nos outros casos". `steps`: the guide's decisions on the path through it.
 */
export function WayHelp({ branch, steps = [], match = [], itemName, onOpen }) {
  const state = useExamples();
  const profiles = useProfiles();
  const { cond, not } = branch.at(-1);
  const chain = not.map((c) => ({ cond: c }));
  const list = state.list ? examplesOf(cond, chain, state.list) : null;
  const side = sideOfBranch(branch);
  const pending = state.list ? profilesPending(branch.flatMap((b) => [b.cond, ...b.not]), state.list) : true;
  const ready = !pending && side;
  const parts = ready ? branch.filter((b) => [b.cond, ...(b.cond ? [] : b.not)].some((c) => c && sideOf(c) === side)).length : 0;
  const whole = parts > 1 || (parts === 1 && !!sideOfBranch(branch.slice(0, -1)) && !hasExamples(cond ?? not[0]));
  const own = list && (cond ? hasExamples(cond) : chain.every((n) => hasExamples(n.cond)));
  const alone = (x) => (cond ? reasons(cond, x, profiles) : []);
  const waiting = /_perfil$/.test(cond?.type ?? '') && pending;
  return (
    <div className="gh">
      {cond
        ? <dl>{explainCond(cond, profiles, itemName).map((e) => <div key={e.value}><dt>{e.title}</dt>{e.text && <dd>{e.text}</dd>}</div>)}</dl>
        : <p>{t('gh.else')} {chain.map((n) => wayText(n.cond, itemName)).join(' · ')}.</p>}
      {kindOfType(cond?.type) === 'poder' || cond?.type === 'se_demorar' || cond?.type === 'meu_pico' ? <p className="gm-none">{t('gh.powerNote')}</p> : null}
      {cond?.count > 1 && <p>{t('gh.count', { n: cond.count })}</p>}
      {cond && !hasExamples(cond) ? null : <Waiting state={state} />}
      {branch.length > 1 && <BranchSteps rows={funnel(branch, side, ready ? state.list : null)} {...{ profiles, itemName, onOpen }} />}
      {branch.length > 1 && state.list && pending && <p className="gm-none">{t('gh.profilesLater')}</p>}
      <Buys steps={steps} itemName={itemName} />
      {whole && <Together {...{ branch, side, list: state.list, match, profiles, itemName }} />}
      {own && (whole
        ? <details className="gh-alone"><summary>{t(list.length === 1 ? 'gh.br.alone1' : 'gh.br.alone', { n: list.length })}</summary><Champions {...{ list, why: alone, title: false, match, itemName, waiting }} /></details>
        : <Champions {...{ list, why: alone, match, itemName, waiting }} />)}
    </div>
  );
}

/** A block of the condition menu explained: every value with its text and some champions; a click opens the value's own.
 * `branch`: the decisions above the place the condition goes to, for how many champions fit both. */
export function BlockHelp({ type, values, branch = [], match, itemName, onOpen }) {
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
          const side = sideOf(cond);
          const whole = [...branch, { cond, not: [] }];
          const both = state.list && side && asked(branch, side).yes.length && !profilesPending(whole.map((b) => b.cond), state.list) ? together(whole, side, state.list).length : null;
          return (
            <li key={v}>
              <button type="button" onClick={() => onOpen(cond, e.title)}>
                <b>{e.title}</b>
                {e.text && <span>{e.text}</span>}
                {hasExamples(cond) && state.list && (
                  <span className="gh-some">{sorted(list, match ?? []).slice(0, 7).map((x) => <ChampionAvatar key={x.campeao} name={x.campeao} size={24} />)}<small>{list.length > 7 ? `+${list.length - 7}` : list.length === 0 ? t('gh.none') : ''}</small></span>
                )}
                {both != null && <small>{t(both === 1 ? 'gh.br.with1' : 'gh.br.with', { n: both })}</small>}
              </button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}
