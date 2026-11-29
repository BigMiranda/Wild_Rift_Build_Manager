# Rodada 21.a — Medidas do jogo: Barão, torres, Frágil, velocidade de ataque, placas e buffs (urgente)

> Prompt para o Claude Code, no branch `main` (último commit revisado: 3e090e2). Rode **antes da 21.b**. **Substitui a
> 21.a anterior** (só do Barão). Leia o `CLAUDE.md` e o `docs/rodada-10.md`, e veja o Barão e as torres em
> `objetivos_7_3d.yml`.
>
> **Anexo:** a pasta `capturas/medidas-2026-11-24/` com os prints do usuário (os nomes dizem o que cada um mostra).
> - Para o Barão, a forma dos lasers e o texto das passivas: os `00a` a `00c`.
> - Para esta rodada: os `01` a `05` e o `13`.
> - Os outros (`06` a `20` e o `00d`) são da Rodada 23 (leitor de prints).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-21a.md`.
>
> **Regras:**
> - O golden muda só onde estas regras mudam (Barão, torres, ataques de Frágil e no caminho, velocidade de ataque).
>   Mostre a diferença e atualize com a justificativa.
> - Toda medida entra no seed com `fonte: "USU 24/11/2026"` e o número cru, para poder ser refeita.

## Parte 1 — Barão

**Medidas:**
- **Erosão:**
  - **K'Sante** com Inabalável, sem itens e sem inimigos perto: **113/71 → mínimo 61/19** (−52).
    - Com Placa Gargolítica, Resplendor Vazio, Desespero Eterno, Duplaguarda (nunca ativa), Virtude Radiante e a bota
      T3 de Armadura: **314/282 sem Barão → 262/230 com** (−52).
  - **Ornn:** −60 sem itens (116/68 → 56/8) e −61 com itens (medida anterior). Ele começou com 116/68, que é o valor
    **sem** o efeito do Inabalável (veja abaixo).
  - **Duração:** a erosão dura **7 s desde a última aplicação**. Quando acaba, **zera** de uma vez.
- **Base sem Inabalável** (usuário, 27/11/2026):
  - **K'Sante:** 46/40 no nível 1 e **109/68** no 15. Com Inabalável, sem itens: 113/71.
  - **Ornn:** 46/40 no nível 1 e **116/68** no 15 (prints `21` e `22`). No teste de torre, o nível 14 tinha 113 de
    Armadura.
- **Danos do Barão na Lillia** (prints `01` e `02`): nível 15, Armadura 99, RM 54, **erosão zerada**.
  - **Ataque básico:** **249** físico.
  - **Laser:** **276** cada. Dois lasers que acertam tiram 2 de resistência, um por acerto.
  - **3 projéteis que caem do céu:** **137, 98 e 97**, com a erosão subindo 0, 1, 2 entre eles.
  - **Pulso em área:** **83**.
- **Mão do Barão na Lillia** (`01` com, `02` sem):
  - DdA 97 → 139 (**+42**);
  - PdH 630 → 737 (+107 na ficha). Com o Capuz da Morte de Rabadon (+30% de PdH), o bônus cru é ~**82**;
  - Armadura 99 → 118 (**+19**) e RM 54 → 72 (**+18**). O seed não tem resistência na Mão do Barão: confira se é do
    Barão mesmo;
  - **o minuto não está no print** (modo de treino). Registre e peça ao usuário o minuto da partida, ou dois prints em
    minutos diferentes, para separar base e crescimento.

**Modelo:**
- **Erosão:**
  - continua simplificada: **0,5 de Armadura e de RM por segundo** (1 acúmulo/s) para cada campeão no fosso com o
    Barão em combate;
  - máximo 100 acúmulos;
  - **dura 7 s desde o último acúmulo e então zera** (troque a duração de 5 s);
  - o modelo detalhado do usuário (básicos alternados, pulso, lasers e projéteis por acerto) fica como comentário no
    seed.
- **O Inabalável é % da Armadura e da RM TOTAIS, não das adicionais.** O texto é "Recebe 3% de Armadura e
  Resistência Mágica" (+2% por inimigo próximo). O jogo **arredonda para cima** na tela. Confere em todas as medidas:
  - K'Sante sem itens: ⌈109 × 1,03⌉ = 113 e ⌈68 × 1,03⌉ = 71 ✓; no nível 1: ⌈46 × 1,03⌉ = 48 e ⌈40 × 1,03⌉ = 42 ✓.
  - O seed trata como % das adicionais (comentário em `runas_7_3f.yml`, "amplificado pela Forja Viva"): **corrija**
    para % do total e confira se o Inabalável ainda entra na conta da Forja. Se a Forja só amplifica adicionais, não
    entra mais.
- **A erosão é uma redução fixa da Armadura e da RM, antes dos % sobre o total:**
  - K'Sante com Inabalável: ⌈(109 − 50) × 1,03⌉ = **61** e ⌈(68 − 50) × 1,03⌉ = **19** ✓;
  - K'Sante com itens: 314/282 → 262/230 ✓, dentro de ±1;
  - **Ornn:** −60 em vez de −50. Para ele, a erosão também passa pela Forja Viva ("7%{nível} de Vida, Arm e RM
    adicionais de todas as origens"), como adicional negativa: 50 × (1 + Forja no nível 15) ≈ 60. Confira o
    `forgePct(15)`; ~20% fecha. Se não fechar, registre a melhor hipótese.
  - Implemente no `RiftRules` (luta) e no planejador, com a mesma ordem: base + adicionais (com a Forja) − erosão, e
    depois os % do total (Inabalável).
- **Ciclo e especiais:**
  - 3 básicos e 1 especial, com o rodízio **pulso → projéteis → pulso → lasers**;
  - pulso = o fosso inteiro, sem desvio;
  - projéteis caem do céu no alvo, um após o outro;
  - lasers são 3 feixes finos em leque que atravessam o fosso (forma no `00c`).
  - Velocidade de ataque ~1/s.
- **Danos:** ajuste o DdA do Barão e o dano de cada especial para reproduzir as medidas da Lillia, com a Armadura e a
  RM dela.
  - Ex.: o básico de 249 com 99 de Armadura dá ~**496 cru**. O laser de 276 com 54 de RM dá ~**425 cru**, se for
    mágico (confira o tipo; o usuário disse que o especial é mágico).
  - Os projéteis caem de 137 para 98 e 97: não bate com um valor só. Registre as hipóteses (o 1º maior; ou dano por
    distância) e use a média até haver mais medidas.
- **Olhar do Barão:** área (todos no fosso, dos dois times), acaba ao sair. 30% de lentidão e 80% menos dano contra o
  Barão.
- **Mão do Barão:**
  - DdA +42 e PdH +82 (cru), Armadura +19 e RM +18, como medido. Marque "minuto desconhecido" e mantenha o
    crescimento por minuto como EST até o print com o minuto;
  - na ficha, a fonte aparece como "Mão do Barão (USU, minuto ?)".
- 🎯 **Testes** (±2):
  - K'Sante com Inabalável, com e sem itens, e Ornn sem itens, com 100 acúmulos: 61/19, 262/230 e 56/8;
  - o K'Sante nível 15 sem itens: 109/68 sem Inabalável e 113/71 com;
  - a erosão some 7 s depois do último acúmulo;
  - os danos do Barão na Lillia (básico, laser e pulso) batem com as medidas, e os projéteis pela média;
  - a Lillia com e sem a Mão do Barão bate com os prints `01` e `02`.
- **Base do Ornn**, sem itens e sem Inabalável (prints `21` e `22`):

| status | nível 1: jogo | nível 1: seed | nível 15: jogo | nível 15: seed |
|---|---|---|---|---|
| Armadura | **46** | 48 | **116** | 120 |
| RM | **40** | 42 | **68** | 71 |
| AH | **5** | 0 | **10** | 0 |

  - **Bate com o seed:** DdA 62/118, Vida 690/2.538, Mana 380/1.220, VdA 0,73/0,84, RegVida 17/34 e RegMana 12/24.
  - **Corrija** a Armadura e a RM do Ornn com a fonte `USU 27/11/2026` e refaça a interpolação. No nível 14, o jogo deu
    113 de Armadura.
- **A causa provável:** o seed veio da **Coleção do jogo** (09/10/2026), que mostra os status **com a página de runas
  do campeão**. Onde a página tinha Inabalável, a Armadura e a RM do seed estão **3% acima, arredondadas para cima**:
  - Ornn: 48/42 e 120/71 = ⌈46/40 × 1,03⌉ e ⌈116/68 × 1,03⌉;
  - K'Sante: 48/42 e 113/71 = ⌈46/40 × 1,03⌉ e ⌈109/68 × 1,03⌉.
  - A Kai'Sa e a Lillia (páginas sem Inabalável) batem.
- **O usuário confirmou no jogo quais páginas padrão têm Inabalável** (27/11/2026):
  - **com:** Aatrox, K'Sante, Mordekaiser, Ornn, Ryze, Skarner, Urgot;
  - **sem:** Akali.
- **Corrija os 7 "com"** tirando a runa: a Armadura e a RM de nível 1 e de nível 15 viram o maior inteiro x com
  ⌈x × 1,03⌉ = valor do seed. A conta já bateu com o Ornn e o K'Sante medidos. Fonte
  `USU 27/11/2026 (página padrão com Inabalável)`. Para o Ornn e o K'Sante, use os valores medidos.
- **Antes da tabela, tente pelos prints originais.** Os status do seed vieram de prints do modo Treino (commit
  `1ddef5d`, 10/10/2026). Procure esses prints na máquina do usuário: `capturas/` e as pastas que o histórico, os docs
  ou o próprio usuário indicarem. Se não achar, pergunte onde estão.
  - **Se algum print mostra a página de runas** (ícones das runas, ou a aba de runas do placar): identifique o
    Inabalável pelo ícone de `seed/runas/`, com o casamento de modelo de `tools/capturas_icones.py`. Preencha a coluna
    "Inabalável?" com Sim/Não e a fonte "print de 10/10".
  - **Se os prints só mostram o painel de status:** provavelmente foi assim. O desconto da época foi deduzido pelos
    status que aparecem no painel (AH da Transcendência, Tenacidade da Perseverança, Vampirismo da Linhagem, VdA da
    Espontaneidade, PdH/DdA do Foco), e é por isso que o Inabalável, que não aparece como status próprio, passou. Nesse
    caso, registre e siga com a tabela do usuário.
  - **Também vale tentar pela VdA, a RM e a Armadura juntas:** se o print tem os três e o campeão tinha Espontaneidade,
    confira se a soma das runas conhecidas fecha os números; uma sobra de ~3% nas duas resistências indica o
    Inabalável. Use só como indício e marque "dedução".
- **Para os outros**, o anexo `docs/conferir-status.md` (preparado fora do Claude Code; copie para `docs/`) separa:
  - os **21 descartados pela conta** (nenhum valor com a runa daria o número do seed): não mexer;
  - **9 prováveis** (página com Perseverança, da mesma árvore);
  - **30 tanques e lutadores**;
  - **75 demais**.
  - O usuário marca Sim/Não na última coluna, olhando a página padrão na Coleção, sem precisar medir.
  - Escreva `tools/inabalavel_status.py`, que lê a tabela e aplica o "Sim" no seed (com a fonte) e roda os testes.
  - Até lá, os não conferidos ficam marcados `inabalavel_na_colecao: desconhecido`, e a tela do campeão mostra
    "Armadura/RM base podem estar 3% altas" para quem é compatível com a conta.
- **AH 5/10 e VdM 548 do print do Ornn: não mexer no seed.** O cabeçalho do seed já explica as duas coisas:
  - o AH é a **Transcendência** (+5 no nível 1, +10 no 15), já descontada no seed;
  - a VdM no Treino perto da fonte tem um bônus grande, e o seed mede fora da base.
  - Registre só que o print bate com isso.
- 🎯 **Teste:** a ficha do Ornn sem itens nos níveis 1, 14 e 15 bate com 46/40, 113/? e 116/68; a do K'Sante com
  46/40 e 109/68.

## Parte 2 — Velocidade de ataque: a fórmula confirmada
**Medida:** a Kai'Sa nível 15 sem itens tem **0,95**; com um **Arco Recurvo (+20%)**, tem **1,08** (prints `03` e
`04`).
- **A fórmula do PC bate:** 0,95 + 0,644 (o `multiplicador` da Kai'Sa no seed) × 0,20 = **1,079** ✓.
- **A da Arena não bate:** base × (1 + bônus) = 0,95 × 1,2 = 1,14 ✗.

**Mudança:** **VdA total = VdA do nível + multiplicador × bônus%** em todo lugar (Arena, planejador, Efetividade,
calculadora).
- Os campos `velocidade_ataque.multiplicador` já existem no seed de campeões.
- Isso fecha a pendência da Rodada 19 (o Atlas valorizava itens de velocidade de ataque demais).
- 🎯 **Teste:** Kai'Sa nível 15 + Arco Recurvo = 1,08; sem = 0,95.
- **Meça de novo** o Ornn × Rumble do Atlas e registre se o crítico e a velocidade de ataque caíram.

## Parte 3 — Frágil e o ataque no caminho
- **Ataque básico contra alvo Frágil:** **0,5 s** para dar o ataque e **0,5 s** com o inimigo no ar. Troque o EST pela
  medida, e o "⚠ antes do arremesso" das IAs some.
- **Ataque corpo a corpo no caminho:**
  - quem está no caminho leva **só o dano do ataque básico**;
  - **nada de efeito ao contato**: nem o corte de cura da Serraespada, nem runas (Brutal etc.), nem o Frágil, que só
    quebra no alvo mirado;
  - **exceção:** efeitos que geram **outra área de dano** valem normalmente. Ex.: a onda da Hidra Titânica, que acerta
    quem está à frente.
  - Isso **muda a Rodada 10**, que aplicava os efeitos ao acertar dos itens no caminho: corrija e teste.

## Parte 4 — Torres, nexo e fonte (sem tropas)
**Medidas:**
- **Torres atiram a cada 1 s.**
- **Rampa de tiros seguidos** contra o mesmo campeão: T1, T2 e T3 seguem ×1; 1,5; 2,1; 2,7 e param (já no seed,
  NP 7.3d) ✓.
- **Dano depois da Armadura:**

| torre | quem e quando | sequência de tiros |
|---|---|---|
| T1 | Sett, Armadura 112, aos 44 min | 212, 318, 445, 572 |
| T2 e T3 | Sett, Armadura 112, aos 44 min | 262, 393, 550, 707 |
| T1, T2 e T3 | Ornn nível 14, Armadura 113, a 1 min | 141, 211, 296, 380 |
| Nexo | Sett aos 44 min | 308, 432, 555, 678, 801, 924 |
| Nexo | Ornn às 3:30 | 215, 301, 387, 473, 559, 645 |

- **O dano das torres não depende do tempo:** sobe um pouco a **cada placa (barricada) que cai**, até o limite acima.
- **Nexo:**
  - a rampa é ×(1 + 0,4 por tiro seguido), até 6 tiros (×3,0);
  - começa a 1 tiro/s e acelera até **5 tiros no tempo em que a torre dá 4** (~1,25/s).
- **Fonte:** **500 de dano verdadeiro a cada 0,1 s** depois de 0,25 s pisando.
- **Efeitos de dano sofrido:** tiros de torre e nexo ativam o armazenamento de dano (a passiva do W do Sett), e a
  fonte não. A regeneração por dano sofrido (como a do Mundo) ativa em todos.
  - Vira um campo de fonte de dano: `ativa_dano_sofrido`, falso na fonte.
- **Resistência das torres:** o Ornn com 203 de DdA, sem tropas, causa:
  - **T1:** 34 na última placa;
  - **T2:** 39, 34, 31, volta a 39, 34, e 39 no último quarto da última placa;
  - **T1 da rota do Dragão:** 55 a 44, menos resistente; as outras torres dela voltam ao padrão;
  - **T3:** 29 depois que a placa da metade da Vida cai.

**Modelo:**
- **Dano cru das torres:** ajuste pela medida.
  - Sem a `penetracao_armadura` de 50% do seed: o cru da T1 vai de ~300 (todas as placas) a ~450 (sem placas), e o da
    T2/T3 chega a ~555.
  - Com os 50%: ~220 → ~330 e ~409.
  - Escolha a hipótese que reproduz **as duas linhas** (Ornn a 1 min e Sett aos 44 min). O passo por placa sai da
    diferença.
  - Troque `dda_ate`/`dda_em` (por tempo) por **passo por placa caída**.
- **Resistências e redução sem tropas:** a medida do Ornn passa pelo anti-backdoor (sem tropas), pela Armadura base e
  pelo +30 por 20 s a cada placa que cai, do seed.
  - Encaixe os números em `externa`, `interna`, `base` e na exceção da rota do Dragão, que é o campo novo
    `rota_dragao_t1`.
  - Registre o ajuste e o erro. Se nenhuma combinação fechar, registre o melhor ajuste e o que falta medir.
- **Placas:** **nenhuma placa cai** com a primeira torre. O bônus da primeira torre é **só ouro extra**:
  `caem_com_a_primeira_torre: false` e um campo `primeira_torre_ouro` (valor EST até o usuário informar).
- 🎯 **Testes:**
  - as sequências do Sett e do Ornn (±2%);
  - o nexo a 1,25 tiro/s depois da rampa;
  - a fonte em 0,25 s + 0,1 s;
  - o Sett guarda dano de torre e não de fonte.

## Parte 5 — Selva, dragões e o painel do dragão
- **Buffs azul e vermelho compartilhados:** quem pega o buff o divide com **1 aliado que esteja na área**. No print
  `11`, os dois timers aparecem em dois campeões.
  - Na partida simulada: o caçador dá o buff a si e ao aliado mais próximo dentro do raio, se houver.
- **Painel do Dragão Infernal** (print `05`):
  - surge aos **6:00**;
  - renasce em **4:15**;
  - os dragões elementais **deixam de surgir aos 18:30**;
  - Matador de Dragões: +4% de DdA e PdH.
  - Confira contra `objetivos_7_3d.yml` e corrija o que divergir (fonte USU).
- **Ícones dos elementos:**
  - recorte os 3 ícones do canto superior esquerdo do print `05` (Infernal, Montanha e Oceano, na ordem da tela; confira
    o realce);
  - use-os no seletor de objetivos no lugar dos SVG;
  - ícone branco sobre fundo transparente; tinja pela cor do elemento.

## Parte 6 — Teste de paridade com uma partida real (print `13`)
O detalhe do Ornn no replay, aos **14:20** da partida do print `14` (Ranqueada Lendária, vitória 33 × 18):
- **Ornn nível 12**, 2/3/6.
- **Itens nesse momento:** Armadura de Espinhos, Égide de Fogo Solar, Placa Gargolítica e Mobilização Blindada. O
  Cristal de Rubi veio depois: confira no print.
- **Runas** (print `19`): Aperto dos Mortos-Vivos, Demolir, Ventos Revigorantes, Crescimento Excessivo e Golpe Desleal.
  Habilidades: Q 2, W 4, E 4, R 2.
- **Dragões do time:** veja os ícones no alto do print `12`. Parece haver Infernal e Oceano; confira.
- **Ficha mostrada:**
  - Vida máxima 3.446;
  - DdA 108;
  - Armadura 315;
  - RM 114;
  - VdA 0,81;
  - AH 40;
  - VdM 390.
- **Teste:** a ficha do planejador com isso tudo bate com o print (±2 nas resistências e na VdA, ±1% na Vida).
  - A Vida depende dos acúmulos do Aperto e do Crescimento Excessivo; use os do fim da partida (`19`: Aperto +112 e
    Crescimento +221 no fim), proporcionais ao minuto.
  - O que não bater vai para o doc, com a fonte provável do erro.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão por nome no código. O Sett e o Mundo aparecem só nos testes e no doc. A regra do dano
  sofrido é um campo da fonte de dano.
- Cenários, builds e IAs salvos continuam abrindo.
- Textos em pt e en.
