# Rodada 29 — A partida real numa tela própria

Prompt: `docs/prompts/prompt-rodada-29-tela-da-partida.md`. Um commit por parte, testes limpos, sem push.

## Parte 1 — A tela da partida ✅

**Onde fica:**
- Um menu principal novo, **Partidas**, com duas abas: **Lista** (`#/partidas/lista`) e **Partida** (`#/partidas/12`).
- A aba Partida volta à última partida aberta.
- O endereço de uma partida tem o número dela; "Abrir em outra janela" abre o mesmo endereço sozinho.
- O fim de partida (Simulações › Draft e partida › Fim da partida) leva para lá de dois jeitos:
  - "Abrir em Partidas", ao lado do título da lista;
  - "Abrir a tela da partida", no placar de cada partida.

**A lista:**
- Filtros: o meu campeão, o campeão de qualquer jogador, resultado, tipo, patch, data (de/até) e estado.
- Ordena por qualquer coluna: data, resultado, meu campeão, tipo, patch, duração e estado.
- Cada linha mostra os dez campeões e as marcas: anotada, caminhos dados, simulações e acompanhada.

**O cabeçalho:**
- Resultado, data, tipo, patch, duração e o placar de abates (a soma dos "Abates de Campeões" de cada time).
- O estado da leitura e a partida acompanhada, quando ligada.
- A duração vem dos pontos do gráfico de ouro, um por minuto, e fica marcada como estimativa: o leitor não lê o relógio da partida.

**As abas:**

| Aba | O que mostra |
|---|---|
| Placar | Os 10 com todas as colunas de todas as visões (Geral, Equipe, Dano causado, Dano sofrido, Ouro, Visão, EXP), valor e %. Clicar no título ordena. O meu jogador e o adversário de rota aparecem em destaque. |
| Gráficos | As curvas de vantagem de ouro e de EXP. Os minutos de objetivo entram como linhas quando a anotação tiver o minuto; hoje ela não guarda, e a tela diz isso. |
| Dano | O dano de cada jogador por tipo (físico / mágico / verdadeiro) e as duas matrizes de quem bateu em quem, das dicas. Partidas sem dicas lidas dizem isso. |
| Equipamento | O placar da Rodada 24, com a correção da leitura (a borda de "corrigido pelo usuário"), sem o formulário. |
| Anotações | O formulário da Rodada 24, como está. |
| Análises | Os fatores fora do normal da partida em "o que pesa na vitória". Abaixo, a luta da calibração mais recente que lutou a partida contra o real, jogador por jogador (parcela simulada × real de dano, sofrido e cura, e quanto ficou vivo). Quando o último teste diz que a simulação ainda não acompanha, aparece o aviso da Rodada 25. |

**O adversário de rota:**
- É o da anotação (`oponente_rota`) quando houver.
- Sem ela, é o inimigo da mesma rota pela atribuição mais provável pelo meta (a mesma das lutas de rota da calibração), marcado "estimativa".

**Backend:**
- `arena/draft/RealMatchScreenService` e `api/RealMatchController` (`/api/partidas-reais`, `/{id}`, `/inventario`).
- Ficam fora do perfil `publico`, e as tabelas estão no `PublicExporter.DROPPED`.

### Nenhum campo fica de fora

A tela lê cada tabela de uma partida inteira (`RealMatchScreenService.TABLES`), todas as colunas, com os JSON já abertos. Um campo que o leitor passe a ler, ou uma coluna nova de outra rodada, chega à tela sem mexer no serviço.

O teste `RealMatchScreenTest`:
- preenche todas as colunas de todas as tabelas da partida, pelo esquema de hoje e não por uma lista fixa;
- confere que cada uma chega à resposta da tela com o mesmo valor;
- confere que nenhuma dessas tabelas sai na exportação pública.

O inventário (`GET /api/partidas-reais/inventario`, sobre as 74 partidas da cópia do banco):

| Tabela | Colunas | Chaves dos JSON |
|---|---|---|
| `partida_importada` | id, pasta, origem, coletado_em, data_hora, tipo, lido_em, resultado, meu_lado, meu_indice, graficos, nota, created_at, estado, sugestoes, patch, patch_manual, live_game_id | `graficos`: ouro e exp (escala, escala_texto, confianca_escala, pontos). `sugestoes`: por jogador, campeão, distância, fonte e opções. |
| `partida_importada_jogador` | partida_id, lado, n, campeao, medidas, confirmado | `medidas`: 7 visões com 35 colunas, as dicas de 6 visões e o equipamento (itens, runas, feitiços, com a distância da leitura). |
| `partida_anotacao` | partida_id, dados, updated_at | `dados`: oponente_rota, fase_rotas, impacto, momentos, builds, correcoes. |

As colunas das 7 visões:

| Visão | Colunas |
|---|---|
| Geral | Dano causado, Total de dano sofrido, Total de cura e Escudo, Participação em confrontos de equipe, Total de ouro |
| Equipe | Participação em confrontos de equipe, Total de cura e Escudo, Duração do Controle de Grupo, Participação no controle de Dragões, Roubos de Dragão |
| Dano causado | Dano, Multiplicador de conversão de dano, Abates de Campeões, Abates solo, Dano a estruturas |
| Dano sofrido | Total de dano sofrido, Dano pré-mitigação sofrido, Dano sofrido por morte, Taxa de mitigação de dano, Mortes de alto valor |
| Ouro | Total de ouro, Abates de Campeões, Abates de tropas, Abates de monstros, Torres destruídas |
| Visão | Placar de Visão, Sentinelas posicionadas, Sentinelas destruídas |
| EXP | EXP total, Abates de Campeões, Abates de tropas, Abates de monstros, Assistências |

### Campos que o leitor ainda não lê

O relatório do jogo tem estes dados, mas eles não chegam ao banco:
- **As mortes de cada jogador:** o "K/D/A" do placar. Hoje só há abates e assistências, nas visões de Dano causado e EXP.
- **O nível final e a duração exata:** a duração é estimada pelos pontos do gráfico.
- **A nota / MVP** de cada jogador.
- **Os objetivos de cada time com o minuto:** dragões, arauto, barão e torres. Sem eles, os gráficos não marcam objetivos.
- **A ordem e os minutos das compras:** o jogo não mostra; é o que a Parte 2 pede ao usuário.
- **O nome dos jogadores:** fica de fora de propósito, por privacidade.

## Parte 2 — Detalhes fornecidos pelo usuário ✅

**O editor do caminho:** na aba Equipamento, abaixo do placar, a lista "O caminho das builds" tem os 10 jogadores. Cada um mostra:
- se o equipamento está "lido" ou "corrigido pelo usuário";
- se tem caminho dado, e se esse caminho ainda termina na leitura.

"Dar o caminho" abre o editor (`components/PathEditor.jsx`):
- a ordem dos itens, pelas setas;
- o minuto em que cada um fechou (opcional);
- os componentes comprados no meio, escolhidos da receita do item como na loja;
- a ordem das habilidades (opcional).

**A sugestão inicial** (`GET /api/partidas-reais/{id}/caminho/{jogador}/sugestao`):
- **A ordem:** a mais provável do modelo de progressão (Rodada 19) que termina na build lida. É a mesma ordem que a calibração já usava (`RealCalibrationService.estimatedOrder`). Quando a partida não pode ser lutada, fica a ordem da leitura.
- **Os minutos:** pelo ouro total do jogador espalhado igualmente pela partida, a partir do ouro inicial. É o relógio linear da progressão, porque o gráfico do jogo traz só a vantagem do time, não o ouro de cada um.
- Tudo aparece marcado EST até o usuário mudar ou "Confirmar como está".

**A regra de salvar (no servidor, `UserPathService.checked`):**
- Os itens finais do caminho têm de ser os lidos ou os corrigidos, bota incluída, como multiconjunto.
- As runas e os feitiços têm de ser os lidos; um caminho sem eles recebe os lidos.
- Se não forem, a resposta é 400 e diz o que difere ("itens finais: faltam X e sobram Y"), apontando para "corrigir item/runa lido".
- O servidor também recusa um componente fora da receita do item e minutos que voltam.

**Corrigir a leitura continua sendo outra coisa:**
- É o clique no ícone do placar: a `correcoes` da anotação, com a marca "corrigido pelo usuário".
- Salvar um caminho nunca muda a leitura, e corrigir a leitura nunca muda o caminho.
- Um caminho que a correção deixou para trás aparece como "o caminho não termina mais na leitura" e deixa de ser usado até ser salvo de novo.

**Onde fica:**
- A tabela `partida_detalhe_usuario` (esquema v42): partida, jogador, caminho em JSON, autor "usuario", criado_em, atualizado_em e patch.
- Uma linha por jogador.
- Fica no `PublicExporter.DROPPED` e entra na tela pelo `TABLES`, então o teste do inventário já cobre as colunas dela.

**Quem usa:**
- **A calibração (`RealCalibrationService`):**
  - **Com o caminho do usuário:** um caminho que termina nos itens da luta substitui a estimativa. Com minutos, as lutas antes do fim (variante B) seguram os itens fechados até aquele minuto; sem minutos, valem a ordem do usuário e o relógio de ouro.
  - **O que o resultado registra:** cada jogador leva `caminho: usuario | estimativa`, e o resultado conta `caminhos_usuario`. A aba Análises mostra qual foi usado.
- **As simulações da Parte 4** partem do mesmo jogador da calibração, então usam o mesmo caminho.

**Testes (`UserPathTest`):**
- Um item final diferente é recusado e diz o que falta e o que sobra; a mesma build em outra ordem é aceita.
- Runas diferentes, um componente fora da receita e minutos que voltam também são recusados.
- Corrigir a leitura marca "corrigido pelo usuário" e não mexe no caminho salvo, que passa a "não termina mais na leitura".
- A calibração luta com a ordem e os minutos do usuário.

## Parte 3 — "Abrir em…" ✅

O cabeçalho da partida ganhou a barra "Abrir em…" (`components/OpenIn.jsx`). Ela tem um seletor de jogador (você por padrão) e quatro destinos.

**Arena: duelo de rota.**
- O jogador luta contra o adversário de rota real: o que você informou nas anotações, senão o das rotas estimadas.
- `GET /api/partidas-reais/{id}/arena/{jogador}?modo=duelo` monta o cenário.

**Arena: 5 × 5.**
- É a luta da calibração: os mesmos lugares e a semente 0.
- Mesma rota, com `modo=time`.
- Diferença da calibração, nos dois modos da Arena: o cenário de tela não pode carregar os itens fixos dela (`holdItems` não vai para o JSON). Por isso cada lutador leva a build da partida no último minuto, comprando com o ouro real.
- A build aparece na Arena como "(não salva)". Antes, a Arena dizia "sem itens" para toda build avulsa; agora só diz isso quando a build não tem compras.

**Partida simulada.**
- Os dez jogadores entram com as builds da partida, sem salvar nada, cada um na sua rota estimada e com o limite igual à duração da partida.
- O que mudou por baixo:
  - `MatchModel.Slot.build`: um assento aceita uma build avulsa, como as da campanha (Rodada 14).
  - A tela `Match.jsx` recebe os assentos pelo evento `ornn-match-load` ou pelo seu `localStorage`, num grupo "Da partida real N".
- **Limite importante** (retirado em 17/12/2026, veja "Depois: a partida simulada com as fichas C e D"): a partida simulada só joga campeões com ficha A ou B (hoje 11 campeões). Nas 74 partidas atuais, só 16 têm ao menos um campeão jogável de cada lado.
  - Quando um lado não tem nenhum, o botão avisa antes de abrir e lista quem fica fora, sugerindo a Arena 5 × 5.
  - Nos assentos, quem não joga aparece marcado.

