# Rodada 29 — A partida real numa tela própria: tudo do relatório, análises, detalhes do usuário e simulações "e se"

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 25** (a calibração com o critério novo). Leia o
> `CLAUDE.md` e os docs das rodadas 10 (partida simulada), 19 (progressão), 22 (propósito, guias e o caso do Ornn),
> 23 (o leitor e as dicas), 24 e 25.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-29.md`.

## O que o usuário pediu
Antes de crescer o site, **aproveitar melhor o app principal**: mais simples de usar, com mais informação útil. A
partida real (Rodada 24) hoje vive num painel do fim de partida (`LiveEndPanel`, `RealMatchEditor`). Ele quer:
- **a partida numa tela própria,** que abre à parte, com espaço para mais recursos;
- **tudo o que o relatório padrão do jogo traz e está no banco,** para os 10 jogadores, e ao lado as análises
  avançadas e as propostas de mudança de build;
- **aplicar uma build ou uma guia a uma partida,** para estimar como se sairia e comparar com a build real;
- **integração com o resto:** ver a build de qualquer jogador da partida na Arena, na partida simulada e na guia de
  build (status e progressões);
- **detalhes fornecidos pelo usuário:** completar a build de qualquer um dos 10 com o caminho (a ordem e os minutos)
  e salvar na partida como "detalhes fornecidos pelo usuário". **Para salvar, a build tem de terminar igual à lida.**
- **simular mudanças em até os 10 ao mesmo tempo,** trocando runas e itens. Simular pode mudar tudo; só salvar exige o
  fim igual.

## Parte 1 — A tela da partida
- **Rota própria** (`/partidas/:id`), com o botão "abrir em outra janela".
- **A lista das partidas reais** (`/partidas`):
  - filtros por campeão (meu e de qualquer jogador), resultado, tipo, patch, data e estado (confirmada/a conferir);
  - ordenação.
  - O fim de partida (`LiveEndPanel`) e o Draft e partida levam para ela.
- **O cabeçalho:**
  - o resultado, o tipo, a data, o patch, a duração e o placar;
  - o estado da leitura;
  - a partida acompanhada ligada (`live_game_id`), se houver.
- **As abas:**
  - **Placar:** os 10, com **todas** as colunas de todas as visões guardadas em `partida_importada_jogador.medidas`
    (Dados, EXP e as outras), com valor e %. Ordenação por coluna; o meu jogador e o meu adversário de rota em
    destaque.
  - **Gráficos:** as curvas de ouro e de EXP (`graficos`), com os minutos dos objetivos quando a anotação tiver.
  - **Dano:** o dano por tipo de cada jogador e a matriz de quem bateu em quem (as dicas), onde houver.
  - **Equipamento:** os itens, as runas e os feitiços dos 10, com a marca "lido" × "corrigido pelo usuário", e o
    caminho da build quando houver detalhes (Parte 2).
  - **Anotações:** o formulário da Rodada 24, como está.
  - **Análises:** como a partida aparece em "o que pesa na vitória" (os fatores fora do normal, já em
    `WinFactorsPanel`), e a luta simulada da calibração × o real, por jogador. Mostre o aviso da Rodada 25 quando a
    simulação ainda não acompanha.
  - **Propostas:** a Parte 5.
  - **Simular:** a Parte 4.
- **Nenhum campo fica de fora.** Faça um inventário de tudo o que o banco guarda de uma partida (tabelas, colunas e as
  chaves dos JSON) e um teste que falha se algum campo guardado não chegar à API da tela. Campos que o leitor ainda não
  lê ficam listados no doc.
- **Tudo é privado:** a tela e as APIs ficam fora do perfil `publico` e da exportação.

## Parte 2 — Detalhes fornecidos pelo usuário
- **Para cada um dos 10, o editor do caminho:**
  - a ordem dos itens;
  - opcionalmente, o minuto em que cada um fechou;
  - os componentes no meio, como na loja do app;
  - a ordem das habilidades, se o usuário quiser.
- **A sugestão inicial:** o modelo de progressão (Rodada 19) propõe a ordem mais provável que termina na build lida, e
  a curva de ouro da partida dá os minutos prováveis. Tudo marcado como estimativa até o usuário confirmar.
- **A regra de salvar (no servidor, não só na tela):**
  - os itens finais do caminho têm de ser os lidos (ou os corrigidos), bota incluída;
  - as runas e os feitiços têm de ser os lidos.
  - Se não forem, o servidor recusa e diz o que difere.
- **Corrigir a leitura é outra coisa:** um botão próprio, "corrigir item/runa lido", com a marca "corrigido pelo
  usuário". A correção nunca acontece por salvar detalhes.
- **Onde fica:**
  - uma tabela nova, `partida_detalhe_usuario` (partida, jogador, caminho em JSON, autor "usuário", data, patch);
  - nunca exportada;
  - a migração segue a numeração do `SchemaManager`.
- **Quem usa:** a calibração e as simulações passam a usar o caminho do usuário quando houver; sem ele, a estimativa.
  O relatório diz qual foi usado.

## Parte 3 — Abrir a build de qualquer jogador no resto do app
Cada jogador da partida tem "abrir em…", com a build dele (o caminho do usuário, ou a estimativa, e as runas e os
feitiços lidos):
- **Arena:** 1 contra 1 contra o adversário de rota real, com a build dele, ou o 5 contra 5 da partida, que é a luta da
  calibração.
- **Partida simulada:** os 10 assentos com as builds da partida.
- **Guia de build (Planner):** os status e as progressões pelo minuto, com a curva de ouro real ao lado.
- **Build temporária:** abrir não cria uma build na lista. Ela é temporária e tem "salvar como build" (privada, com a
  origem: "da partida X, jogador Y").

## Parte 4 — Simular "e se", em até os 10 jogadores
- **Variante:** para qualquer jogador:
  - trocar runas, feitiços, itens ou a ordem;
  - ou aplicar uma build salva;
  - ou aplicar uma guia, lida contra os adversários reais daquela partida (`Guide.reduce` com o draft dela).
- **Até os 10 com variante ao mesmo tempo.**
- **Os modos:**
  - **a luta de 5 contra 5 da partida:** a da calibração, com as mesmas sementes;
  - **o duelo de rota** contra o adversário real, em minutos escolhidos (padrão: 6, 10 e 15, com itens pelo caminho);
  - **a partida simulada,** com os 10 assentos.
- **Separar os efeitos:** com k jogadores mudados, rode "todos juntos" e "cada um sozinho" (k+1 simulações por
  semente), para o usuário ver o que veio de quem.
- **A comparação é sempre contra a simulação da build real, com as mesmas sementes;** os números reais aparecem ao
  lado, como referência.
  - Simulado contra real não é comparação de variante: a tela diz isso.
  - Diz também a confiança: se a calibração ainda não acompanha numa medida, o Δ dela sai marcado.
- **As medidas:** quem vence, dano, sofrido, cura e escudo, a parcela de cada um, a Vida que sobra, as mortes e o tempo
  até o primeiro abate. Com o intervalo pelas sementes.
- **Execução:** como as outras tarefas pesadas (o sino, o progresso e retomar), com a estimativa de tempo antes.
- **Salvar:** uma variante pode ser salva **como simulação** da partida, privada e com nome. Ela só vira "detalhes do
  usuário" se terminar na build lida (a regra da Parte 2).

## Parte 5 — Propostas de mudança de build
- **Para o meu jogador** (e, a pedido, qualquer outro), as alternativas perto da build real:
  - trocar um item;
  - trocar a bota;
  - trocar os dois últimos itens (como no caso do Ornn da 22);
  - trocar a runa essencial e as secundárias;
  - aplicar as respostas da Rodada 28, se existirem.
- **As candidatas:**
  - saem da Descoberta e da calculadora, restritas ao contexto da partida: os adversários reais, o ouro e os minutos
    dela;
  - respeitam o propósito (22). As fora do propósito só entram como "ciência", com margem.
- **A tela:**
  - as 3 melhores, com o Δ, o intervalo e o motivo medido;
  - o botão "aplicar como variante" (Parte 4).
- **O caso de teste:** a partida do Ornn do relatório do usuário. A proposta deve ao menos considerar a troca dos dois
  últimos itens e da bota.

## Parte 6 — Aplicar uma build ou guia às partidas reais
- **Nas telas Build, Builds e Guias:** "aplicar às minhas partidas reais", em todas as partidas confirmadas do
  campeão ou nas escolhidas.
- **Para cada partida:**
  - a build ou guia aplicada (a guia lida contra os adversários daquela partida) contra a build real dela, no modo da
    Parte 4;
  - o resumo: em quantas partidas ela teria ido melhor, o Δ médio e o intervalo.
- O resultado fica salvo junto da build ou da guia ("contra as suas partidas reais: N partidas, Δ X") e a tela da
  partida mostra as aplicações feitas nela.

## Parte 7 — Mais simples de usar
- **Inventário das telas e menus** do app em `docs/proposta-simplificar.md`, com uma proposta de agrupar e cortar
  caminhos.
- **Aplicar agora só o que é seguro:**
  - os links "abrir em…" entre as telas;
  - a navegação de volta;
  - a tela da partida no menu principal.
- **O que mudar de lugar ou esconder espera o usuário aprovar.** Ponha a proposta em
  `docs/prompts/pendencias-usuario.md`.

## Parte 8 — Fechamento
🎯 **Testes:**
- o inventário: todo campo guardado chega à API da tela;
- salvar detalhes com um item final diferente é recusado, e com o mesmo fim é aceito;
- corrigir a leitura marca "corrigido pelo usuário" e não mexe nos detalhes;
- uma variante igual à build real dá Δ zero com as mesmas sementes;
- "todos juntos" × "cada um sozinho" com 2 jogadores mudados roda 3 simulações por semente;
- uma guia aplicada a duas partidas com adversários de perfis diferentes lê ramos diferentes;
- nada da partida, dos detalhes, das variantes nem das aplicações sai na exportação pública.

**Ao fechar:**
- o doc traz a lista de campos que o leitor ainda não lê;
- o `CLAUDE.md` atualizado;
- a linha desta rodada na `fila-domingo.md`.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão ou item por nome no código.
- Só os dados já importados:
  - não mexa no coletor;
  - não abra o jogo nem automatize o cliente.
- Tudo desta rodada é privado do usuário.
- Sem push.
