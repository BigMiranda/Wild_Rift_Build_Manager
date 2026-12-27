# Rodada 34 — A guia no centro ✅ (a prova do Ornn não passou)

Prompt: `docs/prompts/prompt-rodada-34-guias-no-centro.md`. Começou em 20/12/2026, às 21:03, na fila de domingo (item
18), sem o usuário olhando. O uso do dia acabou depois da Parte 3, e a rodada foi retomada em 21/12.

## Parte 1 — As saídas e as notas ✅ (`cdf7574`)
- Schema v51: `build_guide.saidas` e `build_guide.notas`.
- `Guide.Exit` e `Guide.Rule`. Uma folha `saida` aponta para uma saída. `Guide.exitsOn` dá as saídas do caminho, e
  `Guide.derivedExits` lê os caminhos de uma guia antiga como saídas sem nota: **uma guia antiga abre igual**.
- `GuideStars`: de 0,0 a 5,0, em passos de 0,1, pela régua do seed `guias_7_3h.yml`. A confiança (lutas e o intervalo
  de 95%) fica ao lado da nota, nunca dentro dela.
- O aviso "pelo simulador (ainda não confere com o real)" acompanha a nota da IA enquanto o veredito da calibração for
  "não acompanha".
- A leitura devolve as `saidas`, ordenadas pela nota no contexto (`qualidades.por_perfil`, quando houver).
- Na tela: os cartões das saídas (`components/guide/ExitCards.jsx`), a nota do usuário por saída e pela guia, a saída
  da vez acesa e "Nova saída deste caminho".

## Parte 2 — As condições por campeão e os grupos ✅ (`cdf7574`)
- Tipos novos de condição: `adversario_campeao`, `inimigos_campeao`, `aliado_campeao` (uma lista: qualquer um deles),
  `grupo`, `inimigos_grupo` e `aliados_grupo`.
- A biblioteca de grupos: tabela `guia_grupo`, `GuideGroupService`, `/api/guides/grupos` e
  `components/guide/GroupLibrary.jsx`. "Gerar os grupos da IA" monta um grupo por rótulo do perfil de rota e tipo de
  dano, com o motivo medido.
- A leitura explica a condição (`Guide.explain`/`why`, `Reading.porque`): "o adversário de rota é Darius (grupo: …)".
- O espelho JS e a fixture `frontend/test/guia-campeoes.json` são conferidos pelos dois lados.

## Parte 3 — As regras táticas na saída ✅ (`cdf7574`, `6d91d00`, `71da425`)
- O plano `punir_recurso` (recurso `punir`, seed `planos_7_3h.yml`): espera o avanço ou o salto do adversário (lidos da
  ficha dele) ou o Flash ficar em recarga, e entra. O relatório da luta mostra a janela: o recurso gasto, quando abriu
  e por que fechou.
- Ele está marcado `so_em_regras`: nunca vira estilo candidato, então os estilos e os perfis da Rodada 28 não mudam.
- **A Arena** lê uma saída (`Slot.guideExit`, senão a melhor da leitura): a build dela e o plano das regras no minuto
  da luta.
- **A partida simulada** (`MatchModel.Slot.guideExit`, `MatchService.guides`) joga a build da saída e o estilo de rota
  do plano das regras no começo da rota (`estilo_rota` de `planos_7_3h.yml`). O "punir o recurso" não tem estilo de
  rota, então nele a partida fica com o estilo da página, como antes.
- O "Como jogar" mostra as regras da saída.
- 🎯 `GamePlanTest.punishWaitsForTheDashAndGoesInWhileItIsOnCooldown`: o adversário gasta o avanço aos 6 s, com 10 s
  de recarga. O lutador não abre janela enquanto o avanço está pronto e entra enquanto ele está em recarga; a janela
  diz "o avanço (habilidade 3) do adversário está em recarga".

## Parte 4 — As qualidades medidas de cada saída ✅ (`71da425`)
`ExitQualities` (puro) e `ExitMeasureService`. Cada saída luta nos casos reais da Rodada 22 (rota, dupla, equipe e
fuga, contra os adversários de rota pela presença), com a build, a página, os feitiços, o propósito **e o plano** dela.
Para o plano, `RealCaseService.withPlan` marca a build. A chave do cache só muda para as builds com plano, então as
lutas guardadas das outras continuam valendo.

