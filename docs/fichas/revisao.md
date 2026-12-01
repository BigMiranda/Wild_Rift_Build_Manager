# Revisão das fichas (Rodada 21.d)

Registro da revisão pedida em `docs/prompts/prompt-rodada-21d-revisao-das-fichas.md`. Lista do que já foi revisado,
o ponto exato onde parou e o que falta, na ordem. Quem retomar começa por **"Onde parou"**.

## Onde parou

**30/11/2026 — Parte 1 (prova de vida) feita e Parte 2, item 1 (causas gerais) feito.** Próximo: Parte 2, item 2
(efeitos em aliado de verdade), depois os itens 3 a 7 em lotes de ~10 campeões, na ordem da matriz (🚩 primeiro).

- **A matriz 143 × 6** está em [`prova-de-vida.md`](prova-de-vida.md) (gerada pelo `KitProofOfLifeTest`, 🚩 na frente).
- Triagem de 29/11 (abaixo) continua valendo: as 103 marcas e as 16 habilidades que faltam.

## Parte 1 — a prova de vida (30/11)

- **`arena/KitProofOfLife`** (puro, sem Spring): cada campeão no piloto automático por 20 s em três cenários — boneco
  parado (a prévia), boneco que anda de lado (`behavior: anda`, para linhas e avanços) e 2 × 2 com um aliado (um boneco
  aliado parado e um inimigo que ataca, para escudos, curas e fortalecimentos em aliado). Nível 15, os postos máximos
  (4/4/4/3), os status do duelo da tela (3000 de Vida, 150 de DdA, 100 de PdH, 90/63 de resistências), bonecos sem
  resistência e com 50.000 de Vida (o dano lido é o cru).
- **O que confere por parte (AA, P, 1, 2, 3, R):**
  - AA: algum ataque básico acertou;
  - P: a ficha tem um campo de mecânica de passiva (`passiva`, `marcas`, `acumulos`, `armazena`...); sem ele, ⚠;
  - 1/2/3/R: **existe** na ficha; **conjurou** (o registro de usos da Arena, `Use`); **acertou** um campeão
    (`habilidade_acertou`); **dano** por conjuração no boneco parado = o do texto do jogo no posto máximo ±5% (o
    `AbilityParser`, que é a "linha do texto"; o `AbilityTextParity` citado no prompt não existe; habilidades que leem a
    Vida do alvo ficam de fora); **efeitos declarados aplicados** — dano, controle, lentidão, escudo, cura, invocação
    (`Use` ganhou `heal` e `applied`, atribuídos pela fonte da habilidade, só com quadros); **aparece na reprodução**
    (alguma forma com o nome da habilidade no replay; invocações, piscar, teleporte, elemental e anexar se mostram
    sozinhos).
  - ✖ = não existe / nunca conjurou / declarado e não aplicado / nenhum ataque acertou; ⚠ = nunca acertou, dano fora
    dos ±5%, nada desenhado, passiva sem modelo; ✔ o resto.
- **`KitProofOfLifeTest`**: as falhas de hoje (28) estão em `src/test/resources/arena/prova-de-vida-conhecidos.txt`; uma
  ✖ nova quebra o build; uma corrigida aparece no log ("tire da lista"). `-Dkit.proof.write=true` regrava a lista e a
  matriz. Determinística (conferido no Ornn).
- **Tela Admin › Fichas:** cada cartão (P, AA, 1, 2, 3, R, e os que faltam) mostra a linha "✔/⚠/✖ prova de vida: o
  motivo" (com conjurações, acertos e efeitos no título); o mosaico mostra "✖n" nos campeões com falha; o filtro
  **"falha na prova de vida"** lista só eles, os 🚩 primeiro. `GET /api/arena/kits/proof` (todas, guardadas depois da
  primeira vez; `?champion=` roda uma agora), só local.

## Parte 2, item 1 — causas gerais (30/11)

