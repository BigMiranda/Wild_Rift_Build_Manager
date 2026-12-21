# Rodada 35 — Níveis das IAs por limitação (parcial)

Prompt: `docs/prompts/prompt-rodada-35-niveis-das-ias.md`. Feita em 21/12/2026, de madrugada, na fila de domingo
(item 19), sem o usuário olhando. O usuário pediu para fechar a noite (commit, push e desligar o PC) no meio dela.

## Parte 1 — As limitações ✅
- `arena/SkillLevel` (um nível), `arena/SkillLevels` (o seed `niveis_ia_7_3h.yml`). Cada nível é um conjunto de
  limitações por cima de qualquer cérebro (as regras táticas, uma IA da liga, um plano de jogo). É uma IA só.

| limitação | o que faz na Arena |
|---|---|
| `reacao` | uma ameaça (um projétil ou uma zona vindo) só é respondida depois de estar lá esse tempo (o desvio, a fuga) |
| `distracao` | chance de uma decisão se perder: o lutador fica parado naquele passo |
| `mira_graus` / `erro_mira` | as habilidades que miram saem até tantos graus fora, e com essa chance saem largas (3 vezes, no mínimo 20°) |
| `visao` | chance de não ver a ameaça daquele passo (o desvio não é oferecido) |
| `disciplina` | chance de uma decisão largar o plano de jogo |
| `recursos` | chance de uma decisão poder gastar o que o plano guarda para a fuga |

- Todas tiram números de `Arena.unit` com a semente do lutador e um contador: **a mesma semente dá a mesma luta**,
  em qualquer thread. A semente do lutador sai da `skillSeed` do cenário e do lugar dele (`SkillLevels.fighterSeed`).
  Na partida simulada, cada luta tira a sua (o assento e o momento).
- **O nível difícil não tem limitação nenhuma:** é a luta de hoje, exatamente (o teste confere, e os goldens da Arena
  não mudaram).
- `ArenaModel.Slot.skill` / `skillSeed` e `MatchModel.Slot.skill`. Nível desconhecido = 400.

**Diferença do prompt:** o prompt pedia `reacao` como "decidir a cada X ms". A primeira versão fazia isso, repetindo a
última ação, e **ajudava** os de corpo a corpo: Darius e Garen fáceis ganhavam sempre dos difíceis, porque a ação
repetida era atacar. Ficou como atraso para reagir a uma ameaça, e a `distracao` entrou no lugar do tempo perdido.

## Parte 2 — Provar a ordem ⚠️ (não passou)
`SkillLevelTest.orderReport` (`-Dlevels.report=true`): luta espelhada, com o mesmo campeão e a mesma build dos dois
lados e o lado trocado, aos 12 minutos, 20 s, cérebro tático, 10 sementes. A medida é a parcela de vitórias do primeiro
nível do par. Ele passa quando fica acima de 0,5 por mais de 2 erros-padrão.

| campeão | difícil > médio | médio > fácil | difícil > fácil |
|---|---|---|---|
| Ziggs | 0,700 ± 0,082 ✅ | 0,950 ± 0,033 ✅ | 0,925 ± 0,038 ✅ |
| Lux | 1,000 ± 0 ✅ | 0,600 ± 0,067 ❌ | 1,000 ± 0 ✅ |
| Jinx | 0,550 ± 0,033 ❌ | 0,600 ± 0,055 ❌ | 0,975 ± 0,025 ✅ |
| Darius | 0,500 ± 0 ❌ | 0,500 ± 0,037 ❌ | 0,575 ± 0,038 ❌ |
| Garen | 0,425 ± 0,053 ❌ | 0,475 ± 0,025 ❌ | 0,475 ± 0,025 ❌ |
| Zed | 0,400 ± 0,100 ❌ | 0,300 ± 0,133 ❌ | 0,600 ± 0,100 ❌ |
| Malphite | 0,525 ± 0,025 ❌ | 0,475 ± 0,025 ❌ | 0,375 ± 0,042 ❌ |

- **Nos de habilidades miradas** (Ziggs, Lux, Jinx), o difícil ganha do fácil sempre, por muito.
- **Nos de corpo a corpo** (Darius, Garen, Zed, Malphite), as limitações quase não mudam a luta. As habilidades deles
  não miram (alvo, área em volta de si), não há projétil para desviar, e no espelho sem plano a disciplina e os
  recursos não entram. A `distracao` atrasa os dois ataques igualmente no começo, e a luta longa dilui.
- O que falta para o corpo a corpo, como proposta: uma limitação de **escolha** (usar a habilidade fora da hora: o
  controle antes do avanço do adversário, a cura com a vida cheia), que as regras táticas hoje acertam sempre.
- O teste fixo (`theHardLevelBeatsTheEasyOneInAMirror`) usa o Ziggs, onde a ordem existe.

## Parte 3 — Ancorar o difícil no real ⏸ (não feita)
Não foi feita. A âncora pede a partida simulada no nível difícil contra as partidas reais (mortes e abates por
minuto, parcela do dano por classe, duração), e só as limitações do difícil podem mudar. Hoje o difícil é a luta sem
limitação, e a calibração (Rodadas 25 e 31) já diz que o simulador não acompanha o real.

## Parte 4 — A dificuldade de uma saída ⏸ (não medida)
A régua está no seed (`dificuldade`: a queda da efetividade do difícil para o fácil sobre a da classe, e 80% de acordo
com a conferência). A lista de conferência (Lee Sin, Riven e Yasuo mais difíceis que Garen, Malphite e Annie;
"punir o recurso" mais difícil que "trocar e recuar") está no seed e nas pendências. **Sem a ordem provada nos de
corpo a corpo, a dificuldade não é medida**, e as saídas seguem com "dificuldade não medida".

## Parte 5 — Onde os níveis aparecem ✅ (parcial)
- **Na Arena:** "Nível" em cada lutador (difícil por padrão, médio, fácil).
- **Na partida simulada:** "Nível" por lado.
- Na guia e na caixa, nada: a dificuldade não passou.
- Textos em `i18n-r35.js`.

## Parte 6 — Fechamento
- 🎯 `SkillLevelTest`: as limitações são determinísticas (mesma semente, mesma luta; outra semente, outra luta); o
  difícil é exatamente a luta sem nível; e o difícil ganha do fácil no espelho do Ziggs.
- Os goldens da Arena (`ArenaRegressionTest`, `ArenaPolicyMigrationTest`), `GamePlanTest`, `MatchTest` e
  `MatchDraftTest` passaram.
- `npm run build` limpo; `npm test`: 71 testes, 69 passaram, 0 falhas.
- A suíte inteira não rodou depois desta rodada (rodou antes dela: 802 testes, 0 falhas).

## Suposições
- A reação como atraso para reagir, e não como intervalo entre decisões (Parte 1).
- Os números do médio e do fácil são EST.
- A ordem não passou, então as Partes 3 e 4 ficaram para depois, e não para ajustar os números até a tabela fechar.
