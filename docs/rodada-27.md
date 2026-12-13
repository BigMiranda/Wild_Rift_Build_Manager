# Rodada 27: probabilidade de vitória e o valor de cada decisão (WPA)

Prompt `docs/prompts/prompt-rodada-27-probabilidade-de-vitoria.md` (item 13 da `fila-domingo.md`), a partir do `main`
em 78c5081 (13/12/2026).

**Referência:** Perttu Jalovaara, *Win probability estimation for strategic decision-making in esports*, dissertação de
mestrado, Aalto University, 2024, na página de teses do Systems Analysis Laboratory (`sal.aalto.fi`). Os números da tese
(acurácia 75,9%, ECE 0,90%) são de partidas reais do LoL de PC e aparecem aqui só como referência: o jogo, os dados e o
modelo são outros.

**Onde fica:** Relatórios › **Probabilidade de vitória** (`pages/WinProbability.jsx`, `/api/vitoria`, só local),
pacote `arena/winprob/`, seed `vitoria_7_3h.yml` (todos os números de método são EST).

## Parte 1 — O modelo de probabilidade de vitória w(x) ✅

**O estado da partida** (`arena/rift/MatchState`): a partida simulada guarda um estado a cada 5 min
(`MatchModel.Result.states`, `Match.stateEvery`), só leitura, sem mudar nada da simulação. Ele tem o que o leitor de
prints consegue ler de uma partida real:
- por jogador: ouro ganho, gasto, nível, abates, mortes, morto ou vivo e o tempo para renascer, e os itens resumidos em
  status (vida máxima, dano de ataque, ataques por segundo, poder de habilidade, velocidade);
- por time: torres e placas tomadas, dragões, alma, Barão e Ancião ativos;
- o relógio.

O **Arauto não existe** na partida simulada (registrado na tela). A `amostra_partida` da 21.b ganhou a coluna `estados`
(schema **v48**). O `SampleStore` grava os estados de toda partida que roda com o app local.

**Os dados.** A `amostra_partida` local tinha **0 partidas**. Então "Gerar partidas simuladas"
(`WinProbabilityService.generate`) monta partidas como a calibração do draft na partida inteira (20.b):
- um campeão por rota e por lado, sorteado entre os 8 mais presentes da rota com ficha até C;
- builds da progressão (19), macro roteiro, limite de 35 min;
- uma partida por núcleo, gravadas direto na tabela.

**600 partidas em 955 s** (1,6 s por partida em 20 núcleos; uns 30 s de máquina cada, porque cada partida monta os
seus lutadores do zero). 591 tiveram vencedor e deram **1.730 estados**.

**As características** (`WinFeatures`): azul menos vermelho em tudo, menos o relógio. São 18:
- ouro, em milhares e como parcela do total;
- níveis, abates, mortes, mortos agora, tempo para renascer;
- os 4 status somados;
- torres, placas, dragões, alma, Barão, Ancião;
- o relógio.

**Os modelos** (`WinModel`, Java puro, sem dependência nova):
- a **logística L2** (passos de Newton, λ = 1);
- um **gradient boosting pequeno**: 150 árvores de profundidade 2, taxa 0,1, 32 cortes por quantil.

Os dois são ajustados nos estados e nas cópias espelhadas, com o lado e o resultado trocados, e lidos de forma simétrica:
`w(x) = (p(x) + 1 − p(espelho x)) / 2`. Assim as chances dos dois lados sempre somam 1 e ouro igual dá 50%. A `Network`
da Arena **não foi testada**: os dois modelos simples empatam entre si, e uma rede não teria de onde ganhar com 900
estados de ajuste.

**Avaliação** (`WinEval`): partidas de id par no ajuste (879 estados), ímpar no teste (851 estados, 300 partidas).
Intervalos por bootstrap das partidas, 200 sorteios.

| modelo (teste) | acurácia (95%) | ECE, 20 faixas | Brier | log loss |
|---|---|---|---|---|
| **logística regularizada** (em uso) | **75,2%** (70,8–79,4) | 5,1% | 0,169 | **0,510** |
| boosting pequeno | 74,7% (70,6–78,9) | 4,3% | 0,173 | 0,518 |
| *tese (LoL de PC, dados reais), só referência* | *75,9%* | *0,90%* | | |

