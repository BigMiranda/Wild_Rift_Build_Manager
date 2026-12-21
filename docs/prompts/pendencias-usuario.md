# Pendências do usuário

Medidas e conferências que só o usuário pode fazer no jogo. Quem faz risca a linha (ou apaga) e diz onde ficou o
resultado; o próximo prompt que precisar do número lê daqui.

| desde | o que medir | onde no jogo | por quê | entra em |
|---|---|---|---|---|
| 11/12/2026 | Rek'Sai nível 15, sem itens, com a página de runas padrão: a VdA e a VdM nas duas formas (Emergida e Escavada, a W no nível 4) | Treino | o 7.3h dobrou a VdA por nível: o nv15 de 0,99 (sem a Lenda) é estimativa (`EST`). A medida de 08/12, no 7.3g, era 0,91 com a Lenda; a VdM esperada é 350 Emergida e 390 Escavada | `campeoes_7_3h.yml` › Rek'Sai `status.nv15.VdA`; `docs/patches/7.3h.md` |
| 11/12/2026 | Tristana nível 1, sem itens: o Alcance de Ataque | Treino (painel de status) | a nota do 7.3h dá 5,45 → 5,75, mas a base tem 550 (da wiki): a linha ficou divergente | `campeoes_7_3h.yml` › Tristana `alcance_ataque`; `kits_7_3h.yml` › Tristana `alcance` |
| 12/12/2026 | Com a Égide de Fogo Solar ou o Resplendor Vazio no inventário, dá para comprar a Brasa de Bami? | Loja, numa partida (Treino serve) | os dois itens de Imolar entraram no grupo `exclusivo` "Imolar" (item 9b da fila, regra confirmada pelo usuário em 10/12). O componente ficou de fora: se o jogo não deixar comprá-lo, ele entra no grupo | `loja_7_3h.yml` › Brasa de Bami `exclusivo`; `docs/patches/7.3h.md`, "Só um item de Imolar" |
| 12/12/2026 | Dá para ter os dois itens juntos? (a) Véu da Banshee e Limiar da Noite (passiva Anular); (b) Couraça do Defunto e Lâmina Fantasma de Youmuu (Embalo); (c) Rancor de Serylda e Cetro de Cristal de Rylai (Gélido) | Loja, numa partida (Treino serve): compre um e tente o outro | dividem o nome de uma passiva e não estão no mesmo grupo `exclusivo`. Não foi aplicado: passivas de mesmo nome podem acumular | `loja_7_3h.yml` › `exclusivo` dos seis itens; `docs/patches/7.3h.md`, "Só um item de Imolar" |
| 12/12/2026 | Numa partida personalizada, depois de "Fim da partida" › Dados › "Total de cura e Escudo" (toque para a dica): (a) com a Lulu, ponha o "Socorro, Pix!" num aliado longe dos inimigos, umas 5 vezes, sem ninguém bater nele: "Escudos em aliados" sobe? (b) com a Soraka, use a "Infusão Astral" num aliado de Vida cheia: "Cura em aliados" sobe? | Partida personalizada (com um amigo ou robôs) | a Rodada 25 conta, como o jogo, o que cada jogador deu (a dica soma autocura, cura em aliados, escudo em si e escudos em aliados). Falta saber se o escudo entra pelo valor dado ou pelo absorvido, e se a cura em quem está de Vida cheia conta. Hoje: escudo absorvido, cura sem o excesso. **20/12 (Rodada 31, Parte 2): os dados apontam para o absorvido no escudo**: de 225 jogadores com escudo concedido contado nas abas Item e Runa, a dica fica abaixo do concedido em 67 (Nami 1.417 x 2.085, Lulu 8.468 x 10.840), e a da Ashe bate com o absorvido (2.304 x 2.293). O teste no jogo confirma antes de trocar o seed | `calibracao_real_7_3h.yml` › `medidas`; `Arena` (as medidas `escudo_aliados` / `escudo_dado_aliados`); `docs/rodada-25.md`, Parte 1 |

## Decisões de interface

Mudanças de lugar ou de nome que só entram com o "sim" do usuário. Quem decide anota a resposta na linha.

