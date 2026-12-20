# Rodada 31 — Um teste novo com as partidas de depois de 12/12, e a cura e os escudos dos suportes

Prompt: `docs/prompts/prompt-rodada-31-teste-novo-e-suportes.md` (item 13b da fila de domingo), rodado em 20/12/2026 na
worktree `wrbm-rodadas` (o :8080 da rotina diária treinava IAs no checkout principal). Toda luta foi sobre uma cópia do
banco de 20/12 (`backend/data/r31/base.db`, fora do git), pelo `RealCalibrationReportTest`.

## Parte 0 — A divisão nova, antes de mexer ✅

**Os conjuntos** (`calibracao_real_7_3h.yml › divisao`, lidos por `RealCalibrationService.sets()` / `inSet`):

| conjunto | partidas | principal | smurf | o que é |
|---|---|---|---|---|
| ajuste da Rodada 25 | 46 | 46 | 0 | as de até 12/12 fora do teste antigo |
| teste da Rodada 25 (`teste`) | 23 | 23 | 0 | lutado uma vez em 12/12; **entra no ajuste** |
| **teste 2a** (`teste2a`) | 36 | 22 | 14 | as 72 confirmadas depois da divisão (ids 70 a 141), a metade mais antiga pela data da partida (10/12 01:52 a 13/12 23:51) |
| **teste 2b** (`teste2b`) | 36 | 5 | 31 | a metade mais nova (14/12 00:24 a 19/12 01:00); guardado até a Parte 5 |
| novas (`novas`) | 0 | — | — | importadas depois do id 141 (`novas_depois_de`): fora desta rodada, o teste da próxima |

- Os ids vão pela ordem de importação, não pela data: as partidas 70 a 101 incluem algumas jogadas em 10/12 e 11/12,
  importadas em 12/12 depois da divisão da Rodada 25. Nenhum ajuste as viu, então entram no teste 2.
- `guardados` diz quais conjuntos nomeados ainda ficam fora do ajuste. Era `[teste2a, teste2b]` na Parte 1; depois dela,
  `[teste2b]`. Sem a chave, vale o comportamento da Rodada 25 (só o `teste` fora).
- **A conta smurf:** o 2b é quase todo da smurf (31 de 36). Por isso cada veredito sai também só com a conta principal
  quando as outras contas passam de um terço das partidas (`divisao.outras_contas_acima: 0.33`;
  `so_conta_principal` no resultado).
- A tela (Partidas › Fim da partida › Calibração) lista cada conjunto com o número de partidas por conta e se está
  guardado, e mostra o veredito de cada conjunto de teste já lutado, com as contas e a leitura só da principal.
- Teste: `CalibrationSetsTest` (os guardados fora do ajuste, as novas fora de tudo, o 2a e o 2b disjuntos, o teste
  antigo no ajuste).

## Parte 1 — O veredito da configuração atual em dados novos ✅

A configuração da Rodada 25, sem mudar nada (variante B, cura "dada", 3 sementes), no **2a**, uma vez: 34 partidas (2
ficaram de fora sem os itens lidos: 87 e 92), 102 s.

| | ajuste R25 (45) | teste R25 (22) | **2a (34)** |
|---|---|---|---|
| **dano** simulado | 0,469 [0,39; 0,54] | 0,496 [0,36; 0,62] | **0,464** [0,39; 0,54] |
| dano: classe / ouro / EXP / regressão | 0,45 / **0,68** / 0,52 / 0,62 | 0,38 / 0,58 / 0,50 / **0,62** | 0,41 / 0,64 / 0,52 / **0,65** |
| dano: diferença para a melhor linha | [−0,30; −0,12] (ouro) | [−0,26; −0,01] (regressão) | [−0,27; −0,11] (regressão) |
| dano: erro médio | 7,2 pts | 7,1 pts | 8,8 pts |
| **sofrido** simulado | 0,619 [0,56; 0,68] | 0,458 [0,33; 0,57] | **0,585** [0,49; 0,66] |
| sofrido: classe / ouro / EXP / regressão | **0,57** / 0,05 / 0,26 / 0,56 | **0,54** / 0,03 / 0,26 / 0,53 | 0,60 / 0,10 / 0,33 / **0,60** |
| sofrido: diferença para a melhor linha | [−0,02; 0,12] (classe) | [−0,22; 0,04] (classe) | [−0,10; 0,07] (regressão) |
| sofrido: erro médio | 4,8 pts | 5,2 pts | 5,6 pts |
| **cura** simulada | 0,432 [0,35; 0,51] | 0,357 [0,21; 0,49] | **0,259** [0,15; 0,37] |
| cura: classe / ouro / EXP / regressão | **0,54** / −0,20 / −0,07 / 0,54 | **0,61** / −0,28 / −0,06 / 0,61 | **0,49** / −0,32 / −0,18 / 0,49 |
| cura: diferença para a melhor linha | [−0,21; −0,01] (classe) | [−0,42; −0,10] (classe) | [−0,38; −0,10] (classe) |
| cura: erro médio | 12,8 pts | 13,7 pts | 15,3 pts |
| vencedor (a luta x chutar o mais comum) | 75,6% x 60% | 81,8% x 54,5% | 76,5% x 50% |

