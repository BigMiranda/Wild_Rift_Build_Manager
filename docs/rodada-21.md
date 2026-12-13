# Rodada 21: IA que generaliza, treino em massa, IA padrão e objetivos visíveis

Prompt de 20/11/2026, a partir do `main` em ce5dcb6 (depois da Rodada 20.b). Lê o `CLAUDE.md` e as rodadas 1 a 3 (a
rede, o `Trainer`, o `ArenaChain`), 7 (Parte 6, o Automático), 18 (Parte 2b, as IAs de classe) e 19 (a progressão).
Nenhuma regra de luta mudou: os golden (`ArenaRegressionTest`, `ArenaPolicyMigrationTest`) continuam os mesmos.

**A pergunta do usuário:** o treino consegue uma IA que lida com vários tipos de campeão e várias formas de jogar?

## Parte 1: medir a generalização, antes de mudar (✅)

**O banco de validação** (`ia_validacao_7_3f.yml`, `arena/league/LeagueModel.bank`, `LeagueService`), fixo e nunca usado
no treino (sementes próprias; o treino em liga tira estes adversários do seu sorteio):

- **adversários:** 2 campeões de cada uma das 7 classes, pela ordem presença na meta (`data/meta/meta.json`, o maior das
  rotas) → qualidade da ficha → nome; só campeões com ficha. Com a meta importada hoje: Tanque Nautilus e Leona, Lutador
  Darius e Lee Sin, Assassino Master Yi e Yasuo, Mago Seraphine e Sylas, Atirador Caitlyn e Kai'Sa, Controlador Thresh e
  Blitzcrank, Especialista Graves e Cho'Gath. `fixos:` no seed troca a escolha de uma classe;
- **builds:** amostradas pela progressão natural (Rodada 19, `ProgressionService.sample`) aos 6, 12 e 20 minutos, contra
  o adversário da luta; runas, feitiços e ritmo de ouro/XP da primeira build salva do campeão (sem nenhuma: a base
  sintética da campanha, 700/700);
- **4 tipos de luta:** `rota` (1x1 numa rota do mapa inteiro, entre as torres externas, com tropas e torres no minuto da
  luta, sem visão; Barão, meio e Dragão em rodízio — `RiftTemplates.laneDuel`); `aberto` (1x1 na rota única, sem zona
  segura); `dupla` (2x2: o aliado de cada lado vem de outra classe do banco); `fuga` (quem foge começa com 40% de Vida,
  2600 da zona segura do seu lado, o outro 350 atrás com a Vida cheia; semente par o jogador foge, ímpar persegue);
- **3 sementes** por combinação: 7 × 2 × 3 minutos × 4 tipos × 3 = **504 lutas**, 18 por célula (classe adversária ×
  tipo de luta). Uma IA de classe joga, em rodízio, os 2 primeiros campeões da sua classe na mesma ordem.

**Êxito** = vitória limpa (o lado vence, o jogador vivo, todo inimigo morto); na fuga em que o jogador foge, chegar vivo à
zona segura também conta. Cada luta é preparada uma vez e jogada com a IA e com o **Tático** (mesmos lutadores, posições
e builds; todos os outros com o Tático, fixo, para a matriz não mudar com as IAs salvas). Determinístico em qualquer
número de threads. O `Gym` ganhou o mapa inteiro (`Episode.rift`).

**Tabela `ai_validation`** (schema v33): a matriz de cada IA, quem jogou, a impressão do banco (seed + campeões), o hash
da ficha, o patch e o tempo. **Relatório:** `LeagueReportTest` (opt-in `-Dleague.report=data/ornn-planner.db`, numa
cópia; `-Dleague.owners=`, `-Dleague.seeds=`, `-Dleague.threads=`).

**"No cenário em que treinou"**: o cenário salvo com o nome do registro (ou um salvo cujo nome começa o do registro,
como os da cadeia "… · Soldado v8.1"), 18 vezes com as posições deslocadas como o treino deslocava, a IA contra o Tático
no mesmo lugar, medido pelo **objetivo do treino** (o `win_fast` "melhor que o Tático" que o treino otimizou). As IAs de
classe usam os campeões com que a Rodada 18 as treinou (`jogadores_do_treino` no seed), com a build da progressão aos 15
minutos, no lugar 0 de "Darius ganha de Ornn".

### Linha de base (20/11/2026, banco de hoje, 18 threads; detalhe por célula em `docs/rodada-21/linha-de-base.md`)

| IA | êxito no banco | Tático no banco | diferença | no cenário de treino: vitória IA / Tático; melhor que o Tático | s |
|---|---|---|---|---|---|
| Darius v22 | 79,4 | 82,1 | −2,8 | (cenário "Novo cenário" não está mais salvo) | 39 |
| Mordekaiser v3 | 42,3 | 56,0 | −13,7 | (não salvo) | 20 |
| Ornn v121 | 61,3 | 72,2 | −10,9 | (não salvo: "Luta da partida aos 2:39") | 22 |
| Rumble v49 | 57,5 | 72,8 | −15,3 | 11% / 0%; **61%** | 16 |
| Yasuo v5 | 77,4 | 88,5 | −11,1 | (o cenário salvo não tem o Yasuo) | 12 |
| classe Assassino v1 | 46,4 | 58,5 | −12,1 | 0% / 0%; **61%** | 11 |
| classe Atirador v1 | 25,8 | 36,1 | −10,3 | 28% / 28%; 56% | 12 |
| classe Controlador v1 | 21,8 | 26,8 | −5,0 | 0% / 0%; **83%** | 15 |
| classe Especialista v1 | 33,3 | 36,7 | −3,4 | 0% / 0%; **83%** | 14 |
| classe Lutador v1 | 42,9 | 58,7 | −15,9 | 0% / 0%; **97%** | 19 |
| classe Mago v1 | 21,4 | 25,2 | −3,8 | 0% / 11%; 39% | 11 |
| classe Tanque v1 | 26,8 | 29,0 | −2,2 | 0% / 0%; 50% | 14 |

**Leitura.** Todas as 12 IAs em uso ficam **abaixo do Tático** no banco (−2 a −16 pontos), e a pior coluna é a fuga (a
IA de classe Tanque: −31 pontos na fuga, +5 a +7 na rota e no aberto): elas aprenderam a vencer **aquele** adversário
naquela luta (a Lutador "melhor que o Tático" em 97% do seu cenário). É o sobreajuste que a revisão apontou.