| qualidade | como sai (regras em `qualidades` de `guias_7_3h.yml`, EST) |
|---|---|
| efetividade | a nota média dos casos (0 a 100) |
| versatilidade | 100 − (desvio entre os adversários) − (média − pior décimo) |
| segurança | 0,6 × (% de lutas em que sobrevive) + 0,4 × (pior décimo) |
| carregar | 50 × (dano/s nas lutas de equipe ÷ a escala dps dos casos) |
| dificuldade | "não medida" até a Rodada 35 |

- A nota da IA é a efetividade na régua `qualidades.estrelas` (20 pontos = 0 estrelas, 80 = 5), com a confiança ao
  lado. A nota por rótulo do perfil do adversário vira `por_perfil`, que a leitura usa como a nota no contexto.
- **O nome** sai das qualidades: os rótulos das duas mais longe do meio ("versátil e segura", "carregadora,
  unidimensional"). Se o usuário renomear, `nome_manual` impede que a medida troque o nome.
- Na tela: "Medir as saídas" nos cartões (`POST /api/guias/saidas/medir`, um trabalho no sino).

**Diferença do prompt:** carregar usa o dano por segundo nas lutas de equipe na escala dos casos, e não a parcela do
time × o w da Rodada 27. As células dos casos não guardam o dano do time. Fica como pendência.

## Parte 5 — A IA monta a guia ✅ (`ed80100`)
`GuideCampaignService` e o cartão "Campanha de guias" em Admin › Campanhas (`components/GuideCampaignPanel.jsx`,
`/api/guias/campanha`). Por campeão:
1. **Os troncos** do trilho (Rodada 33): os guardados pela campanha de troncos ou, sem ela, calculados na hora sem a
   sugestão do simulador. Os troncos são por arquétipo, não por propósito. Para um campeão de um arquétipo só, sai um
   tronco só.
2. **As saídas candidatas:** cada tronco sozinho, com os 2 estilos mais prováveis (página, propósito, plano) e com o
   terceiro item fechado trocado pelos 2 próximos itens mais comuns do arquétipo. O terceiro é o último item na mão aos
   minutos dos casos; trocar o último não muda nenhuma luta. Cada candidata é medida, e fica se não for dominada em
   tudo por outra e não estiver a menos de `distancia_minima` (12) de uma que ficou (`ExitQualities.keep`).
3. **Os ramos:** uma pergunta sobre o adversário de rota manda para outra saída só quando ela ganha da principal nas
   mesmas lutas daquele rótulo por mais que a sorte explica (z ≥ 2 na diferença pareada, ≥ 8 lutas, ≥ 2 pontos). No
   máximo 3 perguntas por caminho. A pergunta é pelo rótulo do perfil (`adversario_perfil`) e, sem perfis medidos,
   pela subclasse (`adversario_subclasse`). Uma candidata perto de uma que ficou, mas não dominada, pode ser o destino
   de um ramo: o ganho no contexto dá a ela um lugar.
4. **As notas da IA** e uma frase por ramo: "Adversário de rota com a subclasse "Mago de batalha": … rende +6,1
   pontos … em 8 lutas pareadas (z 2,4)".

A guia é salva como "&lt;campeão&gt; · guia da IA", `origem: ia` e marcada para a exportação. A da IA anterior do mesmo
campeão é trocada, e as do usuário ficam.

**Diferenças do prompt:**
- Os ramos não usam a montagem por casos (`GuideAssembly`) nem os tipos por campeão e por grupo. Com 4 adversários no
  orçamento rápido, um campeão sozinho tem 8 lutas, e nenhum ramo por campeão passaria da sorte. Os grupos da IA são os
  rótulos do perfil, que a pergunta já usa.
- `perfil_luta` está **vazia** no banco real e na cópia de 20/12: os perfis de ameaça da Rodada 28 nunca rodaram
  aqui. Por isso a pergunta cai na subclasse. Fica como pendência rodar os perfis (a rotina diária tem a etapa).

## Parte 6 — A prova do Ornn ❌ (`ed80100`)

`GuideProofReportTest` (opcional, `-Dguide.proof=<banco>`), numa cópia do banco de 20/12 (`data/r31/base.db`),
orçamento rápido. A guia é montada na semente 1 e provada na semente 2, em partidas que ela não viu.

Foram 224 lutas, em cerca de 60 s. **A prova não passou: 2 dos 4 pontos.**

| ponto | resultado | medida |
|---|---|---|
| a guia ganha do tronco | ❌ | nenhum ramo passou da sorte, então a guia é o tronco: nota 60,8 contra 60,8, Δ 0, em 32 lutas |
| a IA ganha das regras táticas | ✅ | class:Tanque, 77,0 contra 70,4, no banco db667e6e61d45823 |
| os itens no trilho | ✅ | 100% (6 itens) |
| as saídas têm nome | ❌ | 1 saída só, "Versátil e de apoio" |

O Ornn tem um arquétipo só no trilho, então tem um tronco só. As candidatas e o que houve com cada uma:

| candidata | runa | plano | efetividade / versatilidade / segurança / carregar | destino |
|---|---|---|---|---|
| Versátil e de apoio | Aperto dos Mortos-Vivos | trocar_recuar | 64,2 / 81,7 / 63,6 / 20,1 | fica |
| Tanque | Suserano do Gelo | trocar_recuar | 63,7 / 85,5 / 66,1 / 20,4 | perto demais (distância 4,6) |
| Variação (Égide no lugar do Coração de Aço) | Suserano do Gelo | trocar_recuar | 63,2 / 82,4 / 62,8 / 21,2 | perto demais (1,8) |
| Variação (o 2º item mais comum) | Suserano do Gelo | trocar_recuar | 62,9 / 83,3 / 64,7 / 18,8 | dominada pela "Tanque" |
| Tanque · Aperto | Aperto dos Mortos-Vivos | segurar | 58,7 / 77,7 / 66,7 / 22,2 | perto demais (7,8) |

**A guia do Ornn** (a saída que ficou): Desespero Eterno, Armadura de Espinhos, Mobilização Blindada, Coração de
Aço, Duplaguarda de Amaranto e Bastião da Montanha. Propósito "linha de frente que inicia", Aperto dos Mortos-Vivos,
plano "trocar e recuar". Nota da IA ★3,7 (de 3,4 a 4,0, 32 lutas).

**A guia de reserva** (a que a campanha salva quando a prova não passa: distância mínima 0 e sem ramos) tem 4 saídas:

| saída | runa | plano | nota da IA |
|---|---|---|---|
| Versátil e de apoio | Aperto | trocar_recuar | ★3,7 |
| Versátil e segura | Suserano | trocar_recuar | ★3,6 |
| Versátil e de apoio (2) | Suserano, com a Égide de Fogo Solar no lugar do Coração de Aço | trocar_recuar | ★3,6 |
| Versátil e segura (2) | Aperto | segurar | ★3,2 |

**Por que não passou:**
- No orçamento rápido, as saídas do Ornn diferem em menos de 8 pontos nas quatro qualidades.
- Com 4 adversários e 8 lutas por rótulo, nenhuma diferença por contexto passa de z 2.
- A prova também rodou perguntando pela subclasse (os perfis não existem no banco), e deu o mesmo resultado.

A campanha dos outros campeões espera a prova passar, ou o "forçar" do usuário no cartão.

## Parte 7 — A guia nas partidas ✅ (`6146b13`)
- **Na partida real** (Partidas › Partida, aba "Guias", `components/GuideReadings.jsx`, `GET /api/partidas-reais/{id}/guias`):
  para cada jogador, a guia do campeão (a da IA primeiro, senão a mais nova), lida contra os adversários reais. Mostra
  a saída da vez (ou o ramo de uma guia sem saídas) ao lado da build jogada. "E se (equipe)" e "só a rota (3, 6, 10
  min)" levam a comparação para a aba Simular: a luta de equipe, ou o duelo com o adversário de rota aos 3, 6 e 10
  minutos (o modo `duelo` da Rodada 29).
