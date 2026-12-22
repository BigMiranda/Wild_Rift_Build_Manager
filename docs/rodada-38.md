# Rodada 38 — o guia começa com decisões, e a caixa com as telas do app

Plano (21/12/2026). Duas partes, a primeira pequena e a segunda grande. Nada foi feito ainda.

## Parte 1 — o guia ramifica antes da primeira compra

### Por que hoje é rígido

- **"Antes da partida" fica fora da árvore.** É uma lista simples (`pre_partida`): uma condição por linha, e vale a
  primeira linha que servir. Por isso não dá para pôr uma condição depois da outra, nem ramificar.
- **As runas dessa lista só vêm da build aberta.** Para ter outra página de runas, é preciso mudar a build, voltar e
  "usar as da build aberta". Não existe escolha de runas nem de feitiços ali.
- **Dentro da árvore, "Trocar as runas" também usa só a página da build aberta.** E não existe um passo de feitiços.
- **A tela empurra para começar por um item.** O texto de ajuda diz "Comece pela primeira compra", e o "+" do topo se
  chama "Primeira compra". O modelo já aceita uma condição como primeiro passo e uma condição dentro de outra, mas a tela
  não deixa isso claro.

### O que muda

1. **"Antes da partida" passa a ser o começo da árvore.** Tudo o que vem antes da primeira compra é a parte de antes da
   partida, e ali cabe qualquer bifurcação. O "+" do topo passa a se chamar "Primeira decisão ou compra". A tela marca
   com uma linha onde, em cada caminho, começa a loja.
2. **Runas e feitiços viram passos com escolha própria.**
   - O passo de runas abre o editor de runas inteiro, com qualquer página, não só a da build aberta.
   - Entra um passo novo de feitiços (`decision: 'feiticos'`).
   - Assim, um caminho pode ser "adversário de rota mago → runas Aery + feitiços Flash/Barreira → Ampulheta primeiro".
3. **Condição seguida de condição, sem item no meio.** O cartão de cada caminho ganha "depois, variar conforme…", para
   abrir outra bifurcação logo abaixo, de qualquer assunto (por exemplo: classe do adversário → tipo de dano dos inimigos →
   tem curas → perfil de ameaça). Nesse ponto o desenho fica mais compacto, para não alargar demais.
4. **Os guias que já existem não se perdem.**
   - Ao abrir um guia que tem a lista antiga, ela vira uma bifurcação no topo da árvore: cada linha vira um caminho, e
     "Sempre" vira o caminho "nos outros casos".
   - O servidor passa a ler as runas e os feitiços do caminho seguido: o último passo de runas e o de feitiços antes da
     primeira compra. A lista antiga continua sendo lida nos guias que ainda não foram abertos.
   - O banco não muda.
5. **O mesmo vale onde o guia é lido:** a Arena, a partida simulada, o "e se", o draft, a leitura de partida e a caixa.
   Isso passa pelo `Guide.preMatch`, pelo `guideShape.preMatch` e pela leitura do núcleo (`lerGuia`).

✅ **Feita (21/12).** O que ficou diferente do plano:
- A conversão da lista antiga acontece **na leitura do servidor** (`GuideService.view` → `Guide.absorbPre`). Assim, todo
  lugar que lê um guia salvo (Arena, partida simulada, "e se", draft, medidas, exportação da caixa) já recebe a árvore.
  O front repete a conversão ao abrir (`guideTree.absorbPre`), para os guias que chegam de outro lugar (cópias, importação).
  Os ids dos nós novos saem da posição da linha (`pre1`, `pre1r`, `pre1f`), iguais nos dois lados.
- O caminho lido mostra a condição como qualquer outra ("adversário de rota com perfil …: sim"), sem o prefixo
  "pré-partida".
- O campo `spells` de um passo só vai para o JSON quando existe: as árvores salvas e os fixtures antigos não mudam.
- O card "Antes da partida" no topo mostra as runas e os feitiços do caminho seguido. Ao clicar, ele oferece runas,
  feitiços e "decidir antes da partida conforme…". Cada caminho ganhou "depois, variar conforme…". A decisão nova entra
  **depois** das runas e dos feitiços do caminho e antes da primeira compra (`guideTree.afterLoadout`). Como vale o último
  passo de runas e o último de feitiços do caminho, o caso de dentro refina o de fora. Na primeira versão a decisão entrava
  no começo do caminho, e os feitiços do caminho de fora venciam; isso foi visto no navegador e corrigido. A tela marca
  "começa a loja" sobre a primeira compra do caminho seguido.
