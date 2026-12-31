# Ao vivo: sugestões das partidas reais, meu plano e a página do OBS (28/12/2026)

Pedido do usuário: um layout dinâmico no OBS com a build e as runas da partida, acompanhando o draft e o plano que ele
monta. Só no app local (nem o site nem a versão pública têm estas rotas). Tudo é informado com o mouse no PC ou, desde 29/12, lido
do celular (`docs/ao-vivo-celular.md`).

## O que a tela sugeria antes, e agora

As telas do Ao vivo ainda usavam a progressão antiga (Descoberta, builds salvas, guias da IA). Dos 60 itens sugeridos
numa partida de exemplo, 26 eram comprados por menos de 10% dos jogadores reais daquele campeão.

`arena/progressao/RealProgression` monta a mesma cadeia "o que tem → próximo item" só com as builds das partidas
confirmadas (`TrackService.realBuilds`), com a bota no lugar em que se compra. Medido tirando a partida de fora
(`RealProgressionReportTest`, `-Dlive.report=<cópia do banco>`; 2.071 builds, 208 partidas, 8.336 compras):

| Acerto do próximo item | Antes | Agora |
|---|---|---|
| 1º palpite | 8,5% | 35,8% |
| entre os 3 primeiros | 17,2% | 61,7% |
| entre os 3 primeiros, do 3º item em diante | 19,4% | 52,1% |

O Atlas, os bancos das IAs e as tabelas do draft continuam com o modelo antigo: trocar mudaria o que eles já mediram.

## O que o usuário informa e o que vem preenchido

Obrigatório: só os campeões. O resto é o mais provável, apagado na ficha até ele confirmar ou trocar
(`arena/draft/LikelyService`, `POST /api/draft/provaveis`):

- **Rota**: a atribuição do time (Rodada 20.b), agora com as partidas reais: Golpear diz selva, item de suporte diz
  suporte, o resto se divide pelas outras rotas na proporção do meta. O meta vale 10 partidas (`partidas_do_meta`, EST).
  Só com o meta, o Ornn sozinho no draft saía Suporte 77%, contra 9 de 117 partidas reais.
- **Feitiços e runas**: a página e o par mais usados naquela rota (3 partidas ou mais; menos que isso, a regra antiga).
- **Itens**: a cadeia acima, com o que já foi comprado e o time inimigo.

## Meu plano

`frontend/src/livePlan.js` (puro) e `components/LivePlanPanel.jsx`. O plano é uma guia pequena guardada na partida
(`game.plan`): os mesmos nós da árvore das guias. Parte da build mais usada, de uma guia ou do plano que o usuário já
guardou contra aquele adversário, e segue o draft até ele mudar algo.

- **"E se…"** abre outro caminho, que nasce como cópia do padrão: na frente, atrás, um inimigo fez um item, passou do
  minuto, ou uma frase do usuário (condição `situacao`, que só ele marca; nas simulações vale sempre "não").
- **O ramo ativo**, nesta ordem: o clique do usuário; um item dele que só existe num ramo; o que ele informou da
  partida (o Mordekaiser fez Liandry); o padrão.
- **As runas** são as confirmadas na ficha; editar no plano muda a ficha também.
- **"Guardar no meu guia"** põe o plano em "Meus planos", guia privada do campeão, um caminho por adversário. Na próxima
  partida contra ele, o plano já aparece.

### Em dois lados, com as posições à vista

Em tela larga (1000 px ou mais) a tela tem dois lados: à esquerda a partida, à direita "Meu plano" e "Cena do OBS", que
ficam parados enquanto a partida rola. Em tela estreita vira uma coluna só.

- **Posição**: cada item diz "1º", "2º"…, "Bota" ou "p/ o 3º" (componente), contando só os itens completos do caminho
  (`guideTree.slotsOf`, `components/guide/Slots.jsx`). Ao escolher ou trocar um item, uma faixa em cima da loja mostra a
  build com o lugar aberto. As guias usam o mesmo, em todos os ramos.
- **Arrastar** (`dragSteps.js`, `guideTree.moveTo`): os itens mudam de lugar no plano e na árvore das guias, dentro do
  mesmo caminho ou de um para outro. Soltar em qualquer ponto de um caminho põe o item no fim dele.

