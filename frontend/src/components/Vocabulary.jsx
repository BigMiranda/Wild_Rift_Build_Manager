import doc from '../../../docs/vocabulario-de-jogo.md?raw';
import { currentLang } from '../i18n.js';

/** Inline marks of the doc: **bold** and `code`. */
function inline(text) {
  const out = [];
  const re = /(\*\*[^*]+\*\*|`[^`]+`)/g;
  let last = 0;
  let m;
  let k = 0;
  while ((m = re.exec(text))) {
    if (m.index > last) out.push(text.slice(last, m.index));
    const s = m[0];
    out.push(s.startsWith('**') ? <b key={k++}>{s.slice(2, -2)}</b> : <code key={k++}>{s.slice(1, -1)}</code>);
    last = m.index + s.length;
  }
  if (last < text.length) out.push(text.slice(last));
  return out;
}

const cells = (line) => line.trim().replace(/^\||\|$/g, '').split('|').map((c) => c.trim());

/** The blocks of a markdown part: headings, tables and paragraphs (all the vocabulary uses). */
export function renderMarkdown(text) {
  const lines = text.split(/\r?\n/);
  const out = [];
  let i = 0;
  let k = 0;
  while (i < lines.length) {
    const l = lines[i];
    if (!l.trim()) { i++; continue; }
    const h = /^(#{1,4})\s+(.*)$/.exec(l);
    if (h) {
      const Tag = `h${Math.min(5, h[1].length + 2)}`;
      out.push(<Tag key={k++}>{inline(h[2])}</Tag>);
      i++;
      continue;
    }
    if (l.trim().startsWith('|')) {
      const rows = [];
      while (i < lines.length && lines[i].trim().startsWith('|')) rows.push(lines[i++]);
      const head = cells(rows[0]);
      const body = rows.slice(2).map(cells);
      out.push(
        <table key={k++} className="vocab-table">
          <thead><tr>{head.map((c, j) => <th key={j}>{inline(c)}</th>)}</tr></thead>
          <tbody>{body.map((r, j) => <tr key={j}>{r.map((c, n) => <td key={n}>{inline(c)}</td>)}</tr>)}</tbody>
        </table>,
      );
      continue;
    }
    const para = [];
    while (i < lines.length && lines[i].trim() && !lines[i].trim().startsWith('|') && !/^#/.test(lines[i])) para.push(lines[i++]);
    out.push(<p key={k++}>{inline(para.join(' '))}</p>);
  }
  return out;
}

/** The part of the vocabulary in the interface's language (the doc keeps both, under "## Português" and "## English"). */
export function vocabularyPart(lang) {
  const pt = doc.indexOf('\n## Português');
  const en = doc.indexOf('\n## English');
  if (pt < 0 || en < 0) return doc;
  return lang === 'en' ? doc.slice(en + '\n## English'.length) : doc.slice(pt + '\n## Português'.length, en);
}

/** Rodada 28, part 0: docs/vocabulario-de-jogo.md on the help screen. */
export default function Vocabulary() {
  const en = currentLang() === 'en';
  return (
    <section className="panel vocab" id="vocabulario">
      <details>
        <summary><b>{en ? 'Game vocabulary' : 'Vocabulário de jogo'}</b> <span className="muted small">docs/vocabulario-de-jogo.md</span></summary>
        <p className="muted small">{en
          ? 'Every term of the app: what it is, where it comes from and who uses it.'
          : 'Cada termo do app: o que é, de onde vem e quem o usa.'}</p>
        {renderMarkdown(vocabularyPart(en ? 'en' : 'pt'))}
      </details>
    </section>
  );
}