- O editor de runas e o de feitiços são os mesmos da aba Runas, abertos por cima da página. A página começa pela do
  caminho seguido, ou pela da build aberta.

Como verificar:
- testes de `guideTree.js` (inserir uma bifurcação antes de um item, uma bifurcação dentro de outra, e a conversão da
  lista antiga);
- os fixtures de paridade `guia-pre-partida.json` e `guia-leitura.json` refeitos com passos de runas e feitiços;
- `GuideTest` no servidor;
- abrir a tela e montar o exemplo do item 3.

## Parte 2 — a caixa com as telas do app

### Por que a caixa ficou mais pobre que o app

Na Rodada 37 escrevi a caixa como um app pequeno e separado, com telas novas (a bancada, a árvore só de leitura, uma
Arena simples). O motivo foi que as telas do app pedem tudo ao servidor: são 252 endpoints diferentes, e só o modo
público usa 57. A caixa não tem servidor.

Em vez de levar as telas reais para o navegador, eu as simplifiquei. Foi a escolha errada para o que você queria:
poucos recursos, mas do mesmo nível do app, e o guia idêntico.

### Como corrigir

A caixa passa a rodar **as mesmas telas React do app**. O `api.js` deixa de chamar um servidor e é respondido dentro do
navegador por três fontes:

- **Leituras** (catálogo, campeões, fichas, builds e guias publicados) vêm dos arquivos exportados. O mapa
  "endereço → arquivo" já existe desde a Rodada 11.b (`staticPath.js`).
- **Cálculos** rodam no núcleo em WebAssembly, num Worker, como a Arena da caixa já faz.
  - O motor da linha do tempo (`TimelineEngine`) já está no núcleo. Falta levar para lá a montagem que hoje fica no
    `PlannerService`.
  - Da Arena falta levar a preparação do cenário (`ArenaService.prepare`).
  - O duelo das fichas usa essa mesma luta.
- **O que é seu** (builds, guias e marcações) fica no navegador, como o `localStore.js` do modo público já faz.

### As telas

| aba | na caixa | de onde vem |
|---|---|---|
| Builds | lista: as suas e as publicadas | navegador + arquivos |
| Build | as 9 subabas (loja, sequência, gráfico, status, comparar itens, comparar runas, runas, habilidades, guias) | núcleo + arquivos |
| Guias | **idênticas ao app**, editáveis, salvas no navegador, com exportar e importar | a mesma tela do app |
| Relatórios | sai: a aba Build já cobre | — |
| Arena | a tela do app, com o mesmo visual (o campo, o replay, os painéis) | núcleo |
| Fichas | a tela Admin › Fichas só para leitura, com o duelo e um botão "relatar falha" | arquivos + núcleo |
| Draft | o draft do Draft e partida, lendo o guia escolhido | núcleo + tabelas exportadas |

Duas ressalvas, que eu digo antes de começar:

- **Alguns painéis da aba Build usam serviços pesados do servidor:** os relatórios de efetividade, a nota, o "visto sob
  efeitos" e o valor das passivas. O primeiro passo da parte 2 é um inventário painel por painel. Para cada um, uma de
  três saídas:
  - levar para o núcleo (o que é cálculo puro);
  - pré-calcular para as builds publicadas;
  - mostrar "só no app local" quando a build é sua e o cálculo não cabe no navegador.

  Esse inventário vai neste documento antes do código.
- **O "relatar falha" das fichas não escreve no seu arquivo.** Ele abre uma issue no repositório público com um modelo
  pronto, como o "enviar guia" que já existe.

O draft precisa do `DraftModel`, que hoje fica no servidor: ele vai para o núcleo, e as tabelas do draft são exportadas.
O estágio da partida (mapa e situações) fica fora. Nada de partidas reais vai para o site: só contagens, como hoje.

### O inventário (passo 1)

O que cada subaba da aba Build pede ao servidor hoje, e de onde isso vem na caixa:

| subaba / painel | pede | na caixa |
|---|---|---|
| todas: a build aberta, pastas | `/api/builds*`, `/api/folders*`, `/api/runes` | navegador (`localStore.js`) + arquivos |
| Loja, Sequência, Gráfico, Status | `POST /api/calculate` | **núcleo**: a linha do tempo |
| Gráfico (relevância) | `POST /api/relevance` | núcleo (`TimelineEngine.relevance`, já no núcleo) |
| Loja (acúmulos de partidas reais) | `/api/partidas-reais/acumulos/taxas` | sai (partidas reais nunca vão ao site) |
| Runas, Habilidades (exportar) | `PUT /api/builds/prep`, `/skills`, `/item-setup` | navegador |
| Comparar runas | `POST /api/quick/delta` | núcleo (linha do tempo + luta) |
| Comparar itens (rápido) | `POST /api/quick/compare`, `/suggest` | núcleo (linha do tempo + a luta de "visto por") |
| Comparar itens (efetividade, nota, ofensiva) | `/api/effect/*`, `/api/score`, `/api/offense/*` | pré-calculado nas builds publicadas; nas suas, "só no app local" por enquanto |
| Laboratório "visto sob efeitos" | `POST /api/lab/seen-by` | núcleo (a luta) |
| Como jogar | `/api/como-jogar`, `/api/perfis-ameaca` | pré-calculado por campeão |
| Aplicar às partidas reais | `/api/aplicacoes*` | sai |
| Guias: lista, abrir, salvar | `/api/guides*` | navegador + as publicadas |
| Guias: ler partida, grupos | `/api/guides/respostas`, `/grupos` | navegador (`guideShape.holds` + perfis exportados) |
| Guias: avaliar, medir, caminhos | `/api/guides/evaluate`, medidas, `/caminhos` | "só no app local" por enquanto (a nota usa a efetividade) |

O que precisa ir para o núcleo, em ordem:

1. **A montagem da linha do tempo** (`PlannerService.input`, `applyItemEffects`, a lentidão): ela usa
   `RuneCatalog.toItem`, `ItemEffectCatalog.apply`, os efeitos de campeão do `ChampionCatalog`, o `SlowEstimator` e as
   regras da loja. Tudo isso é cálculo puro sobre as sementes; vai para o núcleo recebendo mapas, como a Rodada 36 fez
   com o `CombatCatalog`.
2. **A preparação da luta** (`ArenaService.prepare`): a build num minuto → os lutadores. Com ela vêm a Arena, o
   "visto por" e as comparações rápidas.
3. **O `DraftModel`**, com as tabelas do draft exportadas.

### Passo 2a ✅ (21/12): a linha do tempo no núcleo

O que a aba Build calcula (`POST /api/calculate`) agora roda com o mesmo código no app e no navegador:

- **Os dados da build** (`Build`, `Step`, `RunePage`, `ChampionSetup`, `ItemSetup`...) saíram do `BuildRepository` para o
  núcleo, em `engine/BuildData`. As taxas antigas de runa (um número só) continuam lidas como um período desde 0:00, agora
  por um `setRates` comum, sem anotação do Jackson (`BuildDataJsonTest`).
- **Os catálogos** que montam a linha do tempo têm a regra no núcleo, construída a partir dos mapas das sementes:
  `RuneBook`, `ItemEffectBook`, `ChampionBook`, `ShopRulesBook`, `SlowBook` (e o `EffectSpec` inteiro). No app,
  `RuneCatalog`, `ItemEffectCatalog`, `ChampionCatalog`, `ShopRules` e `SlowEstimator` só leem os arquivos e herdam deles;
  nenhuma chamada mudou.
- **O navegador não tem `java.text.Normalizer`.** O código de campeão e o nome do ícone de runa tiram os acentos por
  `nucleo/Plain`, uma tabela gerada das decomposições do Unicode. O `PlainTest` compara com o JDK em todos os nomes e
  textos das sementes.
- **A montagem** (`PlannerService.input`, os efeitos dos itens, a lentidão) é `engine/BuildTimeline`. O `PlannerService`
  só lê o banco e chama a montagem.
- **No navegador**: `nucleo/Planejador` recebe a árvore de dados (as sementes, os itens, a forja, a tabela de XP, os
  preços, as unidades) e devolve a linha do tempo. O `Motor` exporta `nucleoPlanejador` e `nucleoLinhaDoTempo`. O
  `PlannerCodec` é gerado pelo mesmo `tools/gerar_codec_nucleo.py planejador`; ali os ids saem como números, porque as
  telas comparam ids com `===`.