A logística ganha no log loss e fica em uso, reajustada em todas as partidas.

O intervalo de bootstrap do ECE (logística 4,7–10,1%) não contém a estimativa: o ECE de amostras sorteadas com reposição
puxa para cima. Ele serve para ver a largura, não o centro.

**Acurácia por minuto** (logística):

| minuto | 5 | 10 | 15 | 20 | 25+ |
|---|---|---|---|---|---|
| acurácia | 69,9% | 76,7% | 78,9% | 80,4% | 82,6% |
| estados | 296 | 296 | 190 | 46 | 23 |

**Confiabilidade:** nas pontas o modelo acerta (previsto 3% → 0% observado; 93% → 94%). Entre 55% e 75% ele é
**tímido**: previsto 58% → 71% observado, 62% → 77%, 67% → 78%. É dali que vem o ECE de 5%.

**O que pesa** (logística em todos os estados, por unidade; associações no simulador):

| característica | peso |
|---|---|
| ataques por segundo (soma do lado) | +0,81 |
| ouro como parcela do total | +0,74 |
| Barão ativo | +0,70 |
| Ancião ativo | +0,61 |
| alma | +0,33 |
| abates | +0,16 |
| torres | +0,13 |
| poder de habilidade (por 100) | −0,14 |

O ouro em milhares sai com −0,10 porque divide o efeito com o ouro relativo (as duas medidas andam juntas).

### Calibração com a realidade

São **86 partidas reais** com a curva de ouro e o resultado. Delas saem **317 estados** aos 5, 10, 15... min, só antes
do fim. As características são só a diferença de ouro e o minuto (`WinFeatures.REDUCED`: ouro, ouro × minuto).

| modelo nos estados reais | acurácia (95%) | ECE | Brier | log loss |
|---|---|---|---|---|
| **w real mínimo**, deixando uma partida inteira de fora | 66,9% (59,4–73,9) | 10,2% | 0,205 | 0,587 |
| **w do simulador** reduzido a ouro e minuto | 66,9% (58,6–72,8) | **7,5%** | 0,204 | 0,589 |
| w do simulador + Platt (avaliado em partidas fora do ajuste) | 67,2% | 6,7% | 0,209 | 0,602 |

- **A acurácia dos dois é a mesma por construção.** Um w simétrico e crescente no ouro sempre aposta no lado que está à
  frente; os dois só diferem na confiança.
- **O ECE real passou do limite do seed (5%)**, então o Platt foi testado. Ele baixa o ECE, mas piora o Brier e o log
  loss nas partidas que não viu. Por isso **não é aplicado**: o w do simulador fica como está.
- **O w real mínimo é pequeno.** Os pesos têm intervalos largos: ouro × minuto 0,18 (−0,03 a 0,38) e ouro −0,30 a 0,49.
  Ele não serve para mais do que comparar.

**As faixas do diagrama real** foram juntadas até ter ao menos 8 partidas cada. A tela mostra quantos estados e partidas
cada faixa tem: são 16 faixas, de 9 a 43 partidas.

**A chance com +2.000 de ouro, por minuto:**

| minuto | 5 | 10 | 15 | 20 | 25 |
|---|---|---|---|---|---|
| real (86 partidas) | 57% | 62% | 66% | 70% | 73% |
| simulador | 67% | 66% | 64% | 63% | 62% |

O simulador dá mais peso a uma vantagem de ouro cedo, e o real mais a uma tarde. Na partida simulada, quem sai na frente
aos 5 min tende a disparar; no jogo real, 2k aos 5 min ainda se perde.

**Acurácia real por minuto:** 55,8% aos 5, 62,8% aos 10, 74,4% aos 15, 72,7% aos 20 e 89,5% depois (19 estados).

🎯 Testes:
- `WinModelTest`, dados com a chance conhecida:
  - os dois lados somam 1;
  - empate dá 50%;
  - o teste fica calibrado;
  - o Platt corrige uma previsão espremida em partidas que não viu;
  - as faixas se juntam até ter partidas bastantes.
- `MatchForkTest.theMatchKeepsAStateEveryFiveMinutes`.

**Relatório:** `./mvnw test -Dtest=WinProbReportTest -Dwinprob.report=data/ornn-planner.db -Dwinprob.matches=600`
(numa cópia; `-Dwinprob.report=reuse` refaz só o ajuste).

