# Pendências do usuário

Medidas e conferências que só o usuário pode fazer no jogo. Quem faz risca a linha (ou apaga) e diz onde ficou o
resultado; o próximo prompt que precisar do número lê daqui.

| desde | o que medir | onde no jogo | por quê | entra em |
|---|---|---|---|---|
| 11/12/2026 | Rek'Sai nível 15, sem itens, com a página de runas padrão: a VdA e a VdM nas duas formas (Emergida e Escavada, a W no nível 4) | Treino | o 7.3h dobrou a VdA por nível: o nv15 de 0,99 (sem a Lenda) é estimativa (`EST`). A medida de 08/12, no 7.3g, era 0,91 com a Lenda; a VdM esperada é 350 Emergida e 390 Escavada | `campeoes_7_3h.yml` › Rek'Sai `status.nv15.VdA`; `docs/patches/7.3h.md` |
| 11/12/2026 | Tristana nível 1, sem itens: o Alcance de Ataque | Treino (painel de status) | a nota do 7.3h dá 5,45 → 5,75, mas a base tem 550 (da wiki): a linha ficou divergente | `campeoes_7_3h.yml` › Tristana `alcance_ataque`; `kits_7_3h.yml` › Tristana `alcance` |
| 12/12/2026 | Com a Égide de Fogo Solar ou o Resplendor Vazio no inventário, dá para comprar a Brasa de Bami? | Loja, numa partida (Treino serve) | os dois itens de Imolar entraram no grupo `exclusivo` "Imolar" (item 9b da fila, regra confirmada pelo usuário em 10/12). O componente ficou de fora: se o jogo não deixar comprá-lo, ele entra no grupo | `loja_7_3h.yml` › Brasa de Bami `exclusivo`; `docs/patches/7.3h.md`, "Só um item de Imolar" |
| 12/12/2026 | Dá para ter os dois itens juntos? (a) Véu da Banshee e Limiar da Noite (passiva Anular); (b) Couraça do Defunto e Lâmina Fantasma de Youmuu (Embalo); (c) Rancor de Serylda e Cetro de Cristal de Rylai (Gélido) | Loja, numa partida (Treino serve): compre um e tente o outro | dividem o nome de uma passiva e não estão no mesmo grupo `exclusivo`. Não foi aplicado: passivas de mesmo nome podem acumular | `loja_7_3h.yml` › `exclusivo` dos seis itens; `docs/patches/7.3h.md`, "Só um item de Imolar" |
