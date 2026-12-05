# Rodada 24 — Partidas reais: anotações do jogador, o que pesa na vitória e a simulação contra o real

Proposta de 03/12/2026, combinada com o usuário na conversa da recoleta. O desenvolvimento começou em 04/12/2026, a
pedido do usuário.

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

## Parte 1 — Importar em lote e o formulário de cada partida ✅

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
  - uma nota livre;
- **build escondida ou trocada**, por jogador (pedido de 04/12/2026). A tela de itens do fim mostra só o que ele tinha
  no fim, e isso pode enganar:
  - **o que aconteceu:** vendeu tudo no fim; vendeu e comprou outros itens, sem o mesmo impacto; ou ficou alternando
    itens durante a partida para ver qual pesava mais;
  - **a build de verdade:** o usuário informa a versão da build antes do fim (os itens, do catálogo da loja), que vale
    no lugar da lida;
  - **o item que alternava:** qual item entrava e saía quando sobrava ouro, e no lugar de qual (ex.: comprar o Sinal
    de Sterak enquanto o Anjo Guardião recarregava);
  - **na análise:** o jogador marcado sem a build de verdade fica fora da leitura de itens (Parte 3) e da
    progressão; com ela, entra com a informada e a marca de "informada pelo usuário".

**O patch de cada partida** (hoje não é guardado; as telas do fim não mostram o patch):
- um calendário dos patches com a data de início de cada um (um YAML do seed); cada partida recebe o patch pela data e
  hora da linha do histórico, e o usuário pode corrigir;
- as 50 de hoje são do **7.3g** (informado pelo usuário), mas a base do app ainda é o 7.3f (as notas do 7.3g não foram
  aplicadas). A data já está em cada pasta, então o patch pode ser preenchido depois sem coletar de novo;
- serve para as Partes 2 e 3: filtrar ou separar por patch, e simular cada partida com as regras do patch dela.

### Como ficou (04/12/2026)

- **O leitor da partida** (`tools/leitor/partida.py`, testes em `test_partida.py`):
  - **resultado pela cor do título do placar:** vermelho é DERROTA, azul é VITÓRIA. Nas 93 pastas coletadas, as duas
    cores se separaram sem nenhum caso duvidoso;
  - **quem é o usuário:** a faixa amarela à esquerda da linha dele no placar. O time do usuário é sempre o da
    esquerda: a1 em 47 das 59 partidas, e as outras 12 entre a2 e a5;
  - **os retratos:** recortados da visão geral de Dados para `<pasta>/retratos/a1.png`… e comparados com duas
    bibliotecas:
    - os retratos que o usuário confirmou (`capturas/retratos/`, fora do git como as prints): o mesmo retrato em
      partidas diferentes fica a no máximo 0,12; campeões diferentes ficam a 0,5 ou mais. O corte é 0,30;
    - os ícones padrão do seed (`seed/campeoes/`): reconhecem bem a skin padrão (Lux a 0,19, Kayn a 0,25) e mal as
      outras skins. Sugere abaixo de 0,35, ou abaixo de 0,60 quando o segundo campeão fica 0,15 ou mais atrás.

    As três opções mais próximas aparecem sempre ao lado do campo, com a distância.
- **Banco, schema v38:**
  - `partida_importada` ganhou:
    - `estado`: confirmada, a conferir (os 10 sugeridos) ou a confirmar;
    - `sugestoes`, `patch` e `patch_manual`;
    - `live_game_id`: a partida acompanhada que é a mesma.
  - A tabela nova `partida_anotacao` guarda o formulário e fica fora da exportação pública.
  - Gravar de novo atualiza o registro no lugar: o id, o formulário e o vínculo continuam.
- **O calendário dos patches** (`seed/calendario_patches.yml`, `PatchCalendar`):
  - as datas são as das notas oficiais;
  - o 7.3g começa em 22/11, porque o usuário informou que as partidas desde então já são do 7.3g, embora a nota seja
    de 25/11;
  - o patch escolhido pelo usuário prevalece, também nas gravações seguintes.
- **Importar em lote:**
  - `POST /api/partidas-importadas/importar-tudo` roda como tarefa, com o registro na tela, e a coleta pelo celular
    também importa no fim;
  - a primeira rodada importou as 59 partidas lidas: 33 vitórias e 26 derrotas, todas do 7.3g e "a confirmar";
  - os ícones sugeriram 341 dos 590 campeões. Nenhuma partida teve os 10 sugeridos, porque ainda não havia retrato
    confirmado;
  - cada confirmação ensina a skin, e a sugestão melhora a partir da partida seguinte.
