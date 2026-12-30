import { useEffect } from 'react';
import { loadSettings, setLanguage, t } from '../i18n.js';
import PhonePanel from '../components/PhonePanel.jsx';

/** The phone's screen in a window of its own (`#/celular`), for a second screen (docs/ao-vivo-estudio.md). Local only. */
export default function Phone() {
  setLanguage(loadSettings());
  useEffect(() => { document.title = t('fone.title'); }, []);
  return <PhonePanel alone />;
}
