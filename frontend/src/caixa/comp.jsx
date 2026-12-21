// Rodada 37: the box's small pieces: icons, portraits, item pictures, stars, the pickers by picture.
import { createContext, useContext, useMemo, useState } from 'react';
import { caminho } from './dados.js';

/** What every screen reads: { indice, cat (dados.indexar), irPara(hash) }. */
export const Ctx = createContext(null);
export const useCaixa = () => useContext(Ctx);

const PATHS = {
  bigorna: 'M3 7h13c0 2.8 2 4 5 4v2c-2.4 0-4 .6-5 2l1 3H7l1-3c-1.2-1.6-2.8-2.4-5-2.6z M9 18h6v2H9z',
  busca: 'M10.5 4a6.5 6.5 0 0 1 5.2 10.4l4.4 4.4-1.4 1.4-4.4-4.4A6.5 6.5 0 1 1 10.5 4zm0 2a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9z',
  fechar: 'M6.4 5 12 10.6 17.6 5 19 6.4 13.4 12l5.6 5.6-1.4 1.4-5.6-5.6L6.4 19 5 17.6l5.6-5.6L5 6.4z',
  mais: 'M11 5h2v6h6v2h-6v6h-2v-6H5v-2h6z',
  menos: 'M5 11h14v2H5z',
  seta: 'M9 6l6 6-6 6-1.4-1.4 4.6-4.6-4.6-4.6z',
  voltar: 'M15 6l-6 6 6 6 1.4-1.4L11.8 12l4.6-4.6z',
  copiar: 'M8 3h11v13h-2V5H8zM5 7h10v14H5z',
  baixar: 'M11 4h2v9l3.3-3.3 1.4 1.4L12 16.8l-5.7-5.7 1.4-1.4L11 13zM5 18h14v2H5z',
  subir: 'M11 20h2v-9l3.3 3.3 1.4-1.4L12 7.2l-5.7 5.7 1.4 1.4L11 11zM5 4h14v2H5z',
  lixo: 'M9 3h6v2h5v2H4V5h5zM6 9h12l-1 12H7z',
  bandeira: 'M6 3h2v18H6zM9 4h10l-2.5 4L19 12H9z',
  luta: 'M4 4l6 6-1.5 1.5L7 10l-3 3 1.4 1.4-1.4 1.4L2 14l3-3-1.5-1.5L5 8 2 5zM20 4l-6 6 1.5 1.5L17 10l3 3-1.4 1.4 1.4 1.4L22 14l-3-3 1.5-1.5L19 8l3-3z',
  estrela: 'M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z',
  editar: 'M4 17.2V20h2.8l8.3-8.3-2.8-2.8zM19.7 7.3a1 1 0 0 0 0-1.4l-1.6-1.6a1 1 0 0 0-1.4 0l-1.3 1.3 2.8 2.8z',
  pra_cima: 'M12 6l6 6-1.4 1.4L12 8.8l-4.6 4.6L6 12z',
  pra_baixo: 'M12 18l-6-6 1.4-1.4 4.6 4.6 4.6-4.6L18 12z',
};

export function Icone({ nome, tam = 18, titulo }) {
  return (
    <svg className="cx-icone" width={tam} height={tam} viewBox="0 0 24 24" aria-hidden={titulo ? undefined : 'true'} role={titulo ? 'img' : undefined}>
      {titulo && <title>{titulo}</title>}
      <path d={PATHS[nome] ?? PATHS.mais} fill="currentColor" />
    </svg>
  );
}

export function ItemIcone({ id, tam = 36, legenda = true }) {
  const { cat } = useCaixa();
  const it = cat.itens.get(id);
  if (!it) return <span className="cx-item vazio" style={{ width: tam, height: tam }} />;
  return (
    <img className="cx-item" src={caminho(it.img)} alt={legenda ? it.nome : ''} title={it.nome} width={tam} height={tam} loading="lazy" />
  );
}

export function Retrato({ c, tam = 56, titulo = true }) {
  if (!c?.retrato) return <span className="cx-retrato vazio" title={c?.nome} style={{ width: tam, height: tam }} />;
  return <img className="cx-retrato" src={caminho(c.retrato)} alt={c.nome} title={titulo ? c.nome : undefined} width={tam} height={tam} loading="lazy" />;
}

/** 0 to 5 stars with one decimal; null = no grade yet. */
export function Estrelas({ valor, quem }) {
  if (valor == null) return <span className="cx-estrelas vazia">{quem}: sem nota ainda</span>;
  const cheio = Math.max(0, Math.min(5, valor));
  return (
    <span className="cx-estrelas" title={`${quem}: ${cheio.toFixed(1).replace('.', ',')} de 5`}>
      <span className="cx-estrelas-fundo">{'★★★★★'}</span>
      <span className="cx-estrelas-cheio" style={{ width: `${(cheio / 5) * 100}%` }}>{'★★★★★'}</span>
      <span className="cx-estrelas-texto">{quem} {cheio.toFixed(1).replace('.', ',')}</span>
    </span>
  );
}

const ROTAS = ['Barão', 'Selva', 'Meio', 'Dragão', 'Suporte'];

