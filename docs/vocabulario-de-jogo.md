# Vocabulário de jogo · Game vocabulary

Cada termo do app num lugar só: o que é, de onde vem e quem o usa. Os termos da Rodada 28 (plano de jogo, estilo de
jogo, perfil de ameaça, resposta) estão no fim. A tela **Admin › Sobre** mostra este arquivo.

Every term of the app in one place: what it is, where it comes from and who uses it. The Rodada 28 terms (game plan,
game style, threat profile, response) are at the end. The **Admin › Sobre** screen shows this file.

**Regra · Rule:** não há uma terceira classificação paralela. Classe e subclasse descrevem o campeão; propósito, a
build; postura, o cérebro; plano, quando entrar e sair. O estilo de jogo é a combinação deles, e o perfil de ameaça é o
que um estilo faz, medido. · There is no third parallel taxonomy: the game style combines the others, and the threat
profile is what a style does, measured.

## Português

### O campeão

| termo | o que é | de onde vem | quem usa |
|---|---|---|---|
| **classe** | a família do campeão no jogo: Tanque, Lutador, Mago, Atirador, Assassino, Controlador, Especialista | `campeoes_<patch>.yml › classes` (o texto antes da barra) | IAs de classe (Rodada 21), banco de validação, Draft, perfis |
| **subclasse** | a divisão da classe: Vanguarda, Guardião, Colosso, Mergulhador, Explosivo, Artilharia, Mago de Batalha, Assassino, Escaramuçador, Captor, Encantador | `campeoes_<patch>.yml › classes` (depois da barra); sem ela, o centro de subclasse mais próximo pelo perfil (Rodada 14) | efetividade (grupo `ameaca`), guias (`inimigos_subclasse`), sugestão de guia |
| **perfil (estático)** | números da ficha: alcance, mobilidade, controle, robustez, divisão de dano físico/mágico/verdadeiro, explosão (`burstShare`), DPS de ataque e de habilidade | `ChampionProfiles` a partir de `kits_<patch>.yml` | arquétipos, subclasses, contra-mecânicas, Draft |
| **ficha** | o kit modelado: habilidades, dano, efeitos, `lacunas` (o que falta), qualidade A–D | `kits_<patch>.yml` | toda luta da Arena |
| **mecânica (20.b)** | vulnerabilidades do kit (saltos curtos, cura, escudos, linha de frente sem fuga, vida alta sem escudo, projéteis) e punições (lentidão, corta-cura, corta-escudo, dano verdadeiro, dano por % da Vida, anula projéteis), cada uma 0 ou 1 | `contra_mecanicas_7_3f.yml` | Draft (contra-escolha), guias (`adversario_mecanica`, `inimigos_mecanica`) |

### A build

| termo | o que é | de onde vem | quem usa |
|---|---|---|---|
| **arquétipo** | o tipo da build pelo ouro dos status dos itens: tanque, suporte, mago contínuo, mago explosivo, crítico, ao acertar, letalidade, lutador, híbrido | `classificacao_<patch>.yml › arquetipos`, `BuildArchetypes` | Descoberta, progressão, guias (`inimigos_arquetipo`) |
| **propósito** | para que a build serve: dano sustentado por ataques, rajada, dano contínuo por habilidades, linha de frente que inicia, duelista de rota lateral, controle e proteção, anti-carregador | `propositos_7_3f.yml`, `PurposeModel` (Rodada 22) | Descoberta (naturais × ciência), nota das builds, propostas, estilos |
| **coerência** | 0–100: quanto a ordem de compra serve ao propósito (os dois primeiros itens e a bota pesam mais) | `PurposeModel.coherence` | Descoberta, propostas (Rodada 29) |
| **progressão natural** | a cadeia "itens que tem → próximo item" observada nas builds | `progressao_7_3f.yml`, `ProgressionModel` (Rodada 19) | itens de um campeão num minuto em qualquer luta medida |
| **guia** | uma build com ramos: condições (adversário, composição, minuto, ouro, estilo, rota) escolhem o caminho | `GuideGraph`, `Guide` (Rodada 22) | Guias, partida simulada, "e se", aplicar às partidas reais |

