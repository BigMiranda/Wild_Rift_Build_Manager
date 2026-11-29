# Rodada 21.b — Critérios aprendidos: o sistema decide o que mede bem, os estilos e onde buscar

> Prompt para o Claude Code, no branch `main`, depois da 21 (IA de liga), antes da 22. Leia o `CLAUDE.md` e os docs das
> rodadas 10, 16, 19, 20, 20b e 21.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-21b.md`.

## Por que
O usuário conhece bem o Ornn no topo e o básico das outras rotas. Os pesos escritos à mão nos seeds herdam esse limite:
- a nota de composição do draft;
- os objetivos por classe do Atlas;
- os propósitos da Rodada 22;
- os pesos da Efetividade.

**Objetivo:** o sistema **aprender** esses critérios dos próprios dados. Os seeds viram só o ponto de partida e a
reserva quando faltar dado.

**Os dados que existem, em ordem de fidelidade:**
1. **Realidade:** a meta chinesa (presença, banimento e vitória por campeão, rota e elo; Rodada 20) e as partidas
   importadas por print (Rodada 23, quando houver).
2. **Simulação longa:** a partida inteira (Rodada 10).
3. **Simulação curta:** as lutas da Arena (liga, campanhas, Atlas, Efetividade). Todas já ficam guardadas.

**A regra desta rodada:** cada critério aprendido é validado num pedaço separado dos dados. Só substitui o do seed se
prever melhor. O relatório mostra os dois.

**Ferramentas:**
- **Inferência em Java, sem dependência nova:**
  - regressão linear/logística com regularização;
  - k-means / mistura gaussiana;
  - árvores de decisão em conjunto (gradient boosting pequeno);
  - a `Network` que já existe, que serve como rede pequena.
- **Treino offline opcional em Python** (`tools/aprender/`), com numpy, que já está na máquina: só se for bem mais
  simples. O modelo sai como JSON que o Java lê.
- Sem PyTorch nem TensorFlow nesta rodada (veja o fim).

## Parte 1 — Conjunto de dados único
- **Tabela `amostra_luta`:** cada luta e partida simulada já rodada (campanhas, liga, Atlas, Efetividade, draft,
  primeiro encontro) vira uma linha.
  - **Contexto:** campeões, classes, rotas, minuto, itens, runas, feitiços, ouro, nível, estilo pedido e tipo de luta.
  - **Medidas:** dano causado/recebido, tempo vivo, controle aplicado, inimigos presos × s, distância média, trocas
    por minuto, recuos, uso da ultimate, curas e escudos, ouro e XP.
  - **Resultado:** vitória limpa, sobrevivência e vantagem.
  - Grave sem atrasar quem gera; com teto de tamanho e amostragem.
- **Tabela `amostra_partida`:** cada partida simulada inteira, com as composições, as builds lidas, o resultado e o
  ouro aos 10, 15 e 20 min.
- **Exportação para CSV/JSON** (`tools/aprender/`), com o dicionário de colunas.

## Parte 2 — Calibração com a realidade (o teste de sanidade de tudo)
- **Força simulada:** para cada campeão e rota, a força medida (vitória média nas lutas de rota da liga e na partida
  inteira, com as builds prováveis).
- **Comparação com a vitória real da meta chinesa:** correlação por rota e a lista dos que **mais discordam**. Ex.: "a
  simulação acha o X forte e ele tem 46% de vitória real".
- **Cada discordância grande vira uma suspeita** na tela Admin › Fichas, com a causa provável: ficha C/D,
  habilidade `EST`, IA sem treino, mecânica aproximada.
  - É a lista de onde corrigir primeiro, sem depender da experiência do usuário.
- **Acompanhar no tempo:** cada rodada que muda fichas ou IAs mostra a correlação nova. Ela é **o número que diz se o
  simulador está ficando mais fiel**.
- **Builds na fonte chinesa:** verifique se ela tem builds por campeão (o app de estatísticas deles mostra itens
  recomendados). Se tiver endpoint público de leitura, importe para a progressão (Rodada 19) e a busca, com cache e
  data, como o `importar_meta.py`. Se não tiver, registre.

## Parte 3 — Critérios de avaliação aprendidos
Hoje a nota de build e de campeão soma medidas com pesos fixos. Agora os pesos são aprendidos.
- **Alvo:** o resultado da partida inteira simulada (vitória e vantagem aos 15 e 20 min), **ajustado pela realidade**:
  quando a simulação de um campeão discorda da meta, a amostra dele pesa menos (Parte 2).
- **Explicativas:** as medidas das lutas curtas do mesmo campeão e build: dano, sobrevivência, controle, inimigos
  presos, trocas, pico por item.
- **Modelo:** um por função (Barão, Selva, Meio, Dragão, Suporte). Responde "quanto cada medida de luta curta prevê
  vencer a partida".
  - Comece linear regularizado (os pesos ficam legíveis: "para Suporte, controle aplicado vale 3x o dano").
  - Tente o gradient boosting pequeno só se ganhar na validação.
- **Uso:** os pesos aprendidos substituem os do seed em:
  - os objetivos por classe do Atlas;
  - a composição do draft (a calibração da 20.b passa a usar este conjunto);
  - a nota dos casos reais da Rodada 22;
  - o Índice Básico da Efetividade, como um índice novo ao lado do atual, sem trocar o antigo.
- **Na tela:** os pesos aprendidos por função, a validação, e o seed ao lado.

## Parte 4 — Estilos de jogo descobertos, e qual estilo usar
- **Descobrir:** agrupe (k-means ou mistura gaussiana) o comportamento das IAs da liga nas lutas, pelo vetor de
  medidas da Parte 1: distância mantida, tempo no alcance, trocas por minuto, recuos, iniciação, uso da ultimate.
  - O número de grupos escolhido pela validação.
  - Cada grupo recebe um nome sugerido pelas medidas mais marcantes ("troca curta e recua", "all-in", "cutuca de
    longe", "segura e enrola") e o usuário pode renomear.
  - **Compare com os estilos de entrada da Rodada 21:** se um estilo pedido não muda o comportamento (cai no mesmo
    grupo do padrão), a IA não aprendeu aquele estilo. Registre.
- **Classificar:** dado o comportamento de uma luta, qual estilo foi. Serve para o relatório da guia e, quando houver
  partidas importadas, para descrever o estilo de um jogador real.
- **Decidir:** um modelo "contexto → melhor estilo", treinado nas lutas da liga com o estilo pedido como entrada.
  - **Contexto:** matchup, minuto, itens, nível, ouro, Vida, recargas e posição.
  - Responde rápido (milissegundos).
  - **O Draft e partida (Rodada 23) usa este modelo para a 1ª resposta**, e a Arena confirma as 2 melhores quando há
    tempo.

## Parte 5 — Busca de runas e builds guiada por modelo
A busca (Descoberta, calculadora, Atlas) gasta lutas avaliando candidatos ruins.
- **Modelo substituto:** prevê a nota de uma build/runa sem lutar, treinado com todas as avaliações já guardadas e
  atualizado a cada campanha. Entradas: status totais, propósito, sinergias, itens e runas como presença.
- **A busca usa o substituto para ordenar e cortar candidatos**, e a luta de verdade só para os melhores e para
  explorar alguns incertos (eliminação sucessiva; um pouco de exploração para não ficar preso no que o modelo já
  acha).
- **Propósitos descobertos:** agrupe as builds que vencem por perfil de status e por medida. Os grupos viram
  propósitos sugeridos para o seed da Rodada 22, cada um com os campeões em que funciona. O usuário confere em vez de
  escrever.
- **Meça:** com o mesmo orçamento, a busca guiada acha builds iguais ou melhores que a busca atual? Em quanto tempo?
  Rode para 3 campeões de rotas diferentes e registre.

## Parte 6 — Tela "O que o sistema aprendeu" (Admin)
- A correlação com a realidade por rota, no tempo, e as suspeitas por campeão.
- Os pesos aprendidos por função, comparados ao seed.
- Os estilos descobertos, com exemplos (um replay de cada) e a matriz "estilo pedido × grupo".
- O ganho da busca guiada.
- Um botão "reaprender" e a data da última vez.

## Para o futuro (registre, não faça)
Aprendizado profundo de verdade (PPO, redes grandes, PyTorch) para a IA de luta só vale quando a liga da Rodada 21
mostrar que a rede pequena chegou no limite: a matriz de validação parou de subir com mais treino. Exigiria rodar o
simulador Java como ambiente para um treinador em Python. Registre a medida que indicaria esse momento.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependência nova no app. Python opcional, só em `tools/`, com o que já está instalado.
- Nenhuma regra cita campeão ou item por nome.
- Todo critério aprendido tem validação separada e o seed como reserva.
- Textos em pt e en.
