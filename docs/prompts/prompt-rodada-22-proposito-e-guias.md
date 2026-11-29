# Rodada 22 — Propósito de build e Guias como objeto próprio (builds ramificadas)

> Prompt para o Claude Code, no branch `main`, depois da 21. Usa as IAs da liga; o treino em massa pode seguir rodando.
> Leia o `CLAUDE.md` e os docs das rodadas 9 (Parte 7, Guias), 14, 16, 19 e 20.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-22.md`.
>
> **Anexo do usuário:** `docs/relatorio-usuario-ornn.md`, o relatório que ele escreveu à mão sobre a melhor build da
> IA para o Ornn. É o modelo do que o app deve produzir sozinho (Parte 5).

## O que o usuário viu
- **As builds geradas não têm propósito.** Não é arquétipo; é propósito sinérgico. Exemplos:
  - atiradores com Manto da Meia-Noite ou Anjo Guardião como 1º item;
  - Terminus de 2º num campeão que nem dá dano mágico.
- **Os testes contra arquétipos são genéricos demais** e não ajudam contra casos reais.
- **As builds lineares** são boas para comparar, mas limitadas em matchups e estilos.
- **Guias devem ser um objeto à parte:** builds ramificadas, que chamam outras builds pelas condicionais.
  - A tela mostra só os pedaços que mudam.
  - Os ramos se **reconectam** ao núcleo quando os últimos itens voltam a ser iguais.

## Parte 1 — Propósito da build (o que ela tenta fazer)
> **Da Rodada 21.b:** os propósitos **descobertos** (Parte 5 dela) e os pesos **aprendidos** por função (Parte 3 dela)
> são o ponto de partida. O seed abaixo só completa o que eles não cobrirem e serve de reserva. A coerência e a nota
> dos casos reais usam os pesos aprendidos quando validados.

- **Propósitos no seed `propositos_7_3f.yml`**, cada um com:
  - a **condição de vitória**: o que precisa medir bem;
  - os **status que precisa**;
  - o **ritmo**.
- **Exemplos para o rascunho:**
  - "dano sustentado por ataques" (atirador);
  - "rajada";
  - "linha de frente que inicia" (o Ornn do relatório: spammar a ultimate em luta, segurar 4 inimigos, fugir com
    velocidade);
  - "duelista de rota lateral" (split);
  - "controle e proteção";
  - "anti-carregador".
- **Propósitos de cada campeão:** pelo kit (as razões da ficha, `ChampionProfiles` e o "aproveita o kit?" da Rodada
  19), pelas guias e builds com fonte, e pela meta. Um campeão pode ter mais de um propósito.
- **Coerência da build com o propósito** (uma nota de 0 a 100, com o detalhe por item):
  - **sinergia de status:** o item dá o que o kit e os outros itens convertem. Terminus dá dano mágico ao atacar; num
    campeão sem nada que use isso, vale só pelos status crus;
  - **sinergia entre itens:** o que um item multiplica do outro. Use a função "trocar e recalcular a build inteira" da
    Rodada 8: o "efeito nos outros itens e runas";
  - **ordem:**
    - os 2 primeiros itens e a bota são o que quase sempre se fecha numa partida vencível (observação do usuário);
    - eles precisam entregar o pico do propósito. Itens de resposta pura, como um 1º item só defensivo num atirador,
      só sobem se a resposta for necessária no contexto (Parte 2);
  - **ritmo de ouro por função:** atiradores com mais ouro por minuto que os outros (seed, pela meta se houver).
- **A busca (Descoberta, calculadora, Atlas) passa a filtrar e pesar pelo propósito:**
  - a busca parte das builds da meta chinesa e das guias com fonte (mais cedo na busca, como o usuário pediu);
  - nenhum item é proibido, mas uma build incoerente só aparece se vencer as coerentes por margem nos testes do
    contexto, marcada "fora do propósito".
- 🎯 **Testes:**
  - um atirador não recebe Manto da Meia-Noite nem Anjo Guardião de 1º item sem contexto que peça;
  - Terminus perde valor num campeão sem dano ao atacar;
  - o Ornn tem "linha de frente que inicia" entre os propósitos.

## Parte 2 — Testes contra casos reais, não arquétipos
Os testes de build passam a usar **adversários reais prováveis**, em vez do boneco de arquétipo:
- **Composições inimigas:** amostradas pela meta (presença por rota) e pela progressão de builds (Rodada 19), nos
  minutos-chave.
- **Lutas** com as IAs da liga e os estilos (Rodada 21):
  - rota 1x1 contra o adversário de rota provável;
  - 2x2;
  - luta de equipe pequena;
  - fuga.
- **A medida segue o propósito.** Ex.: "linha de frente que inicia" mede quantas vezes inicia, quantos inimigos
  segura, por quanto tempo, e se o time vence a luta (com a ultimate no tempo de recarga real).
- **Os bonecos da Efetividade continuam** como teste controlado. A **nota de build** passa a vir dos casos reais,
  ponderados pela presença.
- **Ritmo:** cada caso roda na build "padrão", "atrás" e "à frente" (o relatório do usuário: "não pode ficar atrás com
  essa build").
- **Matchups contra todos os campeões da rota:**
  - a campanha passa a medir duelos de rota contra **todos os campeões com presença na rota** (meta; sem meta, todos
    os que têm a rota no seed), com as builds prováveis deles e as IAs da liga;
  - o peso de cada duelo é a presença;
  - hoje os `duelos` da `nota_builds` estão desligados (peso 0) e a campanha só mede contra bonecos genéricos: ligue,
    com orçamento (os N mais presentes no rápido, todos no completo);
  - as tabelas do draft reaproveitam essas medidas, em vez de medir de novo.

### Builds naturais × builds de ciência
A campanha entrega **duas listas separadas** por campeão:
- **Naturais:** coerentes com o propósito (Parte 1), dentro da progressão provável (Rodada 19) ou da meta. São as que
  aparecem por padrão nas guias, no site e no Draft e partida.
- **Ciência:** as exóticas que venceram as naturais por margem nos casos reais, mas estão fora do propósito ou da
  progressão. Ex.: o Ornn de crítico, se um dia vencer.
  - Ficam numa aba "Ciência", com o motivo medido de terem vencido, a margem e a confiança.
  - Também com o aviso "a conferir no jogo".
  - **Nunca entram na guia padrão** sem o usuário promover.
- **A busca gasta o orçamento** principalmente nas naturais (ex.: 80%) e reserva uma parte para explorar a ciência
  (configurável).

## Parte 3 — Guias como objeto próprio
Hoje a guia (Rodada 9) é uma árvore de condições com folhas de decisão, gravada em `build_guide`. Passa a ser **uma
build ramificada**:
- **Modelo:** um grafo de passos de compra, sem ciclos. Cada nó é um item, componente, bota, runa ou uma **build
  chamada** (uma referência a outra build salva, cujos itens entram a partir dali).
- **As arestas têm condições:** as da Rodada 9 e mais:
  - o adversário de rota;
  - a composição: dano mágico ou físico, cura, escudos, linha de frente, split;
  - o estilo de jogo;
  - à frente ou atrás;
  - o minuto;
  - o item que o inimigo fechou;
  - a rota.
- **Núcleo e ramos:**
  - o núcleo é o caminho padrão;
  - um ramo diverge numa condição e **reconecta** ao núcleo quando, a partir de algum ponto, os itens restantes do
    ramo e do núcleo são iguais;
  - a reconexão é detectada sozinha ao salvar, comparando os sufixos.
- **Exibição:**
  - o núcleo numa linha, com os ícones;
  - cada ramo aparece **só com o pedaço que muda**, desenhado como desvio e volta ao núcleo;
  - com a condição escrita: "se o adversário de rota tem Quebra-Cascos: Égide no lugar de X";
  - toque num ramo mostra a build completa daquele caminho.
- **Origem das guias:**
  - **à mão:** o editor da Rodada 9, agora com o grafo;
  - **montada pelo app:** a melhor build de cada caso real (Parte 2), fundidas. Casos que dão o mesmo começo viram
    núcleo; o que difere vira ramo com a condição que separa os casos.
- **As builds lineares continuam** como estão (Builds, comparações). A guia **gera** builds lineares sob demanda, um
  caminho por vez, para comparar.
- **Quem usa as guias:**
  - a partida simulada, que relê a guia a cada compra (a pendência da Rodada 9 fica resolvida aqui, com o estado do
    mundo);
  - o Draft e partida: a guia do aliado, lida com o que o usuário informa;
  - o Atlas;
  - o site.
- **Migração:** as guias antigas viram guias novas sem perda. Teste com as salvas.

## Parte 4 — Recomendar guias, não builds inteiras
- **A Descoberta e a calculadora devolvem uma guia:** o núcleo dos 2 primeiros itens e a bota, com os ramos pelos casos
  reais. Não uma build linear.
- **Entrega aos poucos:** o núcleo sai primeiro e os ramos vão chegando conforme os casos terminam. É o "ir entregando
  pouco a pouco" do usuário, com o progresso no sino.
- **Composição dos dois lados:** quando há draft (Rodada 20), a guia é reduzida aos ramos daquela partida. Isso reduz o
  raio da busca e melhora a resposta.

## Parte 5 — O relatório da guia (como o do usuário)
Para cada guia, um relatório gerado das medidas, nas seções do relatório do usuário:
- **Propósito e como jogar:** em uma linha, do propósito e das medidas. Ex.: "inicia a luta com a ultimate a cada X s;
  segura N inimigos por Y s".
- **Matchups bons e ruins:** os casos reais em que a guia vence ou perde, com o porquê medido. Ex.: "perde para quem tem
  Quebra-Cascos e vence o 1x1: falta Égide"; "ruim contra quem ataca rápido com proteção ao lado".
- **Pontos fracos de itens:** o que a guia não cobre. Ex.: "sem corte de cura até o 4º item"; "sem bota de Armadura".
- **Constância:** as passivas e runas de **recarga longa** de que a guia depende, e quanto o poder oscila com elas
  prontas ou não. O usuário descreveu como "virar dois campeões diferentes de tempos em tempos": meça o poder com e sem
  elas prontas.
- **Depende de ritmo:** a nota atrás, padrão e à frente.
- **Contra split:** a medida contra um duelista de rota lateral.

Cada frase vem de um modelo de texto com o número e a fonte da medida, sem texto inventado.

🎯 Para a melhor guia do Ornn, compare o relatório gerado com o anexo do usuário: o que bate, o que não bate e o
porquê. Registre no doc.

## Parte 6 — Caso do usuário: o Ornn do print
**Anexos:**
- `docs/casos/caso-ornn-21min-akshan.yml`: a partida, os 10 jogadores, os itens lidos do print, as runas do Ornn e a
  pergunta;
- `capturas/ao-vivo/placar-ornn-akshan.png`: o print.

**Antes de começar:** os campeões marcados `?` ou "provável" no caso precisam da confirmação do usuário. Se ainda
estiverem assim, rode com os prováveis e registre que falta confirmar.

**Pergunta:** com os 3 primeiros itens fixos (o Coração de Aço com 109 acúmulos, Desespero Eterno e Resplendor Vazio) e
as mesmas runas, qual a melhor **bota + 2 últimos itens** contra **esta** composição, com os itens que ela tinha?
- **Candidatos:**
  - **a build real:** Passos de Mercúrio, Força da Natureza, Gema Ardente;
  - **a hipótese do usuário:** Esmagadores Acorrentados → Duplaguarda de Amaranto → Manto da Aurora;
  - **as melhores da busca guiada**, só nos 3 espaços livres.
- **Inimigos:** com os itens do print (aos 21:36) e, numa segunda medida, com a progressão provável deles até 25 min.
  Ex.: o Akshan já com Lorde Dominik, e o que ele fecharia depois.
- **Medidas pelo propósito "linha de frente que inicia":**
  - quanto o Ornn sobrevive ao Akshan e ao mago de explosão juntos;
  - quantas vezes inicia com a ultimate e quantos segura, e por quanto tempo;
  - se o time aliado do print vence a luta 5x5 com cada candidato (a Arena com o mapa, as IAs da liga, várias
    sementes);
  - a ordem das compras (qual dos três fechar primeiro, pelo ouro do Ornn no print) também conta.
- **Saída:**
  - a tabela dos candidatos com as medidas e a confiança;
  - o porquê em frases medidas (ex.: "Duplaguarda: +X s vivo contra o Akshan de Lorde Dominik; Manto da Aurora: +Y");
  - se a hipótese do usuário perde para outra, o que a outra faz melhor.
- **A guia do Ornn (Parte 3) ganha um ramo** se o caso pedir: "composição com 3+ de dano mágico e atirador com
  penetração de Armadura → ...", com o ramo reconectando ao núcleo.
- 🎯 **Teste de regressão:** o caso vira um teste fixo. Com as mesmas sementes, a ordem dos candidatos não muda entre
  rodadas, a menos que fichas ou IAs mudem (aí o teste mostra a diferença, para revisão).

## Parte 7 — Teste em massa de uma guia (a nota da guia)
**A ideia do usuário:** testar **uma guia** em massa é muito mais viável que buscar builds. É um campeão só, com as
builds fixas que a guia manda para cada matchup. O escopo encolhe, e dá para testar contra muitas matchups e muitas
composições. O resultado é uma **nota de guia**, comparável entre guias.

- **A matriz do teste:**
  - **adversários de rota:** todos com presença na rota (meta), com as builds prováveis deles;
  - **composições inimigas:** amostradas pela meta, inclusive as "exóticas" com presença baixa, mas não zero;
  - **ritmo:** atrás, padrão e à frente;
  - **minutos-chave:** os do seed (ex.: 8, 14, 20, 26).
  - Em cada célula, **a guia escolhe o ramo sozinha pelas condições dela**, como faria na partida. A célula mede a
    build daquele caminho, com as medidas do propósito (Parte 2) e as IAs da liga.
- **A nota da guia:**
  - a média pesada pela presença;
  - a **robustez**: o percentil baixo e as piores células, com o porquê;
  - a **cobertura**: em quantas células um ramo da guia respondeu melhor que o núcleo, e em quantas faltou um ramo
    (o núcleo perdeu feio e nenhum ramo cobria).
  - **"Falta um ramo aqui"** vira uma sugestão: a melhor resposta medida para aquele grupo de células, com a condição
    que o separa.
- **Comparar guias:** duas ou três guias do mesmo campeão na mesma matriz, com as mesmas sementes, lado a lado:
  - a nota;
  - a robustez;
  - as células em que cada uma vence;
  - onde diferem.
  - Usa as builds fixas, então é barato. Meça e registre o tempo de uma guia do Ornn no orçamento rápido e no completo.
- **Reaproveitamento:** a matriz fica guardada por patch. Mudar um ramo só refaz as células em que aquele ramo é
  escolhido.

### Caso do usuário: o Coração de Aço contra dano em % da Vida máxima
Da conversa do usuário com um espectador (o vídeo dele sobre o Ornn):
- O Coração de Aço é o jeito mais simples de carregar com o Ornn até Lenda/Monarca. Mas quase sempre há no time inimigo
  alguém com **dano em % da Vida máxima**, que pune quem empilha Vida.
- **As duas respostas dele:**
  1. **Matar antes:** mais dano, com Coração de Aço + Égide de Fogo Solar + corte de cura.
  2. **Escudos que escalam com a Vida máxima,** para não ser explodido: Rookern + a bota de Armadura evoluída (os nomes
     como estão na loja). **Anti-escudo é bem mais raro** que penetração percentual de resistência e dano em % da Vida
     máxima.
- **O que fazer:**
  - **Contra-escolha:** acrescente a `contra_mecanicas_7_3f.yml` a vulnerabilidade "Vida máxima alta, pouca resistência
    e sem escudo → punida por dano em % da Vida máxima" e as respostas "matar antes" e "escudo proporcional à Vida".
    Registre também a raridade do anti-escudo, medida pelas fichas e pela loja.
  - **Monte três guias do Ornn:**
    - **A:** a guia padrão de Coração de Aço, sem ramo para isso;
    - **B:** A + o ramo "inimigo com dano em % da Vida máxima → resposta 1";
    - **C:** A + o ramo "inimigo com dano em % da Vida máxima → resposta 2".
  - **"Inimigo com dano em % da Vida máxima"** é uma condição lida das fichas (`vida_max_alvo` nas habilidades) e dos
    itens prováveis dele (progressão), sem nome de campeão.
  - **Rode o teste em massa e compare A, B e C.** O relatório diz se os ramos valem, em que composições cada resposta
    é melhor (ex.: a 2 quando há também anti-cura, ou quando o dano em % vem de vários inimigos) e se existe uma
    resposta melhor que as duas.
  - Escreva o resultado de forma que o usuário possa usar no vídeo seguinte: os números e a explicação curta.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão ou item por nome no código: propósitos, vulnerabilidades e punições são seed e campos.
- Builds, guias, IAs e cenários salvos continuam abrindo.
- Textos em pt e en.
