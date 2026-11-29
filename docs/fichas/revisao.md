# Revisão das fichas (Rodada 21.d)

Registro da revisão pedida em `docs/prompts/prompt-rodada-21d-revisao-das-fichas.md`. Lista do que já foi revisado,
o ponto exato onde parou e o que falta, na ordem. Quem retomar começa por **"Onde parou"**.

## Onde parou

**29/11/2026, 12:58 — preparação (12:36 às 12:47) e triagem das marcas (12:48 às 12:58), até a Malphite.**

- Feito: o passo "confira se a revisão agendada de 22/11 rodou" (abaixo), a recuperação da parte 3a da Rodada 18 e
  a fila dos assinalados 🚩.
- **Ainda não começou:** a Parte 1 (prova de vida, `KitProofOfLifeTest`, matriz 143 × 6). Nenhuma ficha foi mexida.
- Triagem campeão a campeão: 10 campeões (de Ornn a Malphite), ver a seção "Triagem das marcas". Próximo da fila: **Kayle**.
- **Próximo passo:** Parte 1, a partir do cenário do boneco parado da prévia (Rodada 18, parte 2c).

**Pontos de partida da Parte 1** (lidos em 29/11):
- `ArenaService.kitDuel` (`GET /api/arena/kits/duel`): o duelo de 30 s da tela, lado a lado com o
  `FichasBaraoTest` (nível 13, 3000 de vida, 150 de AD, 90 de armadura). Ele devolve `damageBySource` por lado: é
  daí que sai "conjurou / acertou" por habilidade, mas só para dano. Escudo, cura, controle e fortalecimento precisam
  de contagem própria no `FighterStats`.
- `ArenaService.kitReview` (`GET /api/arena/kits/review`): as fichas com os problemas do `SheetValidator`; a marca e
  o filtro "falha na prova de vida" entram aqui e em `frontend/src/pages/KitsReview.jsx`.
- A prévia da tela (`preview(...)` em `KitsReview.jsx`) monta o cenário do boneco parado no frontend: a Parte 1 precisa
  do mesmo cenário no Java.
- **`AbilityTextParity`, que o prompt cita para o dano ±5%, não existe no código.** A linha do dano pelo texto do jogo
  é o `AbilityParser`; a comparação tem de ser escrita.

## A revisão agendada de 22/11

- A tarefa `revisao-fichas-arena-domingo` (Opus 5.5, até 12:59 de 22/11) **só disparou em 23/11, às 00:55**, com o
  prazo já vencido. Parou em 83 s sem mexer em nada; o usuário deixou para 29/11 (limite de uso em 97%).
- Por isso não há commit dela na `main`. Nenhuma branch, stash ou worktree com trabalho dela.
- **O trabalho que estava fora da `main` era outro:** a parte 3a da Rodada 18, na branch `revisao-fichas` (worktree
  `wrbm-teste-fichas`), não juntada em 17/11 porque a campanha do site rodava do checkout principal:
  - `553e083` reconjurações e formas na tela Admin › Fichas, na prévia e no Roteiro (dourados regravados);
  - `ef41ac9` testes do Roteiro que agora reconjura;
  - `cad5c96` registro em `docs/rodada-18.md`;
  - `616785e` registro do site publicado.
- **Recuperação (29/11):** `main` juntada na `revisao-fichas` dentro da worktree (`a924391`, sem conflitos; a `main`
  não mexeu nos dourados desde que a branch saiu dela). Na worktree, `./mvnw test` verde (101 classes, 539 testes,
  0 falhas, 25 pulados — os opcionais — em 6 min 19 s; dourados conferem) e `npm run build` limpo. Depois disso a
  `revisao-fichas` foi juntada à `main`. Aberta a tela Admin › Fichas na `main` (servidores `backend-dev` / `frontend-dev`): o Jayce mostra a seção "Forma canhao" com "Ver esta forma na Arena" e os anéis de alcance; sem erro no console.

## Assinalados 🚩 (fila da revisão)

Lidos de `backend/data/revisao-fichas.json` em 29/11: **103 campeões** com alguma marca (eram 98 em 17/11). As notas
de cada habilidade ficam no JSON (a tela Admin › Fichas mostra). Na ordem do `kits_7_3f.yml`, que é a ordem dos lotes:

