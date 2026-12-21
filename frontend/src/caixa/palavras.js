// Rodada 37: how the box writes a guide's questions and ways, in pt-BR (the app's guideWords.js reads its whole i18n,
// too big for the site). Pure; `npm test`.
import { chainOf, subjectOf } from '../guideTree.js';

const PERGUNTAS = {
  escolha: 'Que build fazer?',
  proposito: 'O que eu quero fazer?',
  estilo: 'Como jogo a rota?',
  adversario: 'Quem é o oponente de rota?',
  inimigos: 'Como é o time inimigo?',
  aliados: 'Como é o meu time?',
  momento: 'Como está a partida?',
  rota: 'Em que rota?',
  outro: 'E então?',
};

const DANO = { fisico: 'dano físico', magico: 'dano mágico', misto: 'dano misto' };
const valores = (c) => String(c?.value ?? '').split(',').map((x) => x.trim()).filter(Boolean);
const ou = (l) => (l.length ? l.join(' ou ') : '—');
const cap = (s) => (s ? s[0].toUpperCase() + s.slice(1) : s);
const varios = (c, s) => (c.count > 1 ? `${c.count} ou mais: ${s}` : cap(s));

/** The question of a fork, by the subject of its conditions. */
export function pergunta(cond) {
  if (cond?.type === 'escolha') return PERGUNTAS.escolha;
  return PERGUNTAS[subjectOf(cond)] ?? PERGUNTAS.outro;
}

/** A way in a few words; `fork`: the fork's first condition (the "otherwise" of a choice is its last option). */
export function caminho(c, fork, nomeItem = (id) => `item ${id}`) {
  if (!c) {
    const last = fork ? chainOf(fork).at(-1)?.cond : null;
    return last?.type === 'escolha' ? last.senao ?? 'A outra' : 'Nos outros casos';
  }
  const v = valores(c);
  switch (c.type) {
    case 'escolha': return c.label ?? c.value;
    case 'inimigos_classe': case 'inimigos_subclasse': case 'inimigos_arquetipo': return varios(c, ou(v));
    case 'inimigos_dano': return varios(c, ou(v.map((x) => DANO[x] ?? x)));
    case 'inimigos_mecanica': case 'inimigos_perfil': return varios(c, ou(v.map((x) => x.replace(/_/g, ' '))));
    case 'inimigos_campeao': case 'adversario_campeao': case 'aliado_campeao': return ou(v);
    case 'adversario_rota': case 'adversario_subclasse': return ou(v);
    case 'adversario_mecanica': case 'adversario_perfil': return cap(ou(v.map((x) => x.replace(/_/g, ' '))));
    case 'aliados_classe': case 'aliados_subclasse': return varios(c, ou(v));
    case 'aliados_dano': return varios(c, ou(v.map((x) => DANO[x] ?? x)));
    case 'aliados_mecanica': return varios(c, ou(v.map((x) => x.replace(/_/g, ' '))));
    case 'item_adversario': return `Inimigo com ${nomeItem(c.itemId)}`;
    case 'ouro': return c.value === 'frente' ? 'À frente no ouro' : 'Atrás no ouro';
    case 'minuto': return c.op === '<' ? `Antes de ${c.number} min` : `A partir de ${c.number} min`;
    case 'proposito': case 'estilo': case 'rota': return cap(ou(v.map((x) => x.replace(/_/g, ' '))));
    default: return cap(ou(v)) || c.type;
  }
}

/** Where a guide's exit came from, in words. */
export function origemDaSaida(s) {
  if (!s) return '';
  if (s.origem === 'reais') {
    const autor = s.do_autor > 0 ? (s.do_autor >= s.vista * 0.6 ? ', quase todas do autor' : `, ${s.do_autor} do autor`) : '';
    return `vista em ${s.vista} ${s.vista === 1 ? 'build' : 'builds'} de partidas reais${autor}`;
  }
  if (s.origem === 'subclasse') return 'build do arquétipo: montada com o que campeões parecidos usam';
  if (s.origem === 'classe') return 'build do arquétipo: montada com o que a classe usa';
  if (s.origem === 'usuario') return 'do autor';
  return 'da IA';
}
