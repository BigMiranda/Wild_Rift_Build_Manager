# Rodada 25 — Calibração dirigida: curas e escudos em aliados, o dano dos Especialistas e a Rek'Sai

Prompt: `docs/prompts/prompt-rodada-25-calibracao-dirigida.md`. Parte da calibração da Rodada 24 (`docs/rodada-24.md`,
Parte 3): 60 partidas reais lutadas como uma luta de equipe 5 contra 5 no fim; Spearman da parcela no time de 0,41
(dano), 0,52 (sofrido) e 0,28 (cura e escudo); Controladores 19 pontos abaixo na cura e escudo, Especialistas 7 abaixo
no dano.

## A divisão (antes de qualquer mudança, 12/12/2026)

Das 69 partidas confirmadas, o terço mais recente pela data (23, de 30/11 22:38 a 07/12 01:02) é o **teste**. Ele
roda uma vez, na Parte 6. Todo o diagnóstico usa só as outras 46 (o **ajuste**, de 22/11 21:56 a 30/11 22:09).

- Ids do teste: 6, 5, 2, 1, 59, 58, 57, 56, 55, 54, 53, 52, 51, 64, 63, 62, 61, 60, 69, 68, 67, 66, 65.
- Estão em `seed/calibracao_real_7_3h.yml` (`divisao.teste`). Uma partida confirmada depois de hoje entra no ajuste.
- A calibração escolhe o conjunto (`POST /calibracao` com `conjunto`: ajuste, o padrão; teste; todas). A tela também.

## Parte 0 — A régua: linhas de base e o ruído

**O que mede** (`CalibrationRuler`, puro; o resultado de cada calibração ganha `regua` e `criterio_novo`):

- **Linhas de base, sem simulador,** cada uma ajustada deixando a partida de fora:
  - `classe`: a parcela real média da classe do jogador nas outras partidas, normalizada no time;
  - `ouro` e `exp`: a parcela do jogador no ouro e na EXP do time (a linha "Total de ouro" da visão geral de Dados e o
    "EXP total" da tela de EXP);
  - `regressao`: uma regressão linear pequena da parcela real nas três (com intercepto), normalizada no time.
- **O ruído:** o Spearman entre dois conjuntos de sementes do próprio simulador (0..2 contra 3..5), o teto que a Arena
  consegue com ela mesma. Pedido por `ruido: true` (o dobro do tempo).
- **O intervalo:** bootstrap das partidas (os dois times de uma partida juntos; 1000 reamostras, semente fixa), 95%.
  Para o simulado, para cada linha de base e para a diferença entre o simulado e a melhor linha de base (pareada).
- **Como o Spearman é contado:** a Rodada 24 junta todos os jogadores de todas as partidas (`spearman`). Agora também
  dentro de cada time (`dentro_do_time`: a média, pelos times, do Spearman dos cinco), que é a ordem que "Cada item de
  fora" lê.
- **Critério novo de "acompanha" (proposto; não vale antes da Parte 6):** dano com Spearman ≥ 0,5 **e** o simulado
  acima da melhor linha de base pelo intervalo inteiro da diferença. A tela mostra os dois critérios; o que decide
  "Cada item de fora" ainda é o antigo (`acompanha.novo.aplicar: false` no seed).
- **Na tela** (`CalibrationPanel`): o conjunto, "medir o ruído", e uma tabela por medida com o simulado e o intervalo,
  o dentro do time, a melhor linha de base (as quatro no título), o intervalo da diferença e o ruído.
- **Relatório opt-in:** `RealCalibrationReportTest` (`-Dcalib.report=data/ornn-planner.db -Dcalib.set=ajuste
  -Dcalib.noise=true`) roda numa cópia e grava o JSON inteiro.

### Como ficou (12/12/2026) ✅