**Planejador.**
- A build do jogador abre como rascunho: fica fora da lista até "Salvar", e a nota leva a origem ("Da partida X (data), jogador Y (campeão). Caminho: …").
- Ao salvar, vai para uma pasta privada, nunca uma marcada para a versão pública.
- O que a build carrega:
  - as runas e os feitiços lidos;
  - `matchEnd` igual à duração da partida;
  - ouro por minuto = (ouro total − 500) / minutos, e experiência por minuto = 700 × a EXP do jogador ÷ a média da partida (corrigido em
    22/12/2026: a "EXP total" da tela está em outra escala, e dividida pelos minutos dava nível 15 antes dos 2 minutos);
  - as compras do caminho do usuário, quando existe: os componentes antes do item, e os minutos dados como "momentos de compra" (o item não sai antes deles);
  - sem caminho, a ordem estimada.
- A ordem das habilidades dada vira `skillLevels`.
- O endpoint é `GET /api/partidas-reais/{id}/build/{jogador}`.

**Testes (`RealMatchOpenTest`):**
- A build traz a origem, o ouro real e os minutos como momentos.
- O duelo põe o jogador contra o adversário informado; o 5 × 5 tem 10 lutadores.
- A versão de tela dá a build de cada lutador no minuto final.
- A partida simulada roda com as dez builds avulsas sem criar nenhuma build.

## Parte 4 — "E se" para até os 10 jogadores ✅

A aba **Simular (e se)** da partida (`components/WhatIfPanel.jsx`, `arena/draft/WhatIfService.java`).

**Variantes por jogador.** Cada jogador pode ganhar uma variante:
- outros itens, até 6;
- outra ordem dos mesmos itens;
- outras runas ou feitiços;
- uma **build salva** do campeão: os itens finais da build (os que não são componente de outro, até 6), mais as runas e os feitiços dela;
- uma **guia** lida contra os adversários reais desta partida (`GuideService.reduce` com `DraftContext`), que dá os itens e as runas do ramo lido.
  - O contexto da guia: os campeões inimigos, o adversário de rota, a rota, o minuto final e o ouro do jogador.
  - O resultado diz qual ramo foi lido ("quando…"), ou que foi o núcleo.

O servidor recusa um nome desconhecido, mais de 6 itens e uma ordem com outros itens.

**Modos.**
- **5 × 5 (calibração):** as mesmas lutas da calibração (as etapas da variante dela, hoje a B: 1/3, 2/3 e o fim), mesmos cenários e sementes.
- **Duelo de rota:** um jogador contra o adversário de rota real nos minutos pedidos (padrão 6, 10 e 15). Os itens em cada minuto são os do caminho até ali (`itemsAt`).
- **Partida simulada:** as dez builds avulsas. Só jogam campeões com ficha A ou B.

**Quantas simulações.**
- Com k jogadores mudados, a conta é "todos juntos" mais "cada um sozinho": k + 1 simulações por semente.
- Com k = 1, "sozinho" é igual a "juntos" e roda uma vez só.
- A simulação das builds reais roda nas mesmas sementes e fica em cache: uma segunda simulação da mesma partida e modo só roda as variantes.

**Medidas.** Cada uma tem a média e o intervalo de 95% nas sementes (t de Student):
- **Por jogador, nas lutas:** dano, sofrido, cura + escudo (a medida da calibração, "dada"), as parcelas do lado em cada uma, a vida restante e as mortes.
- **Do seu lado:** vitória, vida restante e tempo até o primeiro abate.
- **Na partida simulada:** abates, mortes e ouro por jogador, a vitória e a duração.

A vida restante pediu uma medida nova na Arena: `vida_final` e `vida_max` nas linhas medidas. São descritivas, fora da impressão digital das goldens, que continuam iguais.

**Comparação.**
- Cada cenário é comparado com a simulação das builds reais, **semente a semente** (Δ = variante − real, pareado), com o intervalo do Δ.
- Os números reais da partida ficam numa coluna ao lado.
- A tela diz que simulado × real não é comparação de variantes.
- **O ⚠ ao lado do Δ:** marca as medidas que a calibração não acompanha. A fonte é a última rodada da calibração no conjunto de teste (senão a última de todas):
  - **dano, sofrido e cura:** acompanha quando o Spearman fica no mínimo (0,5) e acima da melhor linha de base pelo intervalo inteiro;
  - **vitória:** acompanha quando os acertos da calibração passam a maioria.
- As outras medidas não têm calibração.
- Verde ou vermelho: o intervalo inteiro do Δ acima ou abaixo de zero.

**Como trabalho em segundo plano.**
- **Antes de rodar:** "Estimar o custo" mede uma simulação real (a semente 0, que fica guardada) e mostra o número de simulações e o tempo.
- **Rodando:**
  - roda numa fila própria, com as lutas em paralelo;
  - aparece no sino com o progresso.
- **Retomar:** cada cenário e semente é salvo assim que termina, em `partida_simulacao.parcial`. Um trabalho perdido num reinício aparece como "interrompida", e "retomar" continua de onde parou.
- **Cancelar:** também é possível.

**Guardar.**
- **Com nome:** "salvar com nome" guarda a simulação como uma simulação privada da partida.
- **Como detalhe do usuário:** uma variante só vira detalhe do usuário ("usar como caminho") quando muda apenas a ordem, porque só então termina na build lida. A regra do caminho (Parte 2) recusa o resto.
- **Reusar:** "reusar" carrega o pedido de uma simulação antiga no formulário.

**Onde fica:**
- A tabela `partida_simulacao` (esquema v43): pedido, estado, feitas/total, parcial, resultado, nome e erro.
- Fica no `PublicExporter.DROPPED` e entra na tela da partida pelo inventário.
- As rotas ficam em `/api/partidas-reais/{id}/e-se` (`estimativa`, `POST`, `GET`) e em `/api/partidas-reais/e-se/{sid}` (`cancelar`, `retomar`, `nome`, `caminho/{jogador}`, `DELETE`).

**Medido na cópia do banco:** na partida 10 (Ornn), uma simulação do 5 × 5 leva cerca de 4,3 s; 3 sementes com uma variante dão 6 simulações.

**Testes (`WhatIfTest`):**
- Uma variante igual à build real dá Δ zero em todas as medidas, com as mesmas sementes.
- 2 jogadores mudados dão 3 simulações por semente (total 8 com as reais em 2 sementes) e os cenários juntos / a1 sozinho / i2 sozinho. A segunda estimativa só conta as variantes.
- Só a variante de ordem vira caminho; uma ordem com outros itens é recusada.

## Parte 5 — Propostas de mudança de build ✅

Uma aba nova na tela da partida, **Propostas**: para o meu jogador (e, escolhendo na lista, para qualquer outro), as
alternativas perto da build real, cada uma lutada contra a build real nas mesmas sementes.

**As candidatas (`ProposalService.candidates`), todas no contexto da partida** (os inimigos reais, os itens que o
jogador tem):
- **um item:** cada item acabado trocado pelo que a progressão natural (Rodada 19) compra em seguida tendo os outros,
  contra estes inimigos. A progressão já lê a Descoberta (os kits padrão, ranqueados e nichos), as builds salvas, a meta
  e as guias. Só entram itens do conjunto da calculadora (acabados, aprimorados, sem bota). Um item novo já proposto
  para outro espaço cede a vez ao seguinte daquele espaço, para a lista não repetir o mesmo item em todo lugar;
- **bota:** as outras botas, do mesmo jeito;
- **dois últimos itens:** trocados por um par, como no caso do Ornn da Rodada 22 (o primeiro pela progressão depois dos
  outros, o segundo depois do primeiro; até 3 primeiros × 2 segundos, ordenados pela probabilidade do par);
- **ordem dos dois últimos:** a mesma build, com os dois últimos na outra ordem;
- **runa essencial e secundária:** as que os kits da Descoberta e as builds salvas do campeão mais usam. A secundária
  nunca vem da árvore primária da página.
- **Rodada 28:** ainda não rodou, então não há respostas dela para aplicar.

Por tipo, no máximo: 3 pares, 2 botas, 4 itens, 1 ordem, 2 essenciais, 2 secundárias. O limite do pedido ("Candidatas",
padrão 14) as toma um tipo por vez, então um limite pequeno ainda tem todos os tipos.

**O propósito (Rodada 22).** Cada candidata que muda itens tem a coerência com o propósito do campeão. Fora do propósito,
ela só aparece como **ciência**, e só se vencer a melhor coerente pela margem `margem_ciencia` (5 pontos do critério,
em pontos percentuais). Runas e ordem não mudam os itens, então o propósito não as julga.

**Como luta.** Cada candidata é a variante da Parte 4 (`WhatIfService.variant`) só no jogador escolhido:
- **modos:** as lutas de 5 × 5 da calibração (padrão) ou o duelo de rota nos minutos escolhidos;
- **sementes:** 3 por padrão, as mesmas da build real. A build real usa o mesmo cache da Parte 4 (`WhatIfService.base`),
  então uma partida já simulada não luta a real de novo;
- **critério:** o Δ pareado da vida que sobra do lado (no duelo, a do jogador); o Δ de vitória desempata;
- **motivo medido:** toda medida do jogador ou do lado cujo intervalo do Δ (95%, pelas sementes) não contém o zero. O ⚠
  da calibração (Parte 4) aparece também aqui.

**A tela:**
- "Ver candidatas e custo": a tabela das candidatas (tipo, mudança, propósito, origem) e o custo;
- "Lutar as propostas": um trabalho como os outros (o sino, cancelar, retomar);
- **o resultado:** as 3 melhores coerentes, com o Δ, o intervalo e o motivo; a ciência à parte, com a margem; "todas as
  candidatas lutadas" numa tabela;
- **"Aplicar como variante (e se)":** leva a troca para a aba Simular, com os itens e a ordem já preenchidos.

**Onde fica:**
- a tabela `partida_proposta` (esquema v44): jogador, pedido com as candidatas, estado, feitas/total, parcial,
  resultado, erro;
- fica no `PublicExporter.DROPPED`, entra no inventário da tela (`propostas_salvas`) e a lista conta `propostas`;
- as rotas: `/api/partidas-reais/{id}/propostas` (`estimativa`, `POST`, `GET`) e `/api/partidas-reais/propostas/{pid}`
  (`cancelar`, `retomar`, `DELETE`).

**Medido na cópia do banco, partida 10 (o Ornn do usuário):**
- 14 candidatas: 3 pares no lugar de Máscara Abissal e Colete Espinhoso, Botas Galvanizadas de Aço e Passos de
  Mercúrio no lugar da Mobilização Blindada, 4 itens, a ordem, Aperto dos Mortos-Vivos e Ímpeto Gradual no lugar do
  Suserano do Gelo, 2 secundárias. Todas as de itens ficaram coerentes (coerência de 84 a 92);
- 45 simulações (14 × 3 e as 3 da real) em cerca de 1 min;
- as 3 melhores: Virtude Radiante e Manto da Meia-noite no lugar dos dois últimos (+9,8 pp de vida do lado), Armadura
  de Espinhos no lugar do Colete Espinhoso (+7,2 pp) e Manto da Meia-noite e Armadura de Espinhos nos dois últimos
  (+6,1 pp). **Com 3 sementes, nenhum intervalo excluiu o zero:** o motivo diz "nenhuma medida mudou além do ruído".
  Para separar as candidatas, é preciso mais sementes (o custo cresce em linha).

**Teste (`ProposalTest`), no Ornn do `UserPathTest`** (Coração de Aço, Égide de Fogo Solar, Botas Galvanizadas de Aço):
- as candidatas incluem os dois últimos (trocando os dois e mantendo a bota), a bota (só a bota muda) e a ordem;
- o trabalho no duelo, com 3 candidatas e 2 sementes, faz 8 simulações. Ele devolve até 3 melhores, todas com Δ pareado
  em 2 sementes, intervalo e motivo; nenhuma fora do propósito entre as melhores;
- a proposta fica guardada com a partida (a tela a lê em `propostas_salvas`).

## Parte 6 — Aplicar uma build ou guia às partidas reais ✅

**Onde:** "Aplicar às minhas partidas reais" (`components/ApplyToRealMatches.jsx`), um painel que abre por clique:
- **Builds:** na prévia da build escolhida;
- **Build:** na seção de testes da build aberta (a de "Testar na Arena"), quando a build está salva;
- **Guias:** na guia aberta, antes de "Avaliar".

