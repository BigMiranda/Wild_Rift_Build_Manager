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