**No ajuste** (45 partidas lutadas, 3 sementes mais 3 para o ruído, 65 s; fica de fora 1 com a build escondida sem a
de verdade; as duas da Rek'Sai caíram no teste). O vencedor: a luta acerta 69%, chutar o mais comum 60%.

| medida | simulado [IC 95%] | dentro do time | classe | ouro | EXP | regressão | simulado − melhor | ruído |
|---|---|---|---|---|---|---|---|---|
| dano | 0,42 [0,35 a 0,49] | 0,42 | 0,45 | **0,68** [0,60 a 0,75] | 0,52 | 0,62 | [−0,35 a −0,16] | 0,87 |
| sofrido | 0,57 [0,50 a 0,64] | 0,51 | **0,57** [0,50 a 0,63] | 0,05 | 0,26 | 0,56 | [−0,07 a 0,08] | 0,90 |
| cura e escudo | 0,31 [0,22 a 0,40] | 0,26 | **0,54** [0,47 a 0,61] | −0,20 | −0,07 | 0,54 | [−0,35 a −0,12] | 0,91 |

Erro médio em pontos da parcela: dano 8,9 (simulado) contra 5,1 (ouro); sofrido 5,6 contra 3,8 (classe); cura e
escudo 14,7 contra 9,9 (classe). Viés por classe no ajuste: Controladores −20,7 na cura e escudo, Especialistas −7,0
no dano (os mesmos da Rodada 24).

**O que isso diz:**

1. **No dano, o simulador está abaixo de um chute informado.** A parcela de ouro do jogador no time já ordena o dano
   a 0,68, e o simulado fica a 0,42, abaixo pelo intervalo inteiro. Ressalva: o ouro também é resultado da partida
   (abates dão ouro e vêm de dano), então ele é um teto difícil, não um chute de antes da partida. A média da classe
   (0,45), que é de antes, empata com o simulado.
2. **No sofrido, o simulado empata com a média da classe:** a luta não acrescenta nada à classe.
3. **Na cura e escudo, o simulado fica abaixo da média da classe pelo intervalo inteiro.** A Parte 1 mostra por quê
   (a medida conta quem recebeu, e o jogo conta quem deu).
4. **O ruído não é o limite:** o simulado contra ele mesmo fica entre 0,87 e 0,91. O que falta é modelo, não sementes.
5. **Juntos ou dentro do time dá quase o mesmo** (0,42 e 0,42 no dano); na cura, dentro do time é mais baixo (0,26).
6. **O critério novo, hoje, diria "não acompanha" por dois motivos:** o dano abaixo de 0,5 e abaixo da melhor linha de
   base (o ouro).

## Parte 1 — O que o jogo conta em "Cura e escudo", e o que a Arena conta ✅

**A Arena (até aqui):** `curas = healed` e `escudos = shieldAbsorbed` de quem **recebeu**: a cura efetiva que chegou ao
jogador (sem o excesso; roubo de vida, regeneração, itens e as curas de aliados, todas juntas) e o dano que os escudos
sobre ele absorveram, de quem quer que os tenha dado. O Escudo da Lulu num atirador contava para o atirador.

**O jogo:** a dica de "Total de cura e Escudo" (Rodada 23, `medidas.dicas`) divide o total em **Autocura, Cura em
aliados, Escudo em si e Escudos em aliados**, e a soma bate com o total. Então o jogo credita **quem deu**, e a cura
própria entra. Nos 75 times do ajuste com a dica lida, o total se divide em autocura 41%, escudo em si 36%, escudos
em aliados 12% e cura em aliados 11%. Atiradores e Assassinos, sem cura em aliados, têm autocura alta (1.243 e 4.601
por jogador): o roubo de vida e a regeneração da partida inteira contam.

**A Arena agora** (`FighterStats.care`, descritivo, fora da impressão dos testes de ouro; as medidas `cura_propria`,
`cura_aliados`, `escudo_proprio`, `escudo_aliados`, `escudo_dado_proprio`, `escudo_dado_aliados`): cada cura e cada
escudo absorvido ficam com quem deu (pela fonte), separados entre si mesmo e aliados; o escudo dado (absorvido ou não)
fica à parte. `curas` e `escudos` continuam como eram (outras telas os usam). Os testes de ouro não mudaram.

**A calibração** compara agora a "cura" do jogo: autocura + cura em aliados + escudo em si + escudos em aliados
(absorvidos), de quem deu (`medidas.cura: dada` no seed; `recebida` volta à da Rodada 24). Cada luta guarda também as
partes simuladas e as da dica (`cura_partes`).

| ajuste | cura e escudo, Spearman | erro médio | Controladores | Tanques |
|---|---|---|---|---|
| recebida (Rodada 24) | 0,31 [0,22 a 0,40] | 14,7 | −20,7 | +11,6 |
| dada (a do jogo) | 0,35 [0,26 a 0,44] | 14,2 | −18,4 | +11,2 |

**Do −19 dos Controladores, só ~2 pontos eram a medida.** O resto aparece nas partes: por jogador, os Controladores
dão no jogo 4.521 de cura e 4.537 de escudo em aliados (partida inteira); na luta da Arena, 36 e 6. Os efeitos em
aliados quase não existem nas fichas (Parte 2). Spearman da parcela de cada parte no time: cura em aliados 0,68 e
escudo em si 0,64 (quem tem, tem), autocura 0,21 e escudos em aliados 0,21.

**O que os dados não decidem:** se o escudo entra pelo valor dado ou pelo absorvido (as duas medidas da Arena ficam
quase zero em aliados hoje) e se a cura em quem está de Vida cheia conta. Ficou um teste curto em
`docs/prompts/pendencias-usuario.md`. Até lá: escudo absorvido, cura sem o excesso.

## Parte 2 — Efeitos em aliados: fichas, mecânicas e o cérebro ✅

**Quem tem efeito em aliado faltando** (47 fichas citavam aliado, cura ou escudo nas lacunas), pela presença nas
partidas confirmadas, Controladores primeiro. Mudaram 19 fichas, todas pelo texto do `campeoes_7_3h` (alcances `EST`):

| ficha | o que mudou |
|---|---|
| Lulu | Socorro, Pix! e Crescimento Virente no aliado de menos Vida (ou nela); a R dá a Vida extra a ele |
| Karma | Inspiração no aliado |
| Nami | Vazante e Fluxo cura o aliado de menos Vida perto (`cura_aliados`, um salto) |
| Sona | Ária da Perseverança nela e no aliado de menos Vida perto (`proprio_e_aliado`) |
| Morgana | Escudo Negro no aliado: só Dano Mágico (`escudo_tipo: magico`), imune a controles por 5 s |
| Seraphine | Som Envolvente em todos os aliados perto |
| Yuumi | a W que faltava (Você e Eu!, `anexar`) e a Frenética no aliado conectado (`anexado`) |
| Janna | Olho da Tempestade nela e no aliado; a Monção cura os aliados perto |
| Soraka | a W que faltava (Infusão Astral, `outro_aliado`); o Desejo cura todos os aliados |
| Rakan | Pena Reluzente cura também os aliados perto; Dança da Batalha só num aliado |
| Milio | Fogueira (ele e o aliado), Abraços (o aliado) e Sopro de Vida (todos perto) |
| Zilean | Tempo Distorcido nele e no aliado; Alteração Temporal faz renascer (`renasce`) em vez de não morrer |
| Bardo | a Têmpera do Destino põe os aliados da área em estase (`estase_aliados`) |
| Kindred | o Refúgio da Ovelha vale para os aliados na área |
| Lux | os dois escudos da Barreira em cada aliado no alcance; 18% + 28% de PdH (0,46, o texto do 7.3h; a ficha tinha 0,38) |
| Senna | Escuridão Perfurante cura os aliados perto, não ela (`cura_aliados`) |
| Orianna | Comando: Proteger no aliado |
| Thresh | Passagem Sombria nele e no aliado |
| Braum | Eu Te Protejo: as resistências nele e no aliado |

**As mecânicas** (`Arena`, campos no cabeçalho de `kits_7_3h.yml`, uma ficha sintética de cada em
`fichas-sinteticas.yml`), cada uma servindo várias fichas:
- os alvos `outro_aliado` (Soraka, Rakan), `proprio_e_aliado` (Sona, Janna, Zilean, Milio, Thresh, Braum) e `anexado`
  (Yuumi, ligado ao `anexar` que já existia); com um alvo de aliados, os estados, a Vida extra e as velocidades vão
  para eles (antes só o escudo e a cura iam);
- `cura_aliados` numa habilidade de dano (Nami, Rakan, Senna); uma cura de zona com `alvo` cura os aliados que nomeia
  (Janna);
- `escudo_tipo` (Morgana) e os estados no aliado (o "escudo de feitiço" dela: imparável enquanto dura);
- `renasce` (Zilean): dano letal no prazo vira estase e volta com a cura, creditada a quem deu;
- `estase_aliados` (Bardo); o "não morre" no aliado é o `nao_morre` que já existia, agora com alvo (Kindred).

**O cérebro** usa uma habilidade de aliados (forma `proprio` com alvo de aliados) pelos limiares de `mapa.uso_em_aliados`
(comportamento, `EST`): salvar (Vida extra, não morrer, renascer, invulnerável) até 35% de Vida; curar até 80%;
escudo até 90% ou depois de perder 3% da Vida em 2 s. Sem ninguém no alcance, não conjura. Só velocidade ou status:
quando está pronta, como antes. O relatório guarda a cura desperdiçada (`cura_desperdicada`, de quem deu): no ajuste,
Controladores desperdiçam 40% do que curam (as curas de todos os aliados caem em quem está cheio), Magos 31%,
Atiradores 26%.

**A prova de vida** (`KitProofOfLife`): um kit com habilidade de aliados luta também um 2 x 1, com o aliado em meia Vida
apanhando de um boneco; cada habilidade de aliados tem de curar, proteger ou pôr um estado nele, senão ✖. Sem falha
nova; saíram da lista das conhecidas a Soraka 2 e a Yuumi 2 (não existiam).

**Testes de ouro:** nenhuma impressão mudou (nenhum dos cenários usa as fichas mudadas; os campos novos ficam fora do
JSON quando zerados). Nada regravado.

| ajuste | dano | sofrido | cura e escudo | Controladores (cura) | vencedor |
|---|---|---|---|---|---|
| Parte 1 | 0,42 | 0,57 | 0,35 [0,26 a 0,44] | −18,4 | 69% |
| Parte 2 | 0,43 | 0,56 | **0,42** [0,34 a 0,51] | −17,3 | 71% |

A parcela de "escudos em aliados" no time passou de 0,21 para 0,70 de Spearman, e a de "cura em aliados" de 0,68 para
0,75: quem dá, agora dá. O nível ainda fica longe (por jogador, os Controladores dão 57 de cura e 49 de escudo em
aliados na luta; no jogo, milhares na partida inteira), e a cura continua abaixo da linha de base da classe (0,54;
diferença −0,23 a −0,01). O resto do déficit é a forma da luta (uma luta curta no fim, Parte 5) e a autocura dos
Tanques (+10,3), que a regeneração de itens infla numa luta de 40 s.

## Parte 3 — Dano por tipo, quem bate em quem e o que falta nos Especialistas ✅

**O que a luta passou a contar** (`Arena`): o dano causado a cada campeão inimigo (`FighterStats.dealtTo`, só
descritivo, fora da impressão dos testes de ouro) e as medidas `dano_fisico`, `dano_magico` e `dano_verdadeiro` de cada
linha medida; o que uma invocação causa vai para o dono, também por tipo e por alvo. A calibração lê, de cada jogador, a
dica "Dano causado" (`medidas.dicas.geral`): as linhas por inimigo e a divisão das barras em físico / mágico / verdadeiro
(Rodada 23, parte 4.c), e põe lado a lado com a Arena:

- `tipos_de_dano`: por campeão, a distância entre a divisão da Arena e a do jogo (metade da soma das diferenças, em
  pontos: 0 = a mesma divisão, 100 = nada em comum), as dez piores e a média; na tela, Calibração › "Dano por tipo".
- `quem_bate_em_quem`: só registrado (como pedia a parte): Spearman da parcela de cada jogador em cada inimigo, Arena x
  dica. Deu **0,16** em 2 206 pares: na luta da Arena, quem bate em quem quase não segue o jogo (é o alvo do cérebro numa
  luta só, no fim; a Parte 5 muda a forma da luta).

**Mecânica nova: `ao_atacar`** (serve a 11 fichas): o dano de uma passiva em cada ataque que acerta, na hora ou como
veneno (`ao_longo`, pulsos de 0,5 s; um ataque novo renova, `acumula` soma acúmulos). Na ficha do campeão vale sempre;
numa habilidade, só enquanto dura a conjuração, no rank dela. Fichas, pelo texto do `campeoes_7_3h` (base do nível 1
quando o texto só mostra ele: `EST` o crescimento):

| ficha | o que entrou |
|---|---|
| Teemo | Tiro Tóxico: 8 + 20% PdH na hora e o veneno de 4 s (8 + 9% PdH por s) |
| Fizz | a passiva: 24 + 45% PdH em 3 s |
| Warwick | 12 + 15% do DdA adicional + 10% PdH (a cura abaixo de 50% segue fora) |
| Orianna | Mecanismo de Relógio: 13 + 15% PdH (sem os acúmulos no mesmo alvo) |
| Gwen | 1% da Vida máxima do alvo (sem o +0,005% por PdH e sem a cura) |
| Mordekaiser | os 30% do DdA em dano mágico |
| Nautilus | os 13 de dano físico (o enraizamento segue fora) |
| Yunara | Investida Espiritual (passivo da Q): 5 + 20% PdH |
| Kayle | o passivo da Lâmina de Fogo Estelar: 8 + 5% do DdA adicional + 15% PdH |
| Master Yi | Estilo Wuju: 30 + 25% do DdA adicional **verdadeiro** por 5 s (no lugar do "DdA" que a ficha usava) |
| Kog'Maw | Barragem Bio-Arcana: 1,5% da Vida máxima do alvo, mágico, por 8 s |
| Zeri | a Eletrocutar! é **Dano Mágico** no texto; a ficha dizia físico |

**As dez piores divisões** depois disso (ajuste): Kog'Maw (1 vez, 50 pontos), Irelia (36: o dano mágico da passiva com
4 acúmulos, que a ficha não acumula), Sett (36: a Casca-Grossa toda verdadeira; no jogo só o centro), Yunara (33),
Yuumi (27: ataques enquanto anda; no jogo fica no aliado), Vel'Koz (27: Desconstrução), Gwen (26: o centro do Corte e
Recorte verdadeiro demais), Ezreal (26), Ahri (25: a volta do Orbe da Ilusão é verdadeira; a ficha soma ida e volta num
golpe mágico), Warwick (24). Saíram da lista a Zeri (30 → fora) e o Master Yi (26 → fora). **Próximo candidato:** um
golpe com parte do dano de outro tipo (Ahri Q, Sett W, Gwen Q: três fichas) — mexe nas 30 chamadas de `formula`, fica
para quando a Parte 5 disser se vale.