O resumo da última aplicação fica no título do painel: "3 partidas, melhor em 3; Δ +13,8% [1,2%; 26,5%] · vitória
+16,7%".

**Como funciona (`ApplicationService`):**
- **as partidas:** as confirmadas em que o usuário jogou o campeão da build (ou da guia). Por padrão, todas; dá para
  marcar só algumas. As que a calibração não pode lutar aparecem apagadas, com o motivo;
- **em cada partida:** o jogador do usuário recebe a build como variante da Parte 4. Uma guia é lida contra os
  adversários reais daquela partida (`Guide.reduce` com o draft dela), então cada partida pode ler um ramo diferente;
- **o modo:** o 5 × 5 da calibração ou o duelo de rota, nas mesmas sementes da build real. A build real sai do cache
  da Parte 4;
- **por partida:** o Δ pareado da vida que sobra do lado (no duelo, a do jogador), o da vitória, e o dano, o sofrido e
  as mortes do jogador; a leitura (de onde veio, os itens, o ramo da guia);
- **o resumo:** em quantas partidas teria ido melhor (Δ médio acima de zero), o Δ médio sobre as partidas e o
  intervalo, com as partidas como amostra.
- **uma partida que falha** (por exemplo, uma guia sem itens naquela partida) fica de fora, com o motivo, e as outras
  seguem.

**Onde fica guardado:**
- `aplicacao_partida` (esquema v45): o alvo (build ou guia, id, nome, campeão), o pedido, o estado, feitas/total, o
  parcial por partida / cenário / semente (para retomar) e o resultado;
- `aplicacao_partida_jogo`: uma linha por partida, com o alvo, a leitura e o Δ. A tela da partida a lê pelo inventário
  (`aplicacoes`) e a mostra na aba **Análises**, em "Builds e guias aplicadas a esta partida";
- as duas tabelas ficam no `PublicExporter.DROPPED`;
- as rotas ficam em `/api/partidas-reais/aplicacoes`: `partidas?build=|guia=`, `estimativa`, `POST`,
  `GET ?build=|guia=` (a lista com os resumos), `{aid}`, `{aid}/cancelar`, `{aid}/retomar`, `DELETE {aid}`.

**Medido na cópia do banco:** "Big Carry v6" em 3 das 21 partidas do Ornn, 2 sementes: 12 simulações, cerca de 25 s.
Melhor nas 3, Δ médio +13,8 pp de vida do lado [1,2; 26,5]. Por partida, com 2 sementes, nenhum intervalo exclui o zero.
O banco do usuário não tem guias salvas; a leitura de uma guia por partida fica no teste da Parte 8.

**Corrigido ao abrir a tela:** com o painel aberto, trocar de build mantinha a lista de partidas da anterior. A lista
agora fica guardada junto da build (ou guia) a que pertence.

**Teste (`ApplicationTest`):** uma build do Ornn aplicada a 2 partidas no duelo, com 2 sementes:
- faz 8 simulações (2 partidas × build real e aplicada × 2 sementes);
- dá o resumo sobre as 2 partidas e o Δ pareado de cada uma;
- fica na lista da build com o resumo, e a tela de cada partida a mostra;
- uma partida que não é do usuário com o campeão é recusada.

## Parte 7 — Mais simples de usar ✅

**O inventário e a proposta:** `docs/proposta-simplificar.md`.
- **O inventário:** 6 menus e 34 sub-abas, os painéis dentro delas e os caminhos repetidos. As partidas reais estão em
  dois lugares; comparar, em três; buscar builds, em três.
- **A proposta:** 24 sub-abas em vez de 34, por agrupamento, sem tirar nada do app. Partidas reúne tudo das partidas
  reais e o Draft ao vivo, e os endereços antigos continuam abrindo.
- **Espera o usuário:** a proposta está em `docs/prompts/pendencias-usuario.md`, na seção nova "Decisões de interface".
  Pode ser aprovada item por item.

**Aplicado agora, por ser seguro:**
- **Voltar (`navigateFrom` em `router.js`, `components/BackBar.jsx`):** um link que cruza de tela guarda de onde veio.
  Na barra das sub-abas aparece "← voltar: partida 10" (ou "a calibração", "a aplicação", "Draft e partida"), até o
  usuário voltar ou fechar com ×. Fica guardado só na sessão do navegador.
- **Os links "abrir em…":**
  - os quatro botões da partida (Arena duelo, Arena 5 × 5, partida simulada, planejador) passam a guardar a volta;
  - a calibração ganha "abrir a partida" em cada luta e em cada partida deixada de fora;
  - a lista de uma aplicação (Parte 6) abre cada partida;
  - "abrir a tela" das partidas reais, em Draft e partida.
- **A tela da partida no menu principal:** já estava, em Partidas › Lista / Partida, desde a Parte 1.

**Conferido na tela:** na partida 10, "Arena: duelo de rota" abre a Arena com "← voltar: partida 10" na barra. O
clique volta à partida e a barra some. Nenhum erro no console.

## Parte 8 — Fechamento ✅

**Os testes pedidos, onde estão:**

| o que | teste |
|---|---|
| todo campo guardado chega à API da tela (o inventário) | `RealMatchScreenTest` |
| salvar detalhes com outro item final é recusado; com o mesmo fim, aceito | `UserPathTest` |
| corrigir a leitura marca "corrigido pelo usuário" e não mexe nos detalhes | `UserPathTest` |
| uma variante igual à build real dá Δ zero nas mesmas sementes | `WhatIfTest` |
| "todos juntos" × "cada um sozinho" com 2 jogadores: 3 simulações por semente | `WhatIfTest` |
| a Parte 5 considera os dois últimos itens e a bota no Ornn | `ProposalTest` |
| uma guia aplicada a duas partidas com adversários de perfis diferentes lê ramos diferentes | `ApplicationTest` (novo nesta parte) |
| nada da partida, dos detalhes, das variantes, das propostas nem das aplicações sai na exportação | `PublicExportTest` (novo nesta parte) e `RealMatchScreenTest` |

- **A guia em dois perfis:** uma guia do Ornn com o ramo "3 ou mais inimigos Mago" (Égide de Fogo Solar), senão a Força
  da Natureza. Aplicada a uma partida com um mago (Lux) e a outra com três (Lux, Annie, Brand), lê a Força da Natureza
  na primeira e a Égide na segunda, e o ramo lido aparece com nome.
- **A exportação:** o teste põe uma partida com uma linha em cada tabela privada (jogadores, anotação, detalhes,
  simulação, proposta, aplicação) antes de exportar. Nenhuma dessas tabelas existe na cópia pública.

**Corrigido nesta parte:** o "e se" com uma guia mostrava o ramo lido sempre vazio. A guia reduzida já não tem
condições; agora a ordem lida é procurada entre os caminhos da guia inteira, e o ramo vem de lá (vazio = o núcleo).

**A conferência final:**
- **backend:** `./mvnw test`: 663 testes, 0 falhas, 30 pulados (os opcionais);
- **frontend:** `npm run build` limpo e `npm test` 22/22;
- **telas, na cópia do banco:** Propostas (partida 10), "aplicar como variante", Builds › aplicar às partidas reais,
  Análises da partida 3 com a aplicação, "← voltar" depois da Arena. Nenhum erro no console.

**Os campos que o leitor ainda não lê** estão na Parte 1, em "Campos que o leitor ainda não lê".

## Depois: a partida como no jogo e a confirmação geral (13/12/2026)

O pedido do usuário depois da rodada:
- nada de confirmar itens e campeões partida por partida: uma confirmação geral, clicando só no caso que destoa;
- clicar num item mostra o detalhe dele na partida, com a descrição e os status;
- em vez de tabelas secas, uma cópia do que o jogo mostra, mais o que o app sabe.

**A confirmação geral** (`components/ReadingReview.jsx` em Partidas › Lista, `readingCheck.js` puro):
- **Um botão** confirma todas as partidas que esperam (`POST /api/partidas-importadas/confirmar-todas`), como foram
  lidas e com as correções já feitas. A partida com campeão faltando fica de fora e é listada.
- **Antes, só os casos que destoam**, lado a lado com os lidos do mesmo jeito:
  - **Campeões:** os retratos incertos de cada campeão aparecem juntos, e o que não parece com os outros salta à
    vista. Incerto é sem retrato confirmado perto (≤ 0,3) nem ícone do seed muito perto (≤ 0,15), ou o mesmo campeão
    duas vezes na partida, ou faltando.
  - **Ícones:** os lidos com dúvida, com os mesmos limites de antes. Também os itens que a loja não vende juntos.
- **Clicar num caso** abre a correção ao lado da própria tela do jogo daquele jogador (a tela de item ou de runa:
  `GET /api/partidas-importadas/{id}/print/{nome}`, só nomes de um padrão fixo). "É ele mesmo" e "a leitura está certa"
  tiram o caso.
- O editor da partida não pede mais confirmação: sem "?" no campeão, sem destaque de dúvida, sem o botão "confirmar os
  N". A aba virou **Correções da leitura**.

**A partida como no jogo** (`components/MatchBoard.jsx`):
- **Placar:**
  - as duas colunas de cinco, com retrato, K / D / A, ouro, feitiços, essencial e os seis itens (a bota no 6º);
  - o cabeçalho é o do jogo (tipo, duração e "VITÓRIA" entre os abates dos dois times).
- **De onde vêm K / D / A:** o leitor não lê os números do placar, então eles vêm da tela Dados.
  - Abates: a célula.
  - Mortes: o dano sofrido ÷ o dano sofrido por morte, **menos um**, porque o jogo divide por mortes + 1.
  - Assistências: a participação × os abates do time − os abates.
  - Conferido no placar de 02/12: 1/5/3, 2/5/15, 14/2/7, 6/3/3 e 10/3/5 batem.
- **Dados:**
  - as sete visões do jogo (a lista e os pontos), cinco colunas de barras nas cores do jogo;
  - a dica do jogo como foi lida, em amarelo, ao passar o mouse;
  - "comparar com a simulação": a parcela da luta 5 × 5 da calibração ao lado da real, em dano, sofrido e cura.
  - A tabela seca de todas as colunas saiu.
- **Itens:** a tela ITEM do jogo.
  - Os dez nas laterais; no meio, cada item do escolhido com o custo, a descrição e a passiva.
  - Na última coluna, o que ele fez na partida. A linha do próprio jogo ("Causou 1.020 de Dano Físico") não é lida; é
    a estimativa abaixo.
- **O detalhe do item** (clicar em qualquer item):
  - a descrição da loja (status, passivas, efeitos modelados);
  - os status dele no fim da partida, de quanto no total;
  - o valor em ouro desses status;
  - **a estimativa do que fez** (`RealItemValueService`, `GET /api/partidas-reais/{id}/itens/{jogador}`, EST, com a
    fórmula):
    - **armadura / RM:** o dano daquele tipo sofrido de campeões (a dica do Dados) teria sido `T × (100 + A) / (100 +
      A − a)` sem o item, e a diferença foi evitada. A penetração inimiga fica de fora.
    - **vida:** `T × h / H` do dano sofrido.
    - **dano de ataque / poder de habilidade:** no máximo `D × d / total` do dano daquele tipo causado a campeões.
    - **o dano por 1000 de ouro.**
  - **sob pedido, a luta sem ele:** o "impacto" da calibração (o mesmo 5 × 5 com e sem o item, 3 sementes).
- **Os status do fim da partida:**
  - vêm do snapshot do planejador, com os itens lidos e a página do jogador;
  - o nível sai da parte do XP da partida que é do jogador, como na calibração.

**Testes:**
- `RealItemValueTest`: a armadura evita o que o dano teria sido sem ela; vida e dano são parcelas; sem status contra o
  dano real, nada.
- `frontend/test/readingCheck.test.mjs`:
  - partida sem casos;
  - campeão faltando, repetido ou incerto, e o confirmado fica de fora;
  - ícone com dúvida até a correção;
  - agrupamento;
  - K / D / A de um placar real.