### No ar: automático, partida, draft, fora de partida e pausa

A faixa "No ar" (`components/obs/Broadcast.jsx`) fica no topo de todo o Ao vivo, na lista e dentro de qualquer partida: ela
é da transmissão, não de uma partida. Abrir, fechar ou criar partidas não mexe nela, com uma exceção: criar uma partida
quando a tela é "Fora de partida" volta para o Automático e tira o "na fila".

- **Automático** (o padrão; era a marca "Mostrar o draft sozinho"): segue o celular com a leitura ligada; sem ela, a etapa da
  partida aberta. Qualquer outra tela escolhida à mão vale até voltar para ele.
- **Partida**: a cena de sempre.
- **Draft** (`DraftView.jsx`): cobre a cena inteira com os dois times, os banimentos e, no meio, o último campeão escolhido ou
  banido. Quem é o último fica na partida (`lastPick`), marcado por `liveGame.js › markLast` a cada mudança: trocar a ordem
  das fichas ou fixar uma rota não conta, e um campeão tirado perde o destaque.
  **Campeonato** (30/12, `ChampionshipDraft.jsx`, `obsDraft.js` puro, `cena.draft.estilo`): o outro desenho do draft, escolhido
  em "No ar". Escolhas e banimentos dos dois times numa faixa embaixo; em cima, uma escolha por vez (a última por 14 s, depois
  todas em rodízio, 9 s cada) com o adversário de rota, runas e feitiços, a **build mais usada** (a da página do campeão, com de
  quantas builds reais ela saiu) e a **contra este time**: as trocas de `quando_muda` que as builds reais mostram, acesas, com o
  motivo. É o que os jogadores mudam, não uma prova de que é a mais forte. Na ficha do usuário vale o plano dele, se ele escreveu
  um; o retrospecto dele aparece com 5 partidas ou mais. Ao lado, as rotas frente a frente e o que cada time tem (dano, linha de
  frente, cura, escudos). A faixa e o palco abrem espaço para a câmera cada um por si. Os dados vêm em `fichas` de
  `/api/draft/obs` (`arena/draft/DraftFacts`): lidos ao fundo, porque a página de um campeão leva meio minuto para ser refeita
  depois de uma coleta e a página do OBS pergunta a cada segundo.
- **Análise** (30/12, `docs/ao-vivo-analise.md`): a partida que acabou, em seis partes, com o próximo draft embaixo quando ele começa.
- **Fora de partida** (`OffAir.jsx › Ranks`): sem o mapa coberto e sem a decisão; ficam o letreiro e, no lugar da build, os
  elos da conta nas duas filas, com o saldo da temporada, e "Na fila" quando o usuário liga. Os números são os da última coleta
  (`AccountRankService.standing`), da conta coletada por último ou da escolhida. O jogo só mostra o total de partidas e a
  porcentagem, sem as casas decimais: quando mais de um número de vitórias cabe nela, o saldo é o do meio e leva um "~".
  Um elo ainda sem nome no catálogo usa o último nome lido com os mesmos pontos, ou não aparece.
  Ao lado dos elos, os **itens favoritos** (`myMatches.js › favorites`): os 3 (ou 5, ou nenhum) itens completos e a bota
  presentes em mais partidas, nas últimas 30 do campeão mais jogado ultimamente ou do escolhido, com todas as contas do
  usuário. Não é uma build jogada: em 29/12, das últimas 30 partidas de Ornn só 5 fecharam os cinco itens, e nenhuma se
  repetiu. A bota conta sempre como a versão melhorada, e dois itens que a loja não deixa ter juntos não aparecem juntos.
- **Pausa** (`OffAir.jsx › Pause`): cobre a cena inteira com uma frase e a contagem, que começa no clique. Em zero vira
  "Voltando já" até o usuário voltar, e a cena retorna para a tela de antes. Ao lado passam as análises das partidas reais
  (30/12, `docs/ao-vivo-estudio.md`).

