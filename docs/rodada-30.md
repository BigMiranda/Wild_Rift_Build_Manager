# Rodada 30 — IAs de luta em equipe, ao lado das da fase de rotas

Prompt: `docs/prompts/prompt-rodada-30-ias-de-luta-em-equipe.md` (escrito em 12/12, revisto em 20/12). Executada em
20/12/2026, depois da Rodada 31, na fila de domingo (item 13c), sem o usuário olhando.

**A regra principal ficou de pé:** as IAs de rota não mudam nem são invalidadas.
- As IAs de luta em equipe têm objetivo próprio, `liga_time`, com o seu banco (`ia_validacao_time_7_3h.yml`) e a sua
  receita (`treino_liga_time_7_3h.yml`).
- São **arquivos à parte de propósito.** A impressão de uma IA de rota e a receita que faz uma campanha repetir um dono
  (`LeagueTrainer.recipe`) leem os seeds da liga de rota, e esses seeds não mudaram nem uma linha.
- O banco de rota continua com as mesmas 504 lutas e as mesmas chaves (`TeamLeagueTest`).

## Parte 1 — As lutas em equipe no banco de validação e no treino ✅

**Os tipos novos,** só para `liga_time` (`LeagueModel.TEAM_TYPES`):
- **`time5`:** 5 contra 5 diante de um objetivo (Dragão, Barão ou Arauto, em rodízio pela semente), aos 14 e aos 22
  minutos, 35 s de luta;
- **`time3`:** 3 contra 3 no rio ou na selva, aos 9 e aos 16 minutos, 30 s.

**O banco** (`LeagueModel.teamBank`, `LeagueService.teamBank`) tem 7 classes dominantes × 2 adversários × 2 tipos
× 2 minutos × 2 sementes = **112 lutas, 8 por célula** (classe dominante do time inimigo × tipo de luta).

**Os times** saem das vagas por rota do seed (`composicao`):
- `time5`: Tanque, Assassino, Mago, Atirador, Controlador;
- `time3`: Lutador, Mago, Atirador.

O jogador ocupa a vaga da sua classe (a última, quando a classe dele não tem vaga). No time inimigo, o adversário e o
outro campeão da classe dominante ocupam a vaga da classe e a seguinte. Cada outra vaga recebe um campeão da classe do
banco, em rodízio pela semente, e ninguém aparece duas vezes na mesma luta. As builds seguem a progressão no minuto,
contra o time inimigo inteiro.

**A luta** (`LeagueService.teamScenario`) põe cada lado numa coluna, de frente para o outro, na rota única. O jogador
fica no índice 0 e o adversário no 1, como em toda luta da liga. Os outros 9 jogam com a Tática, fixa.

**Suposições desta execução** (pergunta em `pendencias-usuario.md`), todas `EST`:
- o objetivo é só um rótulo: a luta é a dos times diante dele, sem o monstro e sem tropas;
- os dragões e almas da Rodada 22 não entram;
- o "objetivo garantido" da recompensa é o time vencer.

**O êxito** de uma luta em equipe é o time do jogador vencer (`LeagueModel.success`, `r.winner == 0`), com qualquer um
de pé.

**A observação.** O esquema 4 vê os 3 inimigos mais próximos (o alvo primeiro), os 2 aliados mais próximos e o
relógio. Não vê o objetivo nem a Vida do grupo. Para a prova da Parte 3 ele basta: a IA de luta em equipe é residual
sobre a Tática como as outras, e a Tática já joga o 5 contra 5 com o que vê. **O esquema 5 só entra se a prova mostrar
que falta.** Assim as IAs de rota seguem no esquema 4, sem migração.

**A receita** é a atual da liga de rota (passo 0,05, ligações de estilo e vieses, ordem por luta, êxito primeiro,
seleção por margem de 1 erro-padrão, paciência e volta). Ela vem com tetos próprios, porque a luta de 10 campeões custa
mais:
- rápido: classe 16 × 12 × 12, campeão 12 × 12 × 12;
- completo: classe 40 × 16 × 16, campeão 24 × 16 × 16;
- seleção: 32 lutas a cada 4 gerações, paciência 4, uma volta.

O treino sorteia os times do mesmo jeito do banco, com os campeões da liga (nunca os do banco). O sorteio do pool de
rota não mudou: os tipos de time só entram no currículo quando o seed os nomeia.

