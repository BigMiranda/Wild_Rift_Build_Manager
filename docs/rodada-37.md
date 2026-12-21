# Rodada 37 — A caixa no GitHub Pages, com o visual da forja

Prompt: `docs/prompts/prompt-rodada-37-caixa-no-github-pages.md`. Feita em 21/12/2026, no branch `rodadas-domingo`
(worktree `wrbm-rodadas`), depois da Rodada 36.

**Mudança do usuário (21/12):** "Pode fazer a fase 37 para substituir o conteúdo do projeto
`BigMiranda/Wild_Rift_Build_Manager_Public`; ele já está configurado com GitHub Pages." Então a Parte 3 mudou:

- a caixa não vai para o Pages deste repositório, por um fluxo do Actions;
- ela troca o conteúdo do repositório público, que já publicava o site estático pela raiz do `main`;
- e foi publicada já, sem a semana de uso local que o prompt previa. A semana virou pendência do usuário: usar o site
  publicado e dizer o que falta.

Endereço: https://bigmiranda.github.io/Wild_Rift_Build_Manager_Public/

## Parte 1 — As telas da caixa ✅

O código fica em `frontend/src/caixa/`, com página e build próprios:

- a página é `frontend/caixa/index.html` + `main.jsx`;
- o modo do Vite é `caixa` (`npm run dev:caixa` na porta 5178, `npm run build:caixa` gera `frontend/dist-caixa/`);
- a base é `./` e as rotas vão por hash (`rotas.js`), então o site funciona em qualquer pasta do Pages.

Não é o app local com partes escondidas. O que ela pode importar do resto do `src/` é uma lista num teste:
`guideTree.js`, `guideShape.js`, `abilityMath.js`, `skills.js` e o tema.

Cada tela termina numa frase de conclusão (a trava da tampa).

| tela | o que tem | a frase |
|---|---|---|
| **Campeões** | retratos, busca e as 5 rotas em fichas (nada de caixa de seleção) | — (é a entrada) |
| **Guia** | os cartões das saídas (a origem: "vista em N builds de partidas reais, quase todas do autor", ou "a build do arquétipo"), as estrelas da IA e do autor, a árvore só de leitura, "Ler uma partida" (os retratos dos dois times acendem o caminho) e o trilho do campeão | "2 builds: Letalidade, Lutador. O caminho aceso termina em Letalidade." |
| **Build** | a bancada: um cabeçalho fixo (itens, minuto, inimigo), depois 1 em resumo, 2 status, 3 habilidades no nível do minuto, 4 itens, 5 ordem. Os cinco cartões de inimigo: nenhum, o tanque, o lutador, o atirador e o mago típicos, e "Meu" (um campeão escolhido pelo visitante) | "Contra o atirador típico (Kai'Sa) aos 15 min: você aguenta 10.140 do dano dele e ele aguenta 3.562 do seu; você aguenta 2,8× o que ele aguenta." |
| **Comparar** | duas builds de quaisquer campeões, o minuto, os itens que só uma tem e só os status que mudam (o maior em metal) | "Aos 15 min, uma contra a outra: Ornn (Tanque) aguenta 6.378 do dano de Darius e Darius (Lutador) aguenta 7.990 do de Ornn; a segunda aguenta 1,3×." |
| **Arena** | a saída contra o cartão (tanque, lutador, atirador, mago), o nível dos jogadores (fácil, médio, difícil), 8 lutas de 30 s no aparelho, com progresso e "Parar" | "Ganha todas as 8 lutas contra o atirador típico (Kai'Sa) aos 15 min: termina com 60% da vida, e ele com 0%; cada luta dura 11 s em média." |
| **Minhas** | as cópias de guia do visitante (localStorage), editar (trocar, mover, pôr e tirar item, o ouro de cada passo), exportar e importar em JSON | — |
| **Sobre** | de onde vêm os dados (partidas de elo alto das contas do autor e de contas autorizadas, só contagens, sem nomes), o patch, o que é contado, calculado e simulado, "não é afiliado à Riot Games" | — |

Decisões:

- **As guias publicadas são as do trilho.** O banco não tem nenhuma guia (`build_guide` vazia; a campanha de guias da
  Rodada 34 não passou da prova). Cada campeão ganha uma guia montada dos troncos do trilho (Rodada 33): uma saída por
  arquétipo que passa na trava, e uma pergunta "Que build fazer?" quando há mais de uma. Os ramos de guia por IA entram
  quando a campanha passar.
- **A nota da IA fica vazia** ("sem nota ainda"). As estrelas da Rodada 34 vêm das medidas das saídas nos casos reais,
  e elas não existem para os troncos. O componente já mostra 0,0 a 5,0 com uma casa quando houver.
- **"Ler uma partida"** marca os 10 retratos e a árvore segue as condições que sabe responder (`guideShape.holds`). A
  pergunta "Que build fazer?" é do visitante: ele escolhe o caminho.