**Vieses por classe no 2a** (simulado − real, pontos da parcela no time):
- dano: Tanque −5,6, Atirador +4,9, Assassino −3,8;
- sofrido: Atirador −4,1, Especialista −4,1, Assassino +3,3;
- cura: **Controlador −19,7**, Tanque +6,7, Atirador +6,2.

**Só a conta principal** (21 das 34): dano 0,51 [0,41; 0,60], sofrido 0,60, cura 0,21. A smurf não muda o quadro.

**Veredito do 2a: não acompanha.** O dano fica abaixo da regressão por ouro e EXP pelo intervalo inteiro, e a cura abaixo
da média da classe. O sofrido empata com a melhor linha. É o mesmo desenho da Rodada 25, agora em 34 partidas que nenhum
ajuste viu. A cura piorou (0,43 no ajuste, 0,36 no teste, 0,26 aqui), e os Controladores continuam ~20 pontos abaixo.

Depois disso o 2a entrou no ajuste (`guardados: [teste2b]`).

## Parte 2 — O que o jogo contou, item a item e runa a runa ✅

**O tipo de cada número** fica no seed (`estatisticas_partida.yml`, `conta:` em 149 linhas):
- **absorvido** (21): Dano absorvido, Mágico / Físico absorvido, absorvido pelo Escudo, bloqueado, reduzido, redirecionado;
- **concedido** (11): Escudo concedido, Total de Escudo, Escudo recebido / adicional;
- **causado** (117): o resto do dano e da cura.

A Arena mede os dois lados de cada escudo, e a cura, por fonte (`FighterStats.care.bySource`: `cura`,
`escudo_concedido`, `escudo_absorvido`; o dano por fonte já existia). `CountedCompare` junta, por item e runa, o que o
jogo contou e o que a Arena contou para a mesma fonte do mesmo jogador, por minuto de partida e pela parcela no time. A
tabela inteira fica no resultado da calibração (`contados`, `fontes_arena`). Os números de tropas, torres e estruturas
ficam de fora, porque a luta da calibração não tem tropas nem estruturas.

**Ajuste, 101 partidas, variante B, 3 sementes.** São 140 números de item ou runa e 123 com 8 casos ou mais.

**Os 10 mais fora,** pela razão das parcelas no time (simulado ÷ real), entre os que a Arena mede (menos da metade dos
casos com zero):

| Fonte | Número do jogo | Tipo | Casos | Parcela real | Parcela simulada | Razão | Causa provável |
|---|---|---|---:|---:|---:|---:|---|
| Passos Imortais | Cura adicional recebida | causado | 36 | 0,1% | 2,2% | 41 | a Arena soma toda a cura recebida do portador; o jogo conta só o adicional da bota |
| Mandíbula de Malmortius | Dano absorvido | absorvido | 10 | 0,8% | 4,8% | 6,1 | o escudo dispara em toda luta de 40 s abaixo da Vida-limite; na partida, raramente |
| Sinal de Sterak | Dano absorvido | absorvido | 21 | 3,8% | 14,4% | 3,8 | idem: a luta da calibração é sempre longa e perigosa |
| Arco-escudo Imortal | Dano absorvido | absorvido | 19 | 4,7% | 17,5% | 3,8 | idem |
| Terminus | Dano Mágico adicional | causado | 22 | 0,7% | 2,3% | 3,1 | a luta só tem ataques; na partida, o atirador passa tempo sem atacar campeões |
| Osso Revestido | Dano bloqueado | absorvido | 356 | 3,2% | 9,9% | 3,1 | idem: a runa dispara a cada troca, e a luta é só troca |
| Ecos de Helia | Vida restaurada | causado | 33 | 6,6% | 2,1% | 0,32 | a cura vem dos fragmentos ao bater, e a partida tem muito mais tempo de troca |
| Impacto Repentino | Dano causado | causado | 196 | 0,8% | 0,2% | 0,29 | dispara ao entrar de avanço ou de invisibilidade; a Arena quase não entra assim |
| Colheita Sombria | Dano causado | causado | 38 | 1,1% | 0,3% | 0,28 | os acúmulos vêm das abates da partida inteira; a luta começa do zero |
| Cometa Arcano | Dano causado | causado | 45 | 1,4% | 0,3% | 0,24 | a fase de rotas (poke) não existe nas três lutas |