| campeão | o que está marcado |
|---|---|
| Ornn | R |
| Renekton | 3 |
| K'Sante | 1 |
| Mordekaiser | 1 |
| Sett | 2, AA |
| Fiora | 2 |
| Camille | 3 |
| Irelia | 3, R |
| Aatrox | 1 |
| Malphite | 3 |
| Gwen | 2 |
| Kayle | 2, R |
| Teemo | 3 |
| Shen | 2 |
| Sion | 2, R |
| Pantheon | 1, 3, R |
| Cho'Gath | 3 |
| Kennen | 3 |
| Poppy | 2 |
| Singed | 1 |
| Jarvan IV | R |
| Warwick | R |
| Maokai | R |
| Yasuo | 2 |
| Akali | R |
| Sylas | 3 |
| Ambessa | 1, 2, 3 |
| Diana | 1 |
| Fizz | 3 |
| Vladimir | R |
| Kassadin | 1, R |
| Graves | 1, R |
| Skarner | 1, 3, R |
| Aurora | R |
| Viego | 3 |
| Jayce | campeão |
| Gnar | campeão |
| Ahri | R |
| Akshan | 3 |
| Annie | 1, R |
| Ashe | 3, R |
| Aurelion Sol | campeão, R |
| Bardo | 3 |
| Brand | R |
| Braum | 3 |
| Evelynn | R |
| Ezreal | R |
| Galio | 3 |
| Heimerdinger | R |
| Hwei | campeão, R |
| Janna | 3 |
| Jinx | R |
| Kalista | 2, P, R |
| Karma | 3 |
| Kayn | 1, 3 |
| Kha'Zix | campeão |
| Kindred | 1, 2 |
| Lee Sin | 2 |
| Lissandra | 1, R |
| Lucian | 1 |
| Lulu | 3, R |
| Lux | R |
| Milio | 2, 3, R |
| Miss Fortune | 1 |
| Morgana | 3 |
| Nami | 2 |
| Nidalee | 3 |
| Nilah | 2 |
| Norra | campeão, R |
| Nunu e Willump | 2, 3 |
| Orianna | 3 |
| Pyke | 2, R |
| Rakan | 2 |
| Rammus | 1 |
| Rell | 2 |
| Ryze | R |
| Samira | 1 |
| Senna | 3 |
| Seraphine | 2 |
| Shyvana | campeão, 3 |
| Sivir | 2 |
| Smolder | 3 |
| Sona | 2, 3, R |
| Soraka | 2 |
| Syndra | 3 |
| Taliyah | 3 |
| Talon | 3 |
| Thresh | 2, 3, R |
| Tristana | 2, R |
| Twisted Fate | R |
| Twitch | R |
| Varus | R |
| Veigar | 3 |
| Vel'Koz | 1 |
| Vex | 1 |
| Vi | 1 |
| Viktor | 3 |
| Xin Zhao | 2 |
| Yuumi | 1, R |
| Ziggs | 2, R |
| Zilean | 2, 3, R |
| Zoe | 3, R |
| Zyra | 1, 2 |

Depois deles, pela ordem do prompt: os que falharem na prova de vida, os da meta por rota (20 por rota) e o resto em
ordem alfabética.

## Triagem das marcas, campeão a campeão (29/11, 12:48 às 12:58)

Cada marca 🚩 contra a ficha atual da `main` (já com a parte 3a). **Nenhuma ficha foi editada:** o que ficou aberto
depende de um dado do jogo que não está no repositório ou muda lutas (e pede a suíte inteira, 6 min). "Resolvida pela
3a" = a ficha já tinha o que a marca pede e a parte 3a passou a mostrar na tela e a usar no Roteiro; falta o usuário
conferir na tela e desmarcar.

| campeão | marca | situação | o que falta |
|---|---|---|---|
| Ornn | R: falta o recast | resolvida pela 3a | a ficha tem `reconjurar` (cabeçada, 1,25 s); conferir e desmarcar |
| Renekton | 3: falta o recast | resolvida pela 3a | `reconjurar: {janela: 4, se_acertou: true}`; conferir e desmarcar |
| K'Sante | 1: menor por padrão, acumula até 3 e aí cresce | aberta | a ficha tem 465 de alcance e `segunda_carga` (930, puxa, atordoa) **com 2 acúmulos**; a marca diz 3. Conferir no jogo o nº de acúmulos e o alcance base |
| Mordekaiser | 1: mais curta e mais grossa na metade final | aberta | hoje um retângulo 625 × 160; virar duas zonas (`retangulo` estreito + ponta larga) com medidas da wiki/WR |
| Sett | 2: trapézio de ~45° (o verdadeiro segue reto) | aberta | `lados` é um retângulo 720 × 300; trocar por `poligono` (base perto 100, abertura ~45°). Muda lutas do Sett: suíte inteira e possível dourado |
| Sett | AA: socos esquerdo/direito da passiva não acontecem | aberta | passiva sem modelo (Parte 2, item 3); a prova de vida deve mostrar ✖ |
| Fiora | 2: levemente mais curta e grossa | aberta | hoje `linha` 900 × 140; medida do WR |
| Camille | 3: só a primeira execução | aberta | a ficha não tem `reconjurar` no 3 (falta o salto da parede ao alvo, com atordoamento): versão nova com números do texto |
| Irelia | 3: mostrar alcance de conjuração | provavelmente resolvida pela 3a | a 3a pôs anel de alcance em toda habilidade com `alcance` (775); conferir |
| Irelia | R: mostrar a área completa (lâminas no chão) | aberta | falta a zona das lâminas que ficam no chão |
| Aatrox | 1: três formas, onde estão as outras duas | resolvida pela 3a | `reconjurar.versoes` com as três; a tela mostra cada versão em escala |
| Malphite | 3: raio parece grande | aberta | `area` raio 400 (valor do PC); medida do WR |

## Lotes

| lote | data | campeões | qualidade nova | tempo |
|---|---|---|---|---|
| — | — | nenhum ainda | — | — |

## O que falta, na ordem

1. Parte 1 — prova de vida: cenários (boneco parado, boneco que anda de lado, 2x2 com aliado), as 6 colunas (AA, P,
   1, 2, 3, R) com conjurou / acertou / dano ±5% / efeitos aplicados / aparece na reprodução; matriz aqui; marca e
   filtro na tela Admin › Fichas; `KitProofOfLifeTest` com a lista do que já falha como "conhecido".
2. Parte 2 — correções: causas gerais, efeitos em aliado, passivas genéricas, reconjurações e cargas, controles
   condicionais, os D, geometria `EST` → wiki. Lotes de ~10 campeões, um commit cada.
3. Parte 3 — qualidade B/C/D, IA de classe usando o que foi corrigido, lista "refazer campanha".
