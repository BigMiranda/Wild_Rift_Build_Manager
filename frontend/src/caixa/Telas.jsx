// Rodada 37: the box's screens Campeões, Guia, Minhas guias and Sobre. Each ends in a sentence that answers one of the
// three questions (docs/proposta-site-enxuto.md): what build, and when it changes; what it gives now; what changes
// against this enemy.
import { useEffect, useMemo, useRef, useState } from 'react';
import { choicesOf, goldOf, insertAt, newStep, placeOf, removeStep, moveStep, updateNode, follow, isPurchase } from '../guideTree.js';
import { holds } from '../guideShape.js';
import { campeao as carregarCampeao, useCarga } from './dados.js';
import { rota } from './rotas.js';
import { origemDaSaida } from './palavras.js';
import { num } from './bancada.js';
import * as minhas from './minhasGuias.js';
import Arvore from './Arvore.jsx';
import { Carregando, Estrelas, Falhou, Folha, Icone, ItemIcone, Retrato, SeletorCampeao, SeletorItem, useCaixa } from './comp.jsx';

// ---------------------------------------------------------------------------------------------- Campeões

export function Campeoes() {
  const { indice, irPara } = useCaixa();
  return (
    <section className="cx-tela">
      <header className="cx-tela-topo">
        <h1>Que build faço com este campeão?</h1>
        <p className="cx-sub">Escolha um campeão: a guia dele diz a build e quando ela muda. Patch {indice.patch}.</p>
      </header>
      <SeletorCampeao onPick={(c) => irPara(rota('guia', [c.codigo]))} />
    </section>
  );
}

// ---------------------------------------------------------------------------------------------- Guia

/** The match, as guideShape.holds reads it, from the portraits the visitor put. */
export function contextoDaPartida(indice, partida) {
  const por = new Map(indice.campeoes.map((c) => [c.codigo, c]));
  const como = (cod) => {
    const c = por.get(cod);
    return c ? { champion: c.nome, championClass: c.classe, subclasses: c.subclasse ? [c.subclasse] : [], damage: c.dano ?? null } : null;
  };
  return {
    laneOpponent: partida.oponente ? como(partida.oponente) : null,
    enemies: (partida.inimigos ?? []).map(como).filter(Boolean),
    allies: (partida.aliados ?? []).map(como).filter(Boolean),
  };
}

/** The ways the match decides (a "Que build?" choice stays the visitor's). */
export function escolhasDaPartida(nodes, ctx) {
  const respostas = {};
  const visita = (lista) => (lista ?? []).forEach((n) => {
    if (n?.kind !== 'condicao') return;
    if (n.cond?.type !== 'escolha') respostas[n.id] = holds(n.cond, ctx);
    visita(n.then);
    visita(n.otherwise);
  });
  visita(nodes);
  return choicesOf(nodes, respostas);
}

/** A "Que build?" choice starts on its first way (the most played archetype comes first). */
export function padraoDasEscolhas(nodes) {
  const out = {};
  const visita = (lista) => (lista ?? []).forEach((n) => {
    if (n?.kind !== 'condicao') return;
    if (n.cond?.type === 'escolha' && !(n.id in out)) {
      out[n.id] = n.id;
      // the rest of the chain is the same fork: its first condition decides
      let o = n.otherwise;
      while (o?.length === 1 && o[0].kind === 'condicao' && o[0].cond?.type === 'escolha') { visita(o[0].then); o = o[0].otherwise; }
      visita(o);
    } else {
      visita(n.otherwise);
    }
    visita(n.then);
  });
  visita(nodes);
  return out;
}

function temCondicaoDeTime(nodes) {
  return (nodes ?? []).some((n) => n.kind === 'condicao' && (n.cond?.type !== 'escolha' || temCondicaoDeTime(n.then) || temCondicaoDeTime(n.otherwise)));
}