**A conferência:**
- `./mvnw test`: 685 testes, 0 falhas, 30 pulados.
- `npm run build` limpo; `npm test` 27/27.
- **Telas na cópia do banco (partida 70):**
  - Placar, Dados (visões e dicas) e Itens;
  - o detalhe do Explocinturão Hextec: valor 149% do custo; a vida segurou ≈ 2.006; até ≈ 7.920 do dano mágico;
  - "lutar sem o item": cerca de 2 min para os 5 itens; a vantagem muda −4,3 pontos;
  - a conferência na lista: 5 partidas a confirmar, 51 casos, a correção ao lado da tela ITEM do jogo.
- Nenhum erro no console.
- **Os casos são sobretudo feitiços:** a maioria é Curar lido com dúvida (9 casos). O limite dos feitiços (0,5) parece
  apertado para o ícone do Curar; fica para o usuário dizer se vale relaxar.

## Depois: relatórios das partidas, dano potencial e a ordem da partida no planejador (14/12/2026)

O pedido do usuário:
- uma aba de relatórios que avalie as builds contra as composições, no geral, e diga quais campeões parecem ter pesado
  mais contra quais;
- na aba Dano da partida, um gráfico de dano potencial pelo "Dano pré-mitigação sofrido" de cada campeão;
- a build aberta no planejador a partir da partida perdia a ordem de compra da partida.

**A ordem de compra no planejador** (`RealCalibrationService.matchOrder`, regra pura `slotOrder`):
- **Antes:** sem caminho do usuário, "Abrir no planejador" usava a ordem da progressão (Rodada 19), que reordena os
  itens pelo que é mais provável comprar primeiro.
- **Agora:** a ordem dos espaços da tela de fim de jogo, porque o jogo preenche os espaços na ordem das compras.
- **As botas são a exceção.** O jogo as põe sempre no 6º espaço, então o lugar delas não diz quando foram compradas.
  Elas entram onde a progressão as compra entre os outros itens (EST).
- O caminho do usuário, quando existe e bate com os itens lidos, continua valendo, com os minutos dele.
- A nota da build diz qual ordem veio, e o assento da partida simulada também (`caminho: partida`).
- **A calibração não mudou:** ela continua com a ordem da progressão, para não mexer no veredito do conjunto de teste
  sem uma rodada própria.

**O dano potencial** (aba Dano, `potentialDamage` em `pages/RealMatch.jsx`):
- A dica "Dano pré-mitigação sofrido" de cada vítima diz quem a acertou, por tipo, antes de armadura, resistências e
  reduções. A soma das linhas bate com o valor da célula.
- **O gráfico:** para cada jogador, o dano que ele mirou nos campeões inimigos (as dicas das vítimas, empilhado por
  tipo), ao lado do dano que passou (a dica "Dano causado" dele). Ao passar o mouse aparece quanto passou.
- **A matriz "quem bateu em quem"** alterna entre depois da mitigação (como antes) e antes da mitigação.
- Uma vítima sem a dica lida conta zero. O texto diz em quantos jogadores a dica foi lida.

**Partidas › Relatórios** (`pages/RealMatchReports.jsx`, `GET /api/partidas-reais/relatorios`,
`RealMatchReportService` + `RealMatchReportModel` puro, seed `relatorio_partidas.yml`):
- Lê as partidas confirmadas (ou todas, com a caixa marcada) toda vez que a tela abre; nada é guardado.
- Os itens são os da calibração, com as correções do usuário e o "build mudou?". O dano vem das dicas da tela Dados.
- **Quem pesou contra quem:**
  - para cada atacante e vítima de times opostos, a parte do atacante no dano que a vítima sofreu de campeões, depois
    e antes da mitigação;
  - a parte igual é 1 / 5. **Impacto** = parte − parte igual, média ± erro padrão sobre as partidas;
  - também os abates do atacante sobre a vítima e as vitórias do time do atacante;
  - **o erro padrão nunca fica abaixo do espalhamento de uma partida / √n.** Sem esse piso, dois jogos que concordam
    por acaso davam erro quase zero e vinham primeiro;
  - três listas: quem mais pesou contra você (pelo campeão do atacante, qualquer que fosse o seu), contra quem você
    mais pesou (pelo campeão da vítima) e todos os pares com ao menos 2 partidas, com filtro por campeão. Cada linha
    leva às partidas.
- **Builds contra composições:**
  - a composição inimiga pelo dano que ela causou de fato a campeões: física a partir de 60% físico, mágica a partir de
    45% mágico, mista no resto (EST, no seed);
  - **"passou"** = o dano sofrido depois da mitigação / antes. Menor quer dizer que a build segurou mais;
  - **"passou vs classe"** = o mesmo menos a média da classe do jogador contra a mesma composição. Isso tira a parte que
    é só da classe (um tanque segura mais que um mago com qualquer build);
  - **arquétipos:** o arquétipo da build pelo ouro dos status dos itens finais (`BuildArchetypes.ofItems`), em cada
    composição;
  - **"A defesa acompanhou o dano inimigo?":** entre quem comprou ao menos 600 de ouro em armadura + RM, a correlação
    entre a parte de armadura e a parte física do inimigo. Os jogadores são divididos pela distância mediana entre as
    duas;
  - **itens:** cada item com ao menos 4 jogadores numa composição, os mais longe da classe primeiro.

**O que as 69 partidas confirmadas dizem** (cópia do banco de 13/12):
- **Contra você** pesaram mais Mordekaiser (+25,0 ± 5,9 pp em 6 partidas), Yone (+23,0 ± 8,4 em 3) e Garen
  (+20,7 ± 8,4 em 3). A Fiora tem a maior média (+29 em 4), mas com erro de 15.
- **Você pesou mais** contra Fiora (+27,7 ± 7,1 em 4) e Poppy (+17,5 ± 5,1 em 8).
- **As builds respondem à composição:** a correlação entre a parte de armadura e a parte física do inimigo é 0,32, em
  322 jogadores.
- **Quem acompanhou segurou mais:** passou 3,7 ± 0,7 pp menos que a classe, contra +0,4 ± 0,7 de quem não acompanhou.
  **Mas não venceu mais:** 51% contra 55%, dentro do erro.
- **Arquétipos:** a build de tanque segura mais que a média da classe (−3,4 ± 0,7 pp). O mago explosivo segura menos
  (+4,0 ± 1,2).
- **Cuidado:** muitas linhas são comparadas de uma vez, então cerca de 1 em 20 passa de 2 erros por acaso. Quem compra
  um item também difere de outros jeitos (classe, rota, como a partida foi).

**A retomada do treino das IAs** (trocada em 19/12 pela rotina diária, no fim deste documento):
- **Quando roda:** o Agendador de Tarefas do Windows o chama ao entrar no Windows e todo dia às 6h.
- **Fora da janela** (antes das 6h ou a partir das 21h), não faz nada.
- **Na janela:**
  - se o backend não responde na 8080, sobe o do checkout, escondido;
  - depois pede "Retomar" à fila (`POST /api/ai-campaign/start`).
- **Log:** `backend/data/logs/retomar-treino.log`.
- **Porta ocupada:** se algo ocupa a 8080 e a API não responde, o script não mexe. Fica para o usuário.

**Testes:**
- `MatchOrderTest`: os espaços mantêm a ordem; as botas vão onde a estimativa as compra.
- `RealMatchOpenTest`: o caminho `partida`.
- `RealMatchReportModelTest`:
  - o atacante que faz a maior parte do dano sofrido vem primeiro;
  - a composição sai do dano inimigo por tipo;
  - os arquétipos são lidos por composição.

**A conferência:**
- `./mvnw test`: 722 testes, 0 falhas, 31 pulados.
  - A primeira passada deu 14 erros no perfil público: o serviço novo pedia a calibração, que não existe lá.
  - Ele agora fica fora do perfil público, como a calibração, e as três classes passam.
- `npm run build` limpo; `npm test` 31/31.
- **Telas na cópia do banco:**
  - Partidas › Relatórios: as três listas de pares, os arquétipos, a resposta à composição e os itens; 1 s para ler as
    69 partidas;
  - a aba Dano da partida 67: o gráfico de dano potencial, a dica ao passar o mouse e a matriz antes e depois da
    mitigação;
  - "Abrir no planejador" do Shen da partida 67: Coração de Aço, Resplendor Vazio e Armadura de Espinhos na ordem dos
    espaços, e as botas onde a progressão as compra.

## Depois: impacto dos itens, o treino à vista e a smurf (14/12/2026)

**Impacto dos itens** (Partidas › Relatórios, no topo). Duas abas.

**Pelo histórico** (`RealItemImpactModel.history`, nada guardado):
- **A comparação:** cada item contra os jogadores **da mesma classe que não o compraram**. Por classe, a média de quem
  tem o item menos a de quem não tem, pesada por quem tem. Um item que toda a classe compra não tem com quem comparar
  e fica de fora (as botas de quase todos, por exemplo).
- **O erro padrão** sai da dispersão da medida em todos os jogadores, não só no grupo: duas leituras que concordam por
  acaso não parecem certas.
- **As quatro medidas:**
  - dano causado: a parte do time no dano a campeões, em pontos;
  - dano por ouro: em %;
  - dano que passa: a parte do dano mirado que passou da mitigação, contra a classe na mesma composição. Menos é melhor;
  - vitória: em pontos.
- **As situações:**
  - o tipo de dano do inimigo (os cortes da tabela de composições);
  - quanto ouro de armadura + RM o time inimigo comprou, em terços (5.375 e 9.375 nas 69 partidas);
  - qual resistência ele comprou: a parte de armadura ≥ 60% é "armadura", ≤ 40% é "RM";
  - a duração, em terços (19 e 23 min);
  - o lugar do item na ordem dos espaços (1º-2º ou 3º+; as botas não têm).
- **O tipo do item** (dano físico, dano mágico, defesa, outros) é o grupo de status com mais ouro nas linhas fixas dele,
  nunca o nome.
- **Mínimos** (`relatorio_partidas.yml › impacto_itens`): 5 portadores para o item, 3 para uma situação.

**Por simulação** (`RealItemSimService`, tabela `partida_item_simulado`, schema v49):
- **Como luta:** cada partida confirmada é lutada como a calibração luta (a variante B, as builds reais). Depois é lutada
  de novo sem cada item de cada jogador.
- **O que guarda, por item:** a diferença com o item menos sem ele, no dano causado e no dano sofrido do jogador (em %
  do valor com o item) e na vantagem do time (pontos de vida restante).
- **O job** retoma de onde parou e guarda cada partida ao terminá-la; "Parar após a partida atual" termina a partida
  antes de parar. Uma partida já lutada com as mesmas regras (`RULES`, sementes) não é lutada de novo; "Refazer todas"
  apaga as lutas.
- **As situações** são as mesmas do histórico.
- **Custo:** 2 sementes e 3 threads (`impacto_itens.simulacao`). Na cópia do banco, com o treino das IAs dividindo o
  processador, uma partida levou 105 s: as 69 dão umas 2 h.
- A tabela é privada: está em `RealMatchScreenService.TABLES` e em `PublicExporter.DROPPED`.

**O que o histórico mostra (69 partidas, 687 jogadores, 141 itens).** Na parte do time no dano a campeões:
- **No topo:**
  - Tormento de Liandry: +8,4 ± 1,2 pontos (36 portadores). Vale em quase todas as situações, inclusive contra muita
    defesa inimiga (+9,3 ± 1,7).
  - Cetro de Cristal de Rylai: +6,3 ± 1,8.
  - Tocha de Chamas Negras: +6,0 ± 1,3; +10,2 ± 2,4 contra muita defesa.
- **No fim:** os itens de suporte, como esperado (Eco Harmônico −6,3 ± 1,4, Turíbulo Ardente −6,2 ± 1,4).
- **Na situação:** o Terminus só se destaca contra muita defesa (+10,7 ± 2,5). A Flechatroz de Yun Tal, contra dano
  físico (+11,2 ± 3,3, 6 portadores).
