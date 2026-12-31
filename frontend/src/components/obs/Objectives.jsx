import { useEffect, useState } from 'react';
import { t } from '../../i18n.js';
import { mmssOf } from '../../liveGame.js';
import { matchSecond, objectivesAhead } from '../../liveMap.js';
import { ObjectiveIcon, useObjectiveRules } from '../ObjectivesPicker.jsx';

const ICONS = { dragao: 'dragao', anciao: 'elder', arauto: 'herald', barao: 'baron' };

/** The objectives of a match being played, each second (null = no clock yet, or no match). */
export function useObjectives(game, reader) {
  const rules = useObjectiveRules();
  const [, tick] = useState(0);
  const second = game && rules ? matchSecond(game, reader) : null;
  const on = second != null;
  useEffect(() => {
    if (!on) return undefined;
    const timer = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(timer);
  }, [on]);
  return on ? { second, list: objectivesAhead(game, rules, second) } : null;
}

/** What the time beside an objective means. */
export const objectiveSays = (o) => (o.state === 'espera' ? t('obj.in') : o.leaves != null ? t('obj.leaves', { m: mmssOf(o.leaves) }) : o.since < 60 ? t('obj.now') : t('obj.since', { m: mmssOf(o.at) }));

const classOf = (o, next) => `${o.state}${o === next ? ' next' : ''}${o.state === 'espera' && o.in <= 30 ? ' soon' : ''}`;
const nextOf = (list) => list.filter((o) => o.state === 'espera').sort((a, b) => a.in - b.in)[0];

/** In a bar: the symbols side by side with the time under each. */
export function ObjectiveRow({ list, size }) {
  const next = nextOf(list);
  return (
    <span className="ob-obj-linha" style={{ '--s': `${size}px` }}>
      {list.map((o) => (
        <span key={o.key} className={classOf(o, next)} title={`${t(`obj.${o.key}`)}: ${objectiveSays(o)}`}>
          <ObjectiveIcon kind={ICONS[o.key]} size={Math.round(size * 0.6)} />
          <b>{o.state === 'espera' ? mmssOf(Math.ceil(o.in)) : o.leaves != null ? mmssOf(Math.ceil(o.leaves)) : t('obj.up')}</b>
        </span>
      ))}
    </span>
  );
}

/** Over the map: each objective with its symbol and the time left; the next one to come is lit. */
export default function Objectives({ list, u }) {
  const next = nextOf(list);
  return (
    <ul className="ob-objetivos">
      {list.map((o) => (
        <li key={o.key} className={classOf(o, next)}>
          <ObjectiveIcon kind={ICONS[o.key]} size={Math.round(19 * u)} />
          <span><strong>{t(`obj.${o.key}`)}</strong><small>{objectiveSays(o)}</small></span>
          {o.state === 'espera' ? <b>{mmssOf(Math.ceil(o.in))}</b> : <b className="up">{t('obj.up')}</b>}
        </li>
      ))}
    </ul>
  );
}
