# Rodada 21.a: medidas do jogo (Barão, torres, Frágil, velocidade de ataque, placas e buffs)

Prompt `docs/prompts/prompt-rodada-21a-medidas-do-jogo.md`, a partir do `main` em adf4186 (30/11/2026), com o usuário
presente: cada parte para e espera a aprovação; os testes são escritos, mas só rodam no fim da rodada (pedido do usuário).
Anexo: `capturas/medidas-2026-11-24/` (prints `00a` a `22`, todos presentes).

## Parte 1: Barão, Inabalável e as bases sem a runa (✅, testes não rodados)

**Barão** (`objetivos_7_3d.yml`, `Arena.objectiveStep` / `baronAbility` / `baronAt` / `erode`):

- **Ciclo:** 3 básicos e 1 especial, rodízio `pulso → projéteis → pulso → lasers` (`ciclo.rodizio`); velocidade de ataque
  1,0. Formas novas dos especiais: `fosso` (todos os campeões no fosso, dos dois lados, sem desvio), `alvo` (`golpes`
  um após o outro, com `intervalo`, enquanto o alvo fica no fosso) e `leque` (`feixes` finos do Barão em leque na
  direção do alvo, `angulo` entre eles, `largura`, `alcance`; cada feixe acerta cada campeão uma vez).
- **Danos** (crus, ajustados à Lillia nível 15, Armadura 99, RM 54, erosão zero):

| golpe | medido | cru no seed | volta |
|---|---|---|---|
| básico (físico) | 249 | DdA 276 + 22 × min/2 = 496 a 20:00 | 249,2 |
| laser (mágico) | 276 cada | 425 | 276,0 |
| pulso (mágico) | 83 | 128 | 83,1 |
| projéteis (mágico) | 137, 98, 97 (média 110,7) | 170 cada | 110,4 |

  - **Suposição:** o minuto da medida é **20:00** (`minuto_medida`, EST): o Treino não mostra o minuto. O DdA guarda o
    crescimento da RPN e passa pelo medido a 20:00. Os especiais ficam fixos (sem crescimento) até haver medidas em
    dois minutos.
  - Os projéteis não fecham com um valor só (137 → 98 → 97, com a erosão subindo 0, 1, 2: a erosão explica ~1, não 39).
    Hipóteses registradas: o 1º maior por regra, ou dano pela distância do Barão. Usada a média.
  - Ângulo (20°), largura (60) e intervalo dos projéteis (0,4 s): EST pelo print `00c`.
- **Olhar do Barão:** área (todos no fosso, dos dois times), acaba ao sair: lentidão de 30% (`gazeSlow`, renovada a
  cada passo) e 80% menos dano contra o Barão (`deal`, só quando o alvo é o Barão; antes valia contra qualquer objetivo).
- **Erosão** (substitui a `corrosao` de 3 por golpe, 5 s, máx. 50): cada campeão no fosso com o Barão em combate
  (`fightingUntil`: até meio segundo depois do próximo ataque) ganha **1 acúmulo por segundo**, 0,5 de Armadura e RM
  cada, até 100; **dura 7 s desde o último e zera de uma vez**. O modelo detalhado do usuário (básicos alternados, pulso,
  lasers e projéteis por acerto) ficou como comentário no seed.
- **O veneno** da wiki (15 a cada 0,5 s) não aparece em nenhuma das medidas da Lillia: **saiu** (suposição).
- **Mão do Barão** (`mao_do_barao.status`): DdA +42, PdH +82 (cru: +107 na ficha da Lillia, com os 30% do Capuz da Morte
  de Rabadon), Armadura +19, RM +18, medidos no minuto `20` (EST, o mesmo do Barão); crescimento por minuto EST (DdA 2,
  PdH 3, resistências 0). Fonte: "Mão do Barão (USU, minuto ?)". Uma só regra para o planejador e a luta,
  `ObjectiveRules.baronHand` (o `objectives.js` espelha). **Aberto:** o seed antigo não tinha resistências na Mão; os +19
  / +18 da Lillia são a diferença entre os prints `01` e `02`, atribuídos à Mão (não há outra fonte no print).

**A ordem da erosão:** base + adicionais (com a Forja) − erosão, e depois os % do total (Inabalável). O resolvedor do
planejador é linear nas adicionais fixas, então a derivada de cada total por um ponto de adicional fixa sai exata dos
mesmos passos: `StatSnapshot.flatScale` (`TimelineEngine.Resolver.resolve`), `(1 + F)(1 + dB) + dT`, com F a Forja, B a soma
dos % das adicionais e T a dos % do total. A luta corta `0,5 × acúmulos × flatScale` (`Fighter.flatScale`, vindo da
ficha); o planejador, pelo seletor de objetivos (**"Erosão do Barão (acúmulos)"**, `Objectives.erosion`, a parte
`erosion` do `ObjectiveRules.parts`, com o `flatScale` do ponto). O ponto do planejador manda o `flatScale` de Armadura
e RM no JSON, para o espelho do frontend.

