import { useEffect, useState } from 'react';
import { t } from '../../i18n.js';
import { CARD_SECONDS, cardAt, pauseDeck } from '../../pauseCards.js';
import { ChampionAvatar } from '../ChampionAvatar.jsx';
import ItemIcon from '../ItemIcon.jsx';

/** The analyses going by during the pause, one card at a time; `w` x `h` in px. */
export default function PauseDeck({ w, h, mine, report, champion, byId }) {
  const deck = pauseDeck(mine, report, champion);
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 500);
    return () => clearInterval(timer);
  }, []);
  const card = cardAt(deck, now);
  if (!card) return null;
  const u = Math.min(h / 100, w / 165);
  const most = Math.max(...card.rows.map((r) => r.valor), 1);
  const full = ['itensVitoria', 'inimigos', 'usados', 'fisica', 'magica', 'mista'].includes(card.k);   // a part of all matches, drawn against 100
  const values = { ...card, quem: card.champion ?? t('my.eu'), rota: card.rota ? t(`lane.${card.rota}`) : '' };
  return (
    <section className="ob ob-deck" style={{ inset: 'auto', position: 'relative', width: w, height: h, '--u': `${u}px` }} aria-label={t(`deck.${card.k}`, values)}>
      <div key={card.k} className="ob-deck-card" style={{ '--fica': `${CARD_SECONDS}s` }}>
        <header>
          <h2>{t(`deck.${card.k}`, values)}</h2>
          <p>{t(`deck.${card.k}Sub`, values)}</p>
        </header>
        <ol>
          {card.rows.map((r, i) => (
            <li key={r.item ?? r.campeao ?? r.rota} className={r.rival ? 'on' : ''} style={{ '--i': i }}>
              {r.item != null && <ItemIcon eager id={r.item} size={Math.round(u * 10)} />}
              {r.campeao && <ChampionAvatar eager name={r.campeao} size={Math.round(u * 10)} />}
              <span className="ob-deck-name">{r.item != null ? byId.get(r.item)?.name : r.campeao ?? t(`lane.${r.rota}`)}</span>
              <span className="ob-deck-bar"><i style={{ width: `${(100 * r.valor) / (full ? 100 : most)}%` }} /></span>
              <b>{card.k === 'itensDano' ? '+' : ''}{r.valor}%</b>
              <small>{r.rota ? (r.rival ? t('deck.rival') : '') : t(`deck.${card.k}Row`, r.extra)}</small>
            </li>
          ))}
        </ol>
        {card.k === 'rotas' && card.muita != null && <p className="ob-deck-foot">{t('deck.vida', values)}</p>}
        {card.sorte && <p className="ob-deck-foot">{t('deck.sorte')}</p>}
      </div>
      <nav aria-hidden="true">{deck.map((c) => <i key={c.k} className={c.k === card.k ? 'on' : ''} />)}</nav>
    </section>
  );
}
