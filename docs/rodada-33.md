# Rodada 33 — Builds pelo trilho do arquétipo, e por que a busca puxa para tanque

Prompt: `docs/prompts/prompt-rodada-33-trilho-do-arquetipo.md`. Executada em 20/12/2026, na fila de domingo (item 17),
depois das rodadas 31 e 30, sem o usuário olhando.

## Parte 1 — Medir o viés antes de mexer ✅

`TrackBiasReportTest` (opcional, `-Dtrack.report=`), numa cópia do banco (a mesma da Rodada 31, de 20/12). Os
campeões são os que têm **8 ou mais builds reais lidas** (os itens do fim da partida, 3 ou mais itens): **75** hoje, mais
que os 54 do prompt.
- **A campanha:** o 1º lugar da última campanha completa, "Patch 7.3f - todos" (11 a 17/11, a que gerou o site
  estático de 17/11).
- **As reais:** os itens lidos do fim da partida. As correções do formulário não entram: elas são poucas, e a medida é
  de frequência.
- **"Hoje":** a Descoberta do código atual, no orçamento rápido, numa amostra. Ela leva minutos por campeão, e os 75
  passariam de 30 min num processo só (a regra do domingo). Suposição registrada.
- **O arquétipo** de cada build é o do app (`BuildArchetypes`, pelo ouro dos status).
- **Um item é defensivo** quando mais da metade do ouro dos status dele vai para a família `defesa`
  (`classificacao_7_3d.yml`: Vida, Armadura, Resistência Mágica, escudos, cura, Tenacidade).

**Por classe:**

| classe | conjunto | campeões | itens defensivos por build | builds tanque | itens comuns no campeão (≥10% dos reais) | itens nunca vistos nele, por build |
|---|---|---:|---:|---:|---:|---:|
| Atirador | campanha | 17 | **1,18** | 0 de 17 | 25% | 4,1 |
| Atirador | reais | 17 | 0,14 | 0 de 265 | — | — |
| Mago | campanha | 9 | **1,11** | 0 de 9 | 30% | 3,9 |
| Mago | reais | 9 | 0,22 | 0 de 143 | — | — |
| Assassino | campanha | 17 | **0,94** | 0 de 17 | 15% | 5,0 |
| Assassino | reais | 17 | 0,39 | 0 de 187 | — | — |
| Lutador | campanha | 7 | **4,00** | 2 de 7 (29%) | 26% | 4,3 |
| Lutador | reais | 9 | 1,96 | 24 de 110 (22%) | — | — |
| Especialista | campanha | 3 | 3,67 | 1 de 3 | 33% | 4,0 |
| Especialista | reais | 4 | 2,31 | 15 de 42 (36%) | — | — |
| Controlador | campanha | 10 | **4,00** | **4 de 10 (40%)** | **0%** | 5,7 |
| Controlador | reais | 10 | 1,40 | 28 de 153 (18%) | — | — |
| Tanque | campanha | 6 | 5,17 | 6 de 6 | 36% | 3,5 |
| Tanque | reais | 9 | 4,90 | 168 de 188 (89%) | — | — |

**O que o quadro mostra:**
- **O viés não é "arquétipo tanque" nos carregadores:** nenhum atirador, mago ou assassino recebeu build tanque.
- **É defesa infiltrada.** A campanha põe de 4 a 8 vezes mais itens defensivos nos carregadores que os jogadores
  reais.
- **Num quarto dos carregadores, ela troca o arquétipo** para lutador: ataque com defesa. Jinx, Samira, Sivir e Ezreal
  recebem lutador, com as reais em crítico (e adcaster no Ezreal). Gwen e Diana também recebem lutador, com as reais
  em mago explosivo, e Mel o mesmo.
- **Nos suportes, o puxão é para tanque e lutador.** Os Controladores ficam com 4 itens defensivos por build, e
  nenhum item da campanha é comum nos jogadores reais (Lulu, Soraka, Yuumi, Morgana e Zyra recebem lutador, Janna e
  Sona recebem tanque, e as reais deles são suporte ou mago).