**No banco do app não há partidas geradas ainda.** O relatório roda numa cópia. Na tela, "Gerar partidas simuladas" e
depois "Ajustar e avaliar" (uns 16 min para 600 partidas).

## Parte 2 — O valor de uma decisão por bifurcação (WPA) ✅

**A bifurcação** (`MatchService.Fork`, `ForkService`):
- Todas as cópias jogam a mesma partida simulada (o mesmo draft e a mesma semente) até a decisão. A decisão é a N-ésima
  compra de um jogador.
- Ali cada cópia troca o que se decide: a ordem dos itens daquele ponto em diante (item, bota ou a ordem dos dois
  últimos) ou o estilo de rota. A runa e o objetivo ficam para depois: a partida não troca runas no meio, e o macro de
  objetivos é por lado.
- Depois da decisão, cada cópia sorteia a própria semente (`Match.reseed`). As opções usam as **mesmas** sementes
  depois da decisão, e é isso que permite parear.

As duas medidas:
- **WPA curto** = w(k min depois) − w(na decisão), com k = 5 e 10;
- **vitória real** − W0.

**Viés zero por construção.** O W0 é o mesmo para todas as opções de uma bifurcação: a maior diferença medida é
**0,0** (`w0_diferenca_max`). Essa é a diferença para a tese. Lá, quem comprou cada item já estava em partidas
diferentes, e o W no momento da compra era o único controle.

**A leitura pareada.** Cada cópia é comparada com a média das opções que sortearam a mesma semente depois da decisão.
Assim sai a sorte do draft e da semente, e sobra o efeito da própria decisão. É ela que decide, e o tamanho do ganho
aparece nas sementes necessárias:

| leitura (casos de Shen e Ornn) | desvio padrão por cópia | cópias para ±1 pp |
|---|---|---|
| WPA 10 min, sem parear | 0,28 a 0,31 | 760 a 950 |
| **WPA 10 min, pareado** | 0,08 a 0,12 | **58 a 150** |
| vitória − W0, pareada | 0,32 a 0,40 | 1.000 a 1.600 |

**Custo:** 7,9 s de máquina por cópia para Shen e 11,8 s para Ornn (partida até 35 min, uma cópia por núcleo), ou
0,4 a 0,55 s de parede em 20 núcleos.

**Eliminação sucessiva:**
- as cópias rodam em lotes de 6, até 24 por opção;
- uma opção atrás da melhor por 2 erros padrão sai cedo;
- o lote para quando o erro padrão de todas as sobreviventes fica abaixo de 1 pp.

Nos casos da tese, ela cortou de 132 a 144 cópias por item e tipo de dano para algumas a menos. Valores EST em
`vitoria_7_3h.yml › bifurcacao`.

**Concordância** entre o WPA curto e a vitória (Pearson por cópia): 0,54 e 0,58 para Shen (físico, mágico), 0,36 e 0,47
para Ornn. Os dois apontam na mesma direção, mas o WPA curto só vê os 10 minutos seguintes. A vitória vê a partida
inteira, só que custa 10 vezes mais sementes pela mesma precisão.

**Onde se usa:**
- **Nas guias:** Guias › medir › "Ramos em probabilidade de vitória" (`ForkService.guideBranches`,
  `POST /api/vitoria/guia/{id}`):
  - cada ramo é medido contra o núcleo, a partir da compra em que sai, em 3 drafts da rota sorteados da meta, pareado
    por semente;
  - a frase vai para a nota do ramo: "este ramo vale +X pp de vitória (± E) 10 min depois da decisão";
  - na guia de teste do Ornn (um ramo "2+ inimigos de dano mágico" que troca o 2º item): **+3,8 pp (± 3,4)** em 72 casos,
    89 s. Ainda não se distingue de zero.
- **Na situação ao vivo** (Rodada 23, `SituationService`): cada opção mostra o **WPA previsto**, w(ouro + valor da
  opção, minuto) − w(ouro, minuto), pelo w reduzido da Parte 1, em vez do "ouro equivalente". O ouro fica entre
  parênteses, e as opções são ordenadas pelo WPA.
- **No draft (opcional, não feito):** o w daqui não tem características de composição, então o w no minuto 0 é 50%
  para qualquer draft. Esse papel já é da calibração do draft na partida inteira (20.b,
  `DraftTablesService.calibrateOnMatches`).