- **Mudou de sinal:** o Último Sussurro, +5,8 ± 2,6 contra dano misto e −7,9 ± 3,6 contra resistência equilibrada,
  com 4 portadores (pode ser acaso).
- **Defesa (dano que passa):** Cimitarra Mercurial −9,5 ± 3,6, Rookern Lamúrico −8,6 ± 2,5 e Presságio de Randuin
  −7,4 ± 2,4 deixam passar menos que a classe.
- **É associação.** Com tantas células, cerca de 1 em 20 passa de 2 erros por acaso.

**O treino à vista:**
- **No app** (`components/TrainingBadge.jsx`): enquanto a fila de treino roda, um selo na barra de cima mostra quem
  treina e a geração. O menu dele tem "Pausar agora", "Parar após o atual" e "Abrir campanhas". Ele não aparece no
  modo público nem no site estático.
- **Na bandeja do Windows** (`tools/bandeja_treino.ps1`): verde treinando, cinza parado, vermelho sem backend, e um aviso
  quando o treino começa. O menu tem pausar, parar após o atual, retomar e "Encerrar o treino e desligar o backend".
  - Esse último pausa, espera o atual voltar para a fila e fecha só o processo do app que escuta na porta (o java com
    `backend\target\classes` na linha de comando).
  - a rotina diária abre o ícone sempre que começa; só uma cópia roda por vez.
- **Sem pausa automática às 21h** (até 19/12): o treino que começou antes continuava. Agora tudo para às 20h.

**A smurf no coletor:**
- **A configuração** ganha `contas` (nome: link do perfil). O app escreve a da smurf pelo campo "Link do perfil da
  smurf" e guarda as que já estão no arquivo.
- **No coletor:** `coletor.py coletar --conta smurf` abre esse perfil. A conta vai para o índice e o manifesto, e o
  `--historico` limita a lista pelas partidas da mesma conta.
- **No app:**
  - `partida_importada.conta` (nula = a principal);
  - a escolha da conta ao coletar;
  - a etiqueta na lista de partidas;
  - o filtro de conta nos relatórios, que só aparece com mais de uma conta.
- **O elo não é lido.** Nem a linha do histórico nem o placar o mostram: o placar traz a nota (S, A, MVP) e a
  pontuação de desempenho, não o elo. Para guardar o elo seria preciso uma print do perfil a cada coleta e um leitor
  para ela, a fazer com prints de exemplo.

**Testes:**
- `RealItemImpactModelTest`:
  - o item contra a mesma classe sem ele, e o espelho;
  - as situações de resistência e de ordem de compra;
  - nenhuma leitura sem com quem comparar;
  - os terços;
  - a simulação nas mesmas situações;
  - a diferença relativa.
- `test_coletor.AccountsTest`: as contas da configuração e a lista limitada pela própria conta.

## Depois: o elo e a coleta da mais antiga (14/12/2026)

- **Onde está o elo:** nem a linha do histórico nem o placar o mostram. No perfil, os emblemas das duas filas ficam
  embaixo à direita, no mesmo lugar em qualquer conta; o da direita abre "Estatísticas da temporada", com as duas filas
  na coluna da esquerda. Na conta aberta no celular a tela vem direto; na outra, vem antes o hall das temporadas, então
  o coletor toca sempre na aba (indicação do usuário).
- **A leitura** (`tools/coletor/elo.py`): o rótulo dourado da Ranqueada fica numa linha fixa; o da Lendária pode quebrar
  em duas ("COMANDANTE / LENDÁRIO III") e empurra os números dela 37 px para baixo, por isso os números são as duas
  últimas linhas de texto claro da faixa. O fundo é a skin da conta: a coluna lida vai de x 170 a 520 (a tocha do fundo
  da smurf fica logo depois) e a conferência da tela compara a máscara do texto do título, não a imagem.
- **Os números:** os dígitos de duas fontes (as marcas em branco forte, as partidas em cinza) num só conjunto de
  amostras, lidas pela amostra mais próxima (a média das duas fontes trocava 1 por 7). O ícone das marcas lia como "8"
  (15 → 815): o número é a última palavra da linha.
- **O elo e a divisão:** o elo pelo emblema da fila, num catálogo de imagens (como os tipos de partida): o rótulo em
  texto não ficava igual entre prints (a tela aparece aos poucos e a neve e a luz da tocha da skin entram na máscara;
  0,17 entre duas prints da mesma conta, contra 0,09 de limite), o emblema fica (mesmo elo a até 0,12, elos diferentes a
  0,43 ou mais). A divisão sai da forma dos glifos (I estreito, V largo em cima e estreito embaixo); o corte do texto é
  relativo ao brilho da própria linha, e o que encosta nas bordas da coluna (um tronco, a base da tocha) sai antes.
- **A conta aberta no celular:** o perfil dela tem a aba Reputação a mais e, na lista, dois botões por linha (detalhes e
  replay, este onde fica o de detalhes nas outras contas): o coletor toca antes em GERAL (o perfil abre na aba em que
  foi deixado) e acha a lista e o botão de detalhes nos dois lugares (x 2480 ou 2348).
- **Medido:** principal Desafiante (95 marcas, 255 partidas, 52%) e Lenda (4315 pontos, 351, 53%); smurf Mestre II (15,
  65, 73%) e Comandante Lendário III (1018, 3, 33%): as 4 prints tiradas pelo coletor fora do treino lidas por inteiro
  (elo, divisão, números e temporada).
- **No app:** `AccountRankService`, tabela `elo_conta` (schema v50, fora da exportação), importada no fim de cada coleta
  (também quando a coleta das partidas para no meio) e ao abrir a lista; Partidas › Lista mostra o elo de cada conta,
  o histórico dos registros e a etiqueta do elo em cada partida ranqueada (o primeiro registro depois dela). Um rótulo
  novo pede o nome ali mesmo.
- **Da mais antiga:** `coletar --da-mais-antiga` desce ao fim do histórico e coleta subindo (as mais antigas são as
  primeiras que o histórico perde); no app, "Da mais antiga".
- **Testes:** `AccountRankServiceTest` (importa uma vez, o registro atual, o elo da partida pela conta e pela fila);
  `test_coletor.EloTest` (as duas contas como a tela diz, a conferência contra o hall e o perfil, a divisão pelos glifos).

## Depois: os relatórios por escrito, por conta e os duelos de rota (15/12/2026)

O pedido: a tabela estava difícil de ler ("+7,6 ± 2,8", "parte menos a parte igual", "dano inimigo" sem dizer de
quem, sem dizer se maior é melhor). Ela deveria dizer, por escrito, o que cada célula significa e o que fazer com ela,
mostrar quando um item, build ou campeão vai bem contra um campeão, build ou tipo de inimigo na rota (até para montar
um guia) e separar a principal da smurf.

**Cada célula vira texto** (`frontend/src/reportText.js`, puro, testado por `npm test`; textos em `i18n-r29.js`):
- **Ao clicar** numa célula (impacto dos itens, pelo histórico ou por simulação; duelos de rota; quem pesou contra
  quem; arquétipos), a gaveta lateral abre com:
  - o que foi comparado com o quê;
  - o que aconteceu, com os valores dos dois lados ("34% do dano do time; na mesma classe sem o item, cerca de 22%");
  - quão certo é (a diferença sobre o erro padrão: abaixo de 1 é ruído, de 1 a 2 é fraco, de 2 a 3 é indício, 3 ou
    mais é forte; poucas partidas são avisadas);
  - o que fazer (a favor, contra, ou nada a concluir);
  - o cuidado (associação, não causa).
- **As células** mostram só o efeito na unidade da medida ("+7.6 pp"), sem o ±. Os nomes das colunas dizem de quem é o
  dano e se maior ou menor é melhor (↑ / ↓), e a ajuda da medida diz o que cada célula mede.
- **A tabela "Itens contra composições" saiu:** as colunas "Dano do time inimigo" do impacto dos itens leem a mesma
  coisa, com a mesma comparação.

**Por conta:**
- **Abas** Principal / Smurf / As duas juntas, a principal primeiro. A simulação dos itens corre sobre todas as
  partidas e mostra as da conta escolhida.
- **O foco de cada conta** (`relatorio_partidas.yml › contas`, pela leitura do usuário): na principal (elo alto) dá para
  confiar num aliado para carregar, então pesam vencer, segurar o dano pelo time e as trocas de rota. Na smurf o rival
  não acompanha e os aliados ficam para trás, então pesam ganhar a rota (abates, ouro, trocas) e carregar o dano. O
  foco ordena as conclusões e escolhe a medida que o impacto dos itens mostra primeiro.
- **Conclusões:** as leituras que passam de 2 erros, ao menos 3 duelos ou portadores, uma por assunto (um duelo e o seu
  espelho contam uma vez). São duas listas: "sobre você" (os seus duelos e quem mais pesou contra você) e "sobre todos os
  jogadores destas partidas" (itens e duelos de rota).

**Duelos de rota** (`RealLaneReportModel`, puro):
- **Quem enfrenta quem:** a rota de cada jogador estimada como a tela da partida faz (a meta de cada campeão,
  `RealMatchScreenService.lanes`). Para o usuário, vale o adversário informado na anotação, e os dois ficam pareados.
- **Quatro medidas, do lado de quem está à esquerda:**
  - a parte do dano que os dois trocaram (50% é igual);
  - abates no rival menos mortes para ele;
  - ouro no fim menos o do rival;
  - vitórias.
- **Os agrupamentos:** campeão, classe, build (arquétipo) ou item, contra campeão, classe ou build. Só os seus duelos ou
  os de todos os jogadores.
- **A comparação:** o duelo é simétrico, então campeão, classe e build se leem contra o duelo igual. Um item se lê
  contra a mesma classe sem ele, contra o mesmo tipo de rival, pesada por classe como no histórico. O erro nunca fica
  abaixo da dispersão da medida em todos os duelos / √n.
- **Mínimo:** 2 duelos entre todos os jogadores, 1 nos seus (`rota.minimo`), e até 300 linhas por tipo de confronto.

**Leituras descartadas:**
- **Ouro:** um total abaixo de 500 ou acima de 60.000 é leitura errada. Uma partida trazia −43.799.233 de ouro contra
  o rival.
- **Abates:** uma dica marcada pelo leitor como não conferida, ou um número de abates acima de 30, conta como não lida.
  Uma de 957 dizia 18.888 abates e, nas 15 partidas da smurf, distorcia o saldo de abates de várias linhas.

**O que se lê (91 partidas da principal, 910 duelos, 91 seus; 15 da smurf, 150 duelos):**
- **Principal, sobre você:**
  - com uma build Tanque contra um Assassino, 36% das trocas de rota em 15 duelos (forte);
  - com Mobilização Blindada contra um Lutador, 69% de vitórias em 16 duelos (indício).
- **Principal, todos os jogadores:**
  - Tormento de Liandry: +7,6 pp da parte do dano do time (forte);
  - Armadura de Espinhos e Bastião da Montanha: cerca de −7 pp do dano que passa pela defesa (forte).
- **Smurf, sobre você:** com Máscara Abissal contra um Lutador, 71% das trocas em 4 duelos (indício). O resto da smurf
  ainda tem poucas partidas.

**Testes:**
- `RealLaneReportModelTest`:
  - o campeão contra o duelo igual, e o espelho;
  - o item contra a mesma classe sem ele;
  - os duelos do usuário;
  - o mínimo;
  - a dica de abates não lida.
- `frontend/test/reportText.test.mjs`:
  - a certeza e a direção;
  - as frases do item, do duelo e do par;
  - as conclusões pelo foco;
  - o mínimo de 3;
  - o espelho contado uma vez.

### Depois: a sorte por extenso, as partidas, as classes, os itens por imagem e as builds (15/12/2026)

