# Dicionário do conjunto de dados único (Rodada 21.b)

Gravado pelo backend local (`learn/SampleStore`) enquanto as lutas e partidas rodam; exportado por
`python tools/aprender/exportar_amostras.py` para `tools/aprender/saida/` (fora do git). Ajustes em
`application.properties`: `planner.learn.enabled` (padrão true), `planner.learn.fight-share` (parte das lutas guardada,
padrão 0,2; todas as partidas), `planner.learn.max-rows` (teto por tabela, padrão 200.000; as mais antigas saem). A
versão pública não grava nada e o exportador público apaga as tabelas.

## `amostra_luta` — uma linha por campeão por luta da Arena

| coluna | o que é |
|---|---|
| `id`, `created_at`, `patch` | a linha, quando foi gravada, o patch dos dados |
| `kind` | quem fez a luta: `treino` (Gym: liga, campanhas de IA), `efetividade`, `luta` (lutas avulsas da Efetividade, Atlas, liga), `partida` (lutas da partida inteira), `ficha` (duelo da tela Admin › Fichas), `arena` (o resto) |
| `champion`, `team`, `lane` | o campeão, o lado (0 azul, 1 vermelho), a rota no mapa inteiro (vazia na rota única) |
| `style` | o estilo pedido à IA (Rodada 21), vazio sem estilo |
| `level`, `minute` | o nível e o minuto da ficha |
| `items`, `runes`, `spells` | os itens, as runas e os feitiços (listas) |
| `gold`, `xp` | ouro e XP ganhos na luta (mapa inteiro) |
| `allies`, `enemies` | os outros campeões de cada lado |
| `clean_win` | o lado venceu com ele vivo e todos os inimigos mortos |
| `survived` | terminou vivo |
| `advantage` | Vida do seu lado em fração da máxima menos a do outro, no fim (−1 a 1) |

**Medidas** (`measures`, uma coluna cada no CSV):

| medida | o que é |
|---|---|
| `dano_causado`, `dano_recebido` | depois das resistências |
| `tempo_vivo`, `duracao` | segundos vivo e da luta |
| `controle` | segundos de controle causados nos inimigos (inimigos presos × s) |
| `curas`, `escudos` | Vida curada e escudo absorvido nele |
| `ouro`, `xp` | os mesmos de `gold` / `xp` |
| `distancia` | distância média ao campeão inimigo mais próximo (a cada 0,1 s) |
| `no_alcance` | fração do tempo com esse inimigo no alcance do próprio ataque |
| `recuos` | fração do tempo se afastando dele quando perto (< 900) |
| `trocas_por_min` | rajadas de dano depois de 2 s sem causar dano, por minuto |
| `iniciou` | 1 se foi o primeiro a ferir um campeão inimigo |
| `ultimate` | vezes que usou a ultimate |

## `amostra_partida` — uma linha por partida inteira simulada

| coluna | o que é |
|---|---|
| `blue`, `red` | os campeões de cada lado |
| `roles`, `builds`, `styles` | por assento: a função, a build e o estilo de rota |
| `winner` | 0 azul, 1 vermelho, −1 sem vencedor no limite |
| `minutes` | duração |
| `gold10`, `gold15`, `gold20` | ouro do azul menos o do vermelho aos 10, 15 e 20 min (vazio se acabou antes) |
