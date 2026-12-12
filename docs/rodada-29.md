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