- **Ornn:** a Forja no nível 15 é 22%: −50 × 1,22 = **−61** (a medida com itens deu −61, sem itens −60). Fecha.

**Inabalável = % do total** (`runas_7_3f.yml`, `escopo: total`): lê o total depois da Forja e não é amplificado por ela
(como o Manto da Aurora). O teste do Soldado v1 de 08/10 (711 / 465 com 2 inimigos) continua dentro de ±2: 7% de 666 /
436 = 712,6 / 466,5 (era 7% das adicionais, amplificado pela Forja).

**Bases sem a runa** (`campeoes_7_3f.yml`): o seed veio da Coleção / Treino com a página padrão; o Inabalável não aparece
como status próprio e passou sem desconto.

| campeão | antes nv1 · nv15 | depois | fonte |
|---|---|---|---|
| Ornn | 48/42 · 120/71 | 46/40 · 116/68 | medido (USU 27/11, prints `21` e `22`) |
| K'Sante | 48/42 · 113/71 | 46/40 · 109/68 | medido (USU 27/11) |
| Aatrox | 48/38 · 120/66 | 46/36 · 116/64 | conta (página padrão com Inabalável) |
| Mordekaiser | 48/42 · 106/71 | 46/40 · 102/68 | conta |
| Ryze | 38/42 · 110/71 | 36/40 · 106/68 | conta |
| Skarner | 48/42 · 113/71 | 46/40 · 109/68 | conta |
| Urgot | 48/42 · 120/71 | 46/40 · 116/68 | conta |

- "Conta" = o maior inteiro x com ⌈x × 1,03⌉ = o valor do seed; fecha com os dois medidos.
- `inabalavel_na_colecao`: `sim` nos 7, `nao` na Akali, `desconhecido` nos 114 que a conta permite (os 21 descartados
  ficam sem o campo). A tela do campeão mostra "Armadura/RM base podem estar 3% altas" nos `desconhecido`.
- `docs/conferir-status.md` (já no repositório) é a tabela para o usuário marcar Sim/Não; **`tools/inabalavel_status.py`**
  aplica (`--seco` mostra, `--sem-testes` pula os testes; um `sim` já aplicado não é descontado de novo). Conferido a seco:
  Blitzcrank "Sim" → 43/36 · 113/64, igual à tabela.
- **Os prints originais** (commit `1ddef5d`, 10/10/2026) não estão na máquina: `capturas/` só tem a loja, as runas e o mapa.
  Seguiu com a tabela do usuário (pergunta abaixo).
- **AH 5/10 e VdM 548 do print do Ornn:** não mexidos; batem com o cabeçalho do seed (o AH é a Transcendência, já
  descontada; a VdM no Treino perto da fonte tem um bônus grande).
- **Aberto:** no nível 14 o Ornn mediu 113 de Armadura; a interpolação linear de 46 a 116 dá 111. O teste da torre pode
  ter tido outra fonte de Armadura; registrado, sem mudar a interpolação.

**Testes** (escritos, não rodados): `BaronMeasuresTest` (Inabalável % do total; K'Sante 61/19 e 262/230, Ornn 56/8 com
100 acúmulos; os danos do Barão na Lillia; a Mão contra os prints), `ObjectivesParityTest` + fixture com um caso de
erosão e as regras do Barão. **Golden:** muda onde há Barão (o ciclo, a erosão, o olhar) e nas lutas com os 7
campeões corrigidos ou com Inabalável; regravar com `-Darena.golden.write=true` quando os testes rodarem.

**Perguntas ao usuário (Parte 1):**
- O minuto da partida dos prints `01` e `02` (ou dois prints da Mão em minutos diferentes), para separar base e
  crescimento da Mão e do DdA do Barão.
- Onde estão os prints do Treino de 10/10/2026 (status de nível 1 e 15), se ainda existirem.
- As resistências da Mão (+19/+18) são mesmo do Barão?

## Parte 2: velocidade de ataque, a fórmula confirmada (✅, testes não rodados)

**Medida** (prints `03` e `04`): Kai'Sa nível 15 sem itens **0,95**; com um Arco Recurvo (+20%) **1,08**. A fórmula do PC
dá 0,95 + 0,644 × 0,20 = 1,079 ✓; a antiga, 0,95 × 1,2 = 1,14 ✗.

