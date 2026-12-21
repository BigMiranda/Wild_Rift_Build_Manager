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
mesmos pesos. Em cada célula, os pontos da parte × o peso dela. A parte "duelos" fica fora da leitura rápida, e a
média é a média ponderada das outras (o total que a Descoberta ordena vem na Parte 3).

| campeão | build | arquétipo | média | p20 | ofensiva | corrida | defensiva (peso 0) |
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
3. **O piso, e a robustez.** A Descoberta não ordena pela média: ordena pelo total, 0,6 × média + 0,4 × p20, menos o
   piso. O piso tira (piso − defensiva) dos atiradores e magos (piso 20) e dos assassinos (10), e a build real de um
   carregador tem defensiva 0. Assim, Ezreal, Jinx e Mel perdem 20 pontos, Diana 10 e Gwen 4, e a build de lutador não
   perde nada. A p20 também puxa: as reais morrem cedo em algumas lutas da corrida. *Corrigido na Parte 3: antes eu
   dizia que a p20 só pesava na escolha final.* Pelo total, a real mais comum fica à frente só em 2 de 6 (Gwen e
   Samira).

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

## Parte 3 — A nota sem puxar para tanque: medida, **não aplicada**

A Parte 1 mostrou a causa: a corrida ("não morrer"), o piso de defensiva e a p20. Implementei a parte nova pedida, e a
conferência não passou. Por isso a regra do prompt manda registrar e não aplicar.

**A parte `equipe`** (`BuildScore.TEAM`, `nota_builds_7_3d.yml › equipe`):
- é a parcela da build no dano do time, na luta de equipe genérica da efetividade (quatro aliados ao lado, os dois
  lados morrem e crescem com o minuto), contra a parcela da referência sem itens na mesma luta;
- é lida como o índice ofensivo: o dobro da parcela da referência dá 50 pontos;
- fica no código com **peso 0 em todas as classes**, e só roda quando tem peso. Nada do app muda.

**O "w" da Rodada 27 (quanto a build mexe na vitória) não entrou.** O modelo de vitória lê o estado de uma partida
simulada. Medir uma build com ele pede bifurcações de partida por build (minutos por build, e uma campanha inteira por
classe), o que passa do orçamento de 30 minutos por processo. Suposição registrada em `pendencias-usuario.md`.

**A conferência.** As 6 builds de carregador da Parte 1, aos 15 min, na leitura rápida, pelo **total** (o que a
Descoberta ordena), em três versões da nota:
- **A** = a de hoje;
- **B** = a parte `equipe` com 0,20 tirados da corrida dos carregadores;
- **C** = B sem o piso.

| campeão | real A | lutador A | real B | lutador B | real C | lutador C |
|---|---:|---:|---:|---:|---:|---:|
| Diana | 50,0 | **58,6** | 42,1 | **46,0** | **52,1** | 46,0 |
| Ezreal | 38,1 | **59,1** | 28,0 | **50,9** | 48,0 | **50,9** |
| Gwen | **46,0** | 42,7 | **46,9** | 36,5 | **51,1** | 36,5 |
| Jinx | 40,6 | **67,4** | 32,6 | **54,4** | 52,6 | **54,4** |
| Mel | 4,1 | **28,0** | 4,4 | **26,1** | 24,4 | **26,1** |
| Samira | **67,7** | 51,4 | **60,2** | 38,4 | **60,2** | 38,4 |
| **real à frente** | 2 de 6 | | 2 de 6 | | 3 de 6 | |

**O que as versões mostram:**
- **A parte `equipe` sozinha (B) não move a ordem**, porque o piso decide.
- **Sem o piso (C), a distância cai de ~20 para ~2 pontos.** Mesmo assim, Ezreal, Jinx e Mel continuam atrás, pela p20:
  - a build de lutador tem uma p20 melhor (Ezreal 41,9 contra 28,9; Jinx 44,0 contra 35,1);
  - a parte `equipe` dá a ela parcelas boas (Jinx 22,8 contra 29,1 da real), porque quem vive mais tempo também causa
    mais dano no total.
- **Não apliquei nenhuma versão.** Mexer mais (a p20 só das partes de dano, outros pesos) seria ajustar a nota até
  passar em 6 exemplos. A escolha fica com o usuário (`pendencias-usuario.md`). O trilho (Partes 2 e 4) não depende da
  nota: os troncos vêm da frequência, e o simulador só sugere trocas dentro do arquétipo.

Os 3 relatórios estão em `backend/target/track/nota_A.md`, `nota_B.md` e `nota_C.md` (fora do git); os seeds das
versões, ao lado.