- **Na tela** (Draft e partida › Fim da partida, aberto também na lista de partidas):
  - **"Partidas reais":** as importadas e as acompanhadas marcadas "partida real" (caixa no cabeçalho da partida). Os
    filtros são campeão, resultado, tipo, patch e situação;
  - **ao abrir uma partida:**
    - os 10 retratos ao lado dos campos, com as opções sugeridas e os números da visão geral;
    - o resultado e você, já marcados pelo placar;
    - o patch;
    - o vínculo com a partida acompanhada (automático pela hora, até 60 min; editável);
  - **o formulário:**
    - oponente de rota e nível;
    - dificuldade e nota da fase de rotas;
    - impacto de −2 a +2 dos 10;
    - momentos-chave: quem, habilidade (do kit do campeão escolhido), item, runa ou feitiço, alvos, o que impediu, fase
      e nota;
    - build escondida ou trocada, só dos jogadores marcados: o caso, a build de verdade e o item que alternava.

## Parte 2 — O que pesa na vitória ✅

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

### Como ficou (04/12/2026)

- **O treino** (`tools/analise/vitoria.py`, testes em `test_vitoria.py`) lê o banco só para leitura e devolve um JSON;
  `WinFactorsService` o roda depois de cada importação em lote e quando o usuário pede, e guarda cada treino na tabela
  `vitoria_modelo` (fora da exportação pública).
- **Sem XGBoost:** a máquina não tem xgboost, scikit-learn nem scipy, e nada é instalado. Os dois modelos são escritos
  em numpy:
  - regressão logística com L2, ajustada por Newton;
  - árvores de profundidade 2 em boosting, com folhas de Newton (o mesmo princípio do XGBoost, raso e com poucas
    rodadas);
  - a importância por SHAP: exata na logística (coeficiente × desvio da média) e, nas árvores, o TreeSHAP por caminho
    calculado enumerando os subconjuntos (profundidade 2 deixa isso barato); o teste confere que a soma dá a previsão;
  - a estabilidade do sinal em 200 reamostragens: uma métrica que troca de sinal em mais de 20% delas fica cinza.
- **As métricas** são a diferença do time do usuário para o inimigo:
  - **processo:** ouro e EXP aos 10 min (pelas curvas), por minuto: tropas, monstros, dano a campeões, dano sofrido e
    cura e escudo; controle de grupo, dano sofrido por morte, mitigação, mortes de alto valor, visão e sentinelas, e a
    participação do usuário em lutas;
  - **resultado** (ouro total, abates, ouro de torres, dano a estruturas, dragões): só contexto, nunca no modelo;
  - **as do formulário** (dificuldade da rota, nível do oponente, impacto, o usuário contra o oponente de rota) entram
    quando 70% das partidas as tiverem; até lá a tela diz que estão fora;
  - só treina com 8 partidas ou mais, e pelo menos 3 vitórias e 3 derrotas.
- **Primeiro treino**, nas 59 partidas (33 vitórias), deixando uma de fora:
  - chutar sempre "vitória" acerta 56%;
  - a regressão logística acerta 92% (perda log 0,30) e as árvores, 85% (0,37);
  - pesaram mais, com o sinal estável:
    - o dano sofrido por minuto (mais atrapalha);
    - a cura e escudo por minuto, o dano sofrido por morte e o dano a campeões por minuto (mais ajuda);
    - depois a participação em lutas, os monstros e a mitigação.
- **A ressalva da tela:** são associações. O dano sofrido, por exemplo, também cresce quando o inimigo já está na
  frente, e as métricas por minuto carregam um pouco do resultado.
- **Na tela** (Fim da partida, abaixo das partidas reais):
  - a tabela de pesos, com a barra do SHAP somado dos dois modelos, a direção, o sinal mantido e as médias nas
    vitórias e nas derrotas;
  - o contexto e o histórico do acerto;
  - em cada partida aberta, "fora do seu normal": os números do próprio usuário a 1,5 desvio ou mais da média dele.

## Parte 3 — A simulação contra o real ✅

**Antes:** ler os itens, as runas e os feitiços de cada jogador (as telas `20-runa-*` e `30-item-*` já são coletadas;
falta o leitor delas).

