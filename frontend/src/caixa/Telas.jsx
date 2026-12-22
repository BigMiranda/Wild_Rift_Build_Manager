// Rodada 37: the box's own screens. Rodada 38, step 6: only the front door (Campeões) and Sobre are left; a champion
// opens in the app's screens (app.html) with its first site build, on its guides.
import { noApp } from './rotas.js';
import { SeletorCampeao, useCaixa } from './comp.jsx';

// ---------------------------------------------------------------------------------------------- Campeões

/** Where a champion opens: its guides in the app, with its first site build open (the Build tab follows it). */
export function abrirCampeao(c) {
  return noApp('/build/guias', c.builds?.length ? { build: c.builds[0] } : {});
}

export function Campeoes() {
  const { indice, irPara } = useCaixa();
  return (
    <section className="cx-tela">
      <header className="cx-tela-topo">
        <h1>Que build faço com este campeão?</h1>
        <p className="cx-sub">Escolha um campeão: abrem as guias dele e a build do site, com todas as abas de Build. Patch {indice.patch}.</p>
      </header>
      <SeletorCampeao onPick={(c) => irPara(abrirCampeao(c))} />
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
      <p>As suas builds, guias, cenários da Arena, drafts e marcações nas fichas ficam só neste navegador. O site não tem servidor, não guarda nada de quem visita e não usa cookies.</p>
      <p className="cx-aviso">Este site não é afiliado à Riot Games nem endossado por ela. Wild Rift e League of Legends são marcas da Riot Games, Inc.</p>
    </section>
  );
}