function LerPartida({ nodes, onLer }) {
  const { indice } = useCaixa();
  const [partida, setPartida] = useState({ oponente: null, inimigos: [], aliados: [] });
  const [aberto, setAberto] = useState(null);
  const por = useMemo(() => new Map(indice.campeoes.map((c) => [c.codigo, c])), [indice]);
  useEffect(() => { onLer(partida); }, [partida]); // eslint-disable-line react-hooks/exhaustive-deps
  const lado = (chave, titulo, max) => {
    const lista = chave === 'oponente' ? (partida.oponente ? [partida.oponente] : []) : partida[chave];
    return (
      <div className="cx-lado">
        <b>{titulo}</b>
        <div className="cx-lado-retratos">
          {lista.map((cod) => (
            <button key={cod} type="button" className="cx-tira" title={`Tirar ${por.get(cod)?.nome}`}
              onClick={() => setPartida((p) => ({ ...p, [chave]: chave === 'oponente' ? null : p[chave].filter((x) => x !== cod) }))}>
              <Retrato c={por.get(cod)} tam={40} />
            </button>
          ))}
          {lista.length < max && <button type="button" className="cx-mais" onClick={() => setAberto(chave)} aria-label={`Pôr ${titulo.toLowerCase()}`}><Icone nome="mais" /></button>}
        </div>
      </div>
    );
  };
  const titulos = { oponente: 'Oponente de rota', inimigos: 'Time inimigo', aliados: 'Meu time' };
  return (
    <div className="cx-ler">
      <h3>Ler numa partida</h3>
      {!temCondicaoDeTime(nodes) && <p className="cx-sub">Esta guia ainda não muda com os times: os caminhos dela são escolhas suas. Os retratos acendem os ramos das guias que dependem da partida.</p>}
      <div className="cx-lados">
        {lado('oponente', titulos.oponente, 1)}
        {lado('inimigos', titulos.inimigos, 5)}
        {lado('aliados', titulos.aliados, 4)}
      </div>
      {aberto && (
        <Folha titulo={titulos[aberto]} onFechar={() => setAberto(null)}>
          <SeletorCampeao compacto marcados={aberto === 'oponente' ? [partida.oponente] : partida[aberto]} onPick={(c) => {
            setPartida((p) => (aberto === 'oponente' ? { ...p, oponente: c.codigo }
              : { ...p, [aberto]: p[aberto].includes(c.codigo) ? p[aberto] : [...p[aberto], c.codigo].slice(0, aberto === 'inimigos' ? 5 : 4) }));
            if (aberto === 'oponente') setAberto(null);
          }} />
        </Folha>
      )}
    </div>
  );
}

function CartaoSaida({ c, s }) {
  const { cat, irPara } = useCaixa();
  const finais = s.itens.filter((id) => cat.finais.has(id));
  return (
    <article className="cx-saida">
      <header>
        <b>{s.nome}</b>
        <small>{origemDaSaida(s)}</small>
      </header>
      <div className="cx-saida-itens">{finais.map((id, i) => <ItemIcone key={`${id}-${i}`} id={id} tam={34} />)}</div>
      <div className="cx-notas"><Estrelas valor={s.notas?.ia} quem="IA" /><Estrelas valor={s.notas?.autor} quem="Autor" /></div>
      <div className="cx-acoes">
        <button type="button" className="cx-primario" onClick={() => irPara(rota('build', [c.codigo, s.id]))}>Abrir na Build</button>
        {s.arena && <button type="button" onClick={() => irPara(rota('arena', [c.codigo, s.id]))}><Icone nome="luta" /> Arena</button>}
      </div>
    </article>
  );
}