**A calibração:**
- simular cada partida real com as builds, runas e feitiços usados (a build informada quando o jogador está marcado
  com a build escondida ou trocada; sem ela, o jogador fica de fora), contra a composição real e no tempo real;
- comparar o previsto (dano, durabilidade, a corrida) com o que aconteceu;
- se a previsão acompanha o real, a troca de um item por vez (a medida de hoje) vale como o impacto de cada item, runa
  e feitiço naquela partida; se não acompanha, a calibração mostra onde o simulador erra.

Com dados reais sozinhos não dá para isolar um item: ele aparece em poucas partidas e sempre junto de outros.

### Como ficou (04/12/2026)

- **O leitor do equipamento** (`tools/leitor/partida.py`, junto do leitor da Parte 1):
  - lê os itens das colunas laterais da tela `30-item-*`, as runas da `20-runa-*` (a fundamental e as quatro) e os
    feitiços do placar, comparando com os ícones do seed;
  - guarda tudo em `dados.json › equipamento` e na `medidas.equipamento` de cada jogador; "Reler as importadas" relê as
    partidas que já estavam no banco;
  - nas 59 partidas: 3 jogadores sem nenhum item lido e 1 runa duvidosa em 2.950;
  - os testes desenham telas com os próprios ícones do seed e conferem o que volta.
- **A calibração** (`RealCalibrationService`, a matemática em `RealCalibrationModel`):
  - toda partida **confirmada** vira uma luta de equipe 5 contra 5 na Arena:
    - cada jogador com os itens, as runas e os feitiços lidos, no minuto em que a partida acabou;
    - o nível pela parte do jogador na EXP da partida;
    - o cérebro automático;
    - 3 sementes, que mudam só as posições;
  - **ficam de fora, com o motivo:**
    - partida com campeão em branco;
    - campeão que a Arena não conhece: a luta o deixaria de fora sem avisar (hoje a Rek'Sai, que ainda não está no
      catálogo do 7.3g);
    - jogador marcado com build escondida ou trocada sem a build de verdade.

    A build informada no formulário substitui a lida.
  - **compara:**
    - a parcela de cada jogador no próprio time (dano causado, dano sofrido, cura e escudo), simulada contra a da tela
      de Dados: Spearman, erro médio em pontos e viés por classe. O viés do time inteiro é sempre zero, porque as
      parcelas somam 100;
    - o vencedor da luta (a vantagem de vida no fim) contra o resultado da partida, ao lado do acerto de chutar
      sempre o resultado mais comum;
  - **"acompanha" o real** com 8 partidas ou mais e Spearman de 0,5 ou mais na parcela de dano. Só então a troca de
    um item por vez (`POST /calibracao/impacto`: a mesma luta sem cada item de um jogador) diz algo daquele item
    naquela partida. Antes disso, a tela avisa que é do simulador;
  - cada calibração fica na tabela `calibracao_real` (fora da exportação pública). O teste confere que a mesma luta
    dá os mesmos números.
- **Na tela** (Fim da partida, abaixo do que pesa na vitória):
  - o resumo, a tabela por medida e as partidas de fora;
  - cada luta com as parcelas simulada / real dos 10 e, embaixo, "Cada item de fora" para qualquer jogador.