/** Champions by picture: a search and the lanes (5 chips), then the portraits. `onPick(c)`. */
export function SeletorCampeao({ onPick, marcados = [], compacto = false }) {
  const { indice } = useCaixa();
  const [busca, setBusca] = useState('');
  const [rota, setRota] = useState(null);
  const lista = useMemo(() => {
    const b = busca.trim().toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    return indice.campeoes.filter((c) => (!rota || (c.rotas ?? []).includes(rota))
      && (!b || c.nome.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').includes(b)));
  }, [indice, busca, rota]);
  return (
    <div className={`cx-seletor${compacto ? ' compacto' : ''}`}>
      <div className="cx-filtros">
        <label className="cx-busca">
          <Icone nome="busca" />
          <input type="search" value={busca} onChange={(e) => setBusca(e.target.value)} placeholder="Buscar campeão" aria-label="Buscar campeão" />
        </label>
        <div className="cx-chips" role="group" aria-label="Rota">
          {ROTAS.map((r) => (
            <button key={r} type="button" className={rota === r ? 'on' : ''} aria-pressed={rota === r} onClick={() => setRota(rota === r ? null : r)}>{r}</button>
          ))}
        </div>
      </div>
      <ul className="cx-grade">
        {lista.map((c) => (
          <li key={c.codigo}>
            <button type="button" className={marcados.includes(c.codigo) ? 'on' : ''} onClick={() => onPick(c)} aria-pressed={marcados.includes(c.codigo) || undefined}>
              <Retrato c={c} tam={compacto ? 44 : 64} titulo={false} />
              <span className="cx-grade-nome">{c.nome}</span>
              {!compacto && <small>{c.saidas.length ? c.saidas.join(' · ') : 'sem build publicada'}</small>}
            </button>
          </li>
        ))}
        {lista.length === 0 && <li className="cx-vazio">Nenhum campeão com esse nome nesta rota.</li>}
      </ul>
    </div>
  );
}

/** Items by picture, by shop tab (7 tabs at most). `onPick(id)`. */
export function SeletorItem({ onPick, so }) {
  const { cat } = useCaixa();
  const ABAS = ['Defesa', 'Lutador', 'Assassino', 'Atirador', 'Mágico', 'Suporte', 'Botas'];
  const [aba, setAba] = useState(ABAS[0]);
  const itens = [...cat.itens.values()].filter((i) => cat.finais.has(i.id) && (i.abas ?? []).includes(aba) && (!so || so(i)))
    .sort((a, b) => a.custo - b.custo || a.nome.localeCompare(b.nome));
  return (
    <div className="cx-seletor-item">
      <div className="cx-chips" role="group" aria-label="Aba da loja">
        {ABAS.map((a) => <button key={a} type="button" className={aba === a ? 'on' : ''} aria-pressed={aba === a} onClick={() => setAba(a)}>{a}</button>)}
      </div>
      <ul className="cx-itens">
        {itens.map((i) => (
          <li key={i.id}><button type="button" onClick={() => onPick(i.id)} title={`${i.nome} · ${i.custo}`}><ItemIcone id={i.id} tam={40} /><small>{i.nome}</small></button></li>
        ))}
      </ul>
    </div>
  );
}

export function Carregando({ texto = 'Carregando…' }) {
  return <p className="cx-carregando" role="status">{texto}</p>;
}

export function Falhou({ erro }) {
  return <p className="cx-erro" role="alert">Não deu para carregar: {String(erro?.message ?? erro)}</p>;
}

/** A sheet over the page (the menus on a phone): a title and a close button. */
export function Folha({ titulo, onFechar, children }) {
  return (
    <div className="cx-folha-fundo" onClick={onFechar}>
      <div className="cx-folha" role="dialog" aria-label={titulo} onClick={(e) => e.stopPropagation()}>
        <header><b>{titulo}</b><button type="button" onClick={onFechar} aria-label="Fechar"><Icone nome="fechar" /></button></header>
        <div className="cx-folha-corpo">{children}</div>
      </div>
    </div>
  );
}

export const STATUS_NOME = {
  'Max Health': 'Vida', Armor: 'Armadura', 'Magic Resistance': 'Resistência Mágica', 'Attack Damage': 'Dano de Ataque',
  'Ability Power': 'Poder de Habilidade', 'Ability Haste': 'Aceleração de Habilidade', 'Health Regen': 'Regeneração de Vida',
  'Max Mana': 'Mana', 'Move Speed': 'Velocidade de Movimento', '% Attack Speed': 'Velocidade de Ataque (%)',
  '% Critical Rate': 'Chance de Crítico (%)', 'Armor Penetration': 'Letalidade', '% Armor Penetration': 'Penetração de Armadura (%)',
  'Magic Penetration': 'Penetração Mágica', '% Magic Penetration': 'Penetração Mágica (%)', '% Lifesteal': 'Roubo de Vida (%)',
  '% Omnivamp': 'Omnivampirismo (%)', '% Physical Vamp': 'Vampirismo Físico (%)', Shield: 'Escudo', 'Physical Shield': 'Escudo físico',
  'Magic Shield': 'Escudo mágico', Heal: 'Cura', Tenacity: 'Tenacidade', '% Damage Reduction': 'Redução de dano (%)',
  '% Physical Damage Reduction': 'Redução de dano físico (%)', '% Magic Damage Reduction': 'Redução de dano mágico (%)', 'Attack Range': 'Alcance',
};
export const statusNome = (k) => STATUS_NOME[k] ?? k;