- **Paridade** (`PlannerParityTest`): 24 builds, de campeões diferentes, com runas, taxas e ordens de habilidade. Os
  resultados batem texto a texto com o app na JVM e no `nucleo.wasm` em Node (`tools/planejador_paridade.mjs`). O JSON do
  núcleo traz todos os valores do JSON do app (o núcleo escreve a mais só os nulos e os campos que o app omite). No Node,
  cada build leva cerca de 30 ms, e a carga dos dados, 88 ms.

- **A exportação**: `GET /api/caixa/planejador` (só local) escreve a árvore. O `tools/exportar_caixa.py` grava a resposta
  como veio, sem arredondar, em `dados/planejador.json`. O worker da caixa busca esse arquivo uma vez, no primeiro
  cálculo (`motor.linhaDoTempo(build)`; `motorWorker.test.mjs` confere com os casos do `PlannerParityTest`).

### Passo 2b ✅ (21/12): as telas do app na caixa

A caixa ganhou uma segunda página, `app.html`, que roda **o mesmo `App.jsx` do app local** no modo caixa
(`VITE_CAIXA`, ligado pelo `--mode caixa`). Por enquanto ela tem as abas Builds e Build inteira (as 9 subabas, com as
Guias). A página antiga da caixa continua em `index.html` até o passo 6.

- **O adaptador** (`frontend/src/caixaApi.js`): o `api.js` manda para ele tudo o que as builds e guias do visitante não
  respondem.
  - Um GET lê o arquivo exportado: `dados/` + o nome do site estático (`staticPath.js`); `/api/meta` vira
    `dados/api/meta.json`.
  - `POST /api/calculate` e a linha do tempo de uma build publicada rodam no motor (o `nucleo.wasm` num Worker).
  - `POST /api/guides/respostas` ("Ler numa partida") roda no navegador: `guideShape.draftAnswers`, a mesma regra do
    `GuideService.answers`, sobre cada campeão como a guia o lê (`GET /api/caixa/inimigos`: classe, subclasses, dano,
    mecânicas e o perfil de ameaça já lido). O `GuideAnswersParityTest` escreve 80 casos (`guia-respostas.json`) e o
    `npm test` confere que o navegador dá as mesmas respostas.
  - O resto diz "Só no app local" (`SO_LOCAL`).
  - No servidor de desenvolvimento da caixa (`npm run dev:caixa` com `API_TARGET`), um arquivo que falta é pedido ao
    backend e listado em `globalThis.__caixaFaltando`: é assim que se descobre o que a exportação ainda não grava.
- **O que é do visitante** fica no navegador: as builds e pastas pelo `localStore.js` (o mesmo do modo público) e as
  guias pelo `localGuides.js` (novo). Uma guia publicada que o visitante muda vira uma cópia dele, com id negativo. No
  modo caixa a guia é editável (`GUIDES_EDIT`); o modo público continua só lendo.
- **A exportação** (`tools/caixa_api.py`, chamada pelo `exportar_caixa.py`):
  - os catálogos inteiros, sem arredondar (as telas fazem contas com eles);
  - as pastas marcadas como públicas e as builds delas, mais a pasta "Builds do site" com o tronco de cada arquétipo
    publicado;
  - as guias públicas e uma "Guia do trilho" por arquétipo (runas, feitiços, as compras e a saída);
  - os grupos, os inimigos, a ficha de cada campeão e os ícones nos endereços da API.
  - Nenhuma data; ids estáveis pelo nome. O teste de privacidade agora pula os ícones (binários) e passou sobre a
    exportação inteira.

Conferido no navegador (servidor de desenvolvimento da caixa, sem o backend responder cálculos): a lista de builds com as
pastas públicas e a do site, a prévia de uma build do site com os status calculados no navegador, a loja somando a linha
do tempo pelo motor, a guia do trilho aberta no editor do app, e uma mudança nela salva como cópia do visitante.

Ainda dizem "Só no app local" (dependem da preparação da luta, o passo 3): o valor das passivas, os valores dos efeitos,
as comparações rápidas de itens e de runas, o "visto sob efeitos", a relevância, "Como jogar" e "Salvar o caminho como
build".

### A ordem

1. o inventário dos painéis, neste documento;
2. o adaptador do `api.js` e a aba Build com as Guias;
3. a Arena;
4. as Fichas;
5. o Draft;
6. publicar, e apagar da caixa as telas que as do app substituem.

Cada passo é um commit e é conferido no navegador: o build de desenvolvimento, o `dist` e o site publicado.
