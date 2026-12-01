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