### O cérebro e o jeito de jogar

| termo | o que é | de onde vem | quem usa |
|---|---|---|---|
| **cérebro** | quem decide na Arena: roteiro, regras táticas (`tactical`), sem fuga (`tactical_stand`), IA treinada (`ai:<id>`), automático (`auto`) | `ArenaService.policy`, `ia_padrao_7_3f.yml` | toda luta |
| **postura** (estilo da IA) | o quanto arriscar: padrão, agressivo, cauteloso, enrolar, fugir, farmar | `Observation.STYLES` (Rodada 21) | IAs treinadas (esquema 4), banco de validação, situações (Rodada 23) |
| **estilo de rota** | a postura de cada assento na partida simulada | `macro_<patch>.yml › estilos_rota` (Rodada 14) | partida simulada |

### Rodada 28

| termo | o que é | de onde vem | quem usa |
|---|---|---|---|
| **plano de jogo** | quando entrar e quando sair, acima da postura: trocar e recuar, cutucar na janela, entrar na janela, troca longa, segurar | `planos_7_3h.yml` (EST), `arena/style/GamePlan` | Arena (`Arena.Input.plan`), estilos, "Como jogar" |
| **recurso de troca** | o que o plano "trocar e recuar" espera voltar: o escudo da passiva, a runa de troca (`janela: troca`) ou a habilidade de mais dano | `kits_<patch>.yml › recurso_de_troca`, `runas_<patch>.yml › janela` | plano de jogo |
| **janela** | o intervalo em que o plano deixa atacar; o relatório da luta diz quando abriu, quando fechou e por quê | Arena (`FighterStats.planWindows`) | relatório da luta, testes |
| **página de runas** | a runa essencial e as secundárias que mudam o jeito de jogar | build, meta, partidas reais | estilos, respostas |
| **estilo de jogo** | rota × propósito × postura × página × plano de um campeão; no máximo ~6 candidatos por campeão | `arena/style/StyleCatalog` | perfis, efetividade, "Como jogar", Draft |
| **perfil de ameaça** | o que um estilo faz ao adversário em cada fase, **medido** na Arena: tipo de dano, entrega (contato repetitivo, explosão, cutucada, dano ao longo do tempo, DPS sustentado), sustento, iniciar e escapar; 1 a 3 rótulos por fase + o dano dominante | `perfis_ameaca_7_3h.yml` (rótulos e limiares EST), tabela `perfil_ameaca` | guias (`adversario_perfil`, `inimigos_perfil`), Draft, respostas, etiquetas |
| **fase** | rotas cedo (3–6 min), rotas tarde (6–10), meio (10–16), fim (16+) | `perfis_ameaca_7_3h.yml › fases` | perfil de ameaça |
| **viável / provável** | viável: a efetividade não fica abaixo da do melhor estilo do campeão por mais que o limiar; provável: quanto aparece na meta, nas builds salvas e nas partidas reais | `StyleService` | página do campeão, armadilhas e apostas |
| **armadilha / aposta** | armadilha: provável e pouco efetivo; aposta: efetivo e pouco provável | `StyleService` | página do campeão |
| **resposta** | uma mudança (runa, feitiço, bota, primeiro item defensivo, efeito de combate) medida contra um perfil num experimento controlado: mesmo duelo, mesmo estado, mesmas sementes, só a resposta muda | `respostas_7_3h.yml` (gerado + à mão, separados) | guias (`pre_partida`), dicas, Draft |
| **pré-partida** | bloco opcional da guia com runas e feitiços por condição; no jogo, as runas se trocam no draft, depois de ver o adversário | guia (`pre_partida`) | leitura da guia, Arena, partida simulada |
| **EST / medido** | EST = estimado à mão, a conferir; medido = saiu da Arena, com a data e o patch. Os dois nunca se misturam | todos os seeds desta rodada | todo o app |

## English

### The champion