**O padrão:** a Arena superestima as defesas que disparam por perigo (Sterak, Arco-escudo, Malmortius, Osso
Revestido), porque cada luta da calibração é um combate até o fim. Subestima o que cresce com a partida ou com o poke
(Colheita, Cometa, Helia). É o mesmo viés da Parte 1: falta a partida fora das lutas, e por isso a Parte 4.

**O que a Arena não separa** (35 números com 20 casos ou mais e zero na Arena em todos). Em muitos o efeito existe,
mas vai somado à habilidade ou ao ataque e não tem fonte própria. Dano: Dilacerar, Orbe do Infinito, Gume do Infinito,
Lembranças do Lorde Dominik, Cutelo Negro, Zelo de Combate, Até a Morte, Golpe de Misericórdia, Arcanista, Turíbulo
(dano ao atacar do aliado), Runaan, Muramana, Malevolência, Criafendas, Shojin. Cura e escudo: Conquistador,
Revitalizar, Aery (escudo), Eco Harmônico, Warmog, Juramento do Cavaleiro, Diadema de Canções, Abraço de Seraph,
Passos Imortais (escudo). Dar a cada um uma fonte própria no `Ledger` é trabalho de uma rodada de fichas, não desta.

**A conferência do "Cura e escudo" do Dados** (`cura_e_escudo_confere`; o escudo que a dica do Dados mostra contra o
concedido e o absorvido que as abas Item e Runa contaram para o mesmo jogador):
- 979 jogadores têm a dica lida;
- dos 225 com escudo **concedido** contado, a dica cobre o concedido em 158 (70%) e fica **abaixo** em 67 (Nami 1.417
  contra 2.085, Lulu 8.468 contra 10.840, Soraka 3.383 contra 4.039);
- os 12 com **absorvido** contado: a dica cobre em todos, e a da Ashe bate quase exato (2.304 contra 2.293).

Se o Dados contasse o escudo dado, nunca ficaria abaixo do que os próprios itens dizem ter dado. **Os dados apontam
para o absorvido** no escudo. A pendência do Lulu/Soraka fica atualizada com isso em `pendencias-usuario.md`. A
calibração continua com `medidas.cura: dada` até o usuário confirmar. Trocar o escudo para absorvido é uma linha do
seed, mas pede outra rodada do ajuste.

## Parte 3 — Escudo por precaução, por velocidade e o peel constante ✅

**O cérebro de proteger** (`Arena.careWanted`) usava uma cura ou um escudo em aliados só pelo dano já sofrido (Rodada 25:
Vida até 90%, ou 3% perdidos em 2 s). Agora, depois dessas regras, e só para escudos e velocidade, há três motivos a mais.
Os limiares ficam em `kits_7_3h.yml › mapa.uso_em_aliados` e são todos `EST`.

- **perigo** (`precaucao`): um aliado ao alcance da habilidade está em perigo quando um campeão inimigo chegou a até
  `alcance_ameaca` (650) dele no último `surge_em` (1 s), surgindo ou saindo da névoa (`Arena.trackThreats` marca quando
  cada campeão passou a ter inimigo perto). Também quando um inimigo conjura uma habilidade de dano com a mira a até
  `mira` (250) dele, quando está sob controle com inimigo perto, ou quando é o carregador do time com inimigo perto. O
  carregador é o campeão vivo do lado com mais Dano de Ataque + Poder de Habilidade.
