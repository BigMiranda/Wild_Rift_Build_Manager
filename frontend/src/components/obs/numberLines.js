import { currentLang, t } from '../../i18n.js';
import { insights } from '../../myMatches.js';

const num = (v) => Math.round(v).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR');

/** The ticker's sentences from the user's matches, in words: [{ k, text, off (turned off by the user) }]. */
export function numberLines(mine, numeros, byId) {
  return insights(mine ?? [], numeros).map((x) => ({
    k: x.k,
    off: numeros.fora.includes(x.k),
    text: t(`my.${x.k}`, {
      ...x, quem: x.champion ?? t('my.eu'), item: byId.get(x.item)?.name ?? '',
      ...(x.media != null ? { media: num(x.media) } : {}), ...(x.max != null ? { max: num(x.max) } : {}),
    }),
  }));
}