**Um achado que explica parte da diferença:** a rede zerada **não** jogava igual ao Tático, ao contrário do que a
`NeuralPolicy` promete ("zero weights == Tactical"): ela decide a cada 0,1 s e o Tático a cada passo (0,02 s). No banco,
uma rede zerada da classe Lutador fez 41,1% contra 46,4% do Tático: −5 pontos só pela demora em decidir. As IAs salvas
continuam com 0,1 s (o golden das IAs não muda); as da liga decidem a cada passo (`Weights.interval = 0`, Parte 2), e o
teste `zeroLeagueNetworkPlaysExactlyLikeTheTacticalRules` confere a igualdade célula a célula.

## Parte 2: treino em liga, estilos como entrada (✅)

O `Trainer` (estratégia evolutiva) é o mesmo; ele só ganhou `Evaluator.generationStart(g)`, chamado antes das lutas de
cada geração, e passou a perturbar a rede pelo seu próprio formato (`Network.withWeights`). O que muda é **de onde vêm
os episódios** (`arena/league/LeagueTrainer`, seed `treino_liga_7_3f.yml`):

- **pool sorteado a cada geração** (12 lutas por padrão; cada candidato joga todas), da semente da geração: adversários
  de todas as classes (classe sorteada por igual, depois o campeão; ficha A, B ou C; os adversários do banco ficam de
  fora, `exclui_banco`), minutos de 3 a 25, builds pela progressão (20% puxadas para outro arquétipo: a build "errada"
  provável), 30% com outro feitiço e outra runa fundamental, os 4 tipos de luta do banco (as mesmas posições), e na
  fuga a Vida de quem foge sorteada de 30% a 100%;
- **currículo**: os pesos dos tipos de luta vão do começo (`rota` 0,6, `aberto` 0,3, `dupla` e `fuga` 0,05) ao fim
  (0,25 cada), e o teto dos minutos sobe de 10 a 25;
- **adversários em liga**: o Tático (0,4), as IAs aceitas dos adversários (a do campeão, senão a da classe; 0,3) e o
  **salão** (0,3): as 4 últimas versões da própria IA e ela mesma de 5 gerações atrás (self-play);
- **seleção**: a cada 2 gerações a rede joga 24 lutas fixas do mesmo sorteio (outra semente, o fim do currículo, todos
  com o Tático); a melhor geração por recompensa média é a escolhida;
- **aceite pela matriz inteira** (`LeagueModel.accept`, `aceite` no seed): a média acima da IA em uso (`media_acima: 0`)
  e nenhuma célula pior que 15 pontos (`pior_celula`). Sem IA em uso, a referência é o Tático nas mesmas lutas.
  Recusada, a versão fica salva com `accepted = false` e o motivo; a anterior continua valendo.

**Estilos como entrada: Observation schema 4.** O vetor do schema 3 (241 entradas) fica no começo, intacto, e o estilo
pedido vai no fim, um entre seis (`padrao`, `agressivo`, `cauteloso`, `enrolar`, `fugir`, `farmar`; sem pedido =
`padrao`), lido de `Arena.Input.style`. Uma rede joga todos os estilos; a recompensa de cada um é uma soma de termos
medidos na luta (`StyleReward`; termos e pesos no seed: vitória, vitória limpa, rapidez, dano, Vida, viveu, chegou à
zona e quão cedo, inimigos presos × segundos, controle aplicado, ouro, vantagem de Vida). "Enrolar" pontua inimigos
presos × segundos com o jogador vivo e a Vida preservada; "fugir" pontua chegar à torre (e cedo); o "padrão" é o
objetivo das IAs de antes (vencer rápido), e sair da luta para a torre não ajuda (`chegou: −300`).

Três decisões que mudaram no caminho, cada uma medida:

1. **Decidir a cada passo.** As IAs da liga decidem a cada passo livre, como o Tático (`NeuralPolicy.everyStep`,
   `Weights.interval = 0`), e então pesos zero são exatamente o Tático (Parte 1). As salvas continuam a cada 0,1 s.
2. **O "padrão" codificado também.** Com o "padrão" como tudo zero, nenhum peso mexia só nas lutas padrão; a rede
   aprendia "fugir sempre" e o teste "fugir chega mais que padrão" empatava (13 × 13).
3. **O estilo ligado direto às saídas** (`Network.skip`: as 6 entradas de estilo somam um peso por ação, 6 × 38). Pela
   camada oculta (tanh) "fugir só quando pedido" exige mudanças coordenadas que a estratégia evolutiva acha devagar: com
   40 gerações a rede continuava fugindo nos dois estilos. Com a ligação direta, na mesma posição (Vida cheia, o rival
   350 atrás): **fugir chega 15 de 16, padrão 11, o Tático 4** (só recuar: 16). Uma rede salva antes não tem essa
   ligação (`skip` nulo): continua igual. Uma rede do schema 3 de onde um treino de liga parte ganha a ligação zerada.

**IAs salvas no schema 3** continuam abrindo: a migração põe as entradas novas com peso zero, e a rede lê qualquer
estilo como lia a luta (o "padrão"); o banco deu os **mesmos números** com o schema 4 (linha de base refeita). O
`ArenaPredictionTest` confere a versão 4 e o tamanho.

**Testes** (`LeagueTrainingTest`, banco novo com o catálogo do seed): uma IA do schema 3 carrega e lê todo estilo como o
padrão; a rede zerada da liga joga igual ao Tático em todas as células; o treino é igual com 1 e com N threads; uma IA
de liga de classe (orçamento 3 × 8 × 6) contra uma IA em uso: se aceita, a média é maior e nenhuma célula piora mais
que o limite, se recusada fica salva sem aceite (no teste: aceita, 46,4% contra 41,1% da em uso — exatamente o Tático,
o ganho veio de decidir a cada passo); "fugir" chega à torre mais vezes que "padrão" da mesma posição (15 × 11).
`LeagueModelTest` (puro): 504 lutas, 18 por célula, determinismo e a regra de aceite.

## Parte 3: hierarquia classe → campeão (✅)

`arena/league/LeagueHierarchy`:

1. **IA de classe em liga primeiro** (`trainClass`): joga, em rodízio, todos os campeões com ficha da classe; a
   referência do aceite é a IA de classe em uso (a mais nova aceita da liga, senão a da Rodada 18). Começa dela quando
   ela é melhor que o Tático no banco (`inicio_classe: melhor`; `atual` = sempre dela, `zero` = do Tático); a linha de
   base mostrou todas as da Rodada 18 abaixo do Tático, então as primeiras da liga começam do Tático.
2. **IA por campeão = ajuste fino** (`trainChampion`): começa da rede da IA de classe do campeão (com a ligação de estilo
   zerada, quando ela não tem), na mesma liga, só com o próprio kit; orçamento menor (`orcamentos.*.campeao`). O aceite
   compara com a **IA da classe jogando o mesmo campeão**, no banco daquele campeão; as duas matrizes ficam em
   `ai_validation` com `champion` = o campeão.