- `WhatIfService` joga a saída de uma guia com saídas (`Change.saida`, senão a primeira da leitura), e o
  `Resolved` diz qual (`saida`, `saida_id`).
- **Na Arena:** ao lado da guia, escolher uma saída ou "a guia escolhe pelo adversário".
- **Em Build › Guias, "aplicar às minhas partidas reais":** o resultado traz `por_saida`, ou seja, em quantas partidas
  cada saída seria a da vez e o Δ dela contra a build real.

## Parte 8 — Fechamento
- `PublicExportTest` confere que as saídas e as duas notas saem com a guia marcada, e que a biblioteca de grupos sai
  também. As partidas reais continuam fora (`PublicExporter.DROPPED`).
- Suíte inteira: 802 testes, 0 falhas, 34 pulados. Depois dela mudaram só a campanha (as perguntas por subclasse) e o
  teste da exportação, e as classes dessas mudanças passaram de novo.
- `npm run build` limpo; `npm test`: 71 testes, 69 passaram, 0 falhas.
- A tela não foi aberta no navegador nesta rodada (a noite de domingo seguiu sem o usuário).

## Suposições (sem o usuário olhando)
- Carregar = o dano por segundo nas lutas de equipe, e não a parcela × w (Parte 4).
- Ramos por perfil, ou por subclasse sem perfis. Não por campeão nem por grupo (Parte 5).
- O ponto "a IA ganha das regras táticas" lê a matriz do banco de validação da Rodada 21 (a IA em uso, do campeão ou
  da classe), e não as medidas do propósito: o cache dos casos reais não tem o cérebro na chave. A Rodada 30 não tem
  IA de time.