**Especialistas:** o Teemo subiu de 5,0 para 7,3 de parcela do dano (real 23,5); o viés da classe foi de −8,1 para
−7,9. O resto do que falta neles não é dano nos ataques: Gnar (as formas: `forma_inicial` da Parte 4), Graves (a
escopeta da passiva, `lacunas`), Kennen (a Marca da Tormenta).

| ajuste | dano | sofrido | cura e escudo | divisão por tipo (distância) | quem bate em quem | vencedor |
|---|---|---|---|---|---|---|
| Parte 2 | 0,43 | 0,56 | 0,42 | — | — | 71% |
| Parte 3 | 0,42 | 0,56 | 0,41 | 13,8 → **13,3** | 0,16 | 73% |

O Spearman do dano não se moveu (está dentro do ruído das sementes); o que mudou é de quê o dano é feito, e isso pesa nas
trocas de item (penetração mágica x armadura). Critério novo: ainda "não acompanha" (a linha de base do ouro segue
acima).

**Testes de ouro:** nenhuma impressão mudou (os cenários de ouro não usam as 12 fichas mudadas). Nada regravado.

**Um teste de treino mudou de semente:** `LeagueTrainingTest` (fugir x padrão do Darius) treina 40 gerações contra
rivais táticos sorteados; com as fichas de `ao_atacar` nos rivais, a semente 21 caiu em "sempre fugir" (16 x 16; antes
14 x 2). Nas sementes 1 a 5 o estilo fugir fica acima do padrão em todas (16 x 11, 16 x 2, 16 x 0, 12 x 0, 15 x 13): é
sorteio do treino curto, não a regra dos estilos. O teste usa agora a semente 3. Suíte inteira: 634 testes, 0 falhas.