3. **O Automático** (`AutoBrain.choose`): no "geral" (sem histórico do cenário), a IA do campeão só é usada se
   `championOverClass` — o êxito dela no banco daquele campeão maior que o da IA da classe ali (ou, só ela medida, maior
   que o Tático); medida só a da classe, a da classe. Sem matriz de nenhuma das duas, a ordem antiga (as IAs de antes
   da liga não somem). O "cenário" e o "parecido" (a IA que venceu aquela luta, ou uma parecida) continuam na frente:
   são evidência daquela luta. Entre as IAs salvas de um dono, as da liga (validadas no banco) vêm antes das outras
   aceitas.

**Teste** (`AutoBrainTest.theChampionsAiOnlyWhenItBeatsItsClassOnItsValidation`): sem matrizes, a do campeão; a da
classe medida e a do campeão não, a da classe; a do campeão abaixo da classe, a da classe; uma versão nova acima, a do
campeão.

## Parte 4: a campanha "Treinar IAs de todos os campeões" (✅)

Admin › Campanhas ganhou uma segunda campanha (`components/AiCampaign.jsx`, `arena/league/AiCampaignService`,
`api/AiCampaignController` em `/api/ai-campaign`, só local; tabela `ai_training_queue`, também do schema v33), no mesmo
modelo da de builds: um trabalhador de fundo, uma linha por IA treinada, retomar depois de um servidor parado (a linha
"rodando" volta para a fila), **pausar** (a IA em treino volta como "pausado"), **parar após o atual** (a que está em
treino termina, é validada e salva) e o progresso no sino (`useTask`: quem, a geração, a validação).

- **Ordem** (`AiCampaignService.order`): as 7 de classe; depois os campeões que a campanha de builds vai usar a seguir
  (as linhas dela pendentes / rodando / pausadas, por prioridade); depois a presença na meta; depois fichas A/B antes de
  C/D; o nome desempata. A tela mostra a ordem antes de enfileirar.
- **Por IA**: o orçamento do seed (`orcamentos.rapido` e `.completo`, um para classe e outro para campeão). A estimativa
  mede as primeiras `estimativa.amostra` (3) de cada tipo e projeta a fila e todos os campeões com ficha.
- **Uso imediato**: o Automático lê as IAs do banco a cada escolha; a aceita vale na próxima luta. O relatório da
  campanha de builds guarda, em cada confronto, a IA de cada lado por minuto (`brainChoices`: tipo, dono, versão),
  e a tela mostra ao lado do rival.
- **Treinar de novo** (`needs`): sem IA da liga, a última recusada, o patch mudou ou a ficha mudou (o hash da ficha fica
  na matriz da IA, `ai_validation.sheet_hash`). As atualizadas ficam de fora (a menos de "também as atualizadas"). A
  antiga vale até a nova ser aceita.