- **Ainda não rodou no banco de verdade:** nenhuma partida está confirmada. Numa cópia do banco, 12 partidas foram
  confirmadas à força, com os campeões em branco preenchidos pela sugestão ou por um campeão qualquer (só para
  exercitar):
  - das 12, 9 lutaram (3 tinham a Rek'Sai);
  - a luta apontou o vencedor em 78%; chutar acerta 67%;
  - o Spearman ficou em 0,43 no dano causado, 0,62 no dano sofrido e 0,27 na cura e escudo;
  - o erro médio ficou em 9, 6 e 15 pontos;
  - na cura e escudo, o simulador dá parcela demais aos atiradores e lutadores, e de menos aos controladores e
    tanques.

  Com campeões em parte inventados esses números não valem como calibração; servem de ordem de grandeza.

## Revisão das partidas ✅ (depois da parte 3)

O pedido: a tela de partidas estava ruim de revisar. Os campeões deviam ser confirmados numa tela à parte, onde uma
confirmação vale para todas as ocorrências; a partida devia imitar o fim de partida do jogo, com os ícones; e cada
dado se corrige clicando nele.

- **Confirmar campeões** (botão ao lado de "Partidas reais", `components/ChampionGroups.jsx`):
  - junta os retratos ainda não confirmados de todas as partidas em grupos do mesmo rosto (`partida.py grupos`). Os
    retratos são recortes da mesma tela, então o mesmo campeão com a mesma skin fica a no máximo ~0,12 de distância e
    dois campeões a pelo menos ~0,5 (medido em 120 jogadores confirmados); o corte do grupo é 0,25;
  - cada grupo sugere o campeão de um retrato já confirmado (abaixo de 0,30), senão o que o leitor sugeriu para a
    maioria; "Confirmar os N grupos iguais a um retrato confirmado" confirma esses de uma vez;
  - um rosto que não é do grupo sai com um clique e fica para depois;
  - no banco de hoje: 520 retratos pendentes viram 128 grupos (o maior com 23), 67 deles já com o nome vindo de um
    retrato confirmado; o agrupamento leva ~2,4 s.
- **A confirmação é por jogador** (schema v39: `partida_importada_jogador.confirmado`). A partida fica "confirmada"
  quando os 10 estão confirmados; "a conferir" com os 10 preenchidos; senão "a confirmar". Reler as importadas mantém
  quem foi confirmado. As partidas confirmadas antes ficam com os 10 confirmados.
- **Os retratos não estavam sendo ensinados:** o Java passava os campeões em JSON na linha de comando, e o Windows
  perde as aspas. Agora vão num arquivo (`@arquivo`), num só processo por confirmação (`ensinar-lote`), fora da
  resposta (uma fila de uma linha só, porque cada execução grava o `indice.json`).
- **A partida como o fim de partida do jogo** (`RealMatchEditor.jsx`):
  - o resultado grande no topo (clique troca), o patch (o do calendário ou o escolhido), a partida acompanhada e a
    nota, que se grava ao sair do campo;
  - os dois times lado a lado, cada jogador com o retrato recortado, o campeão, os feitiços, a runa principal e as
    quatro runas, os 6 itens e as barras de dano, sofrido, cura e escudo e ouro (da visão geral de Dados), mais abates
    e participação;
  - **clicar no campeão** abre as opções do retrato, a busca de qualquer campeão e "Sou eu". Um campeão não
    confirmado aparece em amarelo com "?"; "Confirmar os N sugeridos" aceita a tela como está;
  - **clicar num ícone** abre a correção: o que foi lido (com a distância), a busca, espaço vazio / não sei e voltar
    ao lido. Borda laranja tracejada: o leitor só aceitou o ícone por estar à frente do segundo (vale conferir). As
    correções ficam no formulário (`correcoes`), e a calibração as usa no lugar do lido;
  - **"build mudou?"**, ao lado dos itens de cada um: vendeu tudo / trocou / alternava, com a build de verdade em
    ícones;
  - o formulário (oponente de rota, fase de rotas, impacto, momentos) fica embaixo, recolhido. O formulário agora é
    gravado por partes (`PUT /anotacao` junta as chaves enviadas; `null` apaga uma), então o placar e o formulário
    não se sobrescrevem.
- **A lista** mostra o resultado em cor e os 10 campeões em ícones.
- Novos endpoints:
  - `GET /retratos/grupos`;
  - `POST /retratos/confirmar` {campeao, membros};
  - `PUT /{id}/jogador/{chave}`;
  - `POST /{id}/confirmar-campeoes`;
  - `PUT /{id}/resumo` {resultado, meu, patch, nota}.

### Depois da revisão (05/12/2026)

- **As barras de dano e sofrido por tipo:** a dica lida sobre a célula de Dados (Rodada 23, parte 4.c) traz, por
  Campeão, o físico, o mágico e o verdadeiro. A barra soma os três de cada jogador, em laranja, roxo e branco; o que o
  total de Dados tem além dos Campeões listados (torres, tropas, monstros, mais de 2%) fica cinza. O título da barra dá
  os números e as porcentagens. Os 640 jogadores têm a dica; quando a célula de Dados não foi lida, a barra usa o total
  da dica.
- **A bota no último espaço:** o jogo sempre põe a bota no 6º espaço, comprada quando for; o leitor pula os espaços
  vazios, então a bota de quem tinha 4 itens aparecia no 5º. Agora os 5 primeiros espaços têm os outros itens na
  ordem lida e o 6º, a bota (a categoria Botas do catálogo, encantamentos incluídos). A correção do 6º espaço só lista
  botas, e a dos outros, nunca. O lugar da bota não diz quando ela foi comprada: nada usa a ordem dos espaços hoje
  (a calibração segura os itens como um conjunto), e nada deve tirar dela o momento da bota.
- **XGBoost:** instalado com a permissão do usuário (`pip install --user xgboost`, que trouxe o scipy; o numpy ficou no
  1.26.4, que o pandas da máquina pede). As árvores do modelo da vitória passam a ser o XGBoost pela API nativa (o
  invólucro do scikit-learn pediria o scikit-learn): profundidade 2, 60 rodadas, eta 0,1, método exato e uma thread
  (determinístico), SHAP pelo `pred_contribs`. Sem o XGBoost (outro computador), as árvores em numpy de antes. A tela
  diz qual rodou. Nas 64 partidas, deixando uma de fora: XGBoost 83%, as árvores em numpy 86%, a logística 86%, chutar
  58%; as mesmas métricas no topo, na mesma ordem (dano sofrido por minuto, dano sofrido por morte, cura e escudo,
  dano a Campeões, participação).
- **A luta que nunca acabava:** a primeira calibração com as 64 partidas confirmadas parou com `StackOverflowError` na
  partida de 28/11 18:57. A Yuumi tinha Cajado Aquafluxo (dispara "ao curar ou proteger um aliado") e Eco Harmônico
  (cura aliados pelo Poder de Habilidade). O delta de um efeito disparado é a ficha com ele ligado menos desligado, e os
  40 de PdH da Corredeira subiam a cura do Eco: a Corredeira ganhava "cura 10 e cura em aliados 10" como se fossem
  dela, curava um aliado e disparava a si mesma, sem recarga, para sempre. Correção na Arena: dentro dos efeitos "ao
  curar aliado", o que eles dão a um aliado não os dispara de novo (`Arena.allyHelped`). Os testes de ouro não mudaram.
  Teste: `RealCalibrationServiceTest.aSupportWhoseAllyHealsSetEachOtherOffStillFights` (estoura sem a correção).
  Fica para depois: o delta de um efeito ainda leva a cura e o escudo que outros efeitos ganham com os status dele.
- **O delta de um efeito só leva a cura e o escudo dele:** a causa da luta que nunca acabava. O delta continua sendo a
  ficha com o efeito ligado menos desligado, mas a cura, a cura em aliados, os escudos (comum, mágico, físico, em
  aliados) e a estase, que a Arena dá de uma vez a cada disparo, só ficam nele quando as linhas do próprio efeito são
  desse tipo (as linhas condicionais do efeito do item, da runa ou do campeão, ou as linhas condicionais da passiva da
  loja). O resto (PdH, Aceleração...) fica como antes. A Corredeira agora dá só +40 de PdH e +15 de Aceleração; a cura a
  mais que esse PdH daria por outro efeito deixa de ser dada como uma cura da Corredeira a cada disparo
  (`FighterBuilder.Triggered.own`, `FighterBuilder.ONE_SHOT`, que a Arena passou a usar). A trava de `Arena.allyHelped`
  fica, por garantia. Os testes de ouro não mudaram. Teste: `TriggerOneShotDeltaTest` (sem a correção, a Corredeira
  tem "Heal 10, Ally Heal 10").
- **A primeira calibração com as partidas confirmadas** (60 lutadas, 3 sementes; fora: 2 com "vendeu tudo" sem a build
  de verdade, 2 com Rek'Sai, sem ficha na Arena):
  - o vencedor: a luta acerta 73%, chutar o mais comum 58%;
  - a parcela de cada jogador no time, Spearman: dano 0,41 (erro médio 9 pontos), sofrido 0,52 (5,8), cura e escudo
    0,28 (14,6). A tela ainda diz "não acompanha" (o critério é dano ≥ 0,5), então as trocas de item não valem ainda;
  - os vieses maiores: a cura e escudo dos Controladores sai 19 pontos abaixo do real (as curas e escudos de suporte da
    Arena são fracos ou pouco usados), o dano dos Especialistas 7 abaixo.

## Ordem

1. Parte 1 (importação em lote e o formulário);
2. Parte 2 (o que pesa na vitória);
3. Parte 3 (o leitor de itens e runas, depois a calibração).