## Parte 4 — A ficha da Rek'Sai ✅

**Antes:** o adendo de 08/12 e o patch 7.3h já estavam nos seeds: `campeoes_7_3g.yml` com VdM 345 e
`inabalavel_na_colecao: nao`; `campeoes_7_3h.yml` com VdM 350 (nota do 7.3h), a VdA por nível nova e a forma Escavada
somando Escavar pelo nível da W (`status_adicional`).

**A ficha** (`kits_7_3h.yml`, qualidade C), pelo texto do jogo (o do 7.3h, que é o do 7.3g com os números da nota):
- duas formas trocadas pela W, como o Jayce e o Gnar: `forma_inicial: emergida`; Escavar (W emergida) leva à
  `escavada` e Emergir (W escavada) volta;
- emergida: Ira da Rainha (Q, 3 ataques fortalecidos em 3 s, +40% de VdA, 40% a 55% do DdA, recarga 3,5 a 2 s),
  Mordida Feroz (E, 80 a 170 + 80% do DdA adicional) e a Investida do Vazio (R, 0,9 s inalvejável, 175 a 375 + 110% do
  DdA adicional + 15% a 25% da Vida máxima do alvo, recarga 70 / 60 / 50);
- escavada: Sondar Presas (Q, linha de 1500, 55 a 175 mágico + 30% do DdA adicional + 70% do PdH), Emergir (W, área,
  35 a 125 + 80% do PdH, arremessa 1 s) e Túnel (E, avanço de 500 até o ponto);