export function Guia({ codigo }) {
  const { indice, irPara } = useCaixa();
  const carga = useCarga(() => (codigo ? carregarCampeao(codigo) : null), codigo);
  const [escolha, setEscolha] = useState({});
  const [lidas, setLidas] = useState({});
  useEffect(() => { setEscolha({}); setLidas({}); }, [codigo]);
  if (!codigo) {
    return (
      <section className="cx-tela">
        <header className="cx-tela-topo"><h1>Guia</h1><p className="cx-sub">De que campeão?</p></header>
        <SeletorCampeao onPick={(c) => irPara(rota('guia', [c.codigo]))} />
      </section>
    );
  }
  if (carga.carregando) return <Carregando />;
  if (carga.erro) return <Falhou erro={carga.erro} />;
  const c = carga.valor;
  const resumo = indice.campeoes.find((x) => x.codigo === codigo);
  const nodes = c.guia?.nodes ?? [];
  const final = { ...padraoDasEscolhas(nodes), ...escolha, ...lidas };
  const nomeSaida = (id) => c.saidas.find((s) => s.id === id)?.nome ?? id;
  const seguido = follow(nodes, final).steps;
  const saidaSeguida = seguido.find((n) => n.decision === 'saida')?.exit;
  const copiar = () => {
    const g = minhas.copiar(localStorage, c, c.guia, c.saidas);
    irPara(rota('minhas', [g.id]));
  };
  return (
    <section className="cx-tela">
      <header className="cx-tela-topo cx-campeao">
        <Retrato c={resumo} tam={72} />
        <div>
          <h1>{c.nome}</h1>
          <p className="cx-sub">{c.titulo} · {(c.rotas ?? []).join(', ')}</p>
          <p className="cx-conclusao">
            {c.saidas.length === 0
              ? 'Ainda não há build publicada: as builds deste campeão não passaram na trava do arquétipo.'
              : c.saidas.length === 1
                ? `Faça ${c.saidas[0].nome}: ${origemDaSaida(c.saidas[0])}.`
                : `${c.saidas.length} builds: ${c.saidas.map((s) => s.nome).join(', ')}. ${saidaSeguida ? `O caminho aceso termina em ${nomeSaida(saidaSeguida)}.` : ''}`}
          </p>
        </div>
      </header>
      {c.saidas.length > 0 && <div className="cx-saidas">{c.saidas.map((s) => <CartaoSaida key={s.id} c={c} s={s} />)}</div>}
      {nodes.length > 0 && (
        <>
          <div className="cx-guia-barra">
            <h2>A guia</h2>
            <button type="button" onClick={copiar}><Icone nome="copiar" /> Copiar para editar</button>
          </div>
          <Arvore nodes={nodes} escolha={final} setEscolha={(f) => setEscolha((e) => (typeof f === 'function' ? f(final) : f))} nomeSaida={nomeSaida}
            onPasso={(n) => n.decision === 'saida' && irPara(rota('build', [c.codigo, n.exit]))} />
          <LerPartida nodes={nodes} onLer={(p) => setLidas(escolhasDaPartida(nodes, contextoDaPartida(indice, p)))} />
        </>
      )}
      <Trilho c={c} />
    </section>
  );
}

function Trilho({ c }) {
  const t = c.trilho;
  if (!t?.arquetipos?.length) return null;
  return (
    <details className="cx-trilho">
      <summary>De onde vem a build ({t.builds > 0 ? `${t.builds} builds reais${t.do_autor ? `, ${t.do_autor} do autor` : ''}` : 'sem builds reais suficientes'})</summary>
      <p className="cx-sub">
        {t.origem === 'reais' ? 'Os arquétipos e os itens vêm das builds deste campeão nas partidas de elo alto.'
          : 'Este campeão tem poucas builds reais: os itens vêm de campeões da mesma subclasse e dano.'}
        {' '}A parte é a fração das builds do arquétipo que usa o item.
      </p>
      {t.arquetipos.map((a) => (
        <div key={a.chave} className="cx-trilho-arq">
          <b>{a.nome}</b> <small>{num((a.parte ?? 0) * 100, 0)}% das builds</small>
          <ul>{a.itens.map((i) => <li key={i.id}><ItemIcone id={i.id} tam={28} /><small>{num(i.parte * 100, 0)}%</small></li>)}</ul>
        </div>
      ))}
    </details>
  );
}

// ---------------------------------------------------------------------------------------------- Minhas guias