- **Tabela dos 143**: IA própria (versão, data, êxito no banco dela, o da IA da classe e o do Tático no mesmo campeão; "não
  usada" quando abaixo da classe; "desatualizada" com o motivo), na fila, recusada (o motivo do aceite) ou sem treino.
- **Com a campanha de builds rodando**, as duas dividem os núcleos: o treino fica com `trabalhadores.com_campanha_de_builds`
  (0,5) deles, decidido no começo de cada IA (`CampaignService.running()`); sozinho, com `sozinha` (1,0). A linha guarda
  quantos usou e se dividiu. O impacto medido está no relatório final.

**Testes**: `AiCampaignTest` (a ordem: classes primeiro, depois presença na meta e A/B antes de C/D; sem IA da liga tudo
precisa de treino e a tabela diz "sem treino"; a estimativa conta os campeões com ficha). `AiCampaignReportTest`
(opt-in `-Daicamp.report=data/ornn-planner.db`, numa cópia): a campanha das 7 classes e dos primeiros campeões.

## Parte 5: que IA cada processo usa (✅)

**Ajuste central** `ia_padrao_7_3f.yml` (`arena/BrainDefaults`, `GET /api/arena/brain-defaults`; no frontend
`brainDefaults.js`, lido uma vez na abertura, com `auto` enquanto não chega e na versão pública). Todos os pontos que
escolhem um cérebro, achados com `grep -rn "brain = \|brain: '"` no backend e no frontend:

| processo | onde | cérebro | antes |
|---|---|---|---|
| Arena: lugar novo do cenário | `pages/Arena.jsx › newSlot` | `arena` = auto | auto |
| Planejador: Testar na Arena | `components/TestInArena.jsx › slot` | `testar_na_arena` = auto | **tactical** |
| Partida (Simulações › Partida) | `pages/Match.jsx`, `MatchService.Draft.slot` (sem cérebro no pedido) | `partida` = auto | **tactical** (tela), script (sem cérebro) |
| Campanha de builds: confrontos | `CampaignService.duel` | `campanha` = auto | auto |
| Descoberta e nota robusta | `BuildScore.slot` | `descoberta` = auto | auto |
| Calculadora de builds | `CalculatorService.input` | `calculadora` = auto | **tactical** |
| Atlas | `AtlasService` (quando a execução não diz; `atlas_7_3d.yml › cerebro: auto`) | `atlas` = auto | auto (seed) |
| Draft e partida: tabelas do draft | `DraftTablesService.prepare` | `draft_tabelas` = auto | **tactical_stand** |
| Draft e partida: primeiro encontro | `FirstEncounterService` | `primeiro_encontro` = auto | auto |
| Draft e partida: builds prováveis | `LiveBuildsService` | `builds_provaveis` = auto | auto |
| Modelos do mapa inteiro | `RiftTemplates.slot` | `modelos_do_mapa` = auto | auto |
| Efetividade: a build contra os bonecos | `EffectTestService.slot` | `efetividade` = **tactical_stand** | tactical_stand |
| Efetividade, leitura "comportamento fixo" | `EffectTestService` (replay das decisões gravadas) | script, de propósito | script |
| Efetividade ofensiva, Atlas de runs antigas | recebem o cérebro de quem chama (`fighter(…, brain)`, `brainOf` = tactical_stand para runs de antes da Rodada 19) | — | — |
| Treino (o lugar treinado) | `ArenaTrainingService.remember` | a IA treinada (`ai:<id>`) | — |
| Liga: os outros lutadores do banco | `LeagueService` (`cerebro_outros` do banco) | tactical, de propósito (a matriz não pode mudar com as IAs salvas) | — |
| Admin › Fichas (prévia), Arena "gravar ordens", boneco atacante | `KitsReview.jsx`, `Arena.jsx`, `TestInArena.jsx` | script, de propósito (mostrar a ficha ou repetir ordens) | script |

**Por que a Efetividade fica no `tactical_stand`:** a nota mede o quanto a build aguenta e causa contra bonecos fixos;
com um cérebro que foge, a nota passaria a medir a fuga (e a corrida das barras pararia antes do fim), e mudaria quando
uma IA nova fosse aceita. A troca parada é a mesma para todo campeão e todo dia.

**As tabelas do draft passam a `auto`**: o custo coube (`DraftBrainCostTest`, opt-in, numa cópia: 40 pares de Lutadores
e Tanques, 3 largadas, minuto 10): **17,5 s com o Automático contra 11,5 s com o `tactical_stand` (1,52×)**; a corrida
muda em média 11,8 pontos por par e o favorito troca em 1 dos 40. O Automático escolhe a IA de cada campeão (aqui, as
de classe), e quem corre fica com a Vida que tinha (a corrida já tratava "quem segura nunca zera").

**Testes**: `AiCampaignTest.everyPlayerProcessIsAutomaticAndTheRagdollsStand`; os testes que passam pelos serviços
trocados (`BuildScoreTest`, `EffectReferenceTest`, `EffectTestsTest`, `LifebarRaceTest`, `MatchDraftTest`,
`MacroTrainingTest`, `TwoTempoTest`, `PublicProfileTest` e outros: 77 testes) passaram.

## Parte 6: dragões, almas, Barão e Ancião legíveis e presentes (✅)

**O que a revisão achou, e o que mudou:**

| achado | agora |
|---|---|
| o `ObjectivesPicker` só tinha caixas e um `select`, sem texto de efeito | um cartão por objetivo, com ícone, nome e o efeito numa linha com o valor no minuto |
| o Ancião não entrava em `objectiveParts` | entra: 450 de dano verdadeiro em 3 s, reaplicado, lido em 10 s de troca (1500), e "executa abaixo de 15%" |
| o Oceano não virava número | o dragão Oceano: 2,8% da Vida perdida a cada 5 s, lido com 50% perdida, em 10 s de troca; a alma Oceano: a cura no minuto |
| o planejador não recebia os objetivos (`/api/calculate`, `/api/relevance`, `/api/passives/*`) | o `payload` leva `objectives`; o motor soma a fonte "Objetivos" |

**O seletor** (`components/ObjectivesPicker.jsx`, um componente só, usado no Planejador, na Arena — por lado —, na
Efetividade — "Testar agora" — e no Draft e partida — por time, durante a partida, guardado em
`live_game.objectives`): os 3 dragões lado a lado; a faixa da alma só abre com os 3, e escolhe-se entre eles; Ancião e
Barão na mesma faixa. Ícones: SVG simples por elemento (`ObjectiveIcon`) até os do jogo chegarem. **Segurar o cartão
(ou passar o mouse)** abre a descrição inteira: o efeito do jogo, o valor com a build aberta e a fonte do seed — por
exemplo "Alma Oceano: … Com esta build: cura 518 em 4 s. Fonte: print do usuário (05/11/2026)". Sem build (Arena,
Draft), a linha diz o efeito sem número. Em tela estreita os cartões ficam um por linha (a alma em 3).

**No motor** (`engine/ObjectiveRules`, puro): `parts` dá cada fonte (dragão por elemento, alma, Ancião, Barão) com os
seus status e o seu **efeito de luta** (`Fight`: dano, dano verdadeiro ou cura, o valor em 10 s de troca, cada ativação
e quantas); `apply` soma os status ao ponto do minuto como **uma contribuição "Objetivos"** (`ItemContribution.objective`,
segurada como runa, o ouro pelos preços dos status) e guarda `objectiveDelta` e `objectiveParts`. O `TimelineEngine`
chama `apply` em cada ponto da série quando o `EngineInput` tem objetivos (o `PlannerService` converte os
`objectives` do `Build`). A regra é **a mesma das lutas**: `RiftRules.dragonDelta` agora delega para
`ObjectiveRules.dragonDelta` (os % leem o total depois de todas as outras fontes e do fixo dos dragões). Com isso eles
aparecem em **Relevância** (a contribuição entra no relatório), **Ouro efetivo** (no bloco das runas e da Forja),
**Status** e **passivas** (o `snapshot` passa pelo mesmo motor). No relatório do momento, a linha "Objetivos" lista cada
fonte com o ouro dos status e, para Infernal (alma), Oceano e Ancião, o "efeito de luta" com o valor em 10 s.

**Paridade JS × Java**: o frontend (`src/objectives.js`, puro) espelha `ObjectiveRules.parts`. `ObjectivesParityTest`
calcula 8 casos (cada dragão, dois, três, cada alma, alma sem os três, Ancião, Barão, acúmulos acima de 1) com as
regras do seed e confere a fixture `frontend/test/objetivos-paridade.json` (regras + casos + o esperado;
`-Dparity.write=true` a gera de novo); `frontend/test/objectives.test.mjs` (`npm test`) confere o JS contra a mesma
fixture. `ObjectivesPlannerTest`: com objetivos, o total de cada status é o sem objetivos mais o delta, a contribuição
"Objetivos" tem ouro, o Ancião e o Oceano têm efeito de luta, e a relevância vê a fonte.

**A Mão do Barão continua `EST`** (`objetivos_7_3d.yml › mao_do_barao.dda_pdh_por_min`: 24 + 2/min de DdA, 40 + 3/min de
PdH). **Pedido de print:** o status de um campeão (DdA e PdH na ficha) logo antes de pegar o Barão e de novo 2 minutos
depois, com o minuto da partida visível — dá a base e o crescimento por minuto. O cartão do Barão e a descrição dizem
que é estimado.

## Depois do relatório: o Automático não usa IA pior que o Tático, e a seleção pelo êxito

Duas mudanças que os números da campanha pediram:

- **O Automático deixa de usar uma IA que o banco mediu abaixo do Tático** (`AutoBrain.belowTactical`: a matriz dela no
  campeão, ou a da rotação de uma IA de classe, com êxito menor que o do Tático nas mesmas lutas). Antes, com a linha de
  base salva, as 7 IAs de classe da Rodada 18 e as 5 próprias continuariam valendo mesmo perdendo do Tático por 2 a 16
  pontos. Uma IA nunca medida continua na ordem antiga. Teste:
  `AutoBrainTest.anAiBelowTheTacticalRulesOnTheBankIsNotUsed`.
- **A seleção da melhor geração passa a medir o êxito do banco** (`selecao.metrica: exito`, 48 lutas): a recompensa do
  estilo só desempata. Com a recompensa sozinha a seleção escolhia gerações que pioravam no banco.

## Relatório final

### A matriz de generalização antes e depois

Antes = a IA em uso (linha de base, Parte 1); depois = a versão nova da liga (numa cópia do banco de 20/11; detalhe por
célula em `docs/rodada-21/campanha-*.md`). Êxito no banco de 504 lutas, em %.

| IA | antes (em uso) | Tático | liga, orçamento rápido | liga, completo (seleção pela recompensa) | liga, completo (seleção pelo êxito) |
|---|---|---|---|---|---|
| classe Tanque | 26,8 | 29,0 | 29,0 (recusada: célula Controlador · rota −27,8) | — | — |
| classe Lutador | 42,9 | 58,7 | 51,8 (recusada: Mago · fuga −33,3) | 50,6 (recusada) | 44,2 (recusada) |
| classe Assassino | 46,4 | 58,5 | **58,5 (aceita**: +12,1 de média, pior célula −5,6) | 48,0 (recusada) | — |
| classe Mago | 21,4 | 25,2 | 25,2 (recusada: Lutador · rota −22,2) | — | — |
| classe Atirador | 25,8 | 36,1 | 28,2 (recusada: Mago · aberto −38,9) | — | — |
| classe Controlador | 21,8 | 26,8 | 26,4 (recusada: Atirador · aberto −22,2) | — | — |
| classe Especialista | 33,3 | 36,7 | 36,7 (recusada: Tanque · rota −38,9) | — | — |
| Ornn | 61,3 (classe Tanque no Ornn) | 72,2 | 61,5 (recusada) | — | — |
| Twisted Fate | 29,6 (classe Mago nele) | 46,2 | 30,0 (recusada) | — | — |
| Caitlyn | 23,6 (classe Atirador nela) | 35,1 | 23,4 (recusada) | — | — |

**Leitura honesta.** O treino em liga **ainda não produz uma IA melhor que o Tático** no banco. No orçamento rápido, em
4 das 7 classes a melhor geração foi a 0 (a rede zerada, que agora é exatamente o Tático); a única aceita (Assassino)
é o próprio Tático, aceito porque a IA em uso era 12 pontos pior. Com o orçamento completo (80 gerações × 32 × 12), as
gerações escolhidas melhoram nas lutas do sorteio do treino e **pioram no banco**, que tem campeões que o treino não viu
(`exclui_banco`) — o mesmo sobreajuste da Parte 1, agora ao pool em vez de a um cenário. O aceite pela matriz inteira
fez o seu papel: nenhuma versão pior entrou. As IAs antigas, mesmo abaixo do Tático na média, ganham dele de longe em
algumas células (até +39 pontos), por isso a regra "nenhuma célula pior que 15" as segura; com a correção acima o
Automático usa o Tático nesses casos, que joga melhor na média.

O que muda o resultado, em ordem de custo (fica como proposta, não feito):
1. **mais lutas por geração** (12 lutas muito diferentes por geração é pouco sinal; 48–64, com a mesma distribuição);
2. a **seleção num conjunto com a forma do banco** (as mesmas 7 classes × 4 tipos, outros campeões), e só aceitar a
   geração se ela vence a de partida ali por margem (evita a "maldição do vencedor" de escolher o máximo de 40 medidas
   ruidosas);
3. **começar das saídas que importam**: hoje a rede mexe nas 38 ações; uma correção só em recuar / atacar / esperar
   e no uso de habilidades por alvo tem muito menos pesos.

### O custo do treino em liga e a projeção para os 143

20 núcleos, numa cópia do banco (`AiCampaignReportTest`):

| orçamento | por IA de classe | por campeão (ajuste fino) | os 143 + as 7 classes |
|---|---|---|---|
| rápido (classe 20 × 16 × 8; campeão 8 × 12 × 8) | 66 s (48–80; treino 37–62 s, validação 10–18 s) | 29 s (25–32) | **1,3 h** |
| completo (classe 80 × 32 × 12; campeão 30 × 24 × 12) | 7,1 min (413–420 s de treino, 11–16 s de validação) | ≈ 2,5 min (projeção: 11× as lutas do rápido; a classe escalou 9×) | **≈ 7 h** (projeção) |

Com a campanha de builds rodando (metade dos núcleos, `com_campanha_de_builds: 0,5`): classe 83 s em vez de 80 s,
campeão 32 s em vez de 29 s — **+4% a +10%**; o treino quase não escala além de 10 núcleos com este tamanho de
geração (16 candidatos × 8 lutas), então dividir os núcleos custa pouco a ele (o custo para a campanha de builds não
foi medido com as duas ao mesmo tempo). As validações (504 lutas × 2 ou 3 cérebros) levam 10 a 20 s.

### A tabela de cérebros por processo

Na Parte 5 (acima): o Automático em tudo que representa um jogador; `tactical_stand` nos bonecos da Efetividade; script
onde se repete ou mostra (Fichas, gravar ordens); o Tático fixo nos outros lutadores do banco de validação.

### As telas

- Admin › Campanhas, a campanha de treino (fila, motivo, resultado, estimativa): `docs/rodada-21/campanha-ias-fila.jpg`;
  a tabela dos 143: `docs/rodada-21/campanha-ias-tabela.jpg`;
- o seletor de objetivos no Planejador (Status do campeão), todos desligados — cada cartão diz o que daria com a build
  no minuto: `docs/rodada-21/objetivos-desligados.jpg`; com os 3 dragões e a alma Oceano, a descrição inteira ao passar
  o mouse ("Com esta build: cura 445 em 4 s", a Cura da ficha de 1.083 para 1.528): `docs/rodada-21/objetivos-alma-oceano.jpg`;
  a fonte "Objetivos" na Relevância: `docs/rodada-21/objetivos-relevancia.jpg`; no celular (375 × 812):
  `docs/rodada-21/objetivos-375x812.jpg`.

## Depois: só o que mudou (11/12/2026, `prompt-ajuste-treino-so-o-que-mudou.md`)

**Antes,** qualquer troca de patch fazia `AiCampaignService.needs` marcar **todas** as IAs como "patch mudou": as 143
de campeão e as 7 de classe, mesmo as que o patch nem tocou. E o contrário falhava: o `sheetHash` só cobria a ficha de
Arena, e uma mudança de status base (o DdA do Viego no 7.3h, de 60 para 64) não marcava nada.

**Agora o patch sozinho não invalida.** Cada IA guarda a sua **impressão** (`arena/league/Imprint`, coluna
`ai_validation.impressao`, schema v40), na própria matriz, quando é treinada. A impressão de uma IA de campeão tem:

- a ficha de Arena (`kits`);
- os números de combate do campeão no catálogo (`campeoes`: `status`, `velocidade_ataque`, `alcance_ataque` e os
  `efeitos` das habilidades);
- os números de luta dos itens, das runas e dos feitiços que as builds da liga dele usam.
  - **Itens:** o `status` da loja, o `efeitos_itens` e o `combate`. O custo não entra: não muda a luta.
  - **Runas e feitiços:** a página e os feitiços da build base. Os feitiços só se a luta os usa (`combate › feiticos`;
    o Teleporte não entra).
  - **Os itens da liga** são os que a progressão natural dá ao campeão em cada luta do banco dele, como
    `LeagueService.slot` sorteia. Só contam os que aparecem em pelo menos **10%** das lutas (`frequencia_item`): o banco
    também puxa builds para outros arquétipos, e sem esse corte a Espada do Rei Destruído aparecia em 43 campeões, até
    na Janna e na Soraka.

Chaves que não são dado de luta não contam: fonte, marcador, texto, nota, lacunas, custo e afins.

**A regra** (`ImprintService.judge`) lê a impressão de hoje para os mesmos itens, runas e feitiços com que a IA foi
treinada. O motivo aparece na tela, por exemplo:

- "status mudou (DdA nv1 60 → 64, DdA nv15 119 → 123)";
- "item da build mudou (Espada do Rei Destruído)";
- "status mudou (efeito Cultivação do Espírito)".

A IA de outro patch que nada mudou aparece na tabela como "treinada no 7.3g · ainda vale (nada dela mudou)".

**IA de classe.** Ela invalida quando a impressão de mais de **20%** dos membros mudou (`limiar_classe`, em
`treino_liga_7_3f.yml › impressao`). Também invalida quando muda a de um membro em que ela é validada, os jogadores dela
no banco (`LeagueService.players`). Os dois casos vêm com o motivo.

**IAs salvas antes do ajuste** (sem impressão):

- **No patch atual:** vale a regra antiga, a da ficha.
- **De outro patch:** a impressão é refeita com o catálogo do patch em que foram treinadas (os seeds daquele patch,
  como no Impacto do patch) e julgada pela mesma regra.
- **Sem o catálogo daquele patch:** "patch mudou… e o catálogo não existe mais".

O banco de hoje não tem nenhuma IA da liga, então todas as que o notebook treinar já nascem com impressão.

**O resto:**

- **"Forçar"** continua a treinar tudo.
- **`tools/importar_ias_treinadas.py`** leva a impressão junto (a coluna entra na cópia da matriz). O aviso de patch
  diferente ficou só informativo: "vale se nada do que ela usa mudou".

**Estimativa do 7.3h** (`GET /api/ai-campaign/imprint-compare?from=7.3g&to=7.3h`, banco de hoje, 341 s):

- **Sem o ajuste:** 150 treinos (143 campeões e 7 classes).
- **Com ele:** **12 treinos.**
  - **11 campeões.** São os 10 das notas que têm ficha:
    - Fizz (ficha; Armadura 30 → 34);
    - Hwei (Vida e RegMana);
    - Lulu (ficha);
    - Nasus (ficha);
    - Nocturne (ficha; DdA 54 → 56 e 124 → 112 no nv15);
    - Tristana (DdA nv15 130 → 123);
    - Tryndamere (ficha);
    - Viego (DdA 60 → 64);
    - Vladimir (ficha; Armadura 37 → 34);
    - Yunara (ficha; efeito Cultivação do Espírito).

    E também o Yasuo, pela Espada do Rei Destruído, que está em pelo menos 10% das lutas dele. A Rek'Sai ainda não
    tem ficha, então não tem IA a treinar.
  - **1 classe:** Assassino, porque o Yasuo é um dos jogadores dela no banco. Nenhuma classe passou de 20% de membros
    mudados.
- **Ninguém pela Cinzas do Destino:** os usuários dela não a seguram em 10% das lutas do banco (aos 6, 12 e 20 min ela
  já virou o item final).

**Custo:** a impressão de um campeão leva ~2,4 s (o sorteio da progressão nas lutas do banco), e a de uma classe a soma
dos membros. Ela é calculada uma vez por treino, depois dele. Julgar uma IA com impressão é instantâneo; só as IAs
antigas de outro patch pagam o sorteio, uma vez por processo.

**Testes** (`ImprintTest`):

- o patch trocado sem mais nada não invalida;
- um status base invalida só o seu campeão;
- um número de item invalida só quem o tem na liga (o custo não);
- a classe invalida acima do limiar ou por um membro da validação;
- uma IA de outro patch com a mesma impressão ainda vale (a tabela mostra o patch) e deixa de valer quando um número
  dela muda;
- uma IA antiga, sem impressão, no patch atual, continua valendo.

## Reavaliação do treino (12/12/2026, `docs/rodada-21/reavaliacao-treino.md`)

**O pedido:** treinar em bem menos tempo e com IAs melhores, sem campanhas longas antes de mostrar a melhora em pouco
tempo. **O motivo:** no notebook, com o orçamento completo, a classe Tanque (55 min) e a classe Lutador (52 min) foram
recusadas: 41,1% e 48,2% no banco, contra 48,4% e 70,8% do Tático.

**Como medi.** O `LeagueTuneReportTest` (opt-in, numa cópia) treina uma IA de classe a partir da rede zerada, sem
salvar. Durante o treino, ele mede os pesos no banco inteiro a cada poucas gerações, só como diagnóstico (o treino nunca
lê essa medida). Cada variante custou de 1,5 a 2 min de treino neste PC de 20 núcleos.

### O que estava errado (medido)

1. **O passo do Adam (0,1) derrubava a rede já no começo.** No primeiro passo o Adam move cada um dos ~4,8 mil pesos
   0,1, mais que o próprio ruído. No Lutador, o banco foi de **71,0** (o Tático, de onde partiu) a **42,5** em 4
   gerações e nunca voltou (55 a 58 até a geração 20); no Tanque, de 49,0 a 42,7. Com passo 0,01 o oposto: em 20
   gerações a rede não muda nenhuma ação, porque a ação do Tático tem bônus 0,5 (`NeuralPolicy.BASE_BONUS`). A faixa
   útil é 0,03 a 0,05.
2. **Pesos demais para 16 candidatos.** A rede tem ~4,8 mil pesos (247 entradas → 16 → 38, mais 6 × 38 do estilo; o
   comentário de ~1,9 mil é de antes do schema 3). Com 8 pares de candidatos por geração, o gradiente estimado nessas
   direções é quase só ruído. Treinando só a ligação estilo → ação e o viés de cada ação (266 pesos), o banco sobe.
3. **O treino otimizava outra coisa.** O treino somava recompensas de estilo (dano, vantagem, rapidez) contra
   adversários com IAs e o salão, com currículo. O banco mede o êxito contra o Tático. A média das recompensas também
   misturava escalas: uma fuga vale até 3600 pontos e uma rota bem menos, então poucas lutas decidiam a ordem dos
   candidatos.
4. **O banco pedia "fugir" a quem persegue.** Na fuga de semente ímpar o jogador persegue, mas o estilo pedido era o
   `fugir`. Uma IA da liga aprende que "fugir" é correr para a torre e foge da luta que precisava vencer. Numa rede que
   aprendeu a fugir, as perseguições caíram para **10 a 12%** no banco antigo, contra **50 a 60%** pedindo `padrao`
   (−4 pontos na média só por isso). Na rede do Tanque abaixo, o banco antigo daria 48,4% (abaixo do Tático); o
   corrigido dá 52,0%.
5. **O aceite por célula era uma loteria.** Com 18 lutas por célula, a pior de 28 células fica abaixo de −15 por puro
   sorteio. Simulação: uma IA **exatamente tão boa quanto a referência** era recusada em **84 a 99%** dos treinos (15 a
   35% das lutas com resultado diferente).

### O que mudou

| | antes | agora |
|---|---|---|
| passo do Adam | 0,1 | **0,05** (`estrategia.passo`) |
| pesos treinados | todos (~4,8 mil) | **estilo → ação e vieses, 266** (`estrategia.pesos: estilo`; `saida` e `todos` continuam possíveis) |
| ordem dos candidatos | média das recompensas | **ordem em cada luta, depois a média** (`aptidao: por_luta`, `Trainer.Config.perEpisodeRanks`) |
| valor de uma luta | recompensa do estilo | **êxito do banco**, a recompensa só desempata (`objetivo: exito`) |
| adversários / currículo | Tático 0,4, IAs 0,3, salão 0,3; currículo | **só o Tático**; a mistura do banco desde o começo |
| lutas da seleção | 48 do sorteio do treino | **144 no formato do banco** (7 classes × 2 × 3 min × 4 tipos), campeões da liga (`forma: banco`) |
| escolha da geração | qualquer ganho na seleção | ganho sobre a de partida **acima de 1 erro-padrão** pareado (`margem: 1.0`) |
| parada | nunca | **6 medidas (12 gerações) sem mais êxitos** (`paciencia: 6`) |
| sem geração escolhida | validava e salvava uma IA recusada | **"sem melhora"**: nada validado nem salvo; a fila mostra o motivo |
| orçamento classe (rápido / completo) | 20 × 16 × 8 / 80 × 32 × 12 | **12 × 16 × 24 / 20 × 16 × 24** |
| orçamento campeão | 8 × 12 × 8 / 30 × 24 × 12 | **8 × 16 × 24 / 12 × 16 × 24** |
| banco, fuga perseguindo | estilo `fugir` | **`padrao`** (`estilo_perseguidor` em `ia_validacao_7_3f.yml`; muda a impressão do banco) |
| aceite por célula | piora > 15 | piora > 15 **e além de 3 erros-padrão** pareados (`aceite.z_celula: 3`; recusa falsa < 1%) |

O `Trainer` ganhou `perEpisodeRanks` e `trainable` (a máscara de pesos). Nos dois casos o padrão é o de antes, então
o treino de cenário e o da macro não mudam (goldens intactos). Com `pesos: saida`, uma rede zerada recebe na camada
oculta atributos aleatórios fixos; com a saída zerada eles não mudam nada, então a partida continua sendo exatamente
o Tático (`LeagueRecipeTest`). A matriz guarda o êxito de cada luta só na memória (`Matrix.wins`, `@JsonIgnore`), que é
o que o teste pareado do aceite lê.

### Resultado (banco corrigido, êxito da geração escolhida menos o Tático, pontos)

| classe | semente | atual (passo 0,1, todos os pesos) | **nova (padrão do seed)** | treino da nova |
|---|---|---|---|---|
| Lutador | 1 | +0,0 (escolheu a g0; o banco caiu a 42–58 no caminho) | **+1,8** (g12) | 82 s |
| Lutador | 2 | +0,0 (g0; 57–59 no caminho) | **+0,8** (g16) | 87 s |
| Tanque | 2 | +0,0 (g0; 43–45 no caminho) | **+3,0** (g20; seleção 74 → 86 de 144) | 91 s |
| Mago | 2 | — | sem melhora (fica o Tático) | 80 s |
| Assassino | 2 | — | sem melhora: a seleção caiu de 40 a 28, para na g12 | 87 s (≈ 55 s com a paciência) |

**Leitura honesta.**

- **O ganho é pequeno.** De +0,8 a +3,0 pontos em 504 lutas, com erro-padrão de ~1,5 ponto por medida. Mas foi
  positivo nas 3 execuções em que a seleção escolheu uma geração. Nas outras 2 classes a nova não achou nada e devolveu
  o Tático em ~1 a 1,5 min, sem salvar.
- **A receita antiga nunca passou do Tático em nenhuma medida.** No melhor caso a seleção recuava até a geração 0, que
  é o Tático, depois de gastar o orçamento inteiro. No notebook, com 48 lutas de seleção, ela escolheu gerações piores.
- **Tempo.** O completo de classe cai de 80 × 32 × 12 = 30,7 mil lutas para no máximo 20 × 16 × 24 = 7,7 mil, mais 144
  lutas de seleção a cada 2 gerações. Neste PC, de 7,1 min para ~1,5 min por classe. No notebook, que mediu 7,5×
  mais lento, de ~55 min para **≈ 11 min no pior caso**. Quem não melhora para antes e pula a validação.
- **A margem de 1 erro-padrão é generosa.** A geração escolhida é a de mais êxitos entre as que passaram, então ainda
  há maldição do vencedor. O aceite pelo banco inteiro continua sendo o juiz.

**Não feito (próximos passos, por custo):**

- medir as 7 classes com duas sementes cada antes de uma campanha;
- testar 30 gerações no completo (em 4 das 6 execuções a seleção ainda subia na 20);
- `pesos: saida` com mais candidatos (874 pesos: +1,2 e +2,8 nas duas execuções em que escolheu);
- não repor na fila uma classe "sem melhora" enquanto nada dela mudar (hoje ela volta como "a última foi recusada").

**Testes:**

- `LeagueModelTest`: o perseguidor recebe o próprio estilo; a margem da seleção; a célula que só recusa além do ruído;
  as ordens por luta.
- `LeagueRecipeTest`: os atributos fixos não mudam nada com a saída zerada; a máscara; os pesos congelados não se mexem.
- `LeagueTrainingTest.noGainOnTheSelectionSavesNothing`. O teste do aceite e o de "fugir chega mais que padrão" fixam a
  seleção antiga, porque testam outra coisa.
- Relatório: `./mvnw test -Dtest=LeagueTuneReportTest -Dtune.report=data/ornn-planner.db -Dtune.classes=Lutador
  "-Dtune.variants=nova:g=20,p=16,e=24;outra:g=20,p=16,e=24,w=saida,lr=0.03"`.

### As 7 classes com duas sementes (12/12/2026, depois da Rodada 25, partes 4–6)

Os padrões do seed (orçamento completo, paciência 6), sementes 1 e 2, banco corrigido, nada salvo. Rodada 6 de
`docs/rodada-21/reavaliacao-treino.md`. Pontos acima do Tático:

| classe | Tático | semente 1 | semente 2 |
|---|---|---|---|
| Tanque | 49,0 | sem melhora | sem melhora |
| Lutador | 71,0 | sem melhora | sem melhora |
| Assassino | 27,8 | **−2,6** (seleção 32 → 42) | sem melhora |
| Mago | 46,6 | **+3,0** (seleção 76 → 84) | sem melhora |
| Atirador | 38,1 | sem melhora | +0,6 |
| Controlador | 29,6 | −0,2 | **+3,0** (seleção 31 → 49) |
| Especialista | 42,1 | sem melhora | sem melhora |

**Tempo:** 18 min de treino para os 14 (50 a 111 s cada, 20 núcleos), mais 13 a 22 s de validação nos 5 que passaram
da margem. Os outros 9 pararam ou terminaram em "sem melhora", sem validar.

**Leitura honesta: a receita nova é segura e rápida, mas não deixa as IAs melhores de forma confiável.**

- **9 de 14 treinos não acharam nada.** A média dos 14 é **+0,3 ponto**, dentro do ruído.
- **Os dois +3,0 (Mago s1, Controlador s2) não se repetem na outra semente.**
- **Os ganhos anteriores sumiram depois do rebase.** O Tanque s2 (+3,0) e o Lutador s1 (+1,8) da medida anterior viraram
  "sem melhora": as partes 4–6 da Rodada 25 mudaram as lutas (no Tanque s2, a partida foi de 74 para 89 êxitos na
  seleção). Eram ganhos frágeis.
- **A seleção ainda engana.** No Assassino s1 ela subiu +10 de 144 e o banco caiu 2,6. Com 144 lutas de campeões que o
  banco não tem, a geração escolhida não generaliza o bastante.
- **O que protege:** o aceite pelo banco inteiro recusa as versões abaixo do Tático, e o Automático não usa IA abaixo
  dele. Nenhuma versão pior entraria em uso.

**Conclusão.** Com a rede residual sobre o Tático e uma estratégia evolutiva, o Tático parece estar perto do teto do
que ela consegue expressar. Já era assim com 4,8 mil pesos (a rede piorava) e continua assim com 266 (ela não melhora).
Mais orçamento nesta abordagem não deve mudar o quadro. Treinar as 7 classes hoje custaria ~10 min aqui (~1,2 h no
notebook, uma semente) e não mudaria quem joga: o Automático continuaria no Tático em quase todas.

### Revisão para os próximos treinos (13/12/2026)

Os commits do treino e os que vieram depois (Rodadas 28 e 29) foram relidos procurando o que faria uma campanha treinar
mal ou à toa. O treinador em si está correto (empates dividem a posição, os pesos congelados não andam, a seleção é
separada do banco). Três coisas mudaram:

| o quê | antes | agora |
|---|---|---|
| Campanha repetindo quem não achou nada | quem terminava "sem melhora" (ou recusada) não salvava IA e `needs` o mandava de novo a **toda** campanha, com a mesma semente no mesmo patch: o mesmo resultado, de novo | a linha guarda a impressão (sem o nome do patch) e a receita (o seed do treino, o banco do dono, a forma da rede e a IA de classe de onde parte); o dono só volta à fila se uma delas mudar, ou com "forçar" |
| Aceite pela média | qualquer ganho (`media_acima: 0`): uma versão tão boa quanto o Tático passava em cerca de metade das vezes que chegava ao banco e o Automático a jogava no lugar dele | `aceite.z_media: 1`: as lutas ganhas menos as perdidas, no banco inteiro, acima de 1 erro-padrão do pareado; o motivo mostra "+15 lutas, 2,4 erros-padrão" |
| `margem` / `paciencia` sem `metrica: exito` | contavam êxitos que a outra métrica não marca: todo treino seria "sem melhora" ou pararia nas primeiras medidas | o seed é recusado na partida, com o motivo |

Medido no relatório curto, 4 classes x 2 sementes (`reavaliacao-treino.md`, rodada 7): só o Controlador s2 (+3,0; +15 de
39 lutas diferentes, 2,4 erros-padrão) passa. O Assassino s1 (+0,4; 0,3) e o Mago s1 (+1,8; 0,96), que o aceite antigo
deixava entrar, ficam de fora.

**O que isso garante e o que não garante.** Daqui em diante uma campanha não gasta tempo repetindo treinos que já não
acharam nada, e uma IA só entra em uso se o banco mostrar ganho além do ruído. Isso não faz as IAs ficarem melhores: a
conclusão acima continua valendo (a receita quase não acha ganho sobre o Tático).

**Depois: um treino mais guiado (13/12/2026).** Com 200 gerações (`reavaliacao-treino.md`, rodada 8) o ganho aparece
(Controlador +8,1, Mago +6,3), mas a rede se perde depois do pico e a seleção de 144 lutas escolhe mal. A receita agora
volta aos pesos da geração escolhida quando o treino piora (`selecao.volta`, com metade do passo, duas vezes e para),
mede a seleção em 432 lutas a cada 4 gerações e vai até 100 gerações na classe. Nos mesmos três treinos (rodada 9):
Controlador +6,9, Mago +6,5, Atirador +4,4, os três aceitos com 3 a 4 erros-padrão, em 7 a 10 min cada. Medido numa
semente por classe; as outras classes e os campeões ainda não.

Na campanha de 13/12/2026 (as 7 classes e Ornn, Shen, K'Sante, Mordekaiser, Darius, Vayne, Irelia, 72 min): Tanque
+6,9, Controlador +6,3, Assassino +5,2, Lutador +4,0, Especialista +3,8 sobre o Tático; Mago −0,2 e Atirador −0,8 (o
Automático não as usa); Ornn e Vayne ganharam IA própria. Uma nova tentativa do mesmo dono no mesmo patch (pedida de novo
com "também as atualizadas") passa a ter outra semente (`AiCampaignService.seed`: o número da tentativa entra na mistura;
a primeira continua com a de sempre).