- **mecânica pequena no motor:** o status de uma forma pode ser uma lista pelo nível da habilidade que trocou para ela
  (`{"Move Speed": [25, 30, 35, 40]}`): a Escavada soma 25 a 40 de VdM pelo nível da W, como o adendo pede
  (350 → 375 no nível 1, 390 no 4; `ArenaFormStatusTest`). Nenhum outro status muda com a forma;
- lacunas: Sentido Sísmico, os túneis que ficam (o Túnel é só o avanço), a regeneração escavada da Fúria, a mordida
  verdadeira com Fúria cheia, a área da Ira da Rainha, a marca da Investida (vale contra qualquer campeão no alcance)
  e a explosão em área do Sondar. Geometria (raio 65, alcances, raio do Emergir 250) EST.

**Prova de vida:** sem ✖. ⚠ na passiva (sem modelo), na Q (o dano por conjuração soma os 3 ataques, 306 x 83 do texto
por golpe) e na E (57 x 170: a média por conjuração mistura a Mordida com o Túnel, que é a E da forma escavada). No
piloto automático, no duelo contra o Darius, ela se enterra 5 vezes e emerge 4, e todas as fontes de dano aparecem.
A matriz (`docs/fichas/prova-de-vida.md`) foi regravada e também mostra as 7 passivas que a parte 3 passou a modelar
(✔ 559 → 571).