**A transição entre as telas** (`obsBurn.js`, puro; `components/obs/Burn.jsx`): 2,2 s de fogo sobre a tela inteira, com a câmera
e o jogo. Cobre em 0,8 s, a tela troca escondida e o fogo a descobre. São três: o fogo que sobe, o golpe de martelo que abre
em raios e o metal derretido que escorre e esfria. "Uma para cada tela" (o padrão) dá o martelo ao draft, o metal ao fora de
partida e o fogo à partida e à pausa; dá para fixar uma ou desligar. O desenho é pintado em 384 px de largura e ampliado
(uns 4 ms por quadro). O som (rugido, estalos, bigorna) é calculado no próprio app, sem gravação de ninguém; a página do
OBS o toca, com volume e botão de mudo na Cena do OBS, onde "Ver e ouvir" mostra uma na prévia. Se a página não estiver sendo
desenhada, a troca acontece assim mesmo. **O nome do canal** (`cena.transicao.nome`, até 24 letras, vazio por padrão) aparece
sob a marca, cunhado em metal, nas três; ele fica só no banco do usuário.

**O mouse de martelo** da análise (`Hammer.jsx`, `cena.mouse`): a cada clique, uma batidinha na bigorna bem mais baixa que a
transição (`obsBurn.js › tapSound`), e atrás dele um rastro curto de lava que esfria e some
(`sparks.js › pourTrail`, no máximo 90 px). Som, volume e rastro se ligam e desligam na Cena do OBS. A batida foi amaciada em
30/12: ela começa em 8 ms em vez de num estalo, é mais grave (centro do som de 4.761 para 610 Hz, com a mesma altura ao ouvido) e
alterna quatro tons, para não soar repetida.

**O martelo no app e no site todos** (`siteHammer.js` puro, `components/SiteHammer.jsx`): o ponteiro é o do próprio sistema com o
desenho do martelo (sem atraso), que se ergue enquanto o botão está apertado; o clique bate, com fagulhas e um pouco de lava.
Sobre texto e campos continua o ponteiro de escrever; toque na tela não faz nada, e quem pede menos movimento não vê fagulhas. Em
**Aa › Mouse**: martelo com som, martelo sem som ou o ponteiro normal, guardado no navegador.

**Os sons no próprio app** (`stageSound.js` puro, `components/obs/StageSound.jsx`; pedido de 30/12, porque o som que volta do OBS
chega atrasado): as transições, as compras na bigorna e o martelo da análise tocam no app na hora, com o volume da cena vezes
um só deste navegador ("Ouvir aqui os sons da live", em No ar, ligado por padrão). O OBS continua tocando os dele para a live.
- A troca feita no app soa no clique, sem esperar o servidor. Se há várias abas do app, só toca a última olhada.
- Os sons são fabricados assim que a página abre (cada um leva de 60 a 190 ms), aqui e na página do OBS; a troca soa em ~20 ms.
- Toca com Ao vivo aberto. O som do celular e o dos replays já eram ouvidos no app.
- **Cuidado**: se o OBS captura o som do PC inteiro, a live ouve tudo em dobro. "Separar o som" (`docs/ao-vivo-estudio.md`) resolve.

**Os acúmulos do Coração de Aço** ficam sobre o item na build do usuário durante a partida, com um + quando o número pode ter
mais mil (`docs/ao-vivo-celular.md`). Se o item não está no plano, entra na barra mesmo assim.

Draft e pausa cobrem também a câmera, a não ser que "Deixar a câmera à vista" esteja ligado em cada uma. O que está no ar fica em
`cena.ar` e não entra no Ctrl+Z: desfazer um arraste nunca tira a pausa do ar. As regras são puras (`obsScene.js`: `onAir`,
`screenOf`, `secondsLeft`). Voltar para a lista agora salva antes a última mudança da partida.

### A ordem de compra na ficha

Na aba Itens da ficha de cada campeão (`components/HeldItems.jsx`), a build é uma barra como a da loja da Build: arrastar ou
‹ › muda a ordem, ✕ tira, e um clique num item faz o próximo da loja entrar no lugar dele. A bota aprimorada fica no lugar
da bota que ela substitui, em vez de ir para o fim (`liveGame.js`: `buy`, `moveItem`, `swapItem`).