**A recompensa da luta em equipe** (`TeamReward`, `recompensa_time` no seed) dá o papel pela classe principal e soma
estes termos:
- o time vence e o treinado fica vivo;
- **linha de frente** (Tanque, Lutador): a parcela do dano que o time sofreu e o tempo de controle nos inimigos;
- **dano** (Assassino, Mago, Atirador, Especialista): a parcela do dano do time, se terminou vivo;
- **suporte** (Controlador): a parcela da cura e do escudo do time em aliados (medidos desde a Rodada 25, agora também
  por precaução e peel, Rodada 31) e o carregador do time vivo.

O suporte segue o propósito "proteger o atirador" da Rodada 22: assim a mesma recompensa serve às guias por propósito
da `proposta-site-enxuto.md`. A recompensa só desempata. A ordem é o êxito do banco, como na liga de rota.

**O que fica salvo:** `PolicyRepository.Record.objective = liga_time`. O salão de uma IA de time só tem IAs de time,
e o de uma IA de rota só tem IAs de rota.

**Testes** (`TeamLeagueTest`):
- o banco de time (112 lutas, 8 por célula, times inteiros, a classe dominante duas vezes, ninguém repetido,
  determinístico);
- a luta de 10 com o êxito igual à vitória do time;
- a matriz igual com 1 e com 4 threads;
- a recompensa por papel (o cuidado do suporte, o carregador vivo);
- o banco de rota intacto (504 lutas, chaves com as 14 partes de antes).

## Parte 2 — Quem usa qual IA ✅

**O Automático** (`AutoBrain.choose`) olha quantos campeões de cada lado estão a até `raio` (1.500) do campeão, ele
mesmo contando no lado dele.
- **Com 3 ou mais de cada lado** (`luta_em_equipe` em `ia_automatica_7_3d.yml`, `EST`), é luta em equipe: ele usa só as
  IAs `liga_time` do campeão e da classe, pelas mesmas regras de antes (o cenário, o parecido, o geral, a classe).
- **Sem nenhuma IA de time,** segue com as de rota, depois com a de classe e com a Tática, como antes, e marca isso
  (`Choice.teamFallback`). *Mudou em 23/12/2026 (Rodada 39, Parte 8): agora é a Tática. As de rota param de conjurar num
  5 contra 5.*
- **Em qualquer outra luta,** as IAs de time ficam de fora.
- Um treino de rota nunca começa de uma IA de time (`warmStart`).

**O relatório da luta** (Simulações › Arena, o cérebro Automático de cada lutador) diz se a luta contou como luta em
equipe e se faltou IA de time (`Choice.fight`, `arena.autoBrain.team` / `teamNone`).

**A partida simulada** (Rodada 10) passa a usar as IAs de time nas lutas de objetivo sem mudança própria: ela prepara
as lutas pelo `ArenaService`, que chama o Automático com todos os campeões da luta, e uma luta de objetivo com 3 ou
mais de cada lado perto é luta em equipe. Enquanto não houver IA `liga_time`, nada muda nela.

**Testes** (`AutoBrainTest.theTeamFightUsesTheTeamAiAndTheLaneFightTheLaneOne`):
- 2 por lado usa a de rota, e 4 por lado usa a de time;
- sem IA de time, a de 4 por lado usa a de rota e diz por quê;
- a IA de rota salva antes continua compatível e continua a do 1 contra 1;
- o treino de rota começa da de rota.

## Parte 3 — A prova, antes da campanha ❌ (não passou: a campanha não roda)

Na mesma cópia do banco da Rodada 31 (`backend/data/r31/base.db`), sem salvar nada (`TeamProofReportTest`,
`-Dteam.report=`), rodaram 4 donos no orçamento completo, 2 sementes cada, a partir da rede zerada (a Tática), cada um
medido no banco de time contra a Tática nas mesmas lutas, com o aceite da liga de rota (`z_media` 1, `pior_celula`
15 com `z_celula` 3):

