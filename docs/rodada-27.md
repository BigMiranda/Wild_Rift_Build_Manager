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

<!-- PARTES -->
