# Rodada 21.d — Revisão das fichas: prova de vida de cada habilidade, correções e passivas

> Prompt para o Claude Code, no branch `main`. Leia o `CLAUDE.md`, o `docs/rodada-18.md` (as fichas, a tela
> Admin › Fichas, as marcas 🚩 e a revisão agendada) e o cabeçalho de `kits_7_3f.yml` (o formato da ficha).
>
> **Execute em sequência, sem parar.** Commit por lote (sem push), testes limpos; registre em
> `docs/fichas/revisao.md`.
>
> **Pode parar e retomar:** a lista do que já foi revisado fica no doc. Se o tempo acabar, retome dali.

## O que o usuário viu
Vários campeões **não estão modelados de verdade**: têm o desenho na ficha (Admin › Fichas), mas **nada acontece na
Arena**.

**O que a revisão achou:**
- As 87 fichas da Rodada 18, parte 2, foram feitas em ~1 h, com a geometria quase toda `EST` e as simplificações que o
  doc lista:
  - passivas de fora;
  - efeitos em aliados aplicados no próprio campeão;
  - reconjurações e cargas viraram uma conjuração média;
  - controles condicionais valendo sempre.
- **Nenhuma das 143 fichas tem a passiva modelada.**
- **O único teste** é o duelo de 30 s contra o Ornn (`FichasBaraoTest`), que só confere que **algo** acontece no duelo
  inteiro, não habilidade por habilidade.
- **A revisão agendada para 22/11** (`revisao-fichas-arena-domingo`, citada na parte 2d) **não deixou commit**:
  nada depois de 21/11 no `main`. Confira se rodou (logs, `backend/data/revisao-fichas.json`, branches locais) e
  registre. Se houver trabalho dela não enviado, recupere antes de começar.

## Parte 1 — Prova de vida automática (antes de corrigir)
Um teste e uma tela que conferem **cada parte do kit de cada campeão**: ataque básico, passiva, 1, 2, 3 e R.
- **Os cenários:**
  - o boneco parado da prévia (Rodada 18, parte 2c);
  - um boneco que anda de lado (para as linhas e os avanços);
  - um 2x2 com um aliado (para escudos, curas e fortalecimentos em aliado).
- **O que conferir em cada parte:**
  - **conjurou?** Quantas vezes a IA usou, ou a prévia forçou. "Nunca conjurou" = a IA não sabe usar, ou a forma não
    é reconhecida;
  - **acertou?**
  - **dano** no rank máximo contra o boneco = o do texto do jogo (±5%), pela linha do `AbilityTextParity`;
  - **efeitos declarados aplicados:** cada controle com a duração, lentidão, escudo, cura, fortalecimento,
    invisibilidade, invocação. **Declarado e não aplicado = erro**;
  - **aparece na reprodução:** a forma é desenhada no instante em que sai. Fortalecimentos no próprio campeão
    (`proprio`, aura, escudo, velocidade) também precisam de um sinal visível: um anel, um ícone sobre o campeão, a
    barra de escudo. Hoje, provavelmente, é aqui que "nada aparece".
- **Saída:**
  - uma matriz 143 × 6 com ✔ / ⚠ / ✖ e o motivo, em `docs/fichas/revisao.md`;
  - na tela Admin › Fichas, a mesma marca em cada cartão e um filtro "falha na prova de vida".
- **As marcas 🚩 do usuário** (`backend/data/revisao-fichas.json`) entram na matriz e passam à frente na fila.
- **Vira teste fixo:** `KitProofOfLifeTest`, parametrizado pelos 143. Ele pode começar marcando como "conhecido"
  o que já falha hoje, com a lista no doc, para não quebrar o build. Cada correção tira o item da lista. Uma falha nova
  quebra o teste.

## Parte 2 — Corrigir na ordem do que mais rende
1. **Causas gerais primeiro.** Se muitas falhas têm a mesma causa (uma forma que a Arena ignora, um campo que o motor
   não lê, a IA que nunca usa fortalecimentos em si), corrija no motor uma vez. Registre quantas células cada correção
   resolveu.