**A classe do seed:** com a ficha, o perfil continua Lutador / Mergulhador, a classe de `campeoes_7_3h.yml`
(`ClassificationTest.reksaisSheetKeepsTheSeedsClass`).

**Testes de ouro:** regravados uma vez, só para o cenário novo `duel Rek'Sai x Darius` (a W no nível 3). As outras 35
impressões não mudaram.

**Calibração:** a lista de fora não tinha nome: a partida caía por "não tem ficha na Arena", e com a ficha ela entra.
As três partidas confirmadas com a Rek'Sai (51, 53, 56) estão no conjunto de teste, que só roda na Parte 6. O ajuste
não muda (45 partidas, os mesmos números da parte 3: dano 0,419, sofrido 0,56, cura 0,413, vencedor 73%).

Suíte inteira depois da parte 4: 637 testes, 0 falhas (29 opcionais pulados).

## Parte 5 — Uma luta só no fim não é a partida inteira ✅

**As variantes** (`calibracao_real_7_3h.yml`, `variantes`; as três decididas antes de olhar o teste, pesos fixos e
iguais, sem procurar o peso que mais acerta):
- **A:** como até a parte 4, a luta de 5 contra 5 no fim, com os itens lidos;
- **B:** três lutas de 5 contra 5, a 1/3, a 2/3 e no fim da partida, somadas (as parcelas reais somam a partida
  inteira). Antes do fim, tudo `EST`:
  - o nível pela curva de EXP: o mesmo relógio do planner no minuto da luta (700 de EXP por minuto x a parcela de EXP
    do jogador);
  - os itens: os itens finais do jogador na ordem do modelo de progressão (Rodada 19; a cada passo, o próximo mais
    provável entre os que faltam, pelo que já tem e pelos inimigos), inteiros enquanto o custo couber no ouro daquele
    minuto (o ouro total do jogador espalhado igual pelos minutos, o relógio linear da progressão);
- **C:** B mais as rotas no começo (minuto 5, `EST`): 1 contra 1 no Barão e no Meio, 2 contra 2 no Dragão (Dragão +
  Suporte). O leitor não lê a rota: a de cada jogador é a atribuição mais provável do time pela presença na meta
  (`LaneAssignment`, a mesma do draft; sem meta, as rotas do seed).

Código: `RealCalibrationService` (`Stage`, `stages`, `itemsAt`, `progressionOrder`, `laneGroups`; a A refaz a parte 4
número por número), `LeagueService.laneWeights`, `-Dcalib.variant=A|B|C` no `RealCalibrationReportTest`. Teste:
`RealCalibrationServiceTest.theVariantsFightEarlierWithTheItemsOfThatMinuteAndTheLanes`.