🎯 Testes (`MatchForkTest`):
- todas as cópias chegam à decisão no mesmo estado (o mesmo W0), com outra ordem ou outra semente depois;
- a decisão muda a ordem só daquela cópia;
- a mesma cópia é idêntica entre duas execuções.

## Parte 3 — O caso da tese, no Wild Rift ✅

**O experimento** (`ForkService.thesisCase`, seed `caso_tese`):
- **O campeão** no Barão.
- **Os candidatos:** os 4 primeiros itens lendários mais prováveis da progressão (Rodada 19), sem botas.
- **Os adversários de rota:** os 3 mais presentes de cada tipo de dano, físico ou mágico, pela parcela do dano no perfil
  do campeão (acima de 0,6).
- **Os drafts:** 2 por adversário, com o resto sorteado da meta.
- **A decisão:** o 1º item, tomada na primeira compra (minuto 0). O W0 é o w do estado inicial, igual entre os itens.

Shen levou 453 s e Ornn 624 s. **O mesmo resultado sai em duas execuções** (o caso rodou duas vezes, idêntico).

**Shen.** Adversários físicos: Darius, Garen, Sett. Mágicos: Nasus, Cho'Gath, Teemo.

| dano do adversário | 1º item | frequência como 1º | **ΔW 10 min pareado** | vitória pareada | W0 | vitória | casos |
|---|---|---|---|---|---|---|---|
| físico | Manto da Meia-noite | 54% | −0,0 ± 0,8 | +0,4 ± 2,9 | 49% | 62,5% | 144 |
| físico | Desespero Eterno | 9% | −2,3 ± 0,8 | +1,1 ± 2,9 | 49% | 62,1% | 132 |
| físico | **Anjo Guardião** | 6% | **+4,1 ± 0,7** | +1,0 ± 2,8 | 49% | 63,1% | 144 |
| físico | Duplaguarda de Amaranto | 3% | −2,1 ± 0,8 | −2,6 ± 3,3 | 49% | 58,3% | 132 |
| mágico | Manto da Meia-noite | 54% | +1,4 ± 1,0 | −1,7 ± 2,9 | 49% | 45,1% | 144 |
| mágico | Desespero Eterno | 9% | −2,4 ± 0,7 | −0,3 ± 2,7 | 49% | 46,5% | 144 |
| mágico | **Anjo Guardião** | 6% | **+2,9 ± 0,7** | +1,0 ± 2,7 | 49% | 47,9% | 144 |
| mágico | Duplaguarda de Amaranto | 3% | −2,0 ± 0,6 | +1,1 ± 2,9 | 49% | 47,9% | 144 |

**Ornn.** Os mesmos adversários.

| dano do adversário | 1º item | frequência como 1º | ΔW 10 min pareado | **vitória pareada** | W0 | vitória | casos |
|---|---|---|---|---|---|---|---|
| físico | Manto da Meia-noite | 29% | +1,2 ± 0,9 | +0,2 ± 3,2 | 52% | 40,3% | 126 |
| físico | Desespero Eterno | 17% | +0,5 ± 0,9 | −0,4 ± 3,5 | 52% | 39,7% | 126 |
| físico | **Coração de Aço** | 8% | +0,2 ± 1,0 | **+7,0 ± 3,3** | 52% | 47,1% | 126 |
| físico | Duplaguarda de Amaranto | 3% | −1,9 ± 1,0 | **−6,8 ± 3,4** | 52% | 33,3% | 126 |
| mágico | **Manto da Meia-noite** | 29% | +0,7 ± 0,8 | **+5,1 ± 3,4** | 49% | 56,9% | 144 |
| mágico | Desespero Eterno | 17% | −1,0 ± 0,8 | −5,9 ± 3,2 | 49% | 45,9% | 144 |
| mágico | Coração de Aço | 8% | +0,9 ± 0,9 | −1,6 ± 3,3 | 49% | 50,1% | 144 |
| mágico | Duplaguarda de Amaranto | 3% | −0,6 ± 0,9 | +2,4 ± 3,1 | 49% | 54,2% | 144 |

**Comparação com a forma da conclusão da tese.** A tese concluiu: um item contra dano físico, outro contra mágico, e o
item mais popular contra mágico era o pior.