- **peel**: com o carregador ao alcance e um inimigo a até `distancia` (900) dele, o escudo (ou a velocidade) vai nele
  assim que sai da recarga. Mas só se a mana fica acima da reserva: a do plano de jogo da Rodada 28 (`aboveReserve`),
  quando o campeão tem plano, senão `reserva_mana` (30%) da mana máxima. Sem mana (energia, nenhum recurso), sempre.
- **velocidade**: a habilidade que dá Velocidade de Movimento a aliados é usada com um inimigo a até `distancia` (1000)
  do aliado, para encostar ou fugir com o time, e não só para absorver.
- **Não desperdiçar:** sem dano, sem perigo, sem peel e sem velocidade, nada é conjurado (o teste sem ameaça).
- **Quem recebe:** uma habilidade de um alvo só (`aliado`, `outro_aliado`, `proprio_e_aliado`) ia sempre para o aliado
  de menos Vida. Com os aliados todos cheios, isso dava o próprio suporte. Agora, quando o motivo é perigo, peel ou
  velocidade, vai para o aliado que motivou (`U.careFocus`, lido por `buffTargets`).
- **Desligável** por luta: `Scenario.precaution = false` (`Arena.withPrecaution`), para a variante da Parte 4 que separa
  o efeito do cérebro do efeito do tempo.

**O efeito do item no escudo concedido.** O gatilho "ao curar ou proteger um aliado" (Turíbulo Ardente, Cajado
Aquafluxo) só disparava com o escudo e a cura de outros itens (o `fire` de um item com `Ally Shield`). **As habilidades
dos campeões não o disparavam:** o Turíbulo de uma Lulu ou de uma Janna nunca acendia na Arena. Agora toda cura ou
escudo de habilidade num aliado dispara o gatilho (`selfBuff`, a cura de zona com alvo e `cura_aliados`), absorva o
escudo algo ou não. E com `aliado_tambem: true` (`combate_7_3h.yml`: Turíbulo e Corredeira, "ele também recebe") os
status do gatilho vão também para os aliados ajudados, pelo mesmo tempo (`Arena.allyHelped`). A Redenção e o Medalhão
dos Solari são escudos e curas de área do próprio item (`Ally Shield` / `Ally Heal` no `fire`) e já valiam sem absorver.

**O relatório da luta** (Simulações › Arena, "Detalhes" de cada lutador) mostra os escudos dados, os absorvidos e os
motivos, com quanto escudo e quantas conjurações (`FighterStats.care.byReason`: dano, perigo, peel, velocidade, item).
A cura, o escudo concedido e o absorvido de cada fonte ficam em `care.bySource` (lido pela Parte 2).

**Testes** (`ArenaPrecautionTest`, fichas sintéticas montadas no teste):
- um suporte com escudo e o Turíbulo protege o atirador quando um assassino corpo a corpo surge a 600 de distância,
  antes de qualquer dano, com o motivo "perigo", e o atirador recebe o bônus do item;
- o Turíbulo chega ao aliado com o escudo sem absorver nada (inimigo parado: absorvido 0, dado 200);
- sem ameaça (inimigo a 1300), o escudo não é gasto;
- com o inimigo a 800 (fora da precaução, dentro do peel), o escudo de custo 50 (de 300 de mana) é mantido no
  carregador, e o de custo 250 (abaixo dos 30% de reserva) não;
- com a precaução desligada, sem dano, nada é conjurado (o comportamento da Rodada 25).
- `ArenaCareTest` (Rodada 25) continua passando, sem mudança.

## Parte 4 — A partida inteira para quem cura e protege ✅

**Fora das lutas:** as variantes novas (`calibracao_real_7_3h.yml › variantes`) somam às três lutas de B trocas na rota
do Dragão. São 2 contra 2 (o par de baixo de cada time) nos minutos 3, 6 e 9, com peso 0,5 cada (`momento: rotas`,
`minuto`, `peso`; o peso é o tempo de rota, `EST`). `B_fora_sem` é a mesma coisa com a política nova da Parte 3
desligada (`sem_precaucao`, `Scenario.precaution = false`). As três variantes foram decididas antes de olhar o 2b.

**Ajuste, 101 partidas (88 da conta principal, 13 da smurf), 3 sementes:**