- **E a campanha é exótica em todas as classes.** De 6 itens, de 3,5 a 5,7 nunca aparecem em nenhuma build real do
  campeão, e só de 15% a 36% dos itens dela são comuns nos jogadores reais.

**A causa, pela nota.** Nos carregadores a quem a campanha deu lutador (com as reais quase nunca lutador), comparei a
nota (`nota_builds`) da build real mais comum com a da campanha: aos 15 min, leitura rápida, as mesmas partes e os
mesmos pesos. Em cada célula, os pontos da parte × o peso dela. A parte "duelos" fica fora da leitura rápida, e a nota
é a média ponderada das outras.

| campeão | build | arquétipo | nota | p20 | ofensiva | corrida | defensiva (peso 0) |
|---|---|---|---:|---:|---|---|---:|
| Ezreal | real mais comum | adcaster | 65,6 | 46,8 | 80,5 × 0,54 | 42,4 × 0,35 | 0 |
| Ezreal | campanha | lutador | **68,8** | 44,6 | 74,4 × 0,48 | **61,9** × 0,39 | 31,7 |
| Jinx | real mais comum | crítico | 69,7 | 46,9 | 76,1 × 0,54 | 59,7 × 0,35 | 0 |
| Jinx | campanha | lutador | **70,9** | 62,2 | 70,8 × 0,48 | **71,1** × 0,39 | 36,3 |
| Diana | real mais comum | mago explosivo | 67,8 | 48,3 | 85,2 × 0,52 | 42,5 × 0,36 | 0 |
| Diana | campanha | lutador | **69,7** | 41,9 | 79,0 × 0,48 | **58,3** × 0,39 | 36,7 |
| Mel | real mais comum | mago explosivo | 40,3 | −0,3 | 75,3 × 0,42 | 17,0 × 0,29 | 0 |
| Mel | campanha | lutador | **46,5** | 0,3 | 68,5 × 0,38 | **47,3** × 0,31 | 41,8 |
| Samira | real mais comum | crítico | **72,0** | 61,3 | 80,8 × 0,54 | 58,3 × 0,35 | 21,9 |
| Samira | campanha | lutador | 59,7 | 38,9 | 64,2 × 0,48 | 54,3 × 0,39 | 50,3 |
| Gwen | real mais comum | mago explosivo | **56,7** | 40,4 | 70,2 × 0,52 | 37,1 × 0,36 | 5,8 |
| Gwen | campanha (lida hoje como tanque) | tanque | 50,1 | 31,5 | 39,5 × 0,35 | 58,4 × 0,39 | 53,8 × 0,13 |

**A conta do Ezreal.** A real ganha 6,1 pontos de ofensiva (× 0,54 = +3,3) e perde 19,5 de corrida (× 0,37 = −7,2). A
nota, normalizada sem os duelos:
- real: (0,54 × 80,5 + 0,35 × 42,4) / 0,89 = 65,6;
- campanha: (0,48 × 74,4 + 0,39 × 61,9) / 0,87 = 68,8.

**De onde vem o viés:**
1. **A corrida** ("quem morre perde"). A build com defesa morre depois e ganha 10 a 30 pontos de corrida. Ela perde
   poucos pontos de ofensiva, porque a ofensiva mede o tempo para matar um alvo, e os itens defensivos de dano
   (Terminus, Malmortius, Sedenta) seguram parte do dano.
2. **Os ajustes de arquétipo** (`nota_builds › arquetipos`). Crítico, adcaster e mago explosivo ganham +0,10 a +0,15 de
   ofensiva e −0,10 a −0,15 de defensiva. Lutador não tem ajuste. Na build real do carregador, a corrida pesa menos
   (0,35), e na de lutador pesa mais (0,39): o ajuste que devia proteger o carregador desloca o peso para a corrida
   justamente na build que ganha a corrida.
3. **A defensiva tem peso 0 nos carregadores e não decide.** A robustez (p20) também não: a campanha ordena pela nota,
   e a p20 só pesa na escolha final.

**As mudanças desde 17/11 corrigiram?** Em parte, e não na nota:
- o filtro de propósito da Rodada 22 marca as builds fora do propósito;
- os arquétipos revistos de 18/12 (`3ffff6e`) leem a build tanque da Gwen como tanque, e não lutador.