- **Shen: o simulador não separa por tipo de dano.** O Anjo Guardião é o melhor nos 10 min seguintes contra os dois tipos
  (+4,1 e +2,9 pp, uns 5 erros padrão), e Desespero e Duplaguarda são os piores contra os dois. A vitória pareada não
  separa nenhum item (todos dentro de ±3 pp).
  - **Por quê:** a rota simulada é decidida pelas trocas de vida e pelas mortes dos primeiros minutos. O Anjo devolve uma
    morte, e uma morte evitada vale nos dois tipos. As resistências dos outros itens mudam menos o resultado de uma troca
    do que no LoL de PC.
  - **O item mais popular contra mágico** (o Manto, 54%) **não é o pior** em 10 min: é o segundo. Na vitória pareada
    ele fica por último (−1,7 ± 2,9), mas dentro do ruído.
- **Ornn: a forma aparece, só que invertida.** Na vitória pareada, contra físico o melhor é o **Coração de Aço**
  (+7,0 ± 3,3, uns 2 erros padrão) e o pior a Duplaguarda (−6,8 ± 3,4). Contra mágico o melhor é o **Manto da Meia-noite**
  (+5,1 ± 3,4), e o Coração de Aço cai para −1,6.
  - Há, então, um item contra cada tipo, como na tese. Mas o Coração de Aço sai contra físico, não contra mágico.
  - **Ligação com a Rodada 22:** lá, o Coração de Aço (muita vida, nenhum escudo) era o item exposto ao dano em % da vida
    máxima.
    - Nas fichas, esse dano (`vida_max_alvo`) está em 1 dos 3 adversários físicos (Sett) e em 2 dos 3 mágicos (Nasus,
      Cho'Gath).
    - O Coração de Aço vai bem justamente onde esse dano é minoria e cai onde é maioria.
    - Isso concorda com a Rodada 22, mas não prova a causa: o tipo de dano e o % da vida andam juntos nestes 6
      adversários. Separar os dois pede adversários escolhidos pela mecânica, não pelo tipo.
    - **Revisto na Parte 3.b:** com os dois separados, o Coração de Aço não muda com nenhum dos dois, e o +7,0 contra
      físico não se repetiu. Era ruído.
  - O item mais popular (o Manto, 29%) é o **melhor** contra mágico, o oposto da tese.
  - Essa leitura vem da vitória (no 10 min nada se separa) e está no limite de 2 erros padrão. Para firmar, seriam umas
    500 cópias por item.
- **O que o experimento mostra de mais firme:** sem parear, as vitórias brutas ficam entre 33% e 63%, e as diferenças
  entre itens parecem grandes (Ornn contra físico: 47,1% com o Coração de Aço contra 33,3% com a Duplaguarda). Elas vêm
  quase todas do draft e da semente. Na tese, o W no momento da compra era o único controle desse tipo de ruído; aqui o
  pareamento o tira por construção.

**Na tela:** Relatórios › Probabilidade de vitória › "Caso da tese: Shen / Ornn". A tabela mostra o ΔW em 5 e 10 min e o
fim sem parear, o pareado, W0, vitória, casos e sementes para ±1 pp. O melhor por tipo, pelo ΔW pareado, fica em destaque. Os resultados
ficam em `aprendizado.vitoria_tese_<campeão>`.

### Parte 3.b — Tipo de dano e dano em % da vida, separados ✅

**O problema:** na Parte 3, o tipo de dano e o dano que escala com a vida do alvo andavam juntos nos 6 adversários.
Um efeito "contra mágico" podia ser um efeito "contra % da vida".

**O experimento** (seed `caso_tese.separar_vida`, `ForkService.thesisCase`):
- **Quatro células** em vez de dois tipos: físico ou mágico, com ou sem dano em % da vida. "Com" quer dizer ao menos
  um termo `vida_max_alvo` ou `vida_atual_alvo` na ficha do adversário ou nos efeitos de combate dos itens da build
  que ele joga na partida simulada (`vida_campos`).
- Os 3 adversários mais presentes no Barão de cada célula:

| | com % da vida | sem % da vida |
|---|---|---|
| físico | Sett, Volibear, K'Sante | Darius, Garen, Aatrox |
| mágico | Nasus, Cho'Gath, Jax | Teemo, Kayle, Malphite |

- **4 drafts por adversário** (antes 2), para firmar: cerca de 280 cópias por item e célula, 1.130 por item.
- **A leitura 2 x 2 por item** (`ForkService.separate`), sobre as medidas pareadas (o item contra a média dos quatro na
  mesma partida):
  - **efeito do tipo:** mágico menos físico, na média de com / sem % da vida;
  - **efeito do % da vida:** com menos sem, na média dos tipos, e também dentro de cada tipo;
  - o erro padrão vem das quatro células, tomadas como independentes.

**Custo:** Ornn 2.813 s e Shen 2.653 s (12,4 e 11,8 s de máquina por cópia). O W0 é igual entre os itens em todas as
partidas, como antes.

**Ornn, efeitos em pp** (em negrito, acima de 2 erros padrão):

| 1º item | vida / resistências | tipo (ΔW 10) | % da vida (ΔW 10) | % da vida no físico (ΔW 10) | tipo (vitória) | % da vida (vitória) |
|---|---|---|---|---|---|---|
| Manto da Meia-noite | 600 / — | −0,1 ± 0,6 | −0,6 ± 0,6 | **−2,2 ± 0,9** | −1,1 ± 2,1 | −1,1 ± 2,1 |
| Desespero Eterno | 300 / 40 + 40 | −0,7 ± 0,6 | −0,3 ± 0,6 | +0,1 ± 0,9 | −1,9 ± 2,1 | +1,4 ± 2,1 |
| Coração de Aço | 700 / — | +0,4 ± 0,6 | −0,1 ± 0,6 | +0,3 ± 0,9 | −0,0 ± 2,2 | +1,0 ± 2,2 |
| Duplaguarda de Amaranto | 300 / 50 + 50 | +0,4 ± 0,6 | +1,0 ± 0,6 | **+1,9 ± 0,8** | +3,0 ± 2,1 | −1,4 ± 2,1 |

**Shen:**

| 1º item | tipo (ΔW 10) | % da vida (ΔW 10) | % da vida no mágico (ΔW 10) | % da vida no físico (ΔW 10) | tipo (vitória) | % da vida (vitória) |
|---|---|---|---|---|---|---|
| Manto da Meia-noite | +0,3 ± 0,6 | −0,8 ± 0,6 | −1,5 ± 0,9 | −0,1 ± 0,9 | −1,3 ± 2,1 | **−4,6 ± 2,1** |
| Desespero Eterno | +0,1 ± 0,5 | −0,4 ± 0,5 | +0,3 ± 0,8 | −1,0 ± 0,7 | −0,0 ± 2,1 | −0,9 ± 2,1 |
| Anjo Guardião | −0,8 ± 0,5 | +0,6 ± 0,5 | **+1,6 ± 0,7** | −0,5 ± 0,7 | +0,9 ± 2,0 | +2,9 ± 2,0 |
| Duplaguarda de Amaranto | −0,1 ± 0,5 | +0,4 ± 0,5 | −0,9 ± 0,7 | **+1,6 ± 0,7** | +0,1 ± 2,1 | +2,3 ± 2,1 |

**O que se lê:**
- **O tipo de dano não separa nenhum item**, nos dois campeões e nas duas medidas. O maior efeito de tipo é o do Anjo
  Guardião no Shen, −0,8 ± 0,5 (1,6 erro padrão). A forma da conclusão da tese (um item contra físico, outro contra
  mágico) não aparece no simulador quando o % da vida fica fixo.
- **O % da vida muda o valor de alguns itens**, e no sentido da Rodada 22:
  - O **Manto da Meia-noite** (600 de vida, nenhuma resistência) perde contra quem tira % da vida: −2,2 ± 0,9 no ΔW
    do Ornn contra físicos, −4,6 ± 2,1 na vitória do Shen.
  - A **Duplaguarda de Amaranto** (300 de vida, 50 + 50 de resistências) ganha contra quem tira % da vida dentro do
    físico: +1,9 ± 0,8 no Ornn e +1,6 ± 0,7 no Shen. É o único efeito que aparece igual nos dois campeões.
- **O Coração de Aço não muda** com nenhum dos dois fatores (todos os efeitos abaixo de 1 erro padrão), embora seja o
  item com mais vida e nenhuma resistência. A hipótese da Rodada 22 ("muita vida sem resistência é exposta ao % da
  vida") vale para o Manto e não para o Coração de Aço; a regeneração de 150% do Coração pode compensar, mas isso não
  foi medido.
- **A leitura do Ornn na Parte 3 não se repetiu.** Com os mesmos adversários físicos sem % da vida (Darius, Garen) e mais
  drafts, o Coração de Aço fica em −1,6 ± 2,3 na vitória, não em +7,0. Aquele resultado estava a 2 erros padrão numa
  tabela de 8 linhas: esperado por acaso.
- **Cuidado com comparações múltiplas:** são 32 efeitos por campeão (4 itens x 4 efeitos x 2 medidas). A 2 erros padrão,
  1 ou 2 passam por acaso. O que sustenta a leitura é a Duplaguarda repetir nos dois campeões e o Manto ir na mesma
  direção nos dois. Nada aqui passa de 2,5 erros padrão.
- **Dentro de cada célula**, o melhor 1º item muda pouco: o Anjo Guardião é o melhor do Shen nas quatro (ΔW 10 de
  +1,9 a +3,7). No Ornn o Manto é o melhor em três células, e se destaca mais contra físicos sem % da vida (+2,2 ± 0,6).

**Na tela:** o caso da tese mostra as quatro células e uma tabela nova, "Tipo de dano e dano em % da vida, separados":
os quatro efeitos por item, em ΔW pareado e em vitória pareada, com destaque acima de 2 erros padrão. Um caso
guardado antes (só por tipo) continua sendo mostrado como era.

🎯 Testes:
- `ThesisSplitTest` (3 testes): a célula guarda o tipo; os termos de % da vida são contados em qualquer profundidade da
  ficha (sem confundir `cura_vida_max_alvo`); a leitura 2 x 2 separa um item que só perde com % da vida (efeito de tipo
  zero, efeito de % da vida −4 pp, erro padrão das quatro células), e um item sem as quatro células fica de fora.
- O relatório aceita `-Dwinprob.drafts=4` e `-Dwinprob.split=true|false`.


## Parte 4 — Viés de seleção nos dados reais ✅

**O problema** é o mesmo da tese. Nas partidas reais, quem escolhe um item já está numa partida que ia bem ou mal, e a
taxa de vitória da escolha mistura as duas coisas. Os fatores da Rodada 24 e qualquer leitura das partidas reais são
**associações, não causas**. Isso agora está escrito na tela (Partidas reais › fatores de vitória) e no
`docs/rodada-21b.md` ("Limite: viés de seleção nos dados reais").

**O W aos 10 min ao lado de cada fator.** O `tools/analise/vitoria.py` ajusta, em numpy, uma logística da vitória pela
diferença de ouro do time do usuário aos 10 min, lida da curva de ouro das 86 partidas: +0,167 por mil de ouro. Isso dá
a cada partida o seu **W aos 10 min**.

As partidas se dividem em dois grupos pela diferença de ouro aos 10 min:

| grupo | partidas | vitórias | W médio aos 10 |
|---|---|---|---|
| à frente | 44 | 29 | 0,631 |
| atrás | 42 | 17 | 0,434 |

Cada fator é medido dentro de cada grupo: a diferença padronizada entre vitórias e derrotas. A leitura sai de um limite
EST, forte 0,5 e fraco 0,2:
- **"pesa nos dois grupos"**;
- **"só nas que já iam bem / mal: provável consequência"**: forte num grupo e fraco ou de sinal oposto no outro;
- **"fraco ou misto"**.

Nas 86 partidas:

| fator | à frente | atrás | leitura |
|---|---|---|---|
| dano sofrido por minuto | −1,71 | −1,72 | pesa nos dois grupos |
| monstros abatidos por minuto | +1,19 | +1,60 | pesa nos dois grupos |
| placar de visão | +0,62 | +0,79 | pesa nos dois grupos |
| **dano a campeões por minuto** | **+1,47** | **−0,26** | **só nas que já iam bem: provável consequência** |
| participação em lutas | +0,07 | +0,48 | fraco ou misto |

O dano a campeões, que a Rodada 24 dava como fator, só separa vitória de derrota nas partidas que já estavam à frente:
quem ganha bate mais, e não o contrário.

**As escolhas** são lidas com a medida da tese: o W médio no momento da escolha. As partidas reais não têm o minuto
da compra (`partida_detalhe_usuario` está vazia), então o W aos 10 min faz esse papel. Para cada item da build final
do usuário e para cada campeão jogado (ao menos 3 partidas):
- **viés** = o W médio dessas partidas menos o de todas (0,535);
- **vitória além do W** = a taxa de vitória menos o W médio dessas partidas.

| escolha | partidas | vitória | W médio aos 10 | viés | vitória além do W |
|---|---|---|---|---|---|
| Resplendor Vazio | 8 | 25% | 0,457 | −7,8 pp | −20,7 pp |
| Manto da Meia-noite | 12 | 75% | 0,583 | +4,8 pp | +16,7 pp |
| Coração Congelado | 16 | 56% | 0,577 | +4,2 pp | −1,5 pp |
| Ornn (campeão) | 31 | 65% | 0,573 | +3,8 pp | +7,2 pp |
| K'Sante (campeão) | 28 | 50% | 0,546 | +1,2 pp | −4,6 pp |

O Coração Congelado aparece em partidas que já iam um pouco melhor, e o que sobra depois do W é zero. O Resplendor
Vazio é o oposto: escolhido em partidas que já iam mal. Mesmo assim, perde mais do que o W explica. Com 8 partidas,
isso é uma suspeita, não uma medida.

**O viés por campeão também existe**: Ornn é jogado em partidas que aos 10 min já estavam 3,8 pp acima da média.

🎯 Testes:
- `tools/analise/test_vitoria.py` (6 testes, um novo): um fator que só aparece nas partidas já perdidas é lido como
  consequência.

### O formato para partidas enviadas pelo site (pronto, não ligado)

Quando o site público aceitar partidas enviadas, cada partida segue o formato do estado da Parte 1. É o mesmo JSON que
`amostra_partida.estados` guarda, para os dois casos serem lidos pelo mesmo código (`MatchState`):
- `estados`: um por 5 min, com `t`, `team`, `gold`, `spent`, `level`, `kills`, `deaths`, `dead`, `respawnIn`, `stats`
  por jogador (vida, dano de ataque, ataques por segundo, poder de habilidade, velocidade) e `towers`, `plates`,
  `drakes`, `soul`, `baron`, `elder` por lado;
- `compras`: por jogador, `[{ "item": nome da loja, "minuto": 7.5 }]`, com o minuto de cada compra (é o que falta às
  partidas reais de hoje para medir o W no momento da escolha);
- `campeoes`, `rotas`, `vencedor` (0 azul, 1 vermelho), `patch`.

**Requisitos antes de aceitar:**
- **Consentimento explícito** de quem envia, para o uso das partidas no modelo.
- **Sem nome de jogador**: só o campeão, a rota e o lado.
- **Volume mínimo por célula** antes de mostrar uma conclusão. Por exemplo, item × tipo de dano do adversário: ao menos
  400 partidas por célula; a tese tinha menos de 400 em algumas e as tratou como fracas.

Tudo isso fica **fora da exportação pública**, como as partidas reais da Rodada 24. A `amostra_partida` e o `aprendizado`
já estão no `PublicExporter.DROPPED`.

## O que fica para depois

- **Gerar as partidas no banco do app.** O ajuste e os casos rodaram numa cópia (`WinProbReportTest`). Na tela,
  "Gerar partidas simuladas" (600, uns 16 min) e "Ajustar e avaliar" deixam o w em uso. Até lá, a situação ao vivo
  segue no "ouro equivalente".
- **O Arauto** não existe na partida simulada. Entra no w quando entrar no `Match`.
- **A `Network`** não foi testada. Os dois modelos simples empatam, e com 900 estados de ajuste uma rede não teria de
  onde ganhar.
- **Por que o Coração de Aço não sente o % da vida** quando o Manto sente (Parte 3.b): medir o Coração sem a
  regeneração, numa variante só de status. E a intensidade do % da vida (hoje a célula só pergunta se há algum termo).
- **O minuto das compras nas partidas reais** (`partida_detalhe_usuario`) para medir o W no momento da escolha, como a
  tese. Hoje o W aos 10 min faz esse papel.
- **Runa e objetivo como decisão de bifurcação:** a partida não troca runas no meio, e o macro de objetivos é por lado.

