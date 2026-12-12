# Proposta: um app mais simples de usar

Rodada 29, parte 7. Primeiro o inventário das telas e menus (como estão em 12/12/2026); depois o que já mudou, por ser
seguro; por último a proposta de agrupar e cortar caminhos, que **espera o usuário aprovar** (a linha em
`docs/prompts/pendencias-usuario.md`).

## Inventário

A barra de cima tem 6 menus (o público tem 4). Cada um tem sub-abas; toda tela visitada fica montada (escondida) ao
trocar de aba. A build aberta (o cabeçalho com os itens, o minuto e "Testar na Arena") aparece em todos, menos em Admin,
Partidas e Draft e partida.

| menu | sub-aba | o que faz | painéis dentro |
|---|---|---|---|
| **Builds** | Builds e pastas | a árvore de pastas e builds; prévia, duplicar, exportar, link | **aplicar às minhas partidas reais** (29) |
| **Build** | Loja | a loja, os campos da build, os efeitos dos itens | |
| | Sequência | a ordem de compra no tempo (linha do tempo) | |
| | Gráfico | os status pelo minuto | testes da build, Testar na Arena, **aplicar às minhas partidas reais** (29) |
| | Status do campeão | a ficha pelo nível e pelos itens | |
| | Comparar itens | troca de um item e recálculo da build | comparação rápida |
| | Comparar runas | troca de runas e recálculo | |
| | Runas e feitiços | o editor de runas e feitiços | |
| | Habilidades | a ordem de habilidades e o dano delas | |
| | Guias | as guias ramificadas do campeão | montar pelos casos reais, nota da guia, **aplicar às minhas partidas reais** (29) |
| **Relatórios** | Análise da build | o relatório da build aberta | |
| | Campeão: passiva e habilidades | a ficha lida do texto do jogo | |
| | Efetividade | as notas por cenário de teste | |
| | Casos reais | as lutas dos casos reais por propósito (22) | |
| | Relevância | o que cada status vale | |
| | Ouro efetivo | o ouro dos status e das passivas | |
| | Ranking | as builds salvas em ordem | |
| | Comparar builds | duas ou mais builds lado a lado | |
| **Simulações** | Arena | a luta 2D, cenários, treino de IAs | |
| | Laboratório | status sob efeitos escolhidos | |
| | Partida | a partida simulada inteira | |
| | Calculadora | a busca de build por ordem de compra | |
| | Descoberta | a busca ampla de builds por campeão | |
| | Atlas | o atlas de interações (16) | |
| | Draft e partida | o draft, a partida ao vivo e o fim da partida | **partidas reais** (editor, grupos de retratos, fatores de vitória, calibração) |
| **Partidas** | Lista | as partidas reais, com filtros | |
| | Partida | a tela de uma partida (29) | abas: placar, gráficos, dano, equipamento (com o caminho), anotações, análises (com as aplicações), propostas, simular (e se); "abrir em…" |
| **Admin** | Catálogo | itens, campeões, reimportação | |
| | Fichas | revisão das fichas dos kits (18) | |
| | Efetividade | os cenários e as notas da efetividade | |
| | Campanhas | as campanhas da Descoberta e das IAs | |
| | O que aprendeu | o aprendizado das amostras | |
| | Patches | os patches e o Impacto do patch | |
| | Sobre e configurações | | |

**Contagem:** 6 menus, 34 sub-abas, mais as abas internas (8 na partida real, as da Arena, as do Draft e partida).

**Caminhos repetidos hoje:**
- **as partidas reais em dois lugares:** Simulações › Draft e partida › Fim da partida › "Partidas reais" (o editor, os
  retratos, os fatores de vitória e a calibração) e Partidas › Lista / Partida;
- **comparar em três:** Build › Comparar itens, Build › Comparar runas e Relatórios › Comparar builds;
- **buscar builds em três:** Calculadora, Descoberta e Atlas, cada uma com o seu formulário;
- **o campeão em dois:** Build › Status do campeão e Relatórios › Campeão;
- **o treino de IAs em dois:** a Arena (treinar) e Admin › Campanhas.

## O que já mudou (seguro)

- **"Abrir em…" entre as telas:**
  - a partida abre na Arena, na partida simulada e no planejador (Parte 3);
  - a calibração (cada luta e cada partida de fora) tem "abrir a partida";
  - a aplicação de uma build ou guia abre cada partida;
  - as propostas abrem como variante no "e se".
- **Voltar:** um link que cruza de tela guarda de onde veio, e a barra das sub-abas mostra "← voltar: partida 10" (ou
  "a calibração", "a aplicação", "Draft e partida") até o usuário voltar ou fechar com ×. A tela da partida já tinha
  "← partidas".
- **A tela da partida no menu principal:** Partidas › Lista / Partida, desde a Parte 1. Partida sem número abre a última
  vista.

## Proposta (espera aprovação)

1. **Partidas reúne tudo das partidas reais.** Mover os fatores de vitória, a calibração e os grupos de retratos de Draft
   e partida para Partidas › Lista, como seções; em Draft e partida fica só um link "partidas reais". Draft e partida
   (ao vivo) também iria para Partidas, como a primeira sub-aba: "Ao vivo".
2. **Build com 6 sub-abas em vez de 9:**
   - Loja + Sequência → **Montar** (a loja em cima, a sequência embaixo);
   - Comparar itens + Comparar runas → **Comparar** (uma escolha: item ou runa);
   - Status do campeão + Habilidades → **Campeão**;
   - Gráfico, Runas e feitiços e Guias ficam.
3. **Relatórios com 5 em vez de 8:**
   - Análise da build + Relevância + Ouro efetivo → **Análise**, com três seções;
   - Relatórios › Campeão sai (fica dentro de Build › Campeão);
   - Comparar builds vai para Builds (marca as caixas "comparar" que já existem lá).
4. **Simulações com 3 em vez de 7** (Arena, Partida e Buscar builds):
   - Calculadora + Descoberta + Atlas → **Buscar builds**, um formulário com o modo;
   - Laboratório entra na Arena, como aba;
   - Draft e partida vai para Partidas (item 1).
5. **Admin:** Campanhas + O que aprendeu → **Treino**; Catálogo e Fichas ficam.
6. **Na partida real:** Propostas e Simular viram uma aba **E se**, com as propostas no topo; as abas cairiam de 8 para
   7.
7. **Esconder o pouco usado:** Atlas e Ranking atrás de "Avançado" (continuam no endereço).

Com tudo: 6 menus e 24 sub-abas em vez de 34 (Partidas ganha "Ao vivo"). Nada sai do app: o que muda é o lugar. Os endereços antigos continuam
abrindo (o `LEGACY` do roteador leva ao lugar novo).