2. **Efeitos em aliado de verdade.** O formato já tem alvo aliado (escudo, cura). Mova para o aliado o que as fichas
   deixaram no próprio campeão (`cura_em_aliados` e afins). A IA de classe precisa saber usar: confira no 2x2.
3. **Passivas como mecânica genérica** (campos de ficha, nunca por nome), as mais comuns primeiro. Conte pelos textos
   de `campeoes_7_3f.yml`:
   - o 3º golpe no mesmo alvo (Gnar, Ekko, Diana, Kennen, Vayne...);
   - acúmulos ao acertar;
   - escudo ou cura depois de habilidade;
   - dano extra no próximo ataque;
   - fora de combate;
   - % da Vida perdida;
   - as `lacunas` mais frequentes da tabela abaixo.
   - **Meta:** a maioria das passivas com efeito de luta modelada; o resto com `nota` do porquê.
4. **Reconjurações e cargas de verdade** (`reconjurar.versoes`, que o motor já tem), no lugar da "conjuração média":
   Ahri R, Akshan, Kindred, Varus, Twitch, Kog'Maw e os outros que a matriz apontar.
5. **Controles condicionais com a condição** (o atordoamento do Brand com Labareda, o Florescer do Jhin, a Bomba do
   Zilean), em vez de valer sempre.
6. **Os D** (Sylas, Zed, Viego, Jayce, Gnar, Heimerdinger, Hwei, Katarina, Kayn, Nidalee, Norra, Orianna, Shyvana,
   Yunara, Yuumi): mecânica genérica quando servir a 2+ campeões (formas, torres/invocações fixas, objeto que fica no
   mapa como a Esfera e as Adagas). O resto, aproximação melhor documentada.
7. **Geometria `EST` → wiki:** rode `tools/fichas/gerar_rascunhos.py` (já no repositório) para os campeões em revisão.
   Troque os `EST` pela geometria da wiki (fonte PC/WR, qualidade C), como no lote 1.

**As lacunas mais frequentes hoje** (contagem das fichas):

| lacuna | fichas |
|---|---|
| ataque_com_area | 5 |
| escala_vida_perdida_propria | 3 |
| energia | 3 |
| ricochete | 3 |
| cura_em_aliados | 3 |
| esquivar_ataques, pegar_o_machado, golpe_por_alvo_com_recarga, puxar_a_si_mesmo, critico_dobrado, bloqueia_projeteis, recarga_pela_velocidade_de_ataque, salto_para_tras, ida_e_volta, alcance_por_forma, cura_da_passiva, fluxo, bloqueia_habilidade | 2 cada |

**Ordem dos campeões:**
1. os assinalados 🚩;
2. os que falham na prova de vida;
3. os com presença na meta, por rota (os 20 mais jogados de cada rota primeiro);
4. o resto em ordem alfabética.

Cada lote de ~10 campeões é um commit, com a matriz atualizada.

## Parte 3 — Qualidade e IA
- **Qualidade:**
  - sobe para B quando a geometria vier da wiki do WR e a prova de vida passar inteira;
  - fica C com a geometria do PC;
  - fica D se depender de aproximação que muda a luta.
- **Depois de cada lote:** a IA de classe usa as habilidades corrigidas? A prova de vida "conjurou?" responde.
  - Se uma habilidade nova (escudo em aliado, reconjuração) nunca é usada, registre para o treino em liga da Rodada 21
    (a IA do campeão aprende) e, até lá, uma regra do Tático parametrizada pelo campo, nunca pelo nome.
- **Campanhas afetadas:** cada campeão revisado entra na lista "refazer campanha", que a ferramenta de Impacto do patch
  também mostra.

## Relatório
`docs/fichas/revisao.md` com:
- a matriz antes e depois;
- as causas gerais corrigidas e quantas células cada uma resolveu;
- as passivas modeladas;
- os campeões revisados por lote, com a qualidade nova;
- o que falta, na ordem;
- o tempo gasto por lote, para estimar o resto.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão por nome no código: tudo é campo de ficha.
- O golden das 6 fichas A só muda se a regra geral mudar, com a diferença explicada.
- Builds, cenários e IAs salvos continuam abrindo.