| | B antes da Parte 3 | **B** | B + fora | B + fora, sem a política |
|---|---:|---:|---:|---:|
| Dano: Spearman | 0,472 | **0,465** [0,41; 0,51] | 0,507 [0,45; 0,55] | 0,509 |
| dano − melhor linha de base (regressão de ouro e EXP, 0,65) | [−0,24; −0,12] | [−0,25; −0,13] | [−0,21; −0,08] | [−0,21; −0,08] |
| Sofrido: Spearman | 0,600 | **0,594** [0,55; 0,64] | 0,528 [0,48; 0,58] | 0,536 |
| Cura: Spearman | 0,329 | **0,330** [0,26; 0,39] | 0,308 [0,24; 0,37] | 0,311 |
| cura − melhor linha de base (classe, 0,54) | [−0,29; −0,13] | [−0,30; −0,13] | [−0,31; −0,16] | [−0,31; −0,15] |
| Viés do Controlador na cura (pontos de parcela) | −17,4 | **−17,0** | −16,5 | −16,5 |
| Vencedor | 73,3% | 73,3% | 77,2% | 76,2% |
| Tempo | 274 s | **280 s** | 447 s | 449 s |

**Leitura:**
- **A política nova da Parte 3 quase não mexe na calibração.** A cura vai de 0,329 para 0,330, e o Controlador de
  −17,4 para −17,0. Com e sem ela nas trocas de rota, a diferença é de 0,003. O cérebro agora protege antes do dano,
  mas a parcela de cura e escudo dos suportes nos 5 contra 5 quase não muda: o que eles fazem a mais é pouco perto do
  que a calibração mede.
- **As trocas de rota ajudam o dano** (+0,04, e o vencedor sobe 4 pontos), mas **custam o sofrido** (−0,07) e não
  ajudam a cura (−0,02). Custam também 60% a mais de tempo.
- **A escolha, pelo critério do prompt** (a cura e o Controlador sem perder dano nem sofrido): nenhuma das duas novas
  melhora a cura, e as duas perdem sofrido. **Fica a B** (`usar: B`). O efeito das trocas no dano fica registrado como
  pista para a próxima rodada da calibração: dar o componente de rota só ao dano?
- O viés do Controlador (cerca de −17 pontos) não vem do cérebro nem do tempo de luta. A Parte 2 dá o candidato mais
  forte: o escudo que o Dados mostra parece ser o **absorvido**. A Arena, ao contrário, conta ao suporte o escudo dado
  e a cura dada, e mesmo assim fica abaixo. Então falta escudo e cura da própria ficha (Revitalizar, Aery, Eco
  Harmônico e outras fontes zeradas da Parte 2), e não precaução.

## Parte 5 — O teste 2b, uma vez ✅

A configuração final é a **B**, a mesma da Rodada 25, agora com as medidas da Parte 2 e o cérebro da Parte 3. Rodou no
**2b**, uma vez: 36 partidas, 118 s. **31 das 36 são da smurf** (as partidas 102 a 141 são quase todas dela), então o
critério da Parte 0 pede também o veredito só da conta principal. Mas a conta principal tem 5 partidas no 2b, e o
intervalo dela não decide nada.

| | ajuste (101) | 2a (34, config. antiga) | **2b (36, config. final)** |
|---|---|---|---|
| **dano** simulado | 0,465 [0,41; 0,51] | 0,464 [0,39; 0,54] | **0,428** [0,34; 0,52] |
| dano: classe / ouro / EXP / regressão | 0,43 / 0,65 / 0,53 / **0,65** | 0,41 / 0,64 / 0,52 / **0,65** | 0,24 / 0,65 / 0,58 / **0,66** |
| dano: diferença para a melhor linha | [−0,25; −0,13] | [−0,27; −0,11] | **[−0,38; −0,10]** |
| **sofrido** simulado | 0,594 [0,55; 0,64] | 0,585 [0,49; 0,66] | **0,543** [0,45; 0,62] |
| sofrido: classe / regressão | **0,58** / 0,58 | 0,60 / **0,60** | **0,56** / 0,55 |
| sofrido: diferença para a melhor linha | [−0,04; 0,06] | [−0,10; 0,07] | [−0,10; 0,05] |
| **cura** simulada | 0,330 [0,26; 0,39] | 0,259 [0,15; 0,37] | **0,250** [0,14; 0,36] |
| cura: classe / regressão | **0,54** / 0,54 | **0,49** / 0,49 | **0,48** / 0,46 |
| cura: diferença para a melhor linha | [−0,30; −0,13] | [−0,38; −0,10] | **[−0,36; −0,12]** |
| vencedor (a luta x chutar o mais comum) | 73,3% x 53,5% | 76,5% x 50% | 69,4% |
| só a conta principal: dano | 0,50 (88) | 0,51 (21) | 0,53 [0,27; 0,71] (5) |