| matriz | ✔ | ⚠ | ✖ |
|---|---|---|---|
| primeira leitura (atribuição pela última conjuração, boneco de 1 milhão de Vida) | 426 | 362 | 70 |
| medição corrigida (efeito atribuído pela fonte; cura contada mesmo em aliado de Vida cheia; % da Vida do alvo fora da paridade) — **antes** | 467 | 355 | 36 |
| cura fora da forma `proprio` | 471 | 359 | 28 |
| desenho das habilidades `alvo` e `ataque` e anel do `proprio` — **depois** | 556 | 274 | 28 |

- **A `cura` da ficha só era lida na forma `proprio`.** Nas formas linha, alvo, zonas e canal ela nunca acontecia
  (Janna R, Kha'Zix 2, Master Yi 2, Nunu 1, Rakan 1, Rengar 2, Senna 1, Soraka 1): `Arena.castHeal` cura o campeão
  quando a habilidade sai (no canal, em tiques enquanto ele dura). **8 células ✖ resolvidas.** A cura em aliados
  (Janna R, Rakan 1, Senna 1, Soraka 1 curam aliados também) é o item 2.
- **Habilidades sem nada na reprodução:** as `alvo` (69) e os ataques fortalecidos (`ataque`, 29) não desenhavam nada
  no instante em que saem; as `proprio` só desenhavam se tivessem raio. Agora: um traço até o alvo, um anel no campeão
  ao armar o ataque, e um anel no campeão em todo efeito em si (`selfBuff`). **111 células ⚠ → ✔** (de 115 para 4:
  Fiora 2, Rengar 3, Thresh 1 e Gnar 2/3 ficam para os lotes).
- **Não é causa geral:** as 134 diferenças de dano contra o texto (quase todas acima: reconjurações somadas numa
  conjuração, zonas com várias partes, tiques que o texto conta por golpe; poucas abaixo) e as 135 passivas sem modelo
  (item 3). Ficam para os lotes por campeão.
- **As 28 ✖ que sobraram:** 17 habilidades que não existem (as 16 da varredura de 29/11 + Soraka 2), Urgot e Aurelion Sol
  sem ataque básico que acerte, Aurelion Sol 2 nunca conjura (`avanco`), Annie R e Zyra 1 sem dano (invocação),
  Jayce 3 (forma), Gragas R, Rell R, Yuumi R sem controle, Nunu 3 e R sem lentidão.
- **Golden:** as mudanças de luta (a cura fora do `proprio`) mudam os cenários com esses 8 campeões; os desenhos só mudam
  quadros (e o contador de ids de forma, quando há quadros).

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
| Kayle | 2: mostrar alcance em aliado | provavelmente resolvida pela 3a | `alvo: aliado`, `alcance: 900`: o anel da 3a; conferir |
| Kayle | R: mostrar alcance em aliado | aberta | a R é `zonas` sem `alcance` de conjuração: falta o campo (texto do jogo) para o anel aparecer |
| Teemo | 3: mostrar o alcance da camuflagem | aberta | `proprio` sem raio; falta o campo da área a desenhar |
| Shen | 2: mostrar a área de imunidade a ataques | aberta | `proprio` sem raio; lacunas `esquivar_ataques`, `posicao_da_espada` (o motor não esquiva ataques: causa geral, também a da Jax/Gwen) |
| Sion | 2: falta a segunda ativação | resolvida pela 3a | `reconjurar.versoes` com a detonação (raio 475); conferir e desmarcar |
| Sion | R: alcance infinito no WR | aberta | lacuna `avanco_dirigivel` (mesma causa da Kennen 3 e da Nunu 2: causa geral) |
| Pantheon | 1: duas formas, falta a segunda | aberta | só o arremesso (`retangulo` 600 × 120); falta a versão de toque curto como `reconjurar.versoes` ou carga |
| Pantheon | 3: o escudo só protege ~180° para onde mirou | aberta | lacuna `bloqueio_por_direcao` (motor) |
| Pantheon | R: não dá para ver o fim na prévia | aberta | prévia da tela (enquadramento), não ficha |
| Cho'Gath | 3: alcance estendido, 3 espinhos paralelos | aberta | `forma: ataque` sem a zona dos espinhos; falta `zonas` no ataque fortalecido |
| Kennen | 3: muda de direção durante | aberta | `avanco` reto; `avanco_dirigivel` (causa geral, ver Sion R) |
| Singed | 1: raio bem menor, do tamanho do campeão | aberta | `aura` raio 250; o usuário vê ~o raio do campeão (80). Medida do WR |
| Jarvan IV | R: mostrar o terreno gerado | aberta | lacuna `arena_de_terreno`: a parede em anel não existe no motor nem na tela |
| Warwick | R (marcada sem nota) | aberta | perguntar ao usuário o que viu |
| Maokai | R: várias raízes, ~7× mais grossa; enraíza a 90° de longe | aberta | largura atual de uma raiz só; lacuna `enraiza_pela_distancia` |
| Yasuo | 2: exibir a parede | aberta | lacuna `bloqueia_projeteis`: a parede de vento não existe no motor nem na tela |
| Akali | R: falta o recast | resolvida pela 3a | a R tem `reconjurar`; conferir e desmarcar |
| Sylas | 3: falta o recast | resolvida pela 3a | o 3 tem `reconjurar`; conferir e desmarcar |
| Ambessa | 1: falta o recast | resolvida pela 3a | `reconjurar.versoes` (Pancada Cortante, 600 × 120) |
| Ambessa | 2: falta o avanço antes de atingir o solo | aberta | sem `avanco` antes da área |
| Ambessa | 3: duas áreas com um avanço entre elas | aberta | uma área só; virar duas `zonas` com `avanco` (ou `versoes`) |
| Diana | 1: falta o arco que atinge no caminho | aberta | só o círculo de 185 no fim; falta a zona do arco |
| Fizz | 3: o dano é onde ele cai, escolhido na reconjuração | aberta | `avanco` 400 sem `reconjurar`; a área tem de seguir o ponto de queda |
| Vladimir | R: parece grande demais | aberta | medida do WR |
| Kassadin | 1: projétil mirado no WR, não teleguiado | aberta | hoje `alvo`; virar `linha` (largura e velocidade do WR) |
| Kassadin | R: a área é onde ele chega (centros coincidem) | aberta | `avanco` com a área deslocada; centrar a área no ponto de chegada |
| Graves | 1: ida e volta, automática, em T | aberta | `linha` reta; lacuna `ida_e_volta` (causa geral, também Ahri 1) e o T como `zonas` |
| Graves | R: cone que se abre no fim (ou antes, ao acertar) | aberta | `linha` só; falta a zona do cone |
| Skarner | 1: mostrar alcance ao lançar a pedra | provavelmente resolvida pela 3a | o 1 tem `reconjurar` (o arremesso); a 3a desenha as versões com alcance; conferir |
| Skarner | 3: muda de direção durante, atravessa paredes | aberta | `avanco_dirigivel` (causa geral) |
| Skarner | R: trapézio, base maior no campeão | aberta | `zonas` de hoje viram `poligono` |
| Aurora | R: raio da área e a borda que teleporta | aberta | lacuna `area_de_convergencia` |
| Viego | 3: alcance do projétil que estende a névoa | aberta | `proprio` sem `alcance`; lacuna `nevoa_no_terreno` |
| Jayce | campeão: falta o modo canhão | resolvida pela 3a | ficha com `formas` (Forma canhao); **vista na tela em 29/11**; desmarcar |
| Gnar | campeão: falta o Mega Gnar | resolvida pela 3a | ficha com `formas`; a Fúria (`furia_genetica`) ainda é lacuna |
| Ahri | R: alcance do projétil de dano | aberta | falta o raio dos projéteis da R; lacuna `reconjura_avanco` |
| Akshan | 3: raio máximo do balanço | aberta | lacuna `balanco_no_terreno` |
| Annie | 1: projétil mirado no WR, não teleguiado | aberta | igual ao Kassadin 1: `alvo` → `linha` |
| Annie | R: falta o recast | aberta | `invocacao` sem comando; lacuna `comando_do_tibbers` |
| Ashe | 3: raio da revelação ao reconjurar | aberta | falta a área de revelação |
| Ashe | R: alcance infinito, manobra de ~30° para cada lado | aberta | `linha` de 2500; **alcance global** (causa geral: Ashe, Ezreal, Jinx, Lux, Sion R) e a curva dirigível |
| Aurelion Sol | campeão: tamanho pelos acúmulos; R com a passiva ativa | aberta | lacuna `poeira_estelar`; a tela precisaria de um campo de acúmulos |
| Bardo | 3: alcance do projétil que abre o portal | aberta | lacuna `jornada_magica` |
| Brand | R: raio dos ricochetes | aberta | `alvo` só; lacuna `ricochete` (causa geral: Brand R, Lissandra 1, Miss Fortune 1, Nami 2) |
| Braum | 3: tamanho do escudo | aberta | `proprio` sem largura; lacuna `bloqueia_projeteis` (com a parede do Yasuo) |
| Evelynn | R: forma de coração, pega um pouco atrás | aberta | `cone` 180° × 500; virar `poligono` |
| Ezreal | R: alcance infinito | aberta | `linha` de 3000; alcance global |
| Galio | 3: recua um pouco antes de avançar | aberta | detalhe; `avanco` sem o recuo |
| Heimerdinger | R: como ficam as habilidades melhoradas | aberta | lacuna `melhoria` (os D) |
| Hwei | campeão: três conjuntos de básicas; R: raio da explosão | aberta | os D; o raio da explosão falta na R |
| Janna | 3: alcance | provavelmente resolvida pela 3a | `alvo: aliado`, `alcance: 800`: o anel da 3a; conferir |
| Jinx | R: alcance infinito | aberta | `linha` de 3500; alcance global |
| Kalista | 2: alcance da sentinela; P: tamanho do salto; R: alcance de puxar e de arremessar | aberta | lacunas `juramento`, `aprumo_marcial`; a R não tem o aliado |
| Karma | 3: alcance | aberta | `proprio` sem `alcance` (escudo em aliado no próprio: Parte 2, item 2) |
| Kayn | 1: área pequena no avanço e giro circular no fim | aberta | `avanco` 350 sem a zona do fim |
| Kayn | 3: muda de direção, atravessa paredes e a borda do mapa | aberta | `avanco_dirigivel` + `atravessa_terreno` |
| Kha'Zix | campeão: habilidades evoluídas | aberta | lacuna `evolucoes` (versões por evolução, como `formas`) |
| Kindred | 1: avanço e área no fim | aberta | `avanco` 300 sem a área |
| Kindred | 2: área mirável à frente, com ela dentro | aberta | `campo` sem `alcance` |
| Lee Sin | 2: avanço para onde quiser no WR | aberta | `proprio` sem `alcance`; lacuna `segunda_conjuracao` |
| Lissandra | 1: alcance do ricochete; R: lentidão em volta do alvo | aberta | `ricochete` e a área da R |
| Lucian | 1: alcance de conjuração menor que o total | aberta | `linha` 900; falta o alcance do alvo |
| Lulu | 3 e R: alcance em aliado | aberta | `proprio` sem `alcance` (Parte 2, item 2) |
| Lux | R: alcance infinito | aberta | `linha` de 3400; alcance global |
| Milio | 2, 3 e R: alcance | aberta | as três `proprio` sem `alcance` (Parte 2, item 2) |
| Miss Fortune | 1: alcance do ricochete | aberta | `ricochete` |
| Morgana | 3: alcance | aberta | `proprio` sem `alcance` (escudo em aliado; Parte 2, item 2) |
| Nami | 2: alcance do ricochete | aberta | `alvo` 725; `ricochete` |
| Nidalee | 3: alcance | aberta | `proprio` sem `alcance` (cura em aliado; Parte 2, item 2); forma puma é dos D |
| Nilah | 2: alcance que também afeta um aliado | aberta | `proprio` sem `alcance` (Parte 2, item 2) |
| Norra | campeão: exclusiva do WR, revisar tudo; R mirável, abre espaço como a da Aurora, grossura de cada raio | aberta | ficha D; revisão inteira com o texto do WR |
| Nunu e Willump | 2: muda de direção, curva lenta; 3: alcance para enraizar no fim | aberta | `linha` 1500 → `avanco_dirigivel`; o 3 `canal` sem o raio do enraizamento |
| Orianna | 3: alcance | aberta | `proprio` sem `alcance` (escudo em aliado; Parte 2, item 2) |
| Pyke | 2: alcance da invisibilidade; R: área em X | aberta | `proprio` sem raio; a R (`zonas`) vira dois retângulos cruzados |
| Rakan | 2: avanço e área de arremesso centrada onde ele para | aberta | `avanco` 650; centrar a área no ponto de chegada (igual à Kassadin R) |
| Rammus | 1: muda de direção, curva lenta no início | aberta | `avanco_dirigivel` |
| Rell | 2: alcance do avanço e da aterrissagem montada; desloca o alvo ao trocar | aberta | `zonas` sem `alcance`; formas (os D) |
| Ryze | R: tem alcance no WR; mostrar a área de teleporte | aberta | a ficha não tem a R |
| Samira | 1: vira cone de 180° com inimigo perto | aberta | `linha` 950 só; falta a versão de perto (`versoes` por distância) |
| Gwen | 2: tamanho da área de imunidade; dá para entrar nela? | aberta | ficha no formato do lote 1 (A/B); a névoa não é área no motor |
| Senna | 3: raio da camuflagem | aberta | `proprio` sem raio |
| Seraphine | 2: alcance | aberta | `proprio` sem `alcance` (escudo e cura em aliados; Parte 2, item 2) |
| Shyvana | campeão: a do WR difere da reformulada do PC; 3 (dragão): círculo de fogo onde para, para no 1º alvo | aberta | sem `formas`; os D, seguir o texto do WR |
| Sivir | 2: alcance | aberta | `proprio` sem `alcance` |
| Smolder | 3: muda de direção, atravessa paredes e a borda | aberta | `avanco_dirigivel` + `atravessa_terreno` |
| Sona | 2 e 3: alcance; R: círculo de atordoamento lento que para onde foi mirado | aberta | 2 e 3 `proprio` sem `alcance` (auras em aliados); a R hoje é `linha` 1000 e vira projétil que para no ponto |
| Soraka | 2: alcance de conjuração | aberta | a ficha não tem o 2 (cura em aliado; Parte 2, item 2) |
| Syndra | 3: alcance máximo do empurrão de uma esfera | aberta | `cone` 700; falta a linha da esfera empurrada |
| Taliyah | 3: pedras formam área quadrada e mirável | aberta | `cone` 800; virar `zonas` retangular mirável |
| Talon | 3: alcance para achar o terreno e saltar | aberta | a ficha não tem o 3 (salto de parede) |
| Thresh | 2: alcance da lanterna; 3: puxa ou empurra; R: partições, não um anel | aberta | 2 `proprio` sem `alcance`; 3 sem a escolha de direção; R `zonas` em anel → 5 paredes separadas |
| Tristana | 2: dano na área onde cai; R: distância do empurrão | aberta | `avanco` sem a área no fim; a R sem a distância desenhada |
| Twisted Fate | R: tem alcance no WR | aberta | a ficha não tem a R |
| Twitch | R: novo alcance e dano | aberta | `proprio` sem o alcance novo nem a linha atravessante |
| Varus | R: raio de repasse do controle | aberta | `linha` 1200 sem o raio de espalhar |
| Veigar | 3: parede muito grossa | aberta | `zonas` 700; medida do WR |
| Vel'Koz | 1: projéteis que saem no fim, um para cada lado | aberta | `linha` 1100 sem a divisão (`reconjurar`/`versoes`) |
| Vex | 1: duas áreas, grossa e lenta até a metade, depois fina e rápida | aberta | `linha` 1200 → duas `zonas` em sequência |
| Vi | 1: avanço maior do que parece | aberta | `avanco` 600; medida do WR |
| Viktor | 3: raio estendível do ponto de início, como a R do Rumble | aberta | `linha` 1000 sem a origem escolhida |
| Xin Zhao | 2: começa em cone de 180° e termina pontudo | aberta | `cone` 900 → `poligono` |
| Yuumi | 1: muda de direção; R: mais curta e grossa | aberta | `avanco_dirigivel` (projétil); a R é medida do WR |
| Ziggs | 2: distância do pulo no próprio pé; R: fim da conjuração e raio | aberta | 2 sem o deslocamento próprio; R `zonas` 5000: prévia não enquadra |
| Zilean | 2 e R: alcance; 3: o campo centrado no Zilean | aberta | 2 e R `proprio` sem `alcance` (em aliado; Parte 2, item 2); 3 `campo` com alcance 700 deveria nascer nele |
| Zoe | 3: alcance para achar o terreno; R: alcance do teleporte | aberta | a ficha não tem a R; o 3 sem a parede |
| Zyra | 1: área girada 90° (mais larga que comprida); 2: alcance | aberta | erro de orientação da zona do 1; 2 sem `alcance` |
| Poppy | 2: raio da presença que para avanços; atordoa ~0,2 s depois | aberta | `proprio` sem raio nem efeito de interromper avanços: mecânica nova (o atraso de 0,2 s importa contra a cabeçada do Ornn na parede) |

## Os 40 sem marca (passada automática, 29/11, 12:55)

Lidos da ficha, sem comparar com o jogo: qualidade, habilidades que **não existem** na ficha, se já tem reconjuração ou
formas, e as lacunas declaradas. Ainda não foram revisados um a um; entram na fila depois dos assinalados (os D e C
primeiro, pela ordem do prompt).

| campeão | qualidade | falta na ficha | reconjura | formas | lacunas |
|---|---|---|---|---|---|
| Darius | A | — |  |  |  |
| Rumble | A | — |  |  |  |
| Vayne | A | — |  |  |  |
| Garen | B | — |  |  | bonus_alvo_mais_proximo, regeneracao_fora_de_combate |
| Jax | C | — |  |  | esquivar_ataques, buff_por_alvos_atingidos |
| Riven | C | — | sim |  | dano_vida_perdida_alvo |
| Nasus | C | — |  |  |  |
| Dr. Mundo | C | — | sim |  | resiste_primeiro_controle, escala_vida_perdida_propria, cura_pelo_dano_sofrido, minimo_de_dano |
| Volibear | C | — |  |  | frenesi_na_reconjuracao, buff_proprio_no_avanco |
| Urgot | C | — | sim |  | canhoes_das_pernas, alvo_mais_proximo, execucao_reconjurada |
| Olaf | C | — |  |  | escala_vida_perdida_propria, pegar_o_machado, dano_em_si_mesmo, prolonga_com_ataques |
| Tryndamere | C | — |  |  | furia_em_critico, escala_vida_perdida_propria, reduz_dano_de_ataque |
| Wukong | C | — | sim |  | clone_imita_habilidades, invisivel_no_avanco |
| Nautilus | C | — |  |  | enraiza_no_ataque, ataque_com_area, puxao_mutuo |
| Gragas | C | — |  |  | cura_ao_conjurar, ataque_com_area, carga_pelo_tempo_no_chao |
| Amumu | C | — |  |  | maldicao_verdadeira, puxar_a_si_mesmo, reducao_fixa_de_dano |
| Yone | C | — | sim |  | critico_dobrado, forma_espiritual, teleporte_atras_do_alvo, recarga_pela_velocidade_de_ataque |
| Zed | D | — |  |  | sombras, marca_que_guarda_dano, golpe_por_alvo_com_recarga, energia |
| Ekko | C | — |  |  | terceiro_golpe, entrar_na_esfera, dano_ao_voltar, ida_e_volta |
| Alistar | C | — |  |  | combo_w_q, cura_da_passiva, atordoamento_no_ataque |
| Blitzcrank | C | — |  |  | escudo_da_passiva, marca_do_campo_estatico |
| Caitlyn | C | — |  |  | bem_na_mira, armadilhas_em_cargas, recuo_da_rede |
| Corki | C | — |  |  | ataques_mistos, cargas_dos_misseis, rastro_da_valquiria |
| Draven | C | — |  |  | pegar_o_machado, adoracao, execucao_da_reta |
| Fiddlesticks | C | — |  |  | efigies, temor_furtivo, canal_interrompido_pela_distancia |
| Hecarim | C | — |  |  | furia_acumulada, avanco_do_ataque_devastador, cura_do_espirito |
| Jhin | C | — |  |  | quatro_balas, quarto_tiro_critico, ricochete, enraiza_so_marcado |
| Kai'Sa | C | — |  |  | plasma, arma_viva, invisivel_na_sobrecarga |
| Katarina | D | — |  |  | adagas_no_chao, voracidade, shunpo_ate_adaga |
| Kog'Maw | C | — |  |  | icathiano_surpresa, dano_pela_vida_perdida, custo_crescente |
| Leona | C | — |  |  | luz_do_sol, eclipse_prolongado |
| Lillia | C | — |  |  | po_dos_sonhos, velocidade_acumulada, semente_que_rola |
| Master Yi | C | — |  |  | golpe_duplo, alpha_reduzido_por_ataques, highlander_no_abate |
| Mel | C | — |  |  | deslumbrar, reflete_projeteis, execucao_do_eclipse |
| Nocturne | C | — |  |  | lamina_da_umbra, rastro_do_crepusculo, bloqueia_habilidade, paranoia |
| Rengar | C | — |  |  | ferocidade, salto_da_moita, furor_da_cacada |
| Swain | C | — |  |  | revoada_profana, puxao_da_reconjuracao, cura_por_inimigo |
| Xayah | C | — |  |  | plumas, enraizar_com_tres_plumas, ataques_que_deixam_plumas |
| Yunara | D | R |  |  | estado_de_transcendencia, liberacao, critico_magico |
| Zeri | C | — |  |  | ataques_carregados, laser_na_parede, sobrecarga |

## Lotes

| lote | data | campeões | qualidade nova | tempo |
|---|---|---|---|---|
| — | — | nenhum ainda | — | — |

## O que falta, na ordem

1. ~~Parte 1 — prova de vida~~ (✅ 30/11) e ~~Parte 2, item 1 — causas gerais~~ (✅ 30/11).
2. Parte 2, item 2 — efeitos em aliado de verdade (`proprio` sem `alcance` em aliados; a cura em aliados de Janna R,
   Rakan 1, Senna 1, Soraka 1); conferir no 2 × 2 da prova de vida.
3. Parte 2, itens 3 a 7 — passivas genéricas (135 ⚠), reconjurações e cargas (boa parte dos 134 ⚠ de dano), controles
   condicionais, os D, geometria `EST` → wiki. Lotes de ~10 campeões, um commit cada, na ordem da matriz (🚩 primeiro),
   tirando cada correção da lista de conhecidos.
4. Parte 3 — qualidade B/C/D, IA de classe usando o que foi corrigido, lista "refazer campanha".
