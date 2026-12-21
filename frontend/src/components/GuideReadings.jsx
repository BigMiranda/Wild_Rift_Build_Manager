import { useEffect, useState } from 'react';
import { api } from '../api.js';
import { t } from '../i18n.js';

/**
 * Rodada 34, part 7: a real match's tab "Guias": for each player, what its champion's guide gives in this match (the
 * exit of the reading, or the branch of a guide without exits) beside the build played; "e se" with it against the
 * real build (the team fight), or only against the lane opponent at minutes 3, 6 and 10 (the duel), in the "e se" tab.
 */
export default function GuideReadings({ m, onApply }) {
  const id = m.partida.id;
  const [rows, setRows] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => {
    api.get(`/api/partidas-reais/${id}/guias`).then(setRows).catch((e) => setError(e.message));
  }, [id]);
  if (error) return <div className="error">{error}</div>;
  if (!rows) return <p className="muted">{t('gr.loading')}</p>;
  const send = (r, modo) => onApply?.({
    variantes: { [r.jogador]: { guia: r.guia.id } },
    modo,
    jogador: r.jogador,
    ...(modo === 'duelo' ? { minutos: [3, 6, 10] } : {}),
  });
  return (
    <div className="gr">
      <p className="muted small">{t('gr.help')}</p>
      <table className="data small">
        <thead><tr><th className="l">{t('gr.player')}</th><th className="l">{t('gr.guide')}</th><th className="l">{t('gr.gives')}</th><th className="l">{t('gr.real')}</th><th /></tr></thead>
        <tbody>{rows.map((r) => (
          <tr key={r.jogador} className={r.jogador === m.meu ? 'me' : ''}>
            <td className="l">{r.jogador} · {r.campeao}</td>
            <td className="l">{r.guia ? <>{r.guia.nome}{r.guia.origem === 'ia' && <small className="muted"> ({t('g34.fromAi')})</small>}</> : <span className="muted">{t('gr.none')}</span>}</td>
            <td className="l">
              {r.leitura && <>
                <b>{r.leitura.saida ?? (r.leitura.quando?.length ? r.leitura.quando.join(' e ') : t('gr.core'))}</b>
                <br /><small>{(r.leitura.itens ?? []).join(', ')}</small>
              </>}
              {r.erro && <small className="error">{r.erro}</small>}
            </td>
            <td className="l small">{(r.build_real ?? []).join(', ')}</td>
            <td>{r.guia && r.leitura && <>
              <button type="button" className="link" onClick={() => send(r, 'time')}>{t('gr.whatIf')}</button>{' '}
              <button type="button" className="link" onClick={() => send(r, 'duelo')}>{t('gr.lane')}</button>
            </>}</td>
          </tr>
        ))}</tbody>
      </table>
    </div>
  );
}
