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