O usuário pediu, sobre os relatórios por escrito:
- que "Até 2 erros, a diferença pode ser só sorte" virasse uma avaliação feita para cada número;
- o link das partidas por trás de cada leitura ("contra um Controlador"), para conferir inteiras;
- o que é cada classe e cada build citada, com os campeões e as builds destas partidas que caem nela;
- os itens pela imagem, com a ficha do item e o valor médio dele nas partidas, para estimar a eficiência das passivas;
- as builds completas na aba (ao menos os 4 primeiros itens, os 2 primeiros e a bota em destaque), as runas e os feitiços.

**A sorte, calculada** (`reportText.js › luck` / `luckText`, no "Quão certo" de toda explicação):
- a chance de só a sorte dar um resultado tão longe do normal (bilateral, pela normal: "em 4,6% das vezes, cerca de 1 em
  22") e o veredito por ela (abaixo de 1%: muito improvável; 5%: improvável, confirme; 20%: pode ser sorte; acima: não
  dá para concluir);
- o intervalo de 95% da diferença real, avisando quando ele passa pelo zero;
- quantos casos a mais tornariam um indício (2 erros) ou forte (3), se a diferença se mantiver (o erro cai com √n);
- o aviso de poucos casos (menos de 5).

**As partidas e as palavras:**
- cada explicação lista as suas partidas (data, o seu campeão, vitória ou derrota) e o clique abre a partida com
  "← voltar" para os relatórios. As células do histórico dos itens passaram a guardar as partidas dos portadores (até 20,
  as mais novas primeiro); `partidas_info` dá a linha de cada partida;
- cada classe e build citada abre "O que é": a regra (a classe é a do catálogo do campeão; a build, o arquétipo pelo
  ouro dos status, na ordem de `classificacao_7_3d.yml`), os campeões destas partidas nela e, para a build, os itens
  e os núcleos mais comuns (`RealBuildReportModel.glossary`). Nos duelos de rota, o nome da classe ou build é um link
  para isso.

**Os itens por imagem e a ficha:**
- nas conclusões, no impacto dos itens, nos duelos e nas explicações o item aparece pela imagem; o clique abre a ficha
  sobre a explicação (a gaveta ganhou uma pilha com "← voltar");
- a ficha (`GET /api/partidas-reais/relatorios/item?nome=&conta=&todas=`, `RealItemValueService.across`): a descrição da
  loja e, em cada jogador destas partidas que terminou com o item, a mesma leitura da tela da partida, em média: o ouro
  dos status no fim (com os status que as passivas dão) contra o preço. O que falta para o preço é o quanto a passiva
  precisa valer; ao lado, o que os status fizeram (EST) e quem teve o item contra a mesma classe sem ele. Os portadores
  vêm do último relatório da conta, guardados em memória.

**As builds como foram jogadas** (`RealBuildReportModel`, puro; seed `relatorio_partidas.yml › builds`):
- o núcleo são os dois primeiros itens fora a bota, na ordem dos espaços da tela final; a bota fica à parte. Por
  campeão + núcleo + bota, ou só por núcleo + bota;
- cada linha: os 3º e 4º itens mais comuns, a página de runas e os feitiços mais usados, as partidas, as vitórias e,
  contra o rival de rota, trocas, abates e ouro;
- as suas (mínimo 1) ou de todos (mínimo 2, até 200 linhas). O clique abre o que a linha diz (vitórias contra 50%, com o
  erro de uma moeda em n partidas; trocas contra 50%) e a build completa de cada partida (itens na ordem, runas,
  feitiços, o duelo de rota, o link). Os jogadores passaram a levar runas e feitiços (`Player.runes` / `spells`).

**Testes:** `RealBuildReportModelTest` (núcleo, bota, ordem, runas e feitiços, o mínimo, o glossário);
`reportText.test.mjs` (a sorte, as partidas e as palavras de cada explicação, a linha de build).

## Depois: os números das abas Item e Runa, e as denúncias da leitura (15/12/2026)

Pedido: o jogo conta, na aba Item e na aba Runa do fim da partida, o que cada item e runa fez ("Causou 2.719 de Dano
Físico.", "Dano causado: 2.470"). Esses números nunca eram lidos, só os ícones das colunas dos lados. Eles vão para a
ficha do item como "o que o jogo contou", ao lado das estimativas. E, da partida #106: o dano do Jhin sumia em Dados, o
KDA "16 / 5999 / 12" não tinha como ser corrigido, e as leituras erradas deviam poder ser denunciadas antes de as prints
serem apagadas.

**O leitor de Dados** (`ler_print.py`, versão 4): um "%" quebrado em até 7 pedaços (antes 5) volta a ser um só, sem
passar da largura de um "%" (o "10%" não perde mais o 0); "9.51 1" passa de novo pelos separadores e é 9.511 (o
5999 de mortes vinha de 9,511). Em 140 pastas, 726 de 46.200 células mudaram, e as conferidas foram todas para o
certo. `ler-tudo` relê as pastas lidas por versões antigas. O "Reler" da importação agora roda o `ler-tudo` antes.

**O leitor novo** (`tools/leitor/estatisticas.py`): o painel do meio das duas abas, só os números, na ordem de leitura.
- glifos por componentes conexos, com acento e os dois pontos juntados ao glifo; linhas pela linha de base (as frases à
  direita quebram e uma passa por cima da outra); a altura da maiúscula por linha;
- modelos próprios da fonte (`glifos-estatisticas.json`, com "x" para uma letra colada ao número), treinados em duas
  passagens a partir de `casos/gabarito-estatisticas.json` (20 telas). O teste (`gabarito-estatisticas-teste.json`)
  acerta 33 de 33 e o treino 134 de 136; as prints dos gabaritos ficam em `capturas/casos-leitor/estatisticas/`;
- formatos do jogo: "2.719", "10%", "0,8", "8/8" (dois números), "06:24" (384 segundos);
- um número que outra linha cobre fica sem leitura (`None`), nunca chutado; uma linha de pontinhos bem menor que o
  texto da linha é ignorada; o "O" maiúsculo de "O Escudo absorveu" (0,93 da maiúscula de largura, um zero 0,65-0,79)
  não é zero, e um "ponto" alto é letra (o "s" de "33s", o "l" de "Bloqueou"): sem leitura caiu de 199 para 149 (versão 3);
  na aba Item um "decimal" com ponto ("8.7" de 8.754, "5.1" de 5.106: um dígito perdido ou dois colados) é um número
  cortado e fica sem leitura, e o pedaço ao lado dele ("4") é descartado; a aba Runa escreve "15.0" e não entra na regra
  (versão 4; 38 casos em todas as pastas, todos danos);
- o nome de cada item vem do **próprio ícone** do painel (os 70% de cima: o preço fica embaixo). Pela posição da
  coluna lateral, um item que ela não teve certeza sumia e os nomes de baixo subiam uma linha. O ícone do painel
  concordou com a coluna lateral em 1.317 de 1.317 linhas. As runas seguem a coluna lateral (sempre cinco lugares);
- em todas as pastas: 19.830 números, 0,75% sem leitura; ~7 s por pasta. `partida.py lote` grava `estatisticas` no
  `dados.json` com a impressão do leitor (versão + modelos) e não relê o que tem a mesma impressão; o `ler_print.py` não
  apaga mais o que o `partida.py` acrescentou. `ImportedMatchService.save` guarda em `medidas.estatisticas` de cada
  jogador. `python -m unittest tools/leitor/test_estatisticas.py`.

**O catálogo** (`seed/estatisticas_partida.yml`, `CountedStats`, `GET /api/partidas-reais/estatisticas/rotulos`): por
item e runa, o que é o n-ésimo número (a frase curta, o tipo: dano, cura, escudo, mitigado, anticura, ouro, status,
vezes, tempo, recarga, outro; e a unidade: quantia, "%" ou segundos). Transcrito das prints, uma de cada item e runa:
52 runas e 126 itens, conferidos contra a leitura de todas as pastas (nenhum item lido com mais números que o
catálogo); `CountedStatsTest` exige que cada nome seja um ícone do seed, o que o leitor dá.
Quando uma frase cobre o número de baixo, os números lidos são os de cima: a ficha lê a lista como o começo da do
catálogo e descarta a leitura com números a mais (de outra linha).

**Na tela da partida:** a aba Itens mostra em cada item o que o jogo contou (com o rótulo do catálogo), a estimativa do
app ao lado, e as runas com os números delas. **Na ficha do item** (relatórios): "O que o jogo contou", a média por
partida, por minuto e por 1000 de ouro do item, com o erro padrão e quantas partidas, a estimativa do app nas mesmas
partidas e os números de cada portador. A estimativa do app vem dos status do item (dano evitado e causado por eles) e o
que o jogo conta é da passiva: a ficha diz que são partes diferentes do item, não uma conferência uma da outra.

**Corrigir e denunciar** (`ReadingReports`, `components/ReadingFix.jsx`, `POST /api/partidas-importadas/{id}/denuncia`):
- o clique no K / D / A do placar, no ✎ de uma célula de Dados ou nos números de um item ou runa abre a janela com o
  que foi lido, os campos do valor certo, uma nota e a print do jogo daquele lugar; um item com números no catálogo e
  nenhum lido diz "o leitor não leu os números" (não "o jogo não mostra número");
- "Corrigir e denunciar" aplica na hora o valor certo sobre o lido (o lido fica ao lado como `lido`, a célula marcada
  `corrigido`); vale em toda tela e relatório, também depois de reler a partida. "Só denunciar" marca o lugar sem
  valor. "desfazer" tira a denúncia e o número lido volta;
- as prints daquele lugar (o placar e Dados para o KDA, a visão da célula com as dicas dela, a aba do item ou runa) e o
  `dados.json` são copiados para `capturas/casos-leitor/denuncias/<pasta>/`, que a limpeza dos 60 dias não apaga, e
  `capturas/casos-leitor/denuncias/denuncias.json` lista todas (pasta, jogador, lugar, lido, certo, nota): o gabarito
  da próxima rodada do leitor;
- as denúncias ficam na anotação da partida (`denuncias`, nunca exportada: `partida_anotacao` já está fora);
- `kdaOf` usa o K / D / A corrigido; `numberCases` aponta, no alto do placar, de Dados e de Itens, os números que
  parecem mal lidos: mortes não lidas ou acima de 25, e uma célula vazia (sem valor, ou sem % numa coluna só de %)
  enquanto pelo menos cinco da coluna têm. Na partida #106: as mortes do Ornn (5999, eram 5: 57.066 de dano sofrido
  / 9.511 por morte = 6 = mortes + 1) e doze células vazias, o dano do Jhin entre elas.

**Testes:** `ReadingReportsTest` (aplicar, reaplicar, desfazer; as prints de cada lugar), `CountedStatsTest` (o
catálogo, as médias), `ImportedMatchServiceTest` (a denúncia de uma célula, a print guardada, o índice, a correção
depois de reler), `readingCheck.test.mjs` (o KDA corrigido, os casos), `test_estatisticas.py`.

## Depois: os acúmulos sobre os ícones da aba Item (16/12/2026)

O Coração de Aço só valia acúmulos no planejador, com a taxa de golpes informada na build; nas lutas das partidas
reais (calibração, impacto dos itens, "e se", "abrir em…") a build em memória não tinha taxa, então o item entrava
com os 700 de Vida da loja. O número certo estava nas prints: a aba Item desenha sobre o ícone, nas colunas dos lados,
a Vida que o item deu (973 no Ornn da partida 10). O "Dano Físico" que o jogo conta não serve para isso: 15% de 2.719
dá 408, e o ícone mostra 973 (a Vida parece sair do dano antes da Armadura do alvo).

- `tools/leitor/acumulos.py`: os dígitos são brancos com contorno escuro, do mesmo tamanho, alinhados à direita num
  lugar fixo do ícone, um a cada 11 px (tela de 2756 x 1268); um número de quatro dígitos passa do ícone para a
  esquerda. Lê casa por casa a partir da direita, cada casa contra as casas de telas conferidas (um dígito ou vazia;
  `glifos-acumulos.json`), até a primeira vazia. Uma casa com branco longe de todo modelo deixa o número sem leitura
  (`null`), nunca chutado; um zero sozinho ou à esquerda também (o jogo não desenha 0: um dígito se perdeu no desenho).