**Vieses por classe no 2b** (simulado − real, pontos da parcela no time):
- dano: Atirador +8,9, Tanque −6,1, Assassino −5,6;
- sofrido: Lutador +3,0, Especialista +2,2, Tanque +2,0;
- cura: **Controlador −15,7** (2a: −19,7; ajuste: −17,0), Atirador +8,4, Tanque +6,0.

**Veredito do 2b pelo critério da Rodada 25: não acompanha.**
- O **dano** fica abaixo da conta simples de ouro e EXP (regressão 0,66) pelo intervalo inteiro, como no 2a e no teste
  da Rodada 25.
- O **sofrido** empata com a média da classe, sem passar dela.
- A **cura** fica abaixo da média da classe pelo intervalo inteiro. O Controlador melhora 4 pontos sobre o 2a, mas
  continua 16 abaixo.

**Ponto de parada** (`docs/proposta-site-enxuto.md`). É a **2ª rodada seguida** (Rodada 25 e Rodada 31) em que o dano
fica abaixo da conta de ouro e EXP pelo intervalo inteiro, em partidas que nenhum ajuste viu. Pela regra da proposta,
**o simulador passa a ser tratado como ferramenta de laboratório até nova decisão do usuário.** Os ramos de guia gerados
por IA e a Arena no site ficam esperando. A pergunta vai para `pendencias-usuario.md`.

**O que a rodada aprendeu para a próxima tentativa:**
- O cérebro de proteger não é o gargalo da cura. A Parte 3 mudou o comportamento e a calibração quase não mudou (Parte 4).
- O gargalo provável são as fontes de cura e escudo que a Arena não modela como fonte (Parte 2: Revitalizar, Aery,
  Conquistador, Eco Harmônico, Warmog...). Some-se a isso o escudo do Dados ser, ao que tudo indica, o absorvido, e
  não o dado.
- As trocas de rota levam o dano para mais perto da regressão (0,51 contra 0,47), sem chegar lá, e custam o sofrido.
- As defesas que disparam por perigo (Sterak, Arco-escudo, Malmortius, Osso Revestido) saem 3 a 6 vezes maiores na
  Arena: cada luta da calibração é um combate até o fim.

**Os testes da rodada:** `CalibrationSetsTest` (os conjuntos, o guardado fora do ajuste, a conta principal),
`ArenaPrecautionTest` (5) e o `ArenaCareTest` da Rodada 25 sem mudança. As digitais douradas, mais abaixo.

## Fechamento

- `./mvnw test`: 775 testes, 0 falhas, 31 pulados (os opcionais). **As digitais douradas não mudaram**
  (`ArenaRegressionTest`, `ArenaPolicyMigrationTest`): os cenários dourados não têm escudo em aliado com ameaça perto,
  e a medida por fonte é descritiva (`care` fica fora da digital). Nada foi regravado.
- `npm run build` e `npm test` (68) limpos. As telas (Arena › Detalhes do lutador, Partidas › Calibração) não foram
  abertas no navegador nesta execução: o backend :8080 roda do checkout principal com a rotina diária, e a worktree
  não tem um servidor de pré-visualização próprio.
- **Um commit para a rodada inteira** (decisão desta execução): as Partes 0 a 5 mexem nos mesmos arquivos
  (`RealCalibrationService`, o seed da calibração, `Arena`), e separar os pedaços sem um editor interativo arriscava
  um commit que não compila.
- As saídas da calibração ficam em `backend/data/r31/` (fora do git): `teste2a.json`, `ajuste-antes-parte3.json`,
  `ajuste-b.json`, `ajuste-B_fora.json`, `ajuste-B_fora_sem.json`, `teste2b.json`.