- **A bancada no app local** (o prompt pedia a mesma tela como uma visão de Build) **não foi feita**. Fica para uma
  rodada à parte, porque o app tem a sua própria Build, mais rica, e juntar as duas pede decisões de lugar.
- **Celular primeiro:** a maior lista de escolha tem 7 fichas (as abas da loja). Campeão, item e inimigo se escolhem
  por imagem.

## Parte 2 — Os dados ✅

`tools/exportar_caixa.py` lê o app completo rodando sobre uma **cópia** do banco (porta 8097, nunca a `:8080`). Duas
rotas novas, só locais (`api/CaixaController`, perfil `!publico`):

- `GET /api/caixa/sementes`: o catálogo de combate e o mapa, mais os níveis dos jogadores, como o núcleo os lê;
- `POST /api/caixa/entradas`: um cenário vira as entradas da luta (`Arena.Input`), já com o cérebro automático
  resolvido. É assim que a última IA aceita de cada campeão vai para o site, dentro da entrada da luta.

O que sai, em `frontend/public-caixa/`:

| arquivo | o quê |
|---|---|
| `dados/indice.json` | o patch, os arquétipos, cada campeão (retrato, classe, subclasse, rotas, tipo de dano, as saídas e a origem), os 4 cartões de inimigo |
| `dados/catalogo.json` | os itens (custo, abas, seção, componentes, status, passivas) e as runas e feitiços |
| `dados/sementes.json` | o que o motor da Arena precisa (catálogo de combate, mapa, níveis) |
| `dados/campeoes/<COD>.json` | um por campeão, lido quando ele abre: a ficha (status, habilidades com os números por nível e posto), o trilho, a guia e as saídas (itens, núcleo, runas e feitiços, a linha do tempo, a entrada da Arena) |
| `img/` | retratos (WebP de 96 px), itens, runas e feitiços |

- **As saídas** são os troncos do trilho que passam na trava (222 de 227). A origem fica escrita: "reais" (o campeão
  tem builds próprias), "subclasse" ou "classe" (a build do arquétipo).
- **Runas e feitiços contados:** a página de runas e os feitiços mais usados pelo campeão nas partidas confirmadas
  (sem partidas, os dos campeões da mesma subclasse). O tronco do trilho guarda as runas da primeira build salva do
  campeão, que pode ser privada; essas não saem.
- **Os 4 cartões de inimigo** são o campeão de origem "reais" mais jogado de cada classe que tem tronco: Ornn, Lee
  Sin, Kai'Sa e Lux.
- **Estável:** JSON com chaves ordenadas e números com 2 casas; um arquivo só é reescrito quando os bytes mudam, e o
  que não foi gerado é apagado. Rodar duas vezes seguidas: 588 arquivos, **0 escritos**.
- **Sem guia:** Dr. Mundo e Irelia (o trilho deles não tem tronco que passe). Norra não tem retrato no catálogo.

**Privacidade** (`tools/test_exportar_caixa.py`). Sobre a exportação de verdade, ele procura todo nome privado do
banco: as contas, as pastas e as datas das partidas, os textos das anotações, as pastas e builds privadas, as guias não
públicas e os links da configuração do coletor. São 324 nomes; os que são nomes do catálogo (um item, uma runa, um
campeão) saem da busca, como no `PublicScrubber`. **Nenhum achado.** Ele também recusa as chaves `conta`,
`partida_id`, `data_hora`, `jogador`, `mine` e `anotacao` em qualquer arquivo.

## Parte 3 — Publicar ✅ (no repositório público)