## Parte 4 — A campanha de troncos ✅

"Troncos pelo trilho", em **Admin › Campanhas** (`components/TrunksPanel.jsx`, `arena/track/TrunkService`,
`/api/trilho/troncos`). Para cada campeão, **um tronco por arquétipo do trilho** (de 1 a 3).

**O tronco** (`TrackModel.trunk`, números em `trilho_7_3h.yml › troncos`):
- o núcleo, e depois os itens prontos do arquétipo pela parcela, até 5, nunca dois de um mesmo grupo exclusivo da loja;
- as botas mais usadas entram depois dos 2 primeiros itens. A posição é estimada: o fim da partida não diz quando as
  botas foram compradas;
- as runas, os feitiços e o ouro vêm da primeira build salva do campeão, ou ele sozinho;
- todo tronco passa na própria trava (teste fixo).

**A sugestão do simulador:**
- uma troca por vez, de um item fora do núcleo, por um dos 3 itens seguintes do arquétipo;
- a troca precisa manter o arquétipo (lido de novo) e a trava;
- ela é medida pelo total da nota (leitura rápida, 15 min), e fica a melhor que ganhar 2 pontos ou mais;
- **ela fica ao lado do tronco e nunca o substitui.**

**Onde os troncos ficam (suposição):** em `aprendizado › trilho_troncos`, e não como builds salvas.
- O prompt pedia "salvos como builds recomendadas marcadas 'do trilho'".
- Só que as builds salvas alimentam a progressão natural, e a progressão entra na impressão das IAs. Salvar 200
  troncos faria a rotina mandar IAs de volta ao treino.
- Por isso o painel tem **"abrir no planejador"**: abre o tronco como rascunho, com o nome "<Campeão> · <Arquétipo>
  (do trilho)", e o usuário salva o que quiser.
- Fica a pergunta em `pendencias-usuario.md`.

**A rotina diária** (`tools/rotina_diaria.ps1`):
- tem a etapa `troncos`, entre a calibração e as partidas simuladas;
- ela roda quando muda o hash dos dados do jogo, ou o hash dos agregados dos trilhos (`/api/trilho/troncos/hash`:
  arquétipos, núcleo, botas e a parcela de cada item, arredondada a 1%);
- só os campeões cujo trilho mudou são medidos de novo;
- com um backend de antes desta rodada (sem o endpoint), a etapa é pulada;
- "parar tudo" para os troncos também.

**Conferido na tela** (:8089, cópia do banco):
- o painel com os 10 troncos e os ícones;
- a sugestão ("trocar A → B +Δ");
- "abrir no planejador", que abriu o tronco do Ornn no Gráfico com "← voltar: Troncos pelo trilho".

**O tempo:** os 10 campeões abaixo, com a sugestão medida, levaram **71 s** (de 1 a 15 s por campeão). Os 144
campeões com trilho devem levar perto de 17 min. A primeira volta fica para a rotina ou para o botão: não rodei no
banco real.

## Parte 5 — Os 10 troncos e o fechamento

Os 5 primeiros têm muitas partidas reais; os 5 últimos têm poucas, e o trilho deles vem da subclasse.