- As réguas (estrelas dos casos, pesos, distância mínima, z dos ramos) são EST, a rever com o usuário.

## Depois: guias que rendem (27/12/2026)

O usuário pediu para rodar a campanha mesmo com a prova reprovada, ver se ela serve nos outros campeões e dizer o que
melhorar "para conseguirmos criar guias úteis, ao menos melhores que as de hoje".

**Por que a campanha antiga não dava guia útil:**
- Cada pergunta era decidida com cerca de 8 lutas (4 adversários). A diferença entre duas builds varia de 5 a 15
  pontos de uma luta para outra, então só um ganho enorme passava da sorte, e o que passava era quase sempre sorte: os
  ramos que nasceram na prova dos outros campeões pioraram nas partidas não vistas (Hecarim −0,6, Kog'Maw −0,5,
  Maokai −1,0).
- Só o terceiro item era trocado, e aos minutos dos casos (10 e 18) ele mal está na mão. Botas e segundo item, nunca.
- Cada saída era lida pelo propósito do próprio estilo. Dois propósitos são duas réguas, e as notas não se comparam.
- Só perguntava sobre o adversário de rota, nunca sobre o time inimigo.

**O experimento** (10 campeões, 15 mil lutas, 128 por troca, escolha conferida em adversários que ela não viu): trocar o
segundo item muda a nota em até 5 pontos e o sinal se repete em partidas novas; trocar a build conforme o adversário,
por cima da melhor escolha, não rendeu nada (+0,0).

**Um erro no meio do caminho:** os troncos do trilho não têm página de runas. A primeira versão comparava a "build mais
usada" **sem runa nenhuma** com saídas que tinham runa (e, em 21 campeões, com outro jeito de jogar). A campanha
inteira deu +4,3 pontos em média, com absurdos como +23 no Twisted Fate só pela Agilidade nos Pés, e 64 das 106 runas
propostas não apareciam em nenhuma partida real do campeão. Nada disso foi guardado. A versão abaixo é a corrigida.

O contexto existe e vai na direção certa, mas é pequeno: resistência mágica contra 3 ou mais mágicos rende +0,9 ponto a
mais que contra os outros times. Nas 161 partidas reais também é fraco: só a resistência mágica contra time mágico
aparece (tanques z 2,7, assassinos 2,6, lutadores 2,3), e a conta toda mal passa do que a sorte daria.

**A montagem nova** (`GuideCampaignService`, seed `guias_7_3h.yml › campanha`):
1. Parte da build que os jogadores mais usam: o tronco do trilho com a página de runas e os feitiços mais usados nas
   partidas reais (do campeão, senão da subclasse; `ChampionExamples.loadouts`). Ela é sempre uma das saídas: "A mais
   usada". Primeiro se escolhe o jeito de jogar em que ela vai melhor, e todas as saídas jogam por ele.
