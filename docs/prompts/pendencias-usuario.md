# Pendências do usuário

Medidas e conferências que só o usuário pode fazer no jogo. Quem faz risca a linha (ou apaga) e diz onde ficou o
resultado; o próximo prompt que precisar do número lê daqui.

| desde | o que medir | onde no jogo | por quê | entra em |
|---|---|---|---|---|
| 11/12/2026 | Rek'Sai nível 15, sem itens, com a página de runas padrão: a VdA e a VdM nas duas formas (Emergida e Escavada, a W no nível 4) | Treino | o 7.3h dobrou a VdA por nível: o nv15 de 0,99 (sem a Lenda) é estimativa (`EST`). A medida de 08/12, no 7.3g, era 0,91 com a Lenda; a VdM esperada é 350 Emergida e 390 Escavada | `campeoes_7_3h.yml` › Rek'Sai `status.nv15.VdA`; `docs/patches/7.3h.md` |
| 11/12/2026 | Tristana nível 1, sem itens: o Alcance de Ataque | Treino (painel de status) | a nota do 7.3h dá 5,45 → 5,75, mas a base tem 550 (da wiki): a linha ficou divergente | `campeoes_7_3h.yml` › Tristana `alcance_ataque`; `kits_7_3h.yml` › Tristana `alcance` |
| 12/12/2026 | Com a Égide de Fogo Solar ou o Resplendor Vazio no inventário, dá para comprar a Brasa de Bami? | Loja, numa partida (Treino serve) | os dois itens de Imolar entraram no grupo `exclusivo` "Imolar" (item 9b da fila, regra confirmada pelo usuário em 10/12). O componente ficou de fora: se o jogo não deixar comprá-lo, ele entra no grupo | `loja_7_3h.yml` › Brasa de Bami `exclusivo`; `docs/patches/7.3h.md`, "Só um item de Imolar" |
| 12/12/2026 | Dá para ter os dois itens juntos? (a) Véu da Banshee e Limiar da Noite (passiva Anular); (b) Couraça do Defunto e Lâmina Fantasma de Youmuu (Embalo); (c) Rancor de Serylda e Cetro de Cristal de Rylai (Gélido) | Loja, numa partida (Treino serve): compre um e tente o outro | dividem o nome de uma passiva e não estão no mesmo grupo `exclusivo`. Não foi aplicado: passivas de mesmo nome podem acumular | `loja_7_3h.yml` › `exclusivo` dos seis itens; `docs/patches/7.3h.md`, "Só um item de Imolar" |
| 12/12/2026 | Numa partida personalizada, depois de "Fim da partida" › Dados › "Total de cura e Escudo" (toque para a dica): (a) com a Lulu, ponha o "Socorro, Pix!" num aliado longe dos inimigos, umas 5 vezes, sem ninguém bater nele: "Escudos em aliados" sobe? (b) com a Soraka, use a "Infusão Astral" num aliado de Vida cheia: "Cura em aliados" sobe? | Partida personalizada (com um amigo ou robôs) | a Rodada 25 conta, como o jogo, o que cada jogador deu (a dica soma autocura, cura em aliados, escudo em si e escudos em aliados). Falta saber se o escudo entra pelo valor dado ou pelo absorvido, e se a cura em quem está de Vida cheia conta. Hoje: escudo absorvido, cura sem o excesso | `calibracao_real_7_3h.yml` › `medidas`; `Arena` (as medidas `escudo_aliados` / `escudo_dado_aliados`); `docs/rodada-25.md`, Parte 1 |

## Decisões de interface

Mudanças de lugar ou de nome que só entram com o "sim" do usuário. Quem decide anota a resposta na linha.

| desde | o que decidir | onde está a proposta | entra em |
|---|---|---|---|
| 12/12/2026 | Agrupar as telas: Partidas reúne tudo das partidas reais (e o Draft ao vivo); Build com 6 sub-abas, Relatórios com 5, Simulações com 3, Admin com 6; Propostas e Simular viram uma aba "E se" na partida; Atlas e Ranking atrás de "Avançado". Pode ser aprovada por item (1 a 7) | `docs/proposta-simplificar.md`, "Proposta" | `frontend/src/router.js` (`ROUTES`, `LEGACY`), `App.jsx`, as telas movidas |
