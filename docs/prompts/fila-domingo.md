# Fila de domingo

Lida e atualizada pelo `prompt-mestre-domingo.md`. Os prompts ficam nesta pasta (`docs/prompts/`).

**Status:**
- `pendente`
- `em andamento (início: AAAA-MM-DD HH:MM)`
- `feito (commit abc1234)`
- `bloqueado: <o que falta>`
- `aguardando o usuário`

O usuário pode reordenar, pausar (`aguardando o usuário`) ou acrescentar linhas à vontade.

**Numeração:** as rodadas seguem a do repositório. A Rodada 24 é a das partidas reais (do usuário); os prompts que
nesta fila se chamavam 24, 24b e 21e viraram 26, 26b e 27 (07/12/2026).

| # | prompt | anexos que precisam existir | depende de | status |
|---|---|---|---|---|
| 1 | `prompt-patch-7-3g-e-impacto.md` | — | — | feito (commits 305bb03 a c7aba0a, 04/12; a Parte 0, a ferramenta "Impacto do patch", em 11/12) |
| 2 | `prompt-rodada-21a-medidas-do-jogo.md` | `capturas/medidas-2026-11-24/`, `docs/conferir-status.md` | — | feito (commits 65f3227 a 194fe59; testes a rodar no fim da fase 21) |
| 3 | `prompt-rodada-21d-revisao-das-fichas.md` — **só a Parte 1 e o item 1 da Parte 2** (prova de vida e causas gerais) | — | 2 | feito (30/11, com o usuário; testes a rodar no fim da fase 21) |
| 4 | `prompt-rodada-21b-criterios-aprendidos.md` | — | 2 | feito (30/11, com o usuário; testes a rodar no fim da fase 21; sem dado ainda, vale o seed) |
| 5 | `prompt-rodada-21c-estacao-de-campanhas.md` (a rotina diária de 19/12 cobre boa parte; rever antes de rodar) — o código e o doc; repositório, chaves e credenciais ficam para o usuário | — | — | bloqueado: rever com o usuário (20/12: a rotina diária de 19/12 já roda as campanhas, e a Parte 3, publicar o site estático, perdeu o alvo para a Rodada 37) |
| 6 | `prompt-rodada-22-proposito-e-guias.md` | `docs/relatorio-usuario-ornn.md`, `docs/casos/caso-ornn-21min-akshan.yml`, `capturas/ao-vivo/placar-ornn-akshan.png` | 4 | feito (commits f6b0026 a fd6d460, 01/12; perguntas ao usuário em docs/rodada-22.md) |
| 7 | `prompt-rodada-23-mapa-e-prints.md` | `capturas/casos-leitor/`, `capturas/medidas-2026-11-24/` | 6 | feito (commits 68cb3b2 a b129581, 01/12; o que falta em docs/rodada-23.md) |
| 8 | Rodada 24 do usuário (partidas reais, o que pesa na vitória, a calibração; `docs/rodada-24.md`) | — | — | feito (commits 7b6a93c a ebde449, 07/12; sem prompt nesta pasta) |
| 9 | `prompt-patch-7-3h.md` (aplica antes o `adendo-reksai-2026-12-08.md`) | `capturas/reksai-status-2026-12-08/` | — | feito (adendo ff06c8e; patch 559e4bb a 78a0fda e a parte 4, 11/12); a Parte 3 rodou com a ferramenta "Impacto do patch" (a Parte 0 do item 1, feita em 11/12; resultado em `docs/patches/7.3h.md`); a calibração por patch das partidas reais aguarda o usuário |
| 9b | `prompt-ajuste-itens-exclusivos.md` (só um item de Imolar) | — | — | feito (12/12; `docs/patches/7.3h.md`, "Só um item de Imolar"; a Brasa de Bami e três pares de mesmo nome aguardam o usuário em `pendencias-usuario.md`) |
| 9c | `prompt-ajuste-treino-so-o-que-mudou.md` (antes de qualquer treino das IAs de todos os campeões) | — | — | feito (11/12; `docs/rodada-21.md`, "Depois: só o que mudou": o 7.3h invalidaria 11 campeões e 1 classe, não 150) |
| 10 | `prompt-rodada-25-calibracao-dirigida.md` | partidas confirmadas no banco (Rodada 24) | 8, 9 | feito (commits 31a2c74 a a parte 6, 12/12; `docs/rodada-25.md`): o teste rodou uma vez e **não acompanha** (dano 0,50 x regressão 0,62); 31 fichas mexidas e a Rek'Sai nova; a variante B na calibração |
| — | **Treino das IAs de todos os campeões** (usuário, no notebook: `docs/treino-em-outro-computador.md`, orçamento completo) | — | 9, 9c (a 10 depois só manda retreinar as fichas que mudar) | aguardando o usuário |
| 11 | `prompt-rodada-29-tela-da-partida.md` (o app principal antes do site, pedido do usuário em 10/12) | partidas confirmadas no banco | 10 | feito (commits 3ef6648 a a parte 8, 12/12; `docs/rodada-29.md`): a tela da partida, o caminho do usuário, "abrir em…", "e se", as propostas, aplicar build/guia às partidas reais; a proposta de agrupar as telas espera o usuário (`docs/proposta-simplificar.md`) |
| 12 | `prompt-rodada-28-perfis-estilos-e-respostas.md` (estilos, planos de jogo, perfis e respostas) | — | 9, 10 | feito (commits 7016575 a a parte 8, 13/12; `docs/rodada-28.md`): estilos e planos, o perfil de ameaça por fase, a receita medida (o caso do usuário: só o corta-cura rende), o cartão "Como jogar", guias com perfil e pré-partida, as etiquetas em todo o app; rótulos, frases e pesos novos são EST até o usuário conferir |
| 13 | `prompt-rodada-27-probabilidade-de-vitoria.md` (era a "21e") | — | 10 | feito (commits 8a60a38 a a parte 4, 13/12; `docs/rodada-27.md`): w(x) nas partidas simuladas 75,2% / ECE 5,1% (a tese: 75,9% / 0,90%), o w real mínimo 66,9%; WPA por bifurcação com W0 igual por construção e leitura pareada (58 a 150 cópias para ±1 pp); o caso da tese no Shen (o Anjo Guardião contra os dois tipos) e no Ornn (Coração de Aço contra físico, Manto contra mágico, no limite do ruído); viés de seleção nos fatores reais; as partidas geradas ficam para o usuário apertar na tela |
| 13b | `prompt-rodada-31-teste-novo-e-suportes.md` (o teste com as partidas de depois de 12/12; escudo por precaução, peel e a partida inteira para os suportes) | partidas confirmadas no banco | 10 | feito (commit 13b534f; não acompanha no 2b: o ponto de parada, ver pendências) |
| 13c | `prompt-rodada-30-ias-de-luta-em-equipe.md` (revisto em 20/12: a receita de treino atual e uma prova antes da campanha) | — | 13b | feito (commit 3a671cb; a prova da Parte 3 passou 1 de 4: a campanha não roda) |
| 14 | `prompt-rodada-26-site-dinamico.md` (era a "24") | — | — | **substituído** em 20/12 pelas Rodadas 36 e 37 (a caixa no GitHub Pages, sem servidor; `docs/proposta-site-enxuto.md`) |
| 15 | `prompt-rodada-26b-draft-no-site.md` (era a "24b") | — | — | **substituído** em 20/12 (o Draft fica fora da primeira versão da caixa) |
| 16 | `prompt-rodada-32-coleta-em-escala.md` (contas autorizadas, coleta enxuta, fila, base pública anonimizada) | o celular ligado | — | **com o usuário** (não é para a rotina de domingo: usa o celular) |
| 17 | `prompt-rodada-33-trilho-do-arquetipo.md` (troncos pelo trilho; o viés para tanque medido) | partidas confirmadas | 13b | feito (commits d4ac34f a 58889d6; a nota nova não passou na conferência e não foi aplicada) |
| 18 | `prompt-rodada-34-guias-no-centro.md` (saídas, estrelas, campeões com motivo, regras táticas, a prova do Ornn) | — | 17 | feito (commits cdf7574, 6d91d00, 71da425, ed80100, 6146b13 e o fechamento; a prova do Ornn não passou, 2 de 4) |
| 19 | `prompt-rodada-35-niveis-das-ias.md` (níveis por limitação, a dificuldade das saídas) | — | 18 | parcial (o commit da Rodada 35: Partes 1, 2 e 5; a ordem não passou nos de corpo a corpo; Partes 3 e 4 pendentes) |
| 20 | `prompt-rodada-36-motor-no-navegador.md` (o núcleo sem Spring, compilado para o navegador) | — | — | feito em 21/12 (`docs/rodada-36.md`: WebAssembly GC, 43 de 43 lutas iguais ao Java, 276 KB, 1,8× a 2,9× o tempo do Java; a Arena entra na caixa; o tempo no celular fica para medir) |
| 21 | `prompt-rodada-37-caixa-no-github-pages.md` (a caixa no Pages deste repositório, no lugar do site estático; o visual da forja nos dois sites) | — | 17, 18 (19 e 20 se já tiverem passado) | feito em 21/12 (`docs/rodada-37.md`; publicada, a pedido do usuário, no repositório `Wild_Rift_Build_Manager_Public`, que já tinha o Pages, em vez do Pages deste repositório) |

## Tarefa de preenchimento (quando sobra tempo e nada acima pode rodar)

| prompt | status |
|---|---|
| `prompt-rodada-21d-revisao-das-fichas.md` — Parte 2, itens 2 a 7, e Parte 3, em lotes de ~10 campeões, retomando de `docs/fichas/revisao.md` | pendente (contínua) |
