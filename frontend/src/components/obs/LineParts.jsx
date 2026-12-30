import { findRune, runeIcon } from '../../runes.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';

/** A sentence drawn: pictures of `size` px among the words. A plain string is only words. */
export default function LineParts({ parts, size }) {
  return (typeof parts === 'string' ? [parts] : parts).map((p, i) => {
    if (typeof p === 'string') return <span key={i} className="ob-words">{p}</span>;
    if (p.item != null) return <ItemIcon eager key={i} id={p.item} size={size} />;
    if (p.campeao) return <ChampionAvatar eager key={i} name={p.campeao} size={size} />;
    const rune = findRune(p.runa);
    return rune ? <img key={i} src={runeIcon(rune)} alt="" width={size} height={size} /> : <span key={i} className="ob-words">{p.nome}</span>;
  });
}