export function Minhas({ id }) {
  const { irPara } = useCaixa();
  const [lista, setLista] = useState(() => minhas.listar(localStorage));
  const [erro, setErro] = useState(null);
  const arquivo = useRef(null);
  if (id) return <EditarCopia id={id} />;
  const baixar = (g) => {
    const blob = new Blob([minhas.exportar(g)], { type: 'application/json' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `guia-${g.codigo.toLowerCase()}.json`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  };
  const importar = async (f) => {
    try {
      minhas.importar(localStorage, await f.text());
      setLista(minhas.listar(localStorage));
      setErro(null);
    } catch (e) {
      setErro(e.message);
    }
  };
  return (
    <section className="cx-tela">
      <header className="cx-tela-topo">
        <h1>Minhas guias</h1>
        <p className="cx-sub">Cópias guardadas só neste navegador. Exporte para levar a outro aparelho.</p>
      </header>
      <div className="cx-acoes">
        <button type="button" onClick={() => arquivo.current?.click()}><Icone nome="subir" /> Importar arquivo</button>
        <input ref={arquivo} type="file" accept="application/json,.json" hidden onChange={(e) => e.target.files?.[0] && importar(e.target.files[0])} />
      </div>
      {erro && <p className="cx-erro" role="alert">{erro}</p>}
      {lista.length === 0 && <p className="cx-vazio">Nenhuma ainda. Abra a guia de um campeão e toque em "Copiar para editar".</p>}
      <ul className="cx-lista">
        {lista.map((g) => (
          <li key={g.id}>
            <button type="button" className="cx-lista-abrir" onClick={() => irPara(rota('minhas', [g.id]))}><b>{g.nome}</b><small>{g.campeao}</small></button>
            <button type="button" onClick={() => baixar(g)} aria-label={`Exportar ${g.nome}`} title="Exportar"><Icone nome="baixar" /></button>
            <button type="button" onClick={() => { minhas.apagar(localStorage, g.id); setLista(minhas.listar(localStorage)); }} aria-label={`Apagar ${g.nome}`} title="Apagar"><Icone nome="lixo" /></button>
          </li>
        ))}
      </ul>
    </section>
  );
}

function EditarCopia({ id }) {
  const { cat, irPara } = useCaixa();
  const [g, setG] = useState(() => minhas.achar(localStorage, id));
  const [escolha, setEscolha] = useState({});
  const [menu, setMenu] = useState(null);   // {node} | {node, trocar: true} | {node, depois: true}
  if (!g) return <p className="cx-erro">Esta guia não está neste navegador.</p>;
  const mudar = (nodes) => { const novo = minhas.salvar(localStorage, { ...g, nodes }); setG(novo); };
  const caminho = follow(g.nodes, escolha).steps.filter(isPurchase);
  const ouro = goldOf(caminho.map((n) => n.itemId).filter((x) => x != null), new Map([...cat.itens].map(([k, v]) => [k, { cost: v.custo, components: v.componentes }])));
  const nomeSaida = (sid) => g.saidas?.find((s) => s.id === sid)?.nome ?? sid;
  const fechar = () => setMenu(null);
  return (
    <section className="cx-tela">
      <header className="cx-tela-topo">
        <input className="cx-nome" value={g.nome} aria-label="Nome da guia" onChange={(e) => minhas.salvar(localStorage, { ...g, nome: e.target.value }) && setG({ ...g, nome: e.target.value })} />
        <p className="cx-conclusao">O caminho aceso compra {caminho.length} itens por {num(ouro)} de ouro. Toque num item para trocar, mover ou tirar.</p>
        <p className="cx-sub">Os números da Build são os das builds publicadas; esta cópia guarda a ordem e o ouro.</p>
      </header>
      <Arvore nodes={g.nodes} escolha={escolha} setEscolha={setEscolha} nomeSaida={nomeSaida} onPasso={(n) => (n.itemId != null ? setMenu({ node: n }) : n.decision === 'saida' && irPara(rota('build', [g.codigo, n.exit])))} />
      {menu && !menu.trocar && !menu.depois && (
        <Folha titulo={cat.itens.get(menu.node.itemId)?.nome ?? 'Passo'} onFechar={fechar}>
          <div className="cx-menu">
            <button type="button" onClick={() => setMenu({ ...menu, trocar: true })}><Icone nome="editar" /> Trocar o item</button>
            <button type="button" onClick={() => setMenu({ ...menu, depois: true })}><Icone nome="mais" /> Pôr um item depois deste</button>
            <button type="button" onClick={() => { mudar(moveStep(g.nodes, menu.node.id, -1)); fechar(); }}><Icone nome="pra_cima" /> Mover para cima</button>
            <button type="button" onClick={() => { mudar(moveStep(g.nodes, menu.node.id, 1)); fechar(); }}><Icone nome="pra_baixo" /> Mover para baixo</button>
            <button type="button" className="cx-perigo" onClick={() => { mudar(removeStep(g.nodes, menu.node.id)); fechar(); }}><Icone nome="lixo" /> Tirar</button>
          </div>
        </Folha>
      )}
      {menu?.trocar && (
        <Folha titulo="Trocar por" onFechar={fechar}>
          <SeletorItem onPick={(itemId) => { mudar(updateNode(g.nodes, menu.node.id, (n) => ({ ...n, itemId }))); fechar(); }} />
        </Folha>
      )}
      {menu?.depois && (
        <Folha titulo="Pôr depois" onFechar={fechar}>
          <SeletorItem onPick={(itemId) => {
            const lugar = placeOf(g.nodes, menu.node.id);
            mudar(insertAt(g.nodes, lugar.addr, lugar.index + 1, newStep(itemId)));
            fechar();
          }} />
        </Folha>
      )}
    </section>
  );
}

// ---------------------------------------------------------------------------------------------- Sobre

export function Sobre() {
  const { indice } = useCaixa();
  const com = indice.campeoes.filter((c) => c.saidas.length).length;
  return (
    <section className="cx-tela cx-sobre">
      <header className="cx-tela-topo"><h1>Sobre</h1><p className="cx-conclusao">Um site para escolher e entender uma build de Wild Rift: que build fazer, o que ela dá agora e o que muda contra cada inimigo.</p></header>
      <h2>De onde vêm os dados</h2>
      <ul>
        <li>Patch <b>{indice.patch}</b>. {com} de {indice.campeoes.length} campeões têm build publicada.</li>
        <li>As builds saem das <b>partidas de elo alto</b> das contas do autor e de contas autorizadas: só contagens (em quantas builds um item aparece), sem nenhuma partida nem nome de jogador.</li>
        <li>Quem tem poucas builds reais recebe a <b>build do arquétipo</b>: os itens que campeões da mesma subclasse e do mesmo tipo de dano usam. O site escreve qual é qual.</li>
        <li>Uma build só é publicada se passar na <b>trava do arquétipo</b>: o arquétipo é um dos que o campeão joga e pelo menos 70% dos itens estão no trilho dele.</li>
      </ul>
      <h2>O que é contado e o que é simulado</h2>
      <ul>
        <li><b>Contado:</b> os itens, a parte de cada um, a página de runas e os feitiços mais usados.</li>
        <li><b>Calculado:</b> os status minuto a minuto (o ouro e a experiência de um ritmo padrão, 700 por minuto), as habilidades no nível e a resistência contra cada inimigo.</li>
        <li><b>Simulado:</b> as lutas da Arena, que rodam no seu navegador com o mesmo motor do app do autor e as IAs que ele treinou (a última versão aceita de cada campeão). Um modelo é um modelo: serve para comparar builds, não para prever uma partida.</li>
      </ul>
      <h2>O que fica no seu aparelho</h2>
      <p>As suas cópias de guias ficam só neste navegador. O site não tem servidor, não guarda nada de quem visita e não usa cookies.</p>
      <p className="cx-aviso">Este site não é afiliado à Riot Games nem endossado por ela. Wild Rift e League of Legends são marcas da Riot Games, Inc.</p>
    </section>
  );
}