| term | what it is | source | used by |
|---|---|---|---|
| **class** | the champion's family in the game: Tank, Fighter, Mage, Marksman, Assassin, Controller, Specialist | `campeoes_<patch>.yml › classes` | class AIs, validation bank, Draft, profiles |
| **subclass** | the class split (Vanguard, Warden, Juggernaut, Diver, Burst, Artillery, Battlemage, Assassin, Skirmisher, Catcher, Enchanter) | the same field; else the nearest subclass by the profile | effectiveness, guides, guide suggestion |
| **(static) profile** | sheet numbers: range, mobility, control, robustness, damage split, burst share, attack and ability DPS | `ChampionProfiles` | archetypes, counter-mechanics, Draft |
| **sheet** | the modeled kit, with its gaps (`lacunas`) and quality A–D | `kits_<patch>.yml` | every Arena fight |
| **mechanic (20.b)** | kit vulnerabilities and punishments, each 0 or 1 | `contra_mecanicas_7_3f.yml` | Draft, guides |

### The build

| term | what it is | source | used by |
|---|---|---|---|
| **archetype** | the build's kind by the gold of its items' stats | `classificacao_<patch>.yml` | Discovery, progression, guides |
| **purpose** | what the build is for (7 purposes) | `propositos_7_3f.yml` | Discovery, build note, proposals, styles |
| **coherence** | 0–100: how well a purchase order serves its purpose | `PurposeModel` | Discovery, proposals |
| **natural progression** | the observed chain "items held → next item" | `progressao_7_3f.yml` | items at a minute in every measured fight |
| **guide** | a build with branches chosen by conditions | `GuideGraph`, `Guide` | Guides, simulated match, what-if |

### The brain and the way to play

| term | what it is | source | used by |
|---|---|---|---|
| **brain** | who decides in the Arena (script, tactical, stand, trained AI, automatic) | `ArenaService.policy` | every fight |
| **posture** (AI style) | how much to risk: standard, aggressive, cautious, stall, flee, farm | `Observation.STYLES` | trained AIs, validation bank, situations |
| **lane style** | the posture of each seat in the simulated match | `macro_<patch>.yml` | simulated match |

### Rodada 28

| term | what it is | source | used by |
|---|---|---|---|
| **game plan** | when to go in and when to leave, above the posture: trade and back off, poke in the window, all-in in the window, long trade, hold | `planos_7_3h.yml` (EST) | Arena, styles, "How to play" |
| **trade resource** | what "trade and back off" waits to come back: the passive shield, the trade rune or the top-damage ability | sheet `recurso_de_troca`, rune `janela` | game plan |
| **window** | when the plan lets it attack; the fight report says when it opened, closed and why | Arena | fight report, tests |
| **rune page** | the keystone and the secondary runes that change how it plays | build, meta, real matches | styles, responses |
| **game style** | lane × purpose × posture × page × plan of a champion; up to ~6 candidates each | `StyleCatalog` | profiles, effectiveness, "How to play", Draft |
| **threat profile** | what a style does to the opponent in each phase, **measured**: damage type, delivery, sustain, engage and escape; 1–3 labels per phase plus the dominant damage | `perfis_ameaca_7_3h.yml` (EST labels), table `perfil_ameaca` | guides, Draft, responses, tags |
| **phase** | early lane (3–6 min), late lane (6–10), mid game (10–16), late game (16+) | `perfis_ameaca_7_3h.yml` | threat profile |
| **viable / likely** | viable: effectiveness within the threshold of the champion's best style; likely: how often it shows in the meta, saved builds and real matches | `StyleService` | champion page |
| **trap / gamble** | trap: likely and weak; gamble: strong and rare | `StyleService` | champion page |
| **response** | a change (rune, spell, boots, first defensive item, combat effect) measured against a profile in a controlled experiment | `respostas_7_3h.yml` (generated and hand-written, apart) | guides, tips, Draft |
| **pre-game** | a guide's optional block of runes and spells by condition | guide `pre_partida` | guide reading, Arena, simulated match |
| **EST / measured** | EST = estimated by hand, to check; measured = from the Arena, with date and patch; never mixed | every seed of this round | the whole app |