### A loja inteira no plano e no guia (31/12)

`components/ShopWindow.jsx` abre a loja do planejador sobre a página, a mesma da Build: abas, busca, receita e ficha. Fica aberta para
várias compras. No plano, nas hipóteses, nas variações e no guia ("Abrir a loja inteira"). Um componente pode entrar duas vezes, e
`livePlan.js › boughtOf` sabe quais já foram comprados: abre as receitas dos itens prontos e depois conta os soltos. "Mais…"
acrescenta vender um item e esperar um minuto; "E se… › Todos os motivos do guia" traz as condições do guia inteiras.

### Hipóteses

- **Caminho sem motivo**: "+ Hipótese" abre outro caminho com só um nome (condição `hipotese`, uma pergunta própria na
  árvore, "Hipóteses"). Nenhuma leitura a escolhe sozinha: na partida vale com um clique; nas simulações, sempre "não".
- **Solta**: uma build sem lugar no plano (`game.plan.hipoteses` na partida, `hipoteses` na guia, dentro de
  `build_guide.notas`, sem mudar o banco). "Virar caminho" a põe no plano; ⤓ tira um caminho e guarda como solta;
  "Guardar no meu guia" leva as duas coisas. O item arrastado do plano para ela é copiado.
- A campanha de guias testa as soltas junto com os caminhos do usuário (`ownBuilds`). O site nunca as recebe
  (`PublicExporter`, `caixa_api.py`).

### Variações do plano, para drafts parecidos

Pedido de 30/12: depois da partida, anotar o que faria diferente e reencontrar isso quando vier um draft assim. `planVariations.js`
(puro), `components/PlanVariations.jsx`.

- **Na análise**, "Para a próxima vez": parte da build feita ou do plano, com as runas e os feitiços; o usuário troca itens, escreve o
  porquê e escolhe o que faz lembrar dela. Os sinais saem daquele draft (o adversário de rota, a classe dele, e o dano, a cura, os
  escudos e as classes do time inimigo) e são condições de guia, respondidas pelo mesmo `POST /api/guides/respostas`. Cada outro campeão
  inimigo também pode ser marcado.
- **Em Meu plano**, "Você anotou para um draft assim": aparece com o mesmo adversário de rota, ou com metade do que foi marcado, e diz o que se
  repete e se veio de vitória ou derrota. "Usar como plano" troca o plano; "Virar caminho" a põe como mais um. Ela continua guardada.
- É uma hipótese solta de "Meus planos" com `nota` e `contra`, guardada sozinha a cada mudança, sem mudar o banco. A campanha de guias também
  a testa. Nada disso aparece na live, e o site nunca a recebe.
- Metade dos sinais é uma escolha (EST), não uma medida.

## A cena única do OBS

Ideia do usuário: em vez de várias fontes ajustadas no OBS, **uma** fonte Navegador por cima de tudo, com áreas
invisíveis onde o OBS mostra o jogo e a câmera, e o resto controlado pelo app. Link `#/obs/cena`; editor na aba "Cena do
OBS" do Ao vivo (e na lista de partidas, para arrumar antes de abrir uma).

- `frontend/src/obsScene.js` (puro, `test/obsScene.test.mjs`): o que o usuário escolheu (`readScene`) e onde tudo vai
  (`layoutScene`). A conta parte da proporção do jogo, que nunca é esticada: num celular 19,5:9 em 1920 × 1080 sobram 84
  px em cima (letreiro) e 111 embaixo (runas e build). Dois formatos: jogo na largura toda, ou menor com uma coluna
  (câmera em cima, próxima decisão embaixo). A peça arrastada à mão guarda o lugar em frações da tela; "voltar ao
  automático" desfaz.
- `components/obs/SceneView.jsx` é o desenho, o mesmo na página e na prévia do editor (`SceneEditor.jsx`). As peças
  (`components/obs/pieces.jsx`) também servem às fontes separadas. A página inteira muda de tamanho por igual: se a fonte
  for esticada, sobram bordas em vez de runas ovais.
