# Pendências do usuário

Medidas e conferências que só o usuário pode fazer no jogo. Quem faz risca a linha (ou apaga) e diz onde ficou o
resultado; o próximo prompt que precisar do número lê daqui.

| desde | o que medir | onde no jogo | por quê | entra em |
|---|---|---|---|---|
| 21/12/2026 | O tempo da Arena no celular: abrir a página da caixa (Rodada 37) no celular e rodar uma medida de saída | o navegador do celular, não o jogo | a Rodada 36 mediu só o desktop (uma luta de 30 s: ~40 ms; estimativa no celular, 120 a 200 ms) | `docs/rodada-36.md`, "As medidas" |
| 21/12/2026 | A caixa publicada (Rodada 37): usar o site uma semana, no celular e no PC, e dizer o que falta, o que confunde e se a troca do site estático está confirmada (então o código dele sai, `docs/caixa-publicar.md`, "O que apagar depois") | o navegador, não o jogo | o prompt pedia uma semana de uso local antes de subir; em 21/12 você pediu para publicar já | `docs/rodada-37.md`, "O que ficou de fora" |
| 21/12/2026 | A medida da Rek'Sai (VdA 0,99 no nível 15) foi com a página de runas padrão ou sem runas? | só a resposta | aplicada como página padrão (0,99 − Lenda 0,02 = 0,97); sem runas, volta a 0,99 | `campeoes_7_3h.yml` › Rek'Sai `nv15.VdA` |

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
| 21/12/2026 | Nada no jogo: ler a guia do Ornn da Rodada 34 (as saídas, os nomes e as notas) e dizer se reconhece as decisões e as saídas | `docs/rodada-34.md`, Parte 6 | a prova não passou: nenhum ramo passou da sorte, e as variações ficaram a menos de 8 pontos umas das outras. A campanha de guias para os outros campeões espera | `guias_7_3h.yml` › `campanha`, `qualidades` |
| 21/12/2026 | Nada no jogo: as réguas da Rodada 34 (todas EST): a nota da IA de uma saída (20 pontos dos casos = 0 estrelas, 80 = 5), os pesos da versatilidade e da segurança, a distância mínima entre saídas (12) e o z dos ramos (2) | `docs/rodada-34.md`, Partes 4 e 5 | com 12, as saídas de estilo do Ornn viraram uma só; com 0, saem quatro saídas quase iguais | `guias_7_3h.yml` › `qualidades`, `campanha` |
| 21/12/2026 | Nada no jogo: rodar os perfis de ameaça (Rodada 28) no banco real. `perfil_luta` está vazia, então os ramos das guias perguntam pela subclasse, e as notas por perfil das saídas ficam vazias | `docs/rodada-34.md`, Parte 5 | a rotina diária tem a etapa "perfis de ameaça": conferir por que ela não deixou lutas guardadas | `ThreatProfileService`; `tools/rotina_diaria.ps1` |
| 21/12/2026 | Nada no jogo: a lista de conferência da dificuldade (Rodada 35). Hoje: Lee Sin, Riven e Yasuo mais difíceis que Garen, Malphite e Annie; "punir o recurso" mais difícil que "trocar e recuar". Aumente ou corrija | `niveis_ia_7_3h.yml` › `conferencia` | a dificuldade de uma saída só aparece com 80% de acordo; hoje nem a ordem dos níveis passa nos de corpo a corpo | `docs/rodada-35.md`, Partes 2 e 4 |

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