| desde | o que decidir | onde está a proposta | entra em |
|---|---|---|---|
| 12/12/2026 | Agrupar as telas: Partidas reúne tudo das partidas reais (e o Draft ao vivo); Build com 6 sub-abas, Relatórios com 5, Simulações com 3, Admin com 6; Propostas e Simular viram uma aba "E se" na partida; Atlas e Ranking atrás de "Avançado". Pode ser aprovada por item (1 a 7) | `docs/proposta-simplificar.md`, "Proposta" | `frontend/src/router.js` (`ROUTES`, `LEGACY`), `App.jsx`, as telas movidas |
| 20/12/2026 | Nada no jogo: decidir o que fazer com o item 5 da fila (Rodada 21.c, campanha longa de IAs e Parte 3, publicar o site) | — | a rotina diária de 19/12 já roda as campanhas sozinha, e a Parte 3 da 21.c perdeu o alvo para a Rodada 37 (o site enxuto). Ficou bloqueado na fila de 20/12 | `docs/prompts/fila-domingo.md`, item 5 |
| 20/12/2026 | Nada no jogo: o ponto de parada da calibração. Pela 2ª rodada seguida (25 e 31) o dano simulado ficou abaixo da conta simples de ouro e EXP pelo intervalo inteiro, em partidas novas. O simulador fica como ferramenta de laboratório (os ramos de guia por IA e a Arena no site esperam) até você decidir | — | regra da `docs/proposta-site-enxuto.md`; números em `docs/rodada-31.md`, Parte 5 | Rodadas 36 e 37 (o que o site mostra da Arena) |
| 20/12/2026 | Nada no jogo: a Rodada 30 supôs que a luta em equipe do banco (`time5`) é só a dos times diante do objetivo, sem o monstro, sem tropas e sem os dragões e almas da Rodada 22, e que "o objetivo garantido" é o time vencer. Serve, ou o Dragão / Barão tem de estar na luta? | — | a prova da Parte 3 não passou (1 de 4); a próxima tentativa muda o banco ou o esquema | `ia_validacao_time_7_3h.yml`; `docs/rodada-30.md`, Partes 1 e 3 |
| 20/12/2026 | Nada no jogo: conferir os 10 troncos da Rodada 33 (Jinx, Ezreal, Lux, Ornn, Kai'Sa; com poucas partidas: Akshan, Brand, Malphite, Alistar, Annie). Para cada um: "sim" (é a build que se joga) ou "não, e por quê" | `docs/rodada-33.md`, Parte 5 (a tabela); Admin › Campanhas › Troncos pelo trilho | os troncos vêm da frequência das builds reais; a resposta diz se o trilho (seed `trilho_7_3h.yml`) acerta | `trilho_7_3h.yml`; Admin › Trilhos (a correção por campeão) |
| 20/12/2026 | Nada no jogo: onde os troncos viram builds. O prompt pedia "salvos como builds recomendadas"; ficaram guardados no app (`aprendizado › trilho_troncos`), com "abrir no planejador", porque builds salvas alimentam a progressão e mandariam IAs de volta ao treino. Serve, ou salvar numa pasta ("Troncos pelo trilho") mesmo assim? | `docs/rodada-33.md`, Parte 4 | a Rodada 37 (a caixa no Pages) lê daqui | `arena/track/TrunkService` |
| 20/12/2026 | Nada no jogo: a nota da Rodada 33, Parte 3 (medida, não aplicada). A parte `equipe` (parcela do dano do time) com 0,20 tirados da corrida dos carregadores e sem o piso põe a build real mais comum à frente em 3 de 6 carregadores (Diana, Gwen, Samira); Ezreal, Jinx e Mel ficam ~2 pontos atrás, pela p20. Aplicar assim, mexer na p20, ou deixar como está? O "w" da vitória (Rodada 27) não entrou: pede partidas simuladas por build | `docs/rodada-33.md`, Parte 3 (a tabela A / B / C) | o piso tira 20 pontos de toda build real de atirador ou mago (a defensiva delas é 0) | `nota_builds_7_3d.yml` › `classes`, `equipe` |
| 20/12/2026 | Nada no jogo: a nota da Annie sai −1.153,6 aos 15 min (as outras ficam entre 5 e 70). Provável ofensiva perto de zero; não conferido | `docs/rodada-33.md`, Parte 5 | qualquer campanha da Annie fica sem sentido | `kits_7_3h.yml` › Annie; `BuildScore.offensivePoints` |

## Perfis de ameaça esperados (Rodada 28, parte 2)

O prompt da Rodada 28 esperava estes perfis (EST). A coluna "medido" é o perfil das fases de rota (minutos 4,5 e 8,
orçamento completo, 3 sementes, 7.3h, 13/12/2026), na tela Relatórios › Estilos e perfis. Nenhum limiar foi mexido para
concordar. Marque na última coluna se o perfil medido descreve o campeão (concordo / discordo e por quê).

| campeão (estilo) | esperado | medido | concorda? | por quê (as medidas) | você concorda? |
|---|---|---|---|---|---|
| Malphite (Barão) — Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | contato repetitivo · sustento · físico + mágico | explosão · sustento (escudo) · contato repetitivo ⚠ · físico + mágico | sim | concorda; sobra "explosão" (ver abaixo). No Suporte (o estilo mais provável), o mesmo estilo dá "sustento (escudo) · iniciador · explosão · mágico": corpo a corpo 26% do tempo (< 30%), e o plano de trocar e recuar encurta o contato por desenho | |
| Malphite — Linha de frente que inicia · Cutucar na janela · Cometa Arcano | cutucada · mágico | sustento (escudo) · iniciador · explosão · mágico | não | cutucada 9% (< 35%). O estilo só existe no Suporte, contra suportes que entram (Leona, Thresh): a janela de revide "encurralado" abre mais que a de cutucar, e a Q é a única cutucada (recarga ~8 s) | |
| Sett — Duelista de rota lateral · Troca longa · Agilidade nos Pés | contato repetitivo · sustento · físico | sustento (cura) · explosão · contato repetitivo ⚠ · físico | sim | concorda; sobram "sustento (cura)" e "explosão" | |
| Darius — Duelista de rota lateral · Troca longa · Conquistador | contato repetitivo · físico | contato repetitivo · sustento (cura) · explosão · físico | sim | concorda; sobram "sustento (cura)" e "explosão" | |
| Teemo — Dano sustentado por ataques · Troca longa · Agilidade nos Pés | cutucada · dano ao longo do tempo · mágico | explosão · sustento (cura) · físico + mágico | não | cutucada 31% (< 35%), ao longo do tempo 10% (< 20%: o veneno no nível 1–2 nos minutos 4,5 e 8), tipo físico + mágico (ataques 50%). O estilo mais provável é "Dano sustentado por ataques" com Agilidade nos Pés, e a progressão dá itens de ataque; nas partidas reais o Teemo é mágico | |
| Ziggs — Rajada · Entrar na janela · Guardião | cutucada · mágico | explosão · cutucada · sustento (cura) · mágico | sim | concorda; sobram "explosão" e "sustento (cura)" | |
| Zed — Rajada · Entrar na janela · Guardião | explosão · físico | explosão ⚠ · físico | sim | concorda (⚠: a ficha do Zed é qualidade D) | |
| Vayne — Dano sustentado por ataques · Troca longa · Primeiro Ataque | DPS sustentado · físico + verdadeiro | explosão · contato repetitivo · físico | não | depois dos 5 s 49% (< 60%: na rota as trocas são curtas, 7,9 por minuto); verdadeiro 14% (< 20%: a W nos níveis 1–2). Nas partidas reais, físico + verdadeiro | |
| Soraka — Dano sustentado por ataques · Troca longa · Agilidade nos Pés | sustento (aliados) | sustento (cura) ⚠ · explosão · físico + mágico | não | cura e escudo em aliados 15% (< 25%). O cérebro joga a Soraka como dano: o propósito mais provável que a Rodada 22 dá a ela é "Dano sustentado por ataques" | |
| Ornn — Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | iniciador · misto | contato repetitivo · escapista · sustento (cura) · físico + mágico | não | controle 0,9 s por luta (< 1,0) e sem dano verdadeiro (o "misto" pede os três tipos): físico + mágico | |

Dois rótulos aparecem em quase todos (proposta, não aplicada):

- **explosão** em 9 de 10: o dano dos melhores 3 s sobre o dos melhores 10 s fica entre 0,52 e 0,97. Na rota as trocas
  são curtas, e a medida não separa quem explode de quem não explode (Zed 0,64, Darius 0,65). Proposta: subir o limiar
  ou medir a explosão nas fases de equipe.
- **sustento** em 8 de 10: na rota se apanha pouco, e qualquer escudo vira uma parte grande do dano recebido (Ziggs 24%).
  Proposta: só ler o sustento de quem recebeu pelo menos 30% da vida por luta.