| campeão | arquétipo | origem | tronco (as botas na ordem de compra) | trava | nota 15 min | sugestão do simulador |
|---|---|---|---|---:|---:|---|
| Jinx | Crítico | vista em 16 partidas | Furacão de Runaan, Hexótica C44, Grevas do Berserker, Gume do Infinito, A Coletora, Lembrete Mortal | 100% | 44,3 | nenhuma ganhou |
| Ezreal | ADCaster | vista em 25 partidas | Muramana, Rancor de Serylda, Passos Imortais, Força da Trindade, Lança de Shojin, Espada do Rei Destruído | 100% | 30,9 | Força da Trindade → Colhedor de Essência (+11,5) |
| Lux | Mago explosivo | vista em 21 partidas | Orbe do Infinito, Eco de Luden, Botas de Mana, Capuz da Morte de Rabadon, Ápice da Tempestade, Perdição de Lich | 100% | 5,5 | Capuz → Tridente da Oceânide (+4,3) |
| Lux | Suporte | vista em 6 partidas | Foice da Névoa Negra, Ecos de Helia, Botas Ionianas da Lucidez, Eco Harmônico, Turíbulo Ardente, Cajado Aquafluxo | 100% | 10,9 | Eco Harmônico → Juramento do Cavaleiro (+6,1) |
| Ornn | Tanque | vista em 78 partidas (32 da principal, 43 da smurf) | Desespero Eterno, Armadura de Espinhos, Mobilização Blindada, Coração de Aço, Duplaguarda de Amaranto, Bastião da Montanha | 100% | 68,3 | Coração de Aço → Coração Congelado (+7,2) |
| Kai'Sa | Ao acertar | vista em 28 partidas | Lâmina da Fúria de Guinsoo, Mata-Cráquens, Grevas do Berserker, Espada do Rei Destruído, Terminus, Furacão de Runaan | 100% | 66,5 | nenhuma ganhou |
| Akshan | Crítico | subclasse (6 dele) | A Coletora, Canhão Fumegante, Grevas do Berserker, Gume do Infinito, Lembranças do Lorde Dominik, Colhedor de Essência | 100% | 51,5 | nenhuma ganhou |
| Akshan | Letalidade | subclasse (0 dele) | Presa da Serpente, Eclipse, Botas do Dinamismo, Lâmina Fantasma de Youmuu, Crepúsculo de Draktharr, Rancor de Serylda | 100% | 64,3 | Youmuu → Força da Trindade (+9,4) |
| Brand | Mago explosivo | subclasse (1 dele) | Cetro de Cristal de Rylai, Foice da Névoa Negra, Botas de Mana, Capuz da Morte de Rabadon, Orbe do Infinito, Ápice da Tempestade | 83% | 36,6 | Orbe → Perdição de Lich (+6,3) |
| Brand | Mago contínuo | subclasse (4 dele) | Tormento de Liandry, Tocha de Chamas Negras, Sapatos Enfeitiçados, Capuz da Morte de Rabadon, Cetro de Cristal de Rylai, Abraço de Seraph | 100% | 35,5 | Capuz → Morellonomicon (+16,6) |
| Malphite | Tanque | subclasse (6 dele) | Armadura de Espinhos, Manopla dos Glacinatas, Mobilização Blindada, Desespero Eterno, Coração de Aço, Bastião da Montanha | 100% | 35,2 | Desespero Eterno → Coração Congelado (+9,6) |
| Alistar | Tanque | subclasse (2 dele) | Bastião da Montanha, Virtude Radiante, Mobilização Blindada, Desespero Eterno, Armadura de Espinhos, Coração de Aço | 100% | 32,8 | Desespero Eterno → Coração Congelado (+12,5) |
| Annie | Mago explosivo | subclasse (2 dele) | Explocinturão Hextec, Eco de Luden, Botas de Mana, Capuz da Morte de Rabadon, Orbe do Infinito, Ápice da Tempestade | 83% | −1.153,6 | Capuz → Tridente da Oceânide (+3,7) |

**O que chama a atenção:**
- **A nota da Annie (−1.153,6) é um defeito da nota, e não do tronco.** A causa provável é a ofensiva: um índice
  ofensivo perto de 1 vira −9.900 pontos. Não conferi. Fica em `pendencias-usuario.md`.
- **O simulador pede o Coração Congelado em 3 dos 4 tanques.** Os jogadores reais do trilho quase não o compram. É o
  tipo de sugestão que fica ao lado do tronco, e não no lugar dele.
- **A trava de 83%** (Brand e Annie mago explosivo): um item do tronco entrou pela parcela do arquétipo, de outros
  campeões, mas fica abaixo de 8% no próprio trilho deles. Passa, porque é acima de 70%.

**O teste da trava:** `TrackModelTest`, 5 testes:
- o trilho são os arquétipos das builds reais, e o núcleo os mais frequentes;
- a subclasse dá o trilho de quem tem poucas builds, e a correção do usuário vale;
- a trava recusa outro arquétipo e uma build com menos de 70% no trilho;
- o seed mantém a trava em 70%;
- o tronco segue a ordem núcleo → parcela, sem dois de um grupo, e passa na própria trava.

**Antes × hoje × real** (a tabela da Parte 1):
- o "antes" é a campanha de 17/11;
- o "hoje" é a mesma nota (a Parte 3 não foi aplicada), e a Descoberta inteira de hoje não coube em 30 min por campeão;
- o "real" são as builds lidas.

A diferença de hoje é o trilho: o que vai para a caixa passa a ser o tronco.

**Pendências do usuário** (`pendencias-usuario.md`):
- conferir os 10 troncos ("sim / não e por quê");
- decidir onde os troncos viram builds;
- decidir a nota (a Parte 3);
- o "w" da vitória;
- a nota da Annie.

**A suíte inteira no fechamento:** `./mvnw test` deu 787 testes, 0 falhas e 33 pulados (os opt-in). `npm run build`
passou limpo, e `npm test` deu 68 testes, 0 falhas.
