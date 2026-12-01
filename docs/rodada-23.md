# Rodada 23 — Draft e partida (etapa Partida): posição no mapa, conselho da situação e leitura de prints

Prompt: `docs/prompts/prompt-rodada-23-mapa-e-prints.md` (reescrito em 01/12/2026 para o coletor do histórico,
`tools/coletor/`). Exemplos: `capturas/casos-leitor/` (duas partidas coletadas e os títulos das colunas) e
`capturas/medidas-2026-11-24/`.

## Parte 1 — Posições no mapa ✅

Na etapa **Partida** da tela Draft e partida, o **mapa do Rift** (`LiveMapPanel`): o desenho da Rodada 12
(`GET /api/arena/rift-map`, o `RiftMap.drawing()` que a partida simulada já usava), com os 10 campeões.
- **Posicionar:** um toque no campeão da lista e depois no mapa, ou arrastar a ficha dele. As coordenadas são as do mapa
  da Arena (as mesmas da Parte 2).
- **Por campeão (opcionais):**
  - a Vida em quatro toques (cheia, ¾, ½, ¼); a ficha fica mais clara quanto menos Vida;
  - "sem Flash" e "sem ultimate", com o segundo em que foram usados. O Flash volta sozinho em 150 s (feiticos_7_3f.yml).
    A ultimate usa 90 s, que é **EST**: a recarga de cada ultimate por nível ainda não entra.
- **Os objetivos no relógio** (`liveMap.js › objectiveClocks`):
  - o próximo dragão e o Barão, pelos tempos de `objetivos_7_3d.yml` (aparece e renasce) e pelos eventos informados
    (dragão, arauto e barão já são botões da barra);
  - o Arauto pelo Guia do Rift: surge aos 6:00, uma vez, some aos 11:30 (o seed registra, sem modelar nas lutas).
- **Fica tudo na partida guardada** (o `map` de cada jogador, no JSON de `live_game`); não houve mudança de banco.

🎯 `frontend/test/liveMap.test.mjs`: os relógios pelos tempos do seed e pelos eventos (dragão renasce, Arauto some ou é
pego, Barão aparece) e o estado de um jogador no mapa.

## Parte 2 — "Qual a melhor forma de jogar agora?" ✅

Na etapa Partida, com um aliado escolhido e posicionado no mapa, o botão "Avaliar as opções" (`LiveSituationPanel`,
`POST /api/draft/situacao`, `SituationService`, seed `situacoes_7_3f.yml`, tudo EST). As opções saem ordenadas pelo valor
para o **time**, em ouro equivalente.

**As lutas** (lutar, fugir já, enrolar, farmar a onda e sair):
- a Arena com o mapa (paredes, torres; sem tropas nem selva) e os campeões a até 2.600 do aliado, nas posições
  informadas (um ponto dentro de parede vai para o chão livre mais próximo);
- a Vida informada, os itens da partida (sem itens, a build provável pela progressão), o nível informado e "sem Flash"
  (o Flash sai dos feitiços);
- **cada opção é a IA do campeão (`auto`) com o estilo pedido** (agressivo, fugir, enrolar, farmar, os da Rodada 21).
  Nada de regra por opção: o estilo é a única diferença;
- 3 sementes (o mesmo ponto com deslocamentos pequenos).

**O valor:**
- os abates feitos (o ouro do abate pelo KDA do inimigo);
- menos a morte, vezes a chance de morrer: os segundos morto, pelo tempo de renascer do `macro_7_3d.yml`, mais o abate
  entregue;
- mais os inimigos presos x s (o que o time ganha em outro lado);
- mais a onda (no "farmar").

**As contas:**
- **morrer rápido:** se a morte é provável (≥ 60% lutando ou fugindo), renasce antes ou depois do próximo objetivo
  (dragão, Arauto, Barão, pelos tempos do seed e pelos pegos). Ex.: "morrer agora: renasce aos 10:48, 12 s antes do
  barao";
- **morrer para a torre ou para tropas:** não entrega o abate nem a participação ao inimigo que mais lucraria. O valor
  do abate vem do KDA ("sem a recompensa visível": marcado como estimativa).

**A confiança** é baixa quando uma ficha envolvida é de qualidade C ou D (geometria EST) ou quando falta posição ou
itens.

**Não feito:**
- "sem ultimate" ainda não tira a ultimate da IA: só o roteiro respeita a prioridade sem R. Fica registrado na resposta;
- a partida simulada não entra no valor dos inimigos presos: é a tabela do seed.

🎯 `SituationServiceTest` (3 situações montadas):
- **1 contra 3 longe da torre, com o Barão em 40 s** (o dragão e o Arauto já pegos): "morrer rápido" ou "enrolar" à
  frente de "lutar";
- **1 x 1 com vantagem de itens:** "lutar" à frente de "fugir";
- **o carregador inimigo sem abates e o aliado sem fuga** (sem Flash, 25% de Vida): "morrer para a torre" considerado,
  com o abate negado no porquê.

Uma correção no caminho: uma luta de menos de 1 s (o aliado com pouca Vida cai na hora) não gera as linhas de medida
da Arena. A morte e os abates passaram a vir do resultado da luta.