**No ajuste (45 partidas, 3 sementes):**

| | A | B | C |
|---|---|---|---|
| dano: Spearman / erro | 0,419 / 8,8 | **0,469** / 7,2 | 0,448 / 7,0 |
| sofrido: Spearman / erro | 0,560 / 5,6 | **0,619** / 4,8 | 0,617 / 4,3 |
| cura: Spearman / erro | 0,413 / 13,3 | **0,432** / 12,8 | 0,411 / 12,5 |
| vencedor | 73,3% | 75,6% | 75,6% |
| quem bate em quem (Spearman) | 0,16 | 0,20 | 0,34 |
| distância dos tipos de dano | 13,3 | 13,8 | 14,8 |
| segundos por partida | 1,4 | 2,5 | 2,9 |

**A escolha: B** (`variantes.usar: B`), pelo maior Spearman nas três medidas, que é a medida do critério de "acompanha".
A C erra um pouco menos em valor absoluto, diminui os vieses por classe (Especialista no dano −7,9 → −5,4; sofrido
quase sem viés) e acerta muito mais quem bate em quem, mas perde no Spearman do dano e da cura e custa mais. Fica
registrada como a próxima candidata: o ganho dela está no alvo, não na parcela.

**Critério novo no ajuste, com B:** ainda não acompanha. O dano segue abaixo da linha de base do ouro (0,469 x 0,677,
diferença [−0,30; −0,12]); o sofrido passou da linha de base da classe (0,619 x 0,565), mas o intervalo da diferença
ainda cruza o zero ([−0,02; 0,12]); a cura segue abaixo da classe.

**Vieses por classe do dano, A → B:** Especialista −7,9 → −7,2; Mago 3,5 → 1,1; Atirador −3,1 → −1,8; Tanque 3,3 →
2,7; Lutador −2,8 → −3,0. A cura do Controlador segue o maior viés (−17,9 → −17,2): os suportes curam e protegem muito
mais na partida inteira do que em lutas de 40 s.

Suíte inteira depois da parte 5: 638 testes, 0 falhas (29 opcionais pulados).

## Parte 6 — O teste, uma vez ✅