- **As barras abrem espaço para a câmera** (`giveWay`): a área invisível encosta na borda da tela, e o letreiro, a build ou a
  decisão que passaria por cima dela encolhe para o maior pedaço livre, também quando os dois foram postos à mão. O mapa
  coberto não encolhe, porque ele tapa aquele lugar de propósito.
- **Tamanho livre**: toda peça se puxa pelos quatro lados e pelos cantos; Shift no canto mantém a proporção. Se a área ficar
  fora da proporção da imagem, o OBS mostra a imagem inteira e sobra uma faixa (a tela avisa). A peça menor fica sempre
  por cima da maior na prévia, para o jogo não roubar o clique da câmera.
- **Ctrl+Z / Ctrl+Y** (`undoKeys.js`), com botões na prévia: até 100 passos; um controle deslizante arrastado é um passo só.
  Na partida, Ctrl+Z desfaz a última mudança dela; com a cena aberta ao lado, vale a que mudou por último. Num campo de
  texto, a tecla continua sendo do texto.
- **Uma área com link** (30/12): a câmera do VDO.Ninja desenhada pela própria página, sem buraco embaixo
  (`docs/ao-vivo-analise.md`, "A câmera").
- O mapa coberto mostra a próxima decisão, só os campeões ou uma frase. O letreiro repete as frases do usuário e, se ele
  quiser, a partida (confronto, runa, próximo item). A cor de fundo é a do tema.
- A cena fica em `aprendizado › obs_cena` (`api/ObsSceneStore`, `GET` / `PUT /api/draft/cena`); a versão que a página
  pergunta a cada segundo junta a da partida e a da cena.
- **Letreiro com as minhas partidas** ("Falar das minhas partidas", desligado de início): frases contadas das partidas reais
  confirmadas (`myMatches.js › insights`), de todas ou só da última coleta (coletas com menos de 2 h entre uma partida e
  outra são a mesma), do campeão mais jogado, de um escolhido ou de todos. Cada frase tem uma caixa para tirá-la do ar.
  São contagens, não promessas: um item só é elogiado com 10 partidas ou mais de cada lado e 2 erros padrão de diferença;
  um inimigo ("no time inimigo", não na rota), com 5 ou mais; e um número 4 vezes maior que o comum é erro de leitura e
  fica fora. As linhas vêm de `MyMatchesService` (`GET /api/draft/minhas`): só o lado do usuário e os campeões inimigos,
  sem nomes e nunca de um colega.
  **Os itens, em figuras** (`LineParts.jsx`: item, campeão e runa aparecem pela imagem, sem o nome): os 4 mais usados e as
  vitórias com cada um; dano, dano bloqueado, cura, cura tirada e ouro por item, por partida, e o recorde, como o jogo contou
  (a aba Item, a mesma fonte da ficha do item em Partidas › Relatórios); e o que ele compra mais contra dano mágico ou
  físico, só quando a diferença passa de 2 erros padrão. O tipo de dano é o do que bateu no usuário, pelos cortes dos
  relatórios. De cada item só vale o primeiro número de cada tipo, e só se foi lido em 3/4 das partidas: os de baixo se
  perdem na leitura, e não ao acaso (a média das leituras completas da Mobilização Blindada dava 722, contra 1.837).
  Os efeitos comparados com a classe ("passa menos dano que o comum") ficaram fora: não se explicam numa frase curta.
- **Montar pela minha cena** (`obsFit.js`, puro): monta as peças em volta do que já está no OBS. Conectado, lê onde cada fonte
  está desenhada, escolhe o jogo (a fonte já marcada como jogo, ou a maior que não é câmera nem imagem), tira dele as faixas
  pretas, deixa as outras fontes à vista e põe a build, o letreiro e a próxima decisão nos maiores espaços vazios. O que
  não couber fica desligado e a tela avisa. Sem conectar, serve uma imagem da cena inteira: o preto que chega à borda é
  vazio, e o que sobra fora do jogo vira a câmera (um palpite). Nada muda no OBS, e um Ctrl+Z desfaz. "Pôr a página no
  OBS" cria a fonte "Forja" no topo da cena no ar.
