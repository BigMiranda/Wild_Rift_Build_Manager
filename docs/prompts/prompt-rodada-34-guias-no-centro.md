# Rodada 34 — A guia no centro: saídas, estrelas, campeões com motivo e regras táticas

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 33** (os troncos pelo trilho). Leia o `CLAUDE.md`, a
> `docs/proposta-site-enxuto.md` ("IAs que geram guias" e "A prova"), os docs das rodadas 22 (guias), 28 (estilos,
> planos, respostas e o "Como jogar"), 29 (aplicar a partidas reais, "e se") e 31, e o commit `6f6390f` (guias em
> árvore).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-34.md`.

## O que o usuário quer (20/12/2026)
**A guia vira o coração do projeto.**
- Cada guia é um **fluxograma de decisão** que, para cada partida, chega a uma build.
- **Uma guia não leva a uma build só,** mas a **algumas saídas** (menos de 10), cada uma com:
  - a build: itens, runas e feitiços;
  - o **estilo de jogo**: propósito, plano e postura;
  - **regras táticas**. Ex.: "esperar o inimigo gastar certos recursos para usar os seus";
  - o nível de dificuldade;
  - a **efetividade com a confiança**.

  Ex.: um Ornn pode ter saídas mais versáteis e seguras, outras mais unidimensionais e carregadoras, e assim por
  diante. Não são só essas quatro combinações: o nome sai das medidas.
- **As IAs geram as melhores guias que puderem:** uma guia publicada por campeão, mais as do usuário.
- **Notas de 0 a 5 estrelas, com uma casa decimal,** e não porcentagem:
  - numa guia gerada pela IA, a IA dá a nota, e o usuário pode dar a dele também;
  - numa guia criada pelo usuário, ele dá a nota, e a IA pode dar a dela também;
  - as duas aparecem separadas.
- **As condições aceitam um campeão específico ou alguns campeões com o mesmo motivo escrito,** não só condições gerais.
- **As guias servem nas partidas:** numa partida real, ou só contra um oponente de rota (os minutos iniciais), comparar
  a build da partida com a que a guia daria pela ramificação daquela partida.

## Parte 1 — O formato: saídas e notas
- **No documento da guia** (`Guide`, o espelho `guideShape.js` e a migração do `SchemaManager`), as **saídas**: no máximo
  10 por guia (seed). Cada uma tem:
  - o nome;
  - a build (itens com a ordem, runas, feitiços);
  - o estilo (propósito, plano, postura, da Rodada 28);
  - as regras táticas (Parte 3);
  - as qualidades medidas (Parte 4);
  - a nota da IA e a nota do usuário.
- **As folhas da árvore apontam para saídas.** Ler a guia numa partida devolve as saídas que valem para ela, ordenadas,
  cada uma com a nota **naquele contexto**.
- **Guias antigas abrem iguais:** cada caminho delas vira uma saída, com o nome do caminho e sem nota.
- **As notas:**
  - de 0,0 a 5,0, em passos de 0,1;
  - `nota_ia` vem das medidas, pela régua no seed, com a confiança (intervalo e N de lutas) ao lado e nunca dentro da
    nota;
  - `nota_usuario` é editável, por saída e pela guia.
  - Se o veredito da calibração for "não acompanha", a nota da IA leva o aviso "pelo simulador (ainda não confere com
    o real)".
- **A tela da guia** (Build › Guias) mostra as saídas como cartões: a nota da IA, a do usuário, a confiança, as
  qualidades e o "Como jogar" (Rodada 28) de cada uma. O caminho aceso numa partida destaca as saídas da vez.

## Parte 2 — Condições por campeão, com motivo
- **Tipos novos:** `adversario_campeao` e `aliado_campeao`, com um campeão ou uma lista.
- **Grupos com nome e motivo:**
  - um grupo é reutilizável entre as guias, numa biblioteca, com o nome, os campeões e o motivo escrito. Ex.: "curas
    fortes: Soraka, Aatrox, … — porque o corta-cura rende contra eles";
  - a condição `grupo` aponta para ele;
  - grupos gerados pela IA a partir dos perfis e das respostas da Rodada 28 levam o motivo medido;
  - os do usuário levam o texto dele.
- **A leitura explica a condição:** "o adversário de rota é Darius (grupo: contato repetitivo físico)".
- `Guide.reduce`, o espelho JS e a paridade de fixtures cobrem os tipos novos.

## Parte 3 — Regras táticas na saída
- **Um plano novo, "punir o recurso"** (no seed `planos_*`, sem nome no código):
  - **esperar:** a saída espera o adversário gastar um recurso-chave (o avanço, o controle, o escudo ou um feitiço
    lido da ficha e do feitiço dele);
  - **entrar:** usa os seus enquanto o dele estiver em recarga;
  - **o relatório da luta** mostra a janela: o recurso gasto, quando e a entrada.
- **As regras de uma saída** são uma lista de planos e condições curtas (ex.: "trocar e recuar até o minuto 6; depois,
  punir o avanço"). A Arena e a partida simulada as executam quando a saída é usada.
- **O "Como jogar"** (Rodada 28) lê as regras da saída.
- 🎯 **Teste:** um lutador de teste com "punir o recurso" não entra enquanto o avanço do adversário está pronto, e entra
  na janela em que ele está em recarga.

## Parte 4 — As qualidades medidas de cada saída
Medidas nas lutas de rota e de equipe, contra o conjunto de adversários da Rodada 28, com as sementes de sempre:
- **efetividade:** a nota da build no papel do estilo;
- **versatilidade:** o quanto a efetividade se mantém contra perfis diferentes (o pior décimo e a dispersão);
- **segurança:** mortes e o pior caso;
- **carregar:** a parcela de dano no time e quanto ela mexe na vitória (o w da Rodada 27);
- **dificuldade:** vem da Rodada 35. Até lá, "não medida".

**O nome da saída** sai das qualidades, por regras do seed (ex.: "versátil e segura", "carregadora, unidimensional").
O usuário pode renomear.

## Parte 5 — A IA monta a guia
- **"Campanha de guias"** em Admin › Campanhas, por campeão:
  1. **o tronco** de cada propósito (Rodada 33);
  2. **as saídas:** variações de estilo, plano e runas sobre os troncos, que ficam se forem diferentes o bastante nas
     qualidades (distância no seed) e não perderem para outra saída em tudo;
  3. **os ramos:** pela montagem por casos (`GuideAssembly`), com os tipos novos (campeão, grupo, perfil). Um ramo só
     nasce se ganhar do tronco nas mesmas partidas por mais do que a sorte explica, e vier do mesmo trilho. No máximo 3
     perguntas por caminho;
  4. **as notas da IA** e o texto de cada ramo: "com 2 ou mais magos, +6% de tempo de vida do atirador, em 240 lutas".
- **Uma guia publicada por campeão,** marcada "da IA". As do usuário convivem, com a origem à vista.

## Parte 6 — A prova do Ornn (antes de rodar para todos)
- **Ornn, 3 propósitos, orçamento curto.** A campanha para os outros campeões só roda se, em partidas que a IA não viu:
  - a guia ganhar do próprio tronco sem ramos;
  - a IA com o propósito ganhar das regras táticas nas medidas daquele propósito (se a Rodada 30 tiver IA de time,
    use-a);
  - pelo menos 70% dos itens da guia estiverem no trilho;
  - houver pelo menos 3 saídas distintas com nome.
- **Pendência do usuário:** ler a guia do Ornn e dizer se reconhece as decisões e as saídas.
- **Se a prova não passar:** as guias saem do trilho, com as saídas de estilo e sem ramos gerados. O doc diz qual ponto
  falhou.

## Parte 7 — A guia nas partidas
- **Na tela da partida real** (Rodada 29), para cada jogador:
  - "a guia deste campeão daria": a saída da vez pela ramificação daquela partida;
  - "e se" com ela, contra a build real (o modo da Rodada 29);
  - a mesma comparação **só contra o oponente de rota**, aos minutos 3, 6 e 10 (duelo de rota com o adversário real).
- **Na Arena:** escolher uma saída da guia, ou deixar a guia escolher pelo adversário.
- **Em Build › Guias:** "aplicar às minhas partidas reais" mostra, por saída, em quantas partidas ela teria sido a da
  vez e o Δ contra a build real.

## Parte 8 — Fechamento
🎯 **Testes:**
- a guia antiga lê igual;
- a nota fica sempre entre 0,0 e 5,0, com uma casa;
- `adversario_campeao` e `grupo` leem igual no Java e no JS;
- uma saída dominada em tudo por outra não entra;
- a exportação pública leva as saídas, as notas e os grupos, e nada das partidas reais.

**Ao fechar:**
- o doc traz a guia do Ornn inteira e as medidas da prova;
- o `CLAUDE.md` atualizado;
- a linha desta rodada na `fila-domingo.md`.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão ou item por nome no código. Campeões só entram como **dados**: nas condições das guias e
  nos grupos.
- Sem push.