- O gabarito (`tools/leitor/casos/gabarito-acumulos.json`): 158 telas, 316 números, anotados agrupando os dígitos por
  forma e conferindo cada leitura numa folha; as telas copiadas para `capturas/casos-leitor/acumulos/`. Uma casa sem
  número no gabarito vira modelo de casa vazia, então um número esquecido ensina o leitor a perdê-lo: depois de reler,
  todo item do catálogo `icones` que ficou sem número foi conferido na print (achou quatro esquecidos). Lido com
  modelos das outras partidas (cada partida fora do treino, as cópias da mesma partida juntas): 316 de 316.
- Relidas as 123 partidas: o Coração de Aço tem número em 77 dos 78 jogadores que o têm (o outro não mostra número),
  de 34 a 1.764 de Vida; o Ornn da partida 10, 973.
- Itens com número: Coração de Aço (Vida, 34 a 1.764), Lágrima da Deusa e Tiara Sussurrante (Mana), A Coletora, Ladrão
  de Almas de Mejai, Bastão das Eras (acúmulos) e Armadilha de Yordle (ouro). A seed `estatisticas_partida.yml ›
  icones` diz o que cada um é; só o Coração de Aço tem `status: Vida Máxima` e `efeito: Consumo Colossal`.
- `partida.py`: cada item lido ganha `acumulos` (em `medidas.equipamento`) e o item de mesmo nome das contas da aba
  Item ganha `icone` (em `medidas.estatisticas`); os números das abas não são relidos por isso.
- Lutas das partidas reais (`RealCalibrationService.stackedItems`): um item sintético com a Vida lida, na parte da
  partida até a luta (0 no começo, tudo no fim, EST), e o efeito modelado desligado para não contar duas vezes. Sem o
  item (o impacto dos itens tira um de cada vez), sem os acúmulos.
- "Abrir no planejador" (`RealMatchOpenService.stackRates`): a build recebe a taxa de golpes que chega à Vida lida no
  fim da partida, desde a compra do item (o valor de um golpe, 21 + 0,525% da Vida, tomado na metade do crescimento,
  EST). O planejador mostra ao lado da taxa a média das suas partidas reais (`/api/partidas-reais/acumulos/taxas`), com
  "usar".
- Telas: na aba Itens, o número sobre o ícone e a linha "Vida ganha: 973"; o detalhe do item na partida soma a Vida
  lida ao item e ao total (`RealItemValueService`: na partida 10, o Coração do Ornn vale 1.673 de Vida, 258% do custo
  em ouro, e a Vida dele segurou ≈ 13.444 do dano sofrido, eram 6.781 com os 700 da loja); na ficha do item dos
  relatórios, a média por partida, por minuto e por 1000 de ouro, e o número de cada partida.
- Conferido: a build da partida 10 aberta no planejador vem com 0,95 golpe por minuto e dá +1.065 de Vida no fim
  (lidos 973); ao lado, "Nas suas partidas reais: 0,92 ± 0,06 (75 jogadores)". A linha antiga "Vida ganha" da taxa
  conta só os 21 fixos por golpe desde 0:00 (sem a parte em % da Vida nem o minuto da compra): fica abaixo do que o
  planejador soma.

**Testes:** `test_acumulos.py` (a geometria, o número indo ao item contado, a leitura do gabarito com modelos das
outras partidas ≥ 95%), `StackedIconsTest` (o catálogo, só o número lido de um item com status entra, a parte da
partida, o efeito desligado, o valor de um golpe), `RealMatchOpenTest` (a Vida lida vira a taxa do planejador e o
planejador chega a ela).

### Depois: a Arena sem build salva ("Build de…")

Pedido do usuário (16/12/2026): simular uma luta na Arena sem precisar ter uma build salva, puxando uma build de uma
partida salva, do meta chinês ou das recomendadas pela IA.

- Cada lutador da Arena tem o botão **"Build de…"** (`components/BuildSourcePicker.jsx`): escolhe-se qualquer campeão e
  uma build de uma das três fontes, que entra no lutador como build não salva (`Slot.build`, que o motor da Arena já
  aceitava: Admin › Fichas e "abrir em…" já a usavam).
  - **Partidas reais**: as 40 mais novas em que o campeão aparece confirmado, com o resultado do lado dele ("você" quando
    é o usuário); a build é a mesma do "abrir em…" (`RealMatchOpenService.build`: itens, runas, feitiços, ouro e XP da
    partida, os acúmulos lidos).
  - **Descoberta (a IA do app)**: o kit padrão, os 5 primeiros ranqueados e os nichos da Descoberta terminada mais nova
    do campeão, com a ordem de compra, a página de runas, o ouro e a XP que ela mediu, e a nota.
  - **Progressão natural** (Rodada 19): as 3 builds completas mais prováveis.
  - Runas e feitiços que a fonte não dá vêm da build base do campeão (`LeagueService.base`).
- No lutador, a build não salva mostra "abrir no planejador" (vira o rascunho, que "Salvar" guarda) e "trocar". Ela não é
  salva com o cenário (como antes).
- Backend: `arena/BuildSourceService`, `GET /api/arena/fontes-build?campeao=` (as opções) e
  `GET /api/arena/fontes-build/build?campeao=&fonte=partida|descoberta|progressao&...` (a build). Só local (fora do
  perfil público, como as partidas reais).
- **Meta chinês: fica para depois.** O importador (`tools/importar_meta.py`) traz só presença, banimento e vitória por
  campeão, rota e elo; não há builds. Antes é preciso ver se a mesma fonte publica as builds mais usadas.
- Conferido na tela (worktree, 8091, cópia do banco): Ornn da partida 107 (azul) contra o Darius da Descoberta padrão
  (vermelho); a luta rodou com a IA de cada um, vitória do vermelho em 35,5 s; no Darius, as partidas 107 e 108 aparecem
  como derrota (o lado dele).

**Testes:** `BuildSourceTest` (a partida listada com o resultado do lado do jogador e aberta sem salvar; os kits da
Descoberta viram builds com a ordem, as runas, o ouro e a nota; uma luta roda com eles; as builds da progressão).

## Depois: a partida simulada com as fichas C e D (17/12/2026)