- **Alinhar sozinho** (`obsSocket.js`): o OBS 28 ou mais novo traz um servidor WebSocket. Com ele ligado e a senha
  digitada pelo usuário (só na memória da página, nunca salva nem mandada ao servidor do app), o app lê o tamanho da tela
  e das fontes, o usuário diz qual fonte vai em cada área, e "Alinhar no OBS" as põe no lugar sem esticar. "Desfazer"
  devolve a posição anterior. Testado com um OBS falso e com o exemplo de senha da documentação dele; **ainda não com um
  OBS de verdade**. Sem isso, o editor mostra X, Y, largura e altura para copiar.

Isto não toca no jogo: conversa só com o OBS, no mesmo computador, e só quando o usuário clica.

## A lateral do Ao vivo: OBS e chat (31/12)

`components/obs/LiveDock.jsx` fica do lado direito em todo o Ao vivo, com qualquer coisa aberta ao lado: se o OBS está conectado e no
ar, a cena como está saindo, o chat e, na partida, os objetivos.

**Fechar câmera e microfone** é um botão só: a câmera fica coberta na cena do app e, com o OBS conectado, ele troca para a cena sem
microfone que o usuário escolheu na lista de cenas dele. Clicar de novo volta. Sem o OBS conectado, só a câmera fecha, e a tela diz.

## Os objetivos no alto (31/12)

Na partida, a barra da build mostra, no lugar do adversário de rota, o símbolo de cada objetivo e o tempo que falta
(`components/obs/Objectives.jsx`; contas em `liveMap.js › objectivesAhead`, pelas regras de `objetivos_7_3d.yml`). Sem o relógio da
partida, volta o adversário. O primeiro nascimento de cada um é certo; depois, o tempo conta de quando ele foi derrubado, que o app
ainda não vê: é um clique em "Nós" ou "Eles" na lateral, ou a voz. Sem isso a tela diz "nasceu", sem inventar.

## O dano de cada campeão no draft (31/12)

No desenho de campeonato (`ChampionshipDraft.jsx › Damage`, `obsDraft.js › damageOf`): o anel com os três tipos, quanto é fixo e
quanto é por % da Vida do alvo, o nível e os itens do pico de poder, e os itens do núcleo marcados na build. Os tipos vêm das partidas
reais quando há 5 ou mais; fixo ou % e o pico são simulados, e a tela diz.

## Fotos dos campeões

`tools/retratos_wild_rift.py` junta os recortes das partidas confirmadas (`capturas/retratos/`) por aparência e faz de
cada campeão um retrato redondo com a arte do Wild Rift (`seed/campeoes-wr/`, 144 campeões). `/api/champions/icons`
serve esses e, na falta, os antigos de `seed/campeoes/`, que o leitor de partidas continua usando para comparar.

## As fontes separadas

`#/obs` (`pages/Obs.jsx`), um link só: mostra a última partida salva e pergunta ao app a cada segundo
(`GET /api/draft/obs?desde=`, que responde só a versão quando nada mudou). O desenho sai do tamanho da fonte:

| Tamanho | Mostra |
|---|---|
| Tela inteira (1920 × 1080) | o plano todo, com o ramo ativo aceso |
| Quadrado (400 × 400) | o próximo item e a próxima decisão, opaco para cobrir o mapa |
| Faixa (1200 × 150) ou em pé (150 × 900) | runas, feitiços e a build a seguir |

No OBS o tamanho se define na Largura e na Altura das propriedades da fonte Navegador. Arrastar a borda só estica.
O botão "Aparecendo / Escondido" some com tudo sem mexer no OBS.

## Os planos na campanha de guias

`GuideCampaignService.ownBuilds`: os caminhos das guias escritas pelo usuário (nunca as da IA) entram como builds
candidatas ao lado das reais, até 4 por campeão (`planos_do_usuario` em `guias_7_3h.yml`). Um caminho curto é completado
pela build mais usada; com menos de três itens fechados não entra. Passam pela mesma régua: só ganham lugar na guia geral
se vencerem por mais que a sorte. Nenhuma campanha foi rodada com isto ainda.

## Fora, por escolha do usuário

Nada: o leitor de runas da tela de carregamento, recusado em 28/12 ("Sem leitor por enquanto"), foi pedido em 29/12
(`docs/ao-vivo-celular.md`).