| dono | semente | gerações | seleção (êxitos: partida → escolhida, de 32) | banco: IA x Tática (112 lutas) | por tipo (IA x Tática) | z da média | aceita? | treino |
|---|---:|---:|---|---|---|---:|---|---:|
| IA de Tanque | 1 | 16 | 7 → 7 | sem melhora: nada validado | — | — | não | 109 s |
| IA de Tanque | 2 | 16 | 8 → 8 | sem melhora | — | — | não | 98 s |
| IA de Controlador | 1 | 28 | 5 → 5 | sem melhora | — | — | não | 150 s |
| IA de Controlador | 2 | 16 | 8 → 8 | sem melhora | — | — | não | 87 s |
| Ornn | 1 | 24 | 15 → 18 (geração 16) | 44,6% x 46,4% | time5 39,3% x 46,4%; time3 50,0% x 46,4% | −0,53 | não (média −1,8 ponto) | 166 s |
| Ornn | 2 | 24 | 11 → 17 (geração 20) | **51,8% x 46,4%** | time5 51,8% x 46,4%; time3 51,8% x 46,4% | 1,50 | **sim** | 131 s |
| Lulu (suporte com escudo) | 1 | 16 | 6 → 6 | sem melhora | — | — | não | 89 s |
| Lulu | 2 | 24 | 6 → 6 | sem melhora | — | — | não | 123 s |

A validação de um dono leva 16 s (112 lutas, 20 threads). O treino leva de 1,5 a 3 min. A luta em equipe saiu bem mais
barata que o estimado no seed: a paciência para quase todos na geração 16.

**Erro-padrão.** Com 112 lutas, o erro-padrão de uma taxa perto de 50% é de cerca de 4,7 pontos. O z da média é
calculado pelas lutas discordantes, como na liga de rota.

**O critério do prompt:** pelo menos 3 dos 4 aceitos em `time5` contra a Tática, por mais que o ruído.
- **Passou 1 dos 4:** o Ornn, numa das duas sementes, com z 1,5.
- A outra semente do Ornn ficou abaixo da Tática.
- As duas classes e a Lulu não acharam nenhuma geração melhor que a Tática na seleção, em nenhuma semente.

**Resultado: a prova não passou, e a Parte 4 (a campanha) não roda.** A Tática continua nas lutas em equipe. A Parte 2
do Automático fica valendo para quando houver IA de time: hoje ele diz "luta em equipe, mas ainda sem IA de luta em
equipe: a de rota".

**O que a prova sugere** (para a próxima tentativa, sem decidir nada aqui):
- A Tática do lado do jogador vence só **16% a 25% das lutas de seleção** (5 a 8 de 32). No banco, 46%. O time
  inimigo leva a classe dominante duas vezes, e o sorteio do pool sai mais desequilibrado que o banco. Com tão poucas
  vitórias, o sinal do êxito é fraco para a estratégia evolutiva. Um pool equilibrado (ou a medida pela vantagem de
  Vida) daria mais sinal.
- O esquema 4 vê 3 inimigos e 2 aliados. No 5 contra 5 faltam o 4º e o 5º de cada lado e a Vida do grupo. É o esquema
  5 que o prompt previu, a testar antes de outra campanha.
- O suporte (Lulu, IA de Controlador) não ganhou nada. A recompensa por papel só desempata, e a ordem é o êxito do
  time. Um suporte muda pouco o resultado de um 5 contra 5 pela Tática, que já protege por precaução (Rodada 31).

## Parte 4 — A campanha ⏸ (não roda: a prova da Parte 3 não passou)

Nada da Parte 4 foi feito: o "Treinar IAs de luta em equipe" em Admin › Campanhas, a coluna do objetivo na fila, o
importador, a rotina diária e o doc do treino em outro computador. É o que o prompt manda ("se não passarem, registre e
pare").

## Parte 5 — Fechamento

**Testes:**
- as IAs de rota salvas antes continuam valendo: compatíveis, sem migração, e a do 1 contra 1 é a mesma
  (`AutoBrainTest`). O seed da liga de rota e o da validação dela não mudaram, então a impressão também não muda;
- uma luta de 2 por lado usa a de rota, uma de 4 por lado usa a de time, e sem IA de time a luta em equipe usa a de
  rota (`AutoBrainTest`);
- a matriz `liga_time` é igual com 1 e com 4 threads (`TeamLeagueTest`);
- **o importador com `liga_time` não foi testado:** ele é da Parte 4, que não rodou.

`./mvnw test`: 781 testes, 0 falhas, 32 pulados (os opcionais, a prova `TeamProofReportTest` entre eles); `npm run build` e `npm test` (68) limpos. As digitais douradas não mudaram.