Pedido do usuário: a partida simulada de uma partida real recusava quase todos os jogadores ("sem ficha de qualidade A ou
B, fica fora até a Etapa 7"). Só 11 dos 144 campeões têm ficha A ou B; 115 têm C e 18 têm D. Decisão: liberar as fichas
C e D com um aviso.

- **Quem joga** (`MatchService.draft`, que serve a aba Partida, o "abrir em… partida", o modo partida do "e se" e o
  treino da macro): todo campeão com ficha. Só fica fora quem não tem ficha.
- **O aviso:** cada assento de ficha C ou D vai em `MatchModel.Result.estimated` ("ficha de qualidade C, com alcances e
  áreas estimados"; a D acrescenta "e mecânicas faltando"), mostrado com ⚠ abaixo do botão. Nos seletores, a build e o
  jogador da partida real levam "⚠ ficha C". `/api/match/meta` manda `estimated` (campeão → qualidade) e o texto da
  tela diz quantos jogam assim. `GET /api/partidas-reais/{id}/simulada` manda a `ficha` de cada assento.
- **A Descoberta não muda:** a campanha continua montando partidas só com fichas A ou B (`MatchService.playable`).
- **Conferido na tela** (cópia de teste sobre o banco relido): a partida 10 abre com os dez jogadores (Ornn A, nove C
  marcados); 25 min de limite, o lado azul venceu aos 14:57, 21 x 11 em abates, 11 s de máquina e 44 lutas.
- **Cuidado ao ler:** as fichas C têm o dano e as recargas do texto do jogo, mas a geometria é estimada; a D deixa
  mecânicas inteiras de fora (torres do Heimerdinger, formas do Nidalee e do Shyvana, as Adagas da Katarina...). Um
  job do "e se" no modo partida começado antes desta mudança e retomado depois mistura as duas regras: rode de novo.

**Testes:** `RealMatchOpenTest` (os dez jogam, um aviso por assento de ficha C ou D), mais `MatchTest`,
`MatchDraftTest`, `MatchForkTest`, `MacroTrainingTest`, `WhatIfTest`, `ProposalTest`, `ApplicationTest`,
`UserPathTest` e `PublicProfileTest`.

## Depois: links de partida que abrem em outra aba, e a volta para onde parou (18/12/2026)

- **Links de verdade:** os links para uma partida (a data na Lista, os `#id` dos relatórios e da gaveta de
  explicação, os duelos de rota, a calibração e a aplicação da build) agora são `<a href="#/partidas/<id>">`
  (`components/RouteLink.jsx`). Ctrl+clique, clique do meio ou "abrir em nova aba" abrem a partida em outra aba e
  deixam esta onde está. O clique simples continua indo para a partida aqui, com o "← voltar" de antes. A linha da
  Lista não pode ser um link: com Ctrl ou com o botão do meio, ela abre a partida numa aba nova
  (`router.js › openInNewTab`).
- **A volta para onde parou:** cada tela guarda a sua rolagem por caminho (`router.js › followScroll`, na
  sessionStorage da aba). Voltar para ela, pelo botão do navegador, pelo "← voltar" ou pela aba, rola de novo até
  onde estava. Uma tela que ainda não foi vista abre no topo. Trocar só os parâmetros (outra build, o minuto) não
  mexe na rolagem. Se você rolar enquanto a página ainda carrega, a sua rolagem vale.
- **Conferido na tela:** Lista rolada até 1500 px → partida 79 (abre no topo) → voltar: 1500 px de novo. Relatórios →
  explicação → `#1`: a gaveta fecha, o "← voltar" aparece e leva de volta à mesma altura. No painel do app, a aba
  nova cai na mesma aba, porque o painel junta as abas. O pedido de aba nova sai certo (`_blank`); no Chrome ele
  ainda não foi conferido.

## Depois: os arquétipos revistos pelo usuário (18/12/2026)

O arquétipo é calculado (o ouro dos status por família e os tipos de item, `classificacao_7_3d.yml`), nunca por lista de
itens. O usuário apontou as combinações erradas, e as regras mudaram até os exemplos dele darem certo. Os exemplos são
teste (`ClassificationTest.theUsersExamplesGetTheArchetypeTheySaid`).

- **O que o usuário disse (USU):**
  - Orbe do Infinito, Ápice da Tempestade e Perdição de Lich são explosivos, a menos que a build seja em parte tanque
    (Sylas de Bastão das Eras e Perdição de Lich é contínuo).
  - Cajado do Arcanjo e Bastão das Eras são contínuos.
  - Aurora e Crepúsculo + Dente de Na'Shor fica Mago explosivo.
  - Muramana com Força da Trindade ou Colhedor de Essência é um tipo próprio, o **ADCaster**, separado da letalidade.
  - Item de suporte AP + Ecos de Helia é suporte, e Turíbulo Ardente também.
- **Mago contínuo x explosivo:** conta os itens de cada lado. Contínuo se há mais itens contínuos que explosivos; no
  empate, só com 12% ou mais do ouro em defesa (EST). O `amplifica` que só vale com o alvo em pouca vida (Orbe) passou
  para explosivo. Item de PdH com Mana que cresce (Arcanjo, Bastão das Eras) passou para contínuo.
- **ADCaster** (novo, chave `adcaster`): um item de DdA com Mana que cresce (Manamune, Muramana) e uma Lâmina Arcana, com
  no máximo um item ao acertar além da Muramana e menos de 30% em defesa (EST; acima disso, Lutador). Na nota das builds
  pesa como a letalidade e o crítico, de onde essas builds saíram. O propósito dele é `dano_continuo_habilidades`.
- **Suporte:** também com dois itens prontos de cura e escudo (os que a loja só mostra na aba Suporte, ou com potência de
  cura), mesmo com pouco desse status. O tanque vem antes.
- **As regras** ganharam: mais de uma por arquétipo, um campo contra outro (`efeito.continuo > efeito.explosivo`) e os
  testes de item `com` / `sem` campo, `mana_cresce`, `so_aba` e `status` (o cabeçalho de `efeitos` explica).
- **Nas 1.326 builds das partidas reais, 262 mudaram:** 156 de contínuo para explosivo, 17 de explosivo para contínuo
  (Kassadin, Ryze), 52 para suporte, 36 para ADCaster (24 do Ezreal, 12 do Smolder: 15 vinham da letalidade, 13 do ao
  acertar) e uma do Nasus para lutador. Híbrido caiu de 27 para 19.
- **O que não se refaz sozinho:** as Descobertas e os runs do Atlas já salvos guardam o arquétipo do dia em que rodaram.
  O treino das IAs não puxa builds para ADCaster (`treino_liga_7_3f.yml › arquetipos` não mudou).

## Depois: os campeões reconhecidos já entram confirmados (19/12/2026)

O usuário: "o verificador de campeões não está falhando mais. Pode deixar para confirmar apenas os que ele não reconhecer."

- **O que mudou:** ao importar, todo campeão que o leitor reconhece pelo retrato já entra confirmado. Com os dez
  reconhecidos, a partida entra "confirmada" e já conta nos relatórios, na calibração e nas simulações. Só espera o
  usuário a partida com um retrato não reconhecido ou com o mesmo campeão duas vezes; nela, só esses jogadores faltam.
- **Na Lista,** a Conferência das leituras só aparece quando há partida esperando, e já abre nos retratos sem nome: clicar
  no retrato e dizer o campeão confirma a partida. Os ícones lidos com dúvida dessas partidas ficam a um clique.
- **Reconhecido** é o leitor ter dado um nome, dentro dos cortes que ele já usava (`partida.py › suggest`;
  `ImportedMatchService.recognized`, com o espelho em `readingCheck.js › championSure`).
- **Medido antes de mudar,** nos 1.410 jogadores confirmados das 141 partidas, sem os retratos da própria partida:
  nenhum nome errado. Com todas as outras partidas como referência, 1.408 reconhecidos e 2 sem nome. Só com as
  anteriores, como na vida real, 1.339 reconhecidos (71 deles pelo ícone padrão) e 71 sem nome, quase todos no
  começo: de 12/12 em diante, 1 em 610. Um retrato certo fica a no máximo 0,16 do confirmado; um errado, a pelo menos 0,43.
- **Os retratos reconhecidos também viram referência.** Corrigir um campeão na tela da partida troca a referência dele.
- **Reler as importadas** confirma quem passou a ser reconhecido e não mexe em quem já estava confirmado. Um campeão
  preenchido diferente do lido continua esperando.
- **Conferido** com o leitor de verdade, numa cópia: as três últimas partidas importadas de novo, com os retratos da Karma
  esquecidos. Duas entraram confirmadas; a terceira, com 9 de 10, pediu só a Karma.

## Depois: a rotina diária (19/12/2026)

O usuário: "deixa uma tarefa de deixar rodando os recursos internos do projeto para melhorar as simulações cumulativamente
sempre que o PC ligar entre 6 da manhã e parando 20h00 sempre". Troca a retomada do treino, que só cuidava das IAs.

- **Onde:** `tools/rotina_diaria.ps1`, agendada por `tools/agendar_rotina_diaria.ps1` (ao entrar no Windows, às 6h e às
  20h; a das 20h só garante a parada se a rotina do dia tiver caído). `-Remover` apaga a tarefa.
- **O que roda,** pela API do próprio app, um trabalho por vez e nesta ordem:
  1. **IAs:** treina só as que ficaram velhas, com o orçamento completo. A nova só entra se vencer a validação.
  2. **Perfis de ameaça** de todos os campeões.
  3. **Respostas aos perfis.** No fim, reescreve `seed/respostas_<patch>.yml`, que aparece no git como alterado.
  4. **Tabelas do draft,** uma rota por vez, e a calibração dele na partida inteira.
  5. **Calibração com as partidas reais,** só no conjunto de ajuste. O de teste nunca roda aqui.
  6. **Partidas simuladas** em lotes de 60. A cada 3.000 (eram 1.000 até 27/12), ajusta a probabilidade de vitória e reaprende. Para em 6.000.
- **Ao lado,** com 3 núcleos: o impacto dos itens nas partidas reais.
- **Nada é refeito à toa:** cada trabalho fica marcado com a impressão dos dados do jogo (fichas, campeões, itens, runas,
  feitiços, objetivos) e só recomeça quando eles mudam.
- **Às 19h50** não começa mais nada demorado; às 19h59 pede a parada de tudo e confere que parou.
- **Pausar:** pelo ícone da bandeja, ou pausando o treino no app. Vale até retomar ou até o computador ligar de novo.
- **O computador** fica utilizável: o backend trabalha com prioridade baixa. Enquanto há trabalho, ele não suspende sozinho.
- **Backend desligado pelo usuário** no meio do dia: a rotina espera ele voltar, não o religa.
- **Não roda:** o coletor do celular (continua só à mão) e as campanhas de Descoberta de builds.
- **Limite conhecido:** os perfis e as respostas guardam as lutas por patch, sem a ficha na chave. Se uma ficha mudar dentro
  do mesmo patch, as lutas já guardadas não são refeitas.
- **Estado e log:** `backend/data/rotina/estado.json` e `backend/data/logs/rotina-diaria.log`.
- **A fila do banco (25/12/2026):** o banco tem uma conexão só. Em 24 e 25/12 as partidas simuladas pararam porque
  alguém esperou por ela mais de 30 s, com o Unity ocupando o processador (as falhas começaram 3 min depois dele) e o app
  em prioridade baixa. Reproduzir o erro exato não deu; o que se mediu numa cópia foi o uso da conexão, e ele caiu assim:
  - os status do campeão ficam na memória (`ReferenceRepository.findUnit`): cada lutador de cada luta os lia de novo;
  - as amostras do aprendizado vão em lotes de até 500, numa transação (`SampleStore`): uma gravação por linha prendia a
    conexão por segundos (499 linhas: 7,5 s; numa transação só, 0,04 s), e a tabela só é aparada a cada 1.000 linhas;
  - quem espera espera até 5 min (`hikari.connection-timeout`), em vez de derrubar um trabalho de horas;
  - no impacto dos itens, a partida que falha continua faltando e é refeita (antes o erro ficava gravado como resultado);
    na terceira falha seguida o trabalho diz quais são e para.

  Na cópia, com as partidas e o impacto dos itens juntos e o PC ocupado: conexão em uso em 92% → 57% das leituras, fila
  média de 6,5 → 1,6 lutas, 5 → 13 partidas no mesmo tempo. Testes: `DatabaseLineTest` e `RealItemSimRetryTest`.

## Depois: a mesma simulação com muito menos processador (27/12/2026)

O usuário pediu meios de deixar a simulação "100 vezes mais efetiva". O que se achou, tudo medido em cópias do banco. O
critério de cada mudança: o resultado tem de ser **idêntico** (impressão digital das partidas e das lutas).

| O que | Antes | Agora | Ganho |
|---|---|---|---|
| Luta avulsa (segundos simulados por segundo, 1 thread) | 2.959 | 7.630 | 2,6x |
| Partida inteira (segundos de processador) | 12,6 | 1,17 | cerca de 10x |
| Impacto dos itens, 1 partida real (4 threads) | 89,5 s | 17,4 s | 5,1x |

Na partida inteira, o "antes" é o de um lote de 36 partidas com o PC livre e o "agora" o de 160, já em regime (o de uma
rodada longa). As mesmas 160 partidas, jogadas pelo código antigo e pelo novo, dão a mesma impressão (`662fbae4f68b`); o
impacto dos itens de uma partida real também.

- **O app rodava sem o compilador bom do Java.** O `spring-boot:run` liga a JVM com `TieredStopAtLevel=1`, para abrir mais
  rápido. `optimizedLaunch=false` no `pom.xml` desliga isso: sozinho, 2,6x em toda luta. Vale ao reiniciar o app.
- **A luta lê um instante da build, não a linha do tempo toda** (`TimelineEngine.pointAt`).
- **Partidas do mesmo lote dividem os lutadores prontos** (`MatchService.Pool`): a mesma build no mesmo momento é o mesmo
  lutador. No impacto dos itens, os 9 que não perderam o item também (`ArenaPrep.Shelf`): montá-los era metade do tempo.
- **Menos trabalho repetido:** a rota no mapa sem criar objetos (`RiftMap`), a posição das tropas uma vez por passo, a
  ficha do campeão lida uma vez.
- **Tentado e desfeito:** `DetMath.hypot` no lugar de `Math.hypot` no `Match`. Em 36 partidas nada mudou; em 160, mudou (a
  última casa de uma conta muda a partida). E não era mais rápido.

**Quantas partidas bastam.** Com 14.195 partidas guardadas, o modelo da probabilidade de vitória foi ajustado com cada
vez mais delas e lido nas mesmas 3.000 de fora (uma logística com o relógio, feita só para esta medida):

| Partidas no ajuste | Acerto | Perda (log) | Distância do modelo de 11 mil |
|---|---|---|---|
| 1.000 | 72,1% | 0,5402 | 5,2 pontos |
| 4.000 | 72,5% | 0,5338 | 2,6 pontos |
| 8.000 | 72,7% | 0,5323 | 1,2 ponto |
| 11.000 | 72,6% | 0,5319 | — |

Mais partidas quase não ensinam mais nada. Por isso a rotina reajusta a cada 3.000, e não a cada 1.000: cada reajuste
leva de 4 a 5 minutos.

**A simulação sabe algo que ouro e classe não sabem?** Sozinha ela continua perdendo para o ouro no dano. A pergunta nova
é se ela **soma**. Uma regressão por classe, ouro e EXP, sem e com a simulação, deixando cada partida de fora (101
partidas do conjunto de ajuste, última calibração):

| Medida | Só a simulação | Classe + ouro + EXP | Com a simulação junto | Ganho (intervalo de 95%) |
|---|---|---|---|---|
| Dano | 0,454 | 0,700 | 0,716 | 0,000 a +0,029 |
| Dano sofrido | 0,617 | 0,579 | 0,632 | +0,035 a +0,070 |
| Cura e escudo | 0,481 | 0,543 | 0,658 | +0,085 a +0,148 |

Ela soma com folga no dano sofrido e na cura, e quase nada no dano. A calibração ganhou essa leitura (`combinada` e
`soma_ic` em `CalibrationRuler`; coluna "o que ela soma" na tela), que aparece na próxima calibração. O critério e o
veredito não mudaram: a simulação ainda não "acompanha" as partidas reais. Os números de cima já usam o ouro lido
certo (abaixo) nas linhas sem a simulação; as lutas são as da última calibração.

**Um erro que mudava as lutas: o ouro lido pela metade.** Em 29 jogadores o "Total de ouro" da primeira aba foi lido como
14,1 (ou 1) em vez de 14.114, e em 8 faltava: 33 partidas, 20 das 101 da calibração. As lutas a 1/3 e a 2/3 da partida
usam esse ouro para saber que itens o jogador já tinha, então ele lutava quase sem nada. O jogo mostra o mesmo número na aba
do ouro; vale agora a leitura inteira (`RealCalibrationModel.wholeReading`). As últimas calibrações e o impacto dos itens
dessas partidas foram feitos com o erro: só mudam quando forem refeitos.

**O que não deu:** 100 vezes. E velocidade não é acerto: as lutas são as mesmas de antes. O que falta para acertar mais o
dano é o que a Arena não vê (farm, rotação, quem está em qual luta). O que sobra de tempo na luta é, na maior parte, ler
mapas de texto a cada decisão (`Observation`, `Arena.observe`): o próximo lugar a mexer.

Testes: `TimelineEngineTest` (o ponto igual ao da linha do tempo), `MatchForkTest` (o lote dividido joga as mesmas
partidas, também ao mesmo tempo) e `CalibrationRulerTest` (a linha combinada e a
leitura inteira do ouro).
