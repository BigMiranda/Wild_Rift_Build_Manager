import { useState } from 'react';
import { guideFileName } from '../guideFile.js';
import { t } from '../i18n.js';
import { MAX_MESSAGE, message, sendToInbox } from '../inbox.js';
import { saveFile } from '../saveFile.js';

const KNOWN = ['tamanho', 'repetido', 'limite', 'ocupado', 'rede'];

/**
 * Rodada 39, in the box's drawer: recommend a guide or report a guide / a sheet. It shows all that goes out and sends it
 * only on the click. `kind`: guia | denuncia; `about`: what it is about, in words; `data`: a function that gives the JSON.
 */
export default function SendInbox({ kind, title, about, data, start = '' }) {
  const [text, setText] = useState(start);
  const [trap, setTrap] = useState('');   // a field people do not see: a robot fills it
  const [state, setState] = useState('novo');   // novo | enviando | enviado
  const [error, setError] = useState(null);
  const [shown, setShown] = useState(null);
  const report = kind === 'denuncia';
  const show = async () => {
    try { setShown(JSON.stringify(await data(), null, 2)); } catch (e) { setError(e.message); }
  };
  const send = async (e) => {
    e.preventDefault();
    setError(null);
    setState('enviando');
    try {
      await sendToInbox({ ...message({ kind, title, text, data: await data() }), site: trap });
      setState('enviado');
    } catch (err) {
      setState('novo');
      setError(t(`rec.err.${KNOWN.includes(err.message) ? err.message : 'interno'}`));
    }
  };
  /** Nothing is lost when the inbox is down: the guide's own file (it imports in the app), or the report with its text. */
  const download = async () => {
    try {
      const d = await data();
      saveFile(report ? 'denuncia.json' : guideFileName(d), JSON.stringify(report ? { titulo: title, mensagem: text, dados: d } : d, null, 2));
    } catch (e) {
      setError(e.message);
    }
  };
  if (state === 'enviado') return <div className="rec-send"><p role="status">{t(report ? 'rec.sentReport' : 'rec.sentGuide')}</p></div>;
  return (
    <form className="rec-send" onSubmit={send}>
      <p><b>{about}</b></p>
      <label>{t(report ? 'rec.whatIsWrong' : 'rec.why')}
        <textarea rows={6} maxLength={MAX_MESSAGE} value={text} required={report} placeholder={t(report ? 'rec.reportPh' : 'rec.whyPh')} onChange={(e) => setText(e.target.value)} />
      </label>
      <input className="rec-trap" type="text" name="site" tabIndex={-1} autoComplete="off" aria-hidden="true" value={trap} onChange={(e) => setTrap(e.target.value)} />
      <p className="muted small">{t(report ? 'rec.goesReport' : 'rec.goesGuide')}</p>
      <details onToggle={(e) => e.currentTarget.open && show()}><summary>{t('rec.seeAll')}</summary>{shown && <pre className="rec-json">{shown}</pre>}</details>
      {error && <p className="error" role="alert">{error}</p>}
      {error && <button type="button" onClick={download}>{t('rec.download')}</button>}
      <button type="submit" disabled={state === 'enviando' || (report && !text.trim())}>{t(state === 'enviando' ? 'rec.sending' : 'rec.send')}</button>
    </form>
  );
}