2. Testa nela só o que jogadores reais usam: as outras runas principais do campeão, outros itens de segundo item (em
   duas builds do campeão, ou em uma quando ele tem menos de 8), outras botas e os outros arquétipos dele (duas
   builds, e só com itens que alguém comprou nele).
   Todas pela mesma régua: o propósito da build mais usada (a de suporte protege, a de tanque segura a linha). Medir
   pelo estilo mais provável, como antes, lia 13 controladores e 10 tanques como atiradores.
3. 64 lutas por candidata. As 4 melhores, e a melhor runa junto com o melhor item, lutam de novo em partidas novas.
4. A principal é a de maior ganho que passa da sorte (z 2) e se repete nas partidas novas. Senão, é a mais usada.
5. Um ramo pergunta sobre o adversário de rota ou sobre o time inimigo (3 ou mais de um tipo de dano, 2 ou mais de uma
   classe) e pede z 2,5 em 16 lutas ou mais.
6. A saída tem o nome do que muda ("Com Ecos de Helia de 2º item") e mostra o ganho, o erro e as lutas.
7. A árvore mostra as runas, os feitiços e as compras em ordem de cada caminho, e a pergunta vem onde a build muda.
8. A guia nasce **privada**. Antes ela nascia marcada para o site.

**A prova mudou:** o primeiro ponto compara a guia com a build mais usada (antes, com a própria saída principal, o que
reprovava toda guia sem ramos), em partidas **e adversários** que ela não viu, e pede z 2. Os outros três são os mesmos.

**O resultado nos 144 campeões** (27/12/2026, com 213 partidas reais; medido em partidas simuladas e adversários que a
guia não viu, contra a build mais usada):

| | |
|---|---|
| Ganho médio | +1,6 ponto |
| Ganham por mais que a sorte (z 2) | 55 |
| Perdem por mais que a sorte | nenhuma |
| A build principal muda | 73 campeões (+3,0 em média; Amumu e Vi não confirmaram) |
| Mudam conforme o inimigo | 9 (só Aurora acima da sorte) |
| Passam nos quatro pontos da prova | 22 |

Nos outros 71 a build principal é a mais usada, com as runas e os feitiços reais. O que mais aparece nas trocas é
penetração de segundo item (Lembranças do Lorde Dominik em 14 campeões, Cajado do Vazio em 6). Conferido nas 144: nenhuma
saída com runa ou item que nenhum jogador real do campeão tenha usado, todas pelo mesmo plano, e nenhum mago, tanque ou
controlador medido como atirador. Foram guardadas no app como guias da IA e marcadas para o site, a pedido do usuário.

**O Golpear só para quem joga mais na selva.** Quem joga na rota divide as partidas entre vários pares de feitiços e quem
joga na selva tem um só, então a contagem simples dava Golpear a 7 campeões em que ele não é maioria: Yone, Gwen, Shen,
Volibear, Dr. Mundo, Skarner e Rumble. Agora o par sai com Golpear só quando mais da metade das partidas reais dele o
tem; senão, é o par mais usado sem ele (`ChampionExamples.pair`). As 7 guias foram refeitas, e a tabela acima já as
conta: Dr. Mundo e Rumble voltaram à build mais usada, e nas outras cinco a build principal ficou a mesma. As builds
delas ainda juntam partidas de rota e de selva.

**A escolha ainda balança.** A rodada anterior, do mesmo dia e com 161 partidas, deu quase os mesmos totais (+1,5; 52; 74),
mas a build mais usada mudou em 68 campeões com as 52 partidas novas. Nos 76 em que ela ficou igual, 17 trocaram de build
principal mesmo assim: há várias trocas quase empatadas, e a que sai em primeiro muda. O ganho sobre a mais usada é o que
se repete; qual das trocas é a melhor, nem sempre.

**Limite:** tudo isso é dentro do simulador, que ainda não acompanha as partidas reais ao nível de cada jogador. O apoio
de fora é modesto: os itens que ele prefere de segundo item tendem a ser os mais usados por jogadores reais (correlação
de postos 0,32 ± 0,13 em 10 campeões).