Mas a nota é a mesma de 17/11 (`nota_builds_7_3d.yml`). Pela conta acima, a corrida continua levando 4 dos 6
carregadores para a build de lutador.

**A Descoberta de hoje** (orçamento rápido) **não rodou na amostra**. O primeiro campeão (Ezreal) passou de 19 min sem
terminar, e o processo seria cortado em 30 min sem salvar nada. Fica registrado: a medida "hoje" desta parte é a nota
acima (o mesmo código que a Descoberta de hoje usa para ordenar), e não a Descoberta inteira.

## Parte 2 — O trilho ✅

`arena/track/`: `TrackModel` (puro), `TrackService`, `api/TrackController` (`/api/trilho`, só no app local), seed
`trilho_7_3h.yml`, tela **Admin › Trilhos** (`pages/Tracks.jsx`, textos em `i18n-r33.js`).

**Os arquétipos do campeão (1 a 3):**
- **Com 8 builds reais ou mais:** os das builds dele com 15% delas ou mais.
- **Com menos:** os dos campeões da mesma subclasse **e do mesmo dano principal**, com as poucas builds dele valendo 3.
  O dano principal vem do perfil: físico ou mágico com 60% do dano.
  - Sem o filtro de dano, o Akshan (Assassino) recebia "mago explosivo", porque Akali, Diana e Ekko dominam a subclasse.
  - Com o filtro, ele recebe crítico e letalidade.
- **Sem isso:** os da classe pelo mesmo dano.
- **O LoL de PC:** o app não tem builds dele hoje (o `meta.json` só traz presença e elo). O campeão que nem a classe
  cobre fica **"sem trilho"**, e nada dele é publicado. São 2 hoje.
- **A sua correção vale sobre tudo isso.** Ela fica em `aprendizado › trilho_correcoes` e é feita na tela (os chips de
  arquétipo, "salvar" e "voltar ao lido").

**Os itens e o núcleo:**
- **Os itens de cada arquétipo:** os que aparecem nas builds reais dele, de todos os campeões. O próprio campeão vale
  3, e entra o item com 8% ou mais (pelo peso).
- **O núcleo:** os 2 itens prontos mais frequentes do campeão no arquétipo. Componentes (como a Espada Longa) nunca
  entram, e quem tem poucas builds recebe os do arquétipo. Conta a frequência, e não a vitória.
- **As botas:** as mais frequentes do arquétipo.

**A origem fica escrita:**
- "vista em N partidas", com as suas à parte por conta (Ornn: 32 da principal e 43 da smurf);
- "build do arquétipo (a subclasse / a classe; N builds dele)";
- "corrigida por você".

A sugestão do simulador fica para a Parte 4: ela é uma troca medida ao lado do tronco, e não um trilho.

**A trava (teste fixo, `TrackModelTest`):**
- uma build é recusada se o arquétipo dela não está no trilho, ou se tem menos de 70% dos itens no trilho dele;
- sem trilho, nada passa;
- o seed fica em 70%.

**Nos dados de hoje:**
- origem dos arquétipos: 75 campeões pelas builds dele, 65 pela subclasse, 2 pela classe e 2 sem trilho;
- a trava aceita 78% das builds reais dos 75 campeões (850 de 1.088): as recusadas são as que fogem do próprio
  campeão;
- **a trava recusa 128 dos 131 primeiros lugares** da campanha "Patch 7.3f - todos".

| classe | 1º da campanha que passa | builds reais que passam |
|---|---:|---:|
| Assassino | 1 de 26 | 151 de 187 |
| Atirador | 1 de 23 | 211 de 265 |
| Controlador | 0 de 13 | 119 de 153 |
| Especialista | 0 de 9 | 28 de 42 |
| Lutador | 0 de 18 | 71 de 110 |
| Mago | 1 de 26 | 108 de 143 |
| Tanque | 0 de 16 | 162 de 188 |

**Conferido na tela** (instância de teste da worktree, :8089, sobre uma cópia do banco):
- a lista dos 144 campeões, com os ícones do núcleo e das botas;
- a correção do Akshan (crítico, letalidade e ao acertar), salva e mostrada como "corrigida por você".
