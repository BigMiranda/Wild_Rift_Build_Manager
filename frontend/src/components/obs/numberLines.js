import { currentLang, t } from '../../i18n.js';
import { insights } from '../../myMatches.js';

/** Between two items of a list: a wide space where they are drawn, a comma in words. */
const LIST_GAP = '\u2003';

const num = (v) => Math.round(v).toLocaleString(currentLang() === 'en' ? 'en-US' : 'pt-BR');

/**
 * The ticker's sentences from the user's matches: [{ k, text, parts, off (turned off by the user) }]. `text` is the whole
 * sentence in words; `parts` is what is drawn: words, and { item | campeao | runa, nome } where a picture says it better.
 */
export function numberLines(mine, numeros, byId) {
  return insights(mine ?? [], numeros).map((x) => {
    const pictures = [];
    const pic = (p) => `\u0001${pictures.push(p) - 1}\u0001`;
    const values = (draw) => ({
      ...x, quem: x.champion ?? t('my.eu'),
      ...(x.item != null ? { item: draw({ item: x.item, nome: byId.get(x.item)?.name ?? '' }) } : {}),
      ...(x.inimigo ? { inimigo: draw({ campeao: x.inimigo, nome: x.inimigo }) } : {}),
      ...(x.runa ? { runa: draw({ runa: x.runa, nome: x.runa }) } : {}),
      ...(x.lista ? { lista: x.lista.map((i) => `${draw({ item: i.item, nome: byId.get(i.item)?.name ?? '' })} ${x.em === 'pct' ? `${i.valor}%` : num(i.valor)}`).join(LIST_GAP) } : {}),
      ...(x.media != null ? { media: num(x.media) } : {}), ...(x.max != null ? { max: num(x.max) } : {}),
    });
    return {
      k: x.k,
      off: numeros.fora.includes(x.k),
      text: t(`my.${x.k}`, values((p) => p.nome)).replaceAll(LIST_GAP, ', '),
      parts: t(`my.${x.k}`, values(pic)).split('\u0001').map((s, i) => (i % 2 ? pictures[Number(s)] : s)).filter((s) => s !== ''),
    };
  });
}