A configuração final (a variante B, cura "dada", 3 sementes) rodou **uma vez** nas partidas de teste, em 12/12/2026
14:10 (`RealCalibrationReportTest -Dcalib.set=teste`, numa cópia do banco; o resultado foi gravado em
`calibracao_real` do banco real para a tela). Das 23 partidas de teste, 22 lutaram: a 51 ficou de fora por um Sylas
de build escondida (não pela Rek'Sai, que lutou nas outras duas, 53 e 56).

**Lado a lado** (Spearman da parcela no time, intervalo de 95% pelo bootstrap das partidas):

| | ajuste (45) | teste (22) |
|---|---|---|
| **dano** simulado | 0,469 [0,39; 0,54] | 0,496 [0,36; 0,62] |
| dano: classe / ouro / EXP / regressão | 0,45 / **0,68** / 0,52 / 0,62 | 0,38 / 0,58 / 0,50 / **0,62** |
| dano: diferença para a melhor linha | [−0,30; −0,12] (ouro) | [−0,26; −0,01] (regressão) |
| dano: erro médio | 7,2 pts | 7,1 pts |
| **sofrido** simulado | 0,619 [0,56; 0,68] | 0,458 [0,33; 0,57] |
| sofrido: classe / ouro / EXP / regressão | **0,57** / 0,05 / 0,26 / 0,56 | **0,54** / 0,03 / 0,26 / 0,53 |
| sofrido: diferença para a melhor linha | [−0,02; 0,12] (classe) | [−0,22; 0,04] (classe) |
| sofrido: erro médio | 4,8 pts | 5,2 pts |
| **cura** simulada | 0,432 [0,35; 0,51] | 0,357 [0,21; 0,49] |
| cura: classe / ouro / EXP / regressão | **0,54** / −0,20 / −0,07 / 0,54 | **0,61** / −0,28 / −0,06 / 0,61 |
| cura: diferença para a melhor linha | [−0,21; −0,01] (classe) | [−0,42; −0,10] (classe) |
| cura: erro médio | 12,8 pts | 13,7 pts |
| vencedor (a luta x chutar o mais comum) | 75,6% x 60% | 81,8% x 54,5% |
| distância dos tipos de dano | 13,8 | 12,9 |
| quem bate em quem | 0,20 | 0,21 |

**Vieses por classe no teste** (pontos da parcela, simulado − real): dano: Especialista −6,7, Tanque −4,7, Mago +4,3,
Assassino +2,0; sofrido: Tanque −3,7, Lutador +3,7, Assassino +3,4, Especialista +3,3; cura: Controlador −15,1,
Lutador +9,6, Atirador +8,6, Tanque −5,3. O Especialista no dano e o Controlador na cura são os mesmos do ajuste; os
outros trocam de sinal entre os conjuntos (o Tanque no dano: +2,7 no ajuste, −4,7 no teste), sinal de que estão
dentro do que 22 partidas deixam medir.

**O veredito, pelo critério novo:** **não acompanha.** O dano sobe no teste (0,496) e chega perto da regressão por ouro
e EXP, mas o intervalo da diferença fica inteiro abaixo de zero ([−0,26; −0,01]). O sofrido do ajuste (acima da
classe) não se repetiu: no teste fica abaixo da média da classe. A cura segue a pior medida. O que generalizou: o
vencedor (82%, acima dos 76% do ajuste) e a distância dos tipos de dano.

**Na tela** (Draft e partida › Fim da partida › A simulação contra as partidas reais):
- o critério novo vale (`acompanha.novo.aplicar: true`): "acompanha" de cada rodada é ele;
- o veredito é o da última rodada no conjunto de teste (`latest().veredito`), à parte do que a rodada aberta mostra;
  sem acompanhar, diz onde ainda erra: a medida, a linha de base que não vence, o intervalo e a classe mais fora
  (`onde_erra`, `RealCalibrationService.whereItErrs`, `CalibrationVerdictTest`);
- "Cada item de fora" continua à mão, com o aviso de que o teste não diz que a simulação acompanha (leia as trocas
  como do simulador).

## O que mudou na Rodada 25, e o que ficou

**Mudou:**
- a régua (Parte 0): linhas de base sem simulador, o ruído das sementes, intervalos e o critério novo;
- a cura e o escudo creditados a quem deu, como o jogo (Parte 1);
- efeitos em aliados: 19 fichas, as mecânicas novas e o cérebro de curar e proteger (Parte 2);
- dano por tipo e por inimigo na Arena e na tela; a mecânica `ao_atacar` (Parte 3);
- a ficha da Rek'Sai e o status de forma por nível (Parte 4);
- a calibração luta a partida em três momentos (variante B; Parte 5).

**Fichas mexidas na rodada** (31; a Orianna nas partes 2 e 3): Lulu, Karma, Nami, Sona, Morgana, Seraphine, Yuumi, Janna, Soraka, Rakan, Milio,
Zilean, Bardo, Kindred, Lux, Senna, Orianna, Thresh, Braum (Parte 2); Teemo, Fizz, Warwick, Orianna, Gwen,
Mordekaiser, Nautilus, Yunara, Kayle, Master Yi, Kog'Maw, Zeri (Parte 3); Rek'Sai (Parte 4, nova). Pela impressão
digital da Rodada 21 ("só o que mudou"), o treino das IAs de todos os campeões refaz só as IAs delas.

**Ficou de lacuna:**
- o critério de "acompanha" não foi atingido: "Cada item de fora" segue como leitura do simulador;
- a cura dos Controladores (−15 a −17 pontos): na partida inteira os suportes curam e protegem muito mais do que em
  lutas de 40 s; o que falta é tempo de partida (trocas de rota, a cura entre as lutas), não ficha;
- os golpes com dano de dois tipos (Ahri Q, Sett W, Gwen Q), que mexem nas 30 chamadas de `formula` (Parte 3);
- quem bate em quem é só registrado (0,2): mudar o alvo do cérebro fica para outra rodada; a variante C acerta mais
  (0,34) e é a próxima candidata quando o alvo for o assunto;
- as lacunas da ficha da Rek'Sai (Sentido Sísmico, túneis, a regeneração escavada, as áreas);
- a rota de cada jogador não é lida das prints: a variante C a tira da meta.

Testes ao fechar a rodada: backend 639, 0 falhas (29 opcionais pulados); `npm test` 22, 0 falhas; `npm run build` limpo; a tela aberta (veredito, tipos de dano, aviso em "Cada item de fora", em pt e en).