**Já estava aplicada:** a Rodada 19 (commit `20c208f`, `docs/rodada-19.md`) trocou a fórmula em todo lugar que soma
velocidade de ataque de campeão: `Arena.Input.attackSpeed` = base do nível + `multiplicador` × bônus, com a base do nível
pela curva do patch (`FighterBuilder.attackSpeedGrowth`) e o `multiplicador` de `campeoes_7_3f.yml`. A Arena, a partida
(`MatchService`), a Efetividade, o Atlas e a calculadora passam todos por ela; o planejador só soma o bônus (%), não a
velocidade total. Bonecos e lutadores montados à mão continuam com base × (1 + bônus), de propósito. O prompt, escrito
contra uma leitura antiga, pedia a troca: nada a mudar no código.

- 🎯 `AttackSpeedFormulaTest.kaisaWithARecurveBowMatchesThePanel`: 0,95 e 1,08 (±0,005), ao lado do Ornn com cinco Arcos
  (1,36 / 1,46) da Rodada 19.
- **O Atlas Ornn × Rumble** (a pendência da Rodada 19, crítico e velocidade de ataque valorizados demais) já foi medido
  de novo na Rodada 19, depois da fórmula. Medir outra vez agora é uma rodada longa do Atlas: fica para quando os testes
  rodarem no fim da 21.a (as Partes 1 e 3 a 4 mudam o Barão, as bases e o ataque no caminho, que o Atlas não usa; a
  base do Ornn, sim: −4 / −3 de Armadura / RM no nível 15).

## Parte 3: Frágil e o ataque no caminho (✅, testes não rodados)

**Ataque no alvo Frágil** (`kits_7_3f.yml`, Ornn `fragil.ataques`): **0,5 s para dar o ataque** (campo novo `espera`,
qualquer que seja a velocidade de ataque; `Arena.attack` troca a espera do ataque quando o alvo tem o Frágil do lado) e
**0,5 s com o inimigo no ar** (a estimativa da Rodada 10 virou medida, USU 24/11/2026). O próximo ataque nunca sai antes
do fim dessa espera.

- **O aviso "⚠ antes do arremesso do Frágil"** (`PolicyRepository.oldBrittle`, que citava o Ornn pelo nome) saiu da
  tela, como o prompt pede. **Atenção:** as IAs do Ornn treinadas antes da Rodada 10 (107 no banco, na época)
  aprenderam com o empurrão, e nenhuma IA aprendeu com a espera de 0,5 s; o `Arena.RULES` não subiu (nenhuma outra tela
  usa). Retreinar fica a critério do usuário (a campanha de IAs da Rodada 21 refaz todas).

**Ataque corpo a corpo no caminho** (`Arena.meleeSegment`): quem está no segmento leva **só o dano do ataque** (com o
crítico esperado). Nada de efeito ao contato: nem os itens (`onAttackItems`, que a Rodada 10 aplicava; o corte de cura da
Serraespada é um deles), nem runas, nem o Frágil, que já eram só do alvo. **Exceção:** efeitos que geram outra área de
dano valem normalmente: campo genérico `area: true` nos efeitos `a_cada_ataque` de `combate_7_3f.yml`, hoje só na
**Hidra Titânica** (a onda que acerta quem está à frente), no mesmo ataque que a dispara no alvo.

- 🎯 `ArenaLegibilityTest.theUnitOnTheWayTakesOnlyTheAttackAndAreaEffects`: Darius com um efeito ao contato e um de área
  (dano verdadeiro, para a soma ser exata): o de contato soma só os acertos no alvo; o de área, alvo + caminho.
- **Golden:** muda nos cenários com Ornn (a espera no Frágil) e nos de ataque corpo a corpo que atravessa alguém com item
  de ao contato.

## Parte 4: torres, nexo e fonte (✅, testes não rodados)

**Torres** (`objetivos_7_3d.yml`, `RiftRules.towerDamage` / `plateCuts` / `platesFallen`, `Arena.tower` / `towerStep` /
`structureHit`, `Match`):

- **1 tiro por segundo** (era 0,83); a rampa ×1 / 1,5 / 2,1 / 2,7 do seed confere com as sequências.
- **O dano não depende mais do tempo:** `dda` com todas as placas, `dda_max` sem nenhuma, e cada placa caída (pela Vida da
  torre) soma `(dda_max − dda) / placas`. Saíram `dda_ate` / `dda_em` / `dda_passo` das torres.