- `tools/publicar_caixa.py --repo <clone>`: apaga tudo menos `.git/`, `.nojekyll` e `.github/workflows/`, copia o
  `dist-caixa` (sem os casos de teste do motor) e o modelo `tools/caixa-repo/` (README novo e o formulário "Enviar uma
  guia", no lugar do "Enviar uma build", que mandava para a tela "Montar" do site antigo).
- O passo a passo, com o que apagar depois: `docs/caixa-publicar.md`.
- O site estático (`frontend/src/site/`, `tools/site-repo/`, `tools/publicar_site.py`) **continua no código** até você
  confirmar a troca.

## Parte 4 — O visual da forja ✅

`frontend/src/tema/forja.css` é um arquivo só, lido pela caixa e pelo app local:

- carvão `#1A1412`, ferro `#2E2420`, borda `#4A3A32`, cinzas `#EDE4DA` / `#B8A99A`;
- brasa `#E8742A` para ações, seleção e o caminho aceso;
- metal fundido `#F2B23E` para as estrelas e o que é melhor;
- alerta: `#F0705F`, em vez de `#D9483B`, que no carvão dá 4,3:1 e não passa no AA para texto (4,5).

Os tipos de dano são físico `#F08A4B` e mágico `#9C8CFF`, distintos e AA no ferro. O brilho de brasa aparece no foco
(`--forja-brilho`). A textura de metal batido vai só no cabeçalho, e a bigorna é a marca da caixa. Com "reduzir
movimento", nenhuma transição.

No app local, `styles.css` mapeia as variáveis dele (`--bg`, `--surface`, `--gold`, `--accent`...) para as da forja,
sem mudar o layout:

- os azuis-marinho escritos à mão viraram tons quentes de mesma luminosidade (26 cores);
- a tela de guias (`guides.css`) lê as mesmas variáveis;
- ficaram como estavam: o azul do time azul e a réplica da tela de fim de partida do jogo (`gm-*`), de propósito, e as
  cores das séries dos gráficos.

Antes × depois (`docs/rodada-37/antes/`, `docs/rodada-37/depois/`):

| tela | antes | depois |
|---|---|---|
| Builds | ![](rodada-37/antes/builds.png) | ![](rodada-37/depois/builds.png) |
| Build › Loja | ![](rodada-37/antes/loja.png) | ![](rodada-37/depois/loja.png) |
| Build › Gráfico | ![](rodada-37/antes/grafico.png) | ![](rodada-37/depois/grafico.png) |
| Build › Guias | ![](rodada-37/antes/guias.png) | ![](rodada-37/depois/guias.png) |
| Simulações › Arena | ![](rodada-37/antes/arena.png) | ![](rodada-37/depois/arena.png) |

## Parte 5 — Fechamento ✅

Testes:

- `frontend/test/caixa.test.mjs` (`npm test`): rotas, a bancada, as guias do visitante, as palavras, **a lista do que a
  caixa importa**, **o contraste AA** de cada par marcado `par:` no tema (e físico × mágico distantes), **o orçamento**
  sobre o `dist-caixa`;
- `tools/test_exportar_caixa.py`: **a estabilidade** (mesmo valor, mesmos bytes; só reescreve o que mudou e apaga o que
  saiu), a guia montada dos troncos, a página de runas e **a privacidade** sobre a exportação de verdade;
- o backend inteiro e `npm run build` limpos.

**Os tamanhos** (patch 7.3h, 144 campeões, 222 saídas):

| parte | tamanho |
|---|---|
| o site inteiro (`dist-caixa`, 641 arquivos) | 15,8 MB (orçamento: 300 MB) |
| `dados/` (índice 169 KB, catálogo 136 KB, sementes 20 KB, 144 campeões de 30 a 114 KB) | 8,5 MB |
| `img/` (retratos em WebP de 96 px: 652 KB; itens, runas e feitiços) | 6,6 MB |
| `motor/` (o núcleo em WebAssembly, 684 KB, e o runtime) | 1,4 MB (o publicado fica sem os casos de teste) |
| a página (`assets/`: JavaScript 211 KB, 70 KB comprimido; CSS 18 KB; o Worker 5 KB) | 240 KB |
| o maior arquivo | 0,68 MB (orçamento: 50 MB) |
| abrir a entrada e o campeão mais pesado, com todos os retratos e os ícones dos itens dele | 1,32 MB (orçamento: 5 MB) |

Os retratos começaram como PNG de 128 px (4,2 MB, e a entrada dava 4,98 MB, rente ao orçamento); a exportação os
converte para WebP de 96 px com o Pillow.

**A Arena no navegador:** 8 lutas de 30 s em ~1,2 s no desktop (o site compilado, o Worker com o WebAssembly).

Prints da caixa (`tools/prints_tela.py` no desktop; `tools/prints_celular.mjs` emula 375 px pelo protocolo de
depuração do Edge, porque a janela sem tela não desce abaixo de ~500 px):

| | desktop | celular (375 px) |
|---|---|---|
| Campeões | ![](rodada-37/caixa-desktop/campeoes.png) | ![](rodada-37/caixa-celular/campeoes.png) |
| Guia (Lee Sin) | ![](rodada-37/caixa-desktop/guia.png) | ![](rodada-37/caixa-celular/guia.png) |
| Build (Ornn × atirador) | ![](rodada-37/caixa-desktop/build.png) | ![](rodada-37/caixa-celular/build.png) |
| Comparar (Ornn × Darius) | ![](rodada-37/caixa-desktop/comparar.png) | ![](rodada-37/caixa-celular/comparar.png) |
| Sobre / Arena | ![](rodada-37/caixa-desktop/sobre.png) | ![](rodada-37/caixa-celular/arena.png) |

## O que ficou de fora

- a bancada como uma visão da Build no app local;
- as notas da IA nas saídas (faltam as medidas das saídas nos casos reais, Rodada 34);
- os ramos de guia por perfil e por adversário (a campanha de guias não passou da prova);
- "Comparar" de uma cópia editada do visitante: as cópias guardam a árvore, não a linha do tempo, que vem do app;
- os agregados das partidas além das contagens por campeão (Rodada 32) e os grupos (`guia_grupo` está vazia);
- o desenho da luta na Arena: a caixa mostra o resultado de cada luta, não o replay;
- o tempo da Arena no celular (pendência do usuário desde a Rodada 36).
