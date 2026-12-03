# Rodada 24 — Partidas reais: anotações do jogador, o que pesa na vitória e a simulação contra o real

Proposta de 03/12/2026, combinada com o usuário na conversa da recoleta. Nada implementado ainda: começa quando o
usuário avisar.

## O ponto de partida

- **A base:** 50 partidas coletadas pelo coletor (22/11 a 30/11/2026; 32 Ranqueadas Lendárias, 16 Ranqueadas e 2
  `tipo-2`). Cada uma tem os 10 jogadores nas 7 visões de Dados, as dicas (dano por tipo e por inimigo, fontes de ouro,
  sentinelas), as telas de runas e de itens e as curvas de ouro e EXP. A base cresce a cada coleta.
- **Onde está hoje:** a leitura fica nas pastas (`dados.json`). O app só grava no banco (`partida_importada*`, Rodada
  23, Parte 4) depois que o usuário confirma os 10 campeões, quem ele é e o resultado, uma partida por vez.
- **Draft e partida** guarda partidas acompanhadas ou simuladas (`live_game`), sem marca de real ou simulada.

## A ideia de "partida real"

- **É real:** toda partida importada (coletor ou prints enviadas), e toda partida de Draft e partida que o usuário
  marcar como real.
- **Uma partida acompanhada e a importada da mesma partida são uma só:** o vínculo pela data e hora (a importada traz a
  da linha do histórico; a acompanhada, a do seu início). Junta o draft, as anotações ao vivo e o mapa com os números
  do fim.
- **Na tela:** Draft e partida ganha a lista "Partidas reais" (as importadas e as marcadas), com o filtro de hoje
  (campeão, resultado, tipo) e a marca "real" editável nas acompanhadas.

## Parte 1 — Importar em lote e o formulário de cada partida ⏳

**Importar em lote:**
- um botão importa todas as pastas lidas ainda fora do banco;
- o que o leitor já dá entra direto: os números, as curvas, a data, o tipo;
- o que precisa do usuário fica "a confirmar": os 10 campeões (os retratos usam skins), quem é o usuário e o
  resultado (a ler do placar: VITÓRIA ou DERROTA). Os números já servem para a Parte 2 antes da confirmação; os
  campeões, só depois dela.

**Os 10 campeões pelo retrato** (hoje são digitados, sem o retrato à vista; os retratos usam skins, e os ícones do LoL
de PC do Data Dragon não os reconhecem):
- **o retrato ao lado de cada campo da confirmação:** o recorte do rosto de cada jogador na tela Dados (o leitor das
  dicas já sabe onde fica), para o usuário ver a skin e escolher o campeão;
- **cada confirmação ensina o reconhecimento:** o retrato confirmado vira uma referência daquele campeão com aquela skin
  (uma biblioteca local, como `referencias/campeoes/` do coletor). Numa partida nova, cada campo já vem sugerido pela
  referência mais próxima, com a distância; acima de um corte, fica em branco;
- **a correção é sempre do usuário,** também depois de gravar: corrigir um campeão corrige a referência e a partida;
- **na importação em lote,** as partidas cujos 10 retratos têm referência próxima entram com os campeões sugeridos,
  marcadas "a conferir"; as outras ficam "a confirmar". Sem isso, confirmar 50 partidas é digitar 500 nomes.

**O formulário** (por partida, só do usuário; tabela nova, fora da exportação pública):
- **oponente de rota:** nível de habilidade, de 1 a 5;
- **fase de rotas:** dificuldade, de 1 a 5, e uma nota;
- **lutas de equipe:** o impacto de cada um dos 10 campeões, de −2 a +2;
- **momentos-chave**, quantos quiser, cada um com:
  - quem usou e o quê: uma habilidade (das fichas de kit; ex.: a Parede de Vento do Yasuo), um item ativo ou passivo
    (do catálogo da loja), uma runa ou um feitiço;
  - quem ela atingiu e o que impediu (ex.: "a ultimate do Ornn como iniciação", "o teleporte para a luta");
  - a fase: rota, objetivo ou luta de equipe;
  - uma nota livre.

## Parte 2 — O que pesa na vitória ⏳

**Os dados:**
- uma linha por partida: a diferença entre o time do usuário e o inimigo, e entre o usuário e o oponente de rota;
- as métricas em dois grupos:
  - **resultado** (ouro total, abates, estruturas): consequência da vitória, ficam só de contexto;
  - **processo** (diferença de ouro aos 10 min pela curva, participação em lutas, dano sofrido por morte, sentinelas,
    controle de grupo, mitigação, as anotações da Parte 1).

**O modelo** (Python, como o leitor; barato, retreina a cada importação):
- XGBoost raso e uma regressão logística regularizada como base;
- validação deixando uma partida de fora; a importância por SHAP;
- guarda a precisão de cada treino, para ver o ganho com a base crescendo.

**Na tela:**
- as métricas que mais se associaram à vitória, com a incerteza e o número de partidas;
- em cada partida, onde ela ficou fora do normal do usuário.

Com poucas partidas a tela diz "parece pesar", nunca "decide".

## Parte 3 — A simulação contra o real ⏳

**Antes:** ler os itens, as runas e os feitiços de cada jogador (as telas `20-runa-*` e `30-item-*` já são coletadas;
falta o leitor delas).

**A calibração:**
- simular cada partida real com as builds, runas e feitiços usados, contra a composição real e no tempo real;
- comparar o previsto (dano, durabilidade, a corrida) com o que aconteceu;
- se a previsão acompanha o real, a troca de um item por vez (a medida de hoje) vale como o impacto de cada item, runa
  e feitiço naquela partida; se não acompanha, a calibração mostra onde o simulador erra.

Com dados reais sozinhos não dá para isolar um item: ele aparece em poucas partidas e sempre junto de outros.

## Ordem

1. Parte 1 (importação em lote e o formulário);
2. Parte 2 (o que pesa na vitória);
3. Parte 3 (o leitor de itens e runas, depois a calibração).