- **A penetração de 50%** do seed (RPN 7.1) **não era aplicada**; agora é, na ficha das torres e do nexo. As duas hipóteses
  fecham as duas linhas (Ornn a 1 min e Sett aos 44 min), porque cada uma tem um ponto só por tipo de torre:

| hipótese | T1 cru (todas → nenhuma placa) | T2/T3 cru (limite) | Ornn 141 | Sett T1 212 | Sett T2/T3 262 |
|---|---|---|---|---|---|
| com 50% (escolhida, a da fonte) | 221 → 331 | 409 | 141,2 | 212,2 | 262,2 |
| sem penetração | 300 → 450 | 555 | 141,0 | 212,3 | 261,8 |

  **Para separar:** a mesma torre num campeão de Armadura bem diferente (ex.: ~40 e ~250) no mesmo estado de placas.
- **Placas em todos os tipos** (suposição): externa 5 (os limiares do Guia), interna 4 (`[0,75, 0,5, 0,25, 0]`: "o último
  quarto da última placa"), base 2 (`[0,5, 0]`: "a placa da metade da Vida"). Cada placa dá +20 de Armadura e RM por
  20 s, que **se somam** (era +30); o ouro (120) só nas externas e até 6:00. **Nenhuma placa cai com a primeira torre**
  (`caem_com_a_primeira_torre: false`); o bônus dela é só ouro, `primeira_torre_ouro: 100` (**EST**, ao último golpe).
- **Resistências** (Ornn com 203 de DdA, sem tropas, anti-backdoor 75% mantido):

| torre | medido | ajuste | erro |
|---|---|---|---|
| T1, última placa | 34 | Armadura 50 (era 60) | 33,8 |
| T2 | 39 / 34 / 31 | 30 (era 15), +20 por placa somando | 39,0 / 33,8 / 30,8 (com +40; +35 daria 30,8 também) |
| T3, depois da placa da metade | 29 | 35 (era 30) + 20 | 29,6 |
| T1 da rota do Dragão | 55 a 44 | `rota_dragao_t1: {armadura: 10}` | 46,1 (55 pede ~8; 44, ~15: a faixa sugere outra regra, talvez a Armadura subindo nos primeiros minutos; falta medir) |

  RM = Armadura em todas (EST: só a Armadura foi medida). A `defesa_inicio` (+50 até 2:00 no meio e no Barão) ficou.

**Nexo:** dano cru que cresce com o tempo, `262,5 + 2,5 a cada 30 s` (480 aos 44 min, ~280 às 3:30, com a Armadura do
Ornn às 3:30 **estimada** em 61: não está no print); rampa ×(1 + 0,4 por tiro seguido) até 6 tiros (×3,0), e a velocidade
sobe de 1,0 a 1,25 tiro/s ao longo da rampa (`rampa`, `velocidade_max`).

**Fonte inimiga:** `fonte_base.laser`: 500 de dano verdadeiro a cada 0,1 s depois de 0,25 s pisando (era 800 por
segundo), vindo do nexo inimigo (`Arena.enemyFountain`). Campo de fonte de dano **`ativa_dano_sofrido`**: falso na
fonte (o `armazena` das fichas, o W do Sett, não guarda; `Arena.noStore`), verdadeiro nas torres e no nexo. Os outros
efeitos de dano sofrido (`ao_sofrer_dano`, a regeneração do Mundo) veem os dois.

**A partida grossa** (`Match`) segue as mesmas regras: velocidade 1, dano pela Vida da torre, placas por tipo, ouro da
primeira torre.

- 🎯 `TowerMeasuresTest`: as sequências do Sett e do Ornn nas três torres e no nexo (±2%), o tempo não conta, a fonte
  (0,25 s + 0,1 s, 500, sem armazenar). **Ainda sem teste de Arena com mapa** (o Sett guardando dano de torre e não de
  fonte; o nexo a 1,25 tiro/s na luta): ficam para quando os testes rodarem.

## Parte 5: selva, dragões e o painel do dragão (✅, testes não rodados)

- **Buffs azul e vermelho compartilhados** (print `11`): `selva.buffs.compartilha: {aliados: 1, raio: 1000}` (raio
  **EST**). Na luta com mapa (`Arena.monsterKilled`), quem abate o acampamento recebe o buff e o aliado campeão mais
  próximo dentro do raio também (o mesmo buff, evoluído ou não, com a duração cheia). A partida grossa (`Match`) não
  modela os buffs da selva: nada a mudar lá.
- **Painel do Dragão Infernal** (print `05`): surge aos 6:00, renasce em 4:15, os elementais deixam de surgir aos 18:30,
  Matador de Dragões +4% de DdA e PdH. **Tudo já batia** com `objetivos_7_3d.yml` (360, 255, 1110 e o 4% do Infernal):
  só ganhou a fonte "USU 24/11/2026 (print 05)".
- **Ícones dos elementos:** os 3 do canto superior esquerdo do print `05`, na ordem da tela **Infernal (realçado),
  Montanha, Oceano** (conferido: a chama, o "V" da montanha e a onda), recortados como branco sobre transparente
  (alfa pela luminância acima do fundo, só pixels sem saturação) em 48 × 48 e embutidos em `frontend/src/drakeIcons.js`
  (base64, ~1,3 KB cada; funciona também no site estático, que não tem rota de imagens). O seletor de objetivos
  (`ObjectiveIcon`) os usa no lugar dos SVG, tingidos pela cor do elemento com uma máscara CSS; a alma ganha o anel
  tracejado. Ancião, Barão e a erosão continuam desenhados.
- 🎯 `TowerMeasuresTest.dragonPanelAndSharedBuffs`.

## Parte 6: paridade com uma partida real (✅ escrito, a conferir quando os testes rodarem)

Prints `12`, `13`, `14` e `19`: Ranqueada Lendária de **15:43**, vitória 33 × 18. Aos **14:20** (`13`), Ornn nível 12,
2/3/6, com **Armadura de Espinhos, Égide de Fogo Solar, Placa Gargolítica e Mobilização Blindada** (a linha de baixo
tem só as botas; o **Cristal de Rubi** aparece no placar do fim, `14`: veio depois, como o prompt dizia). Dragões do
time no alto do `13`: **Infernal e Oceano** (conferido: a chama e a onda ao lado do placar). Runas (`19`): Aperto dos
Mortos-Vivos, Demolir, Ventos Revigorantes, Crescimento Excessivo e Golpe Desleal; Aperto +112 e Crescimento +221 de
Vida no fim.

**Ficha do jogo:** Vida 3.446, DdA 108, Armadura 315, RM 114, VdA 0,81, AH 40, VdM 390.

🎯 `RealMatchParityTest` (Spring, banco novo): `PlannerService.snapshot` com os 4 itens no nível 12 aos 14:20, a página
de runas e os dois dragões nos objetivos; os acúmulos no ritmo do fim (Aperto 112 / 8 por ativação, Crescimento 221 / 3
por acúmulo, ambos ÷ 15:43, ~91% aos 14:20). Confere Vida ±1%, Armadura e RM ±2 e a VdA pela fórmula da Arena (0,811).

- **Suposição:** o "Aumento de Vida 221" do Crescimento Excessivo foi lido como só os acúmulos (3 cada); se ele já
  inclui os 3% de Vida máxima dos 30 acúmulos, o planejador soma ~100 de Vida a mais. O teste dirá qual.
- **DdA 108:** a base do Ornn no nível 12 pela interpolação linear é 106, e o Infernal dá +4% (110,2). O prompt não
  pediu tolerância para o DdA; fica para o relatório quando o teste rodar (a curva de crescimento por nível do WR pode
  não ser linear, como a Armadura 113 do nível 14 da Parte 1 já sugeria).
- AH 40 e VdM 390 não entram no teste: AH vem de itens e do Égide/Placa (o seed tem os valores), VdM tem a mesma
  questão da medida fora da base.

## Ao fim da 21.a

- Commits: Parte 1 `65f3227`, 2 `4e72fee`, 3 `2e9002b`, 4 `e6d95d4`, 5 `a07922d`, 6 (este).
- **Testes não rodados** (pedido do usuário). Ao rodar: `BaronMeasuresTest`, `ObjectivesParityTest` (+ `npm test`),
  `AttackSpeedFormulaTest`, `ArenaLegibilityTest`, `TowerMeasuresTest`, `RealMatchParityTest`; e o golden
  (`ArenaRegressionTest`, `ArenaPolicyMigrationTest`) vai mudar onde há Barão, torres, nexo, fonte, Ornn (bases e espera
  no Frágil), os 7 campeões corrigidos e ataques corpo a corpo que atravessam alguém: regravar com
  `-Darena.golden.write=true`, mostrando a diferença.
- **Perguntas ao usuário:** o minuto dos prints `01`/`02` (Mão do Barão); onde estão os prints do Treino de 10/10; as
  resistências da Mão; uma medida de torre num campeão de Armadura bem diferente (penetração de 50% ou não); a Armadura
  do Ornn às 3:30 (nexo); o ouro da primeira torre; a T1 da rota do Dragão (55 → 44); quantas placas têm T2 e T3.
