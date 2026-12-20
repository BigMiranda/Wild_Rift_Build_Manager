# Rodada 30 — IAs de luta em equipe, ao lado das da fase de rotas

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 31** (o cérebro de proteger com precaução e peel,
> que muda o que um suporte faz numa luta em equipe). Leia o `CLAUDE.md`, os docs das rodadas 10 (partida simulada),
> 21 (a liga), 21.b, 22 (objetivos), 25, 28 e 31, a seção "Depois: só o que mudou" da 21 e
> **`docs/rodada-21/reavaliacao-treino.md`** (a receita de treino e o aceite atuais), e a `docs/proposta-site-enxuto.md`
> ("IAs que geram guias").
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-30.md`.
> Escrito em 12/12 e revisto em 20/12: o treino mudou desde então, e a receita é a do seed atual.

## Por que
A liga da Rodada 21 treina só lutas de 1 e 2 por lado (`rota`, `aberto`, `dupla`, `fuga`). É a fase de rotas. Nas
lutas em equipe (5 contra 5 nos objetivos, 3 contra 3 no rio), as IAs de campeão são usadas sem nunca ter treinado
isso, e o Automático cai na Tática ou numa IA de 1 contra 1. O usuário quer IAs para as duas coisas.

**Regra principal:** as IAs de rota **não mudam nem são invalidadas** por esta rodada. As de luta em equipe são um
**objetivo novo**, `liga_time`, com versões, aceite, impressão e fila próprios. As de rota já existem e seguem valendo.

## Parte 1 — As lutas em equipe no banco de validação e no treino
- **Tipos de luta novos,** no seed da validação (`ia_validacao_*.yml`) e da liga, só para `liga_time`:
  - **`time5`:** 5 contra 5 num objetivo (Dragão, Barão ou Arauto, em rodízio), minutos de 12 a 25;
  - **`time3`:** 3 contra 3 no rio ou na selva, minutos de 8 a 18.
- **Os times:**
  - um por rota, sorteados do banco com composições coerentes (classe e rota pelo seed);
  - o treinado na rota dele;
  - builds pela progressão no minuto (20% puxadas para outro arquétipo, como na 21);
  - runas e feitiços como na 21;
  - os objetivos do minuto (Dragões e almas) pelo seed da 22.
- **Os outros 9:**
  - na validação: a Tática, fixa, para a matriz não mudar;
  - no treino: a liga, com Tática, IAs aceitas e salão, como na 21. Para os outros, a IA de rota deles serve de
    "aceita" enquanto não houver de time.
- **A observação:** ela já vê os inimigos por distância e os aliados mais próximos. Confira se basta para 5 contra 5:
  - quantos aliados e inimigos entram;
  - a Vida e a posição do grupo;
  - o objetivo.

  Se faltar, crie o **esquema 5** só para `liga_time`, com migração explícita como a 3→4. As IAs de rota ficam no
  esquema 4 e continuam carregando.
- **A receita de treino é a atual** (passo, seleção a cada 4 gerações, voltas, paciência e o aceite contra o ruído,
  `z_media`), com um teto de gerações próprio para `liga_time` no seed, medido numa amostra.
- **A recompensa:**
  - o time vence;
  - o treinado vivo;
  - a contribuição pelo papel, com os pesos no seed:
    - linha de frente: dano absorvido e controle aplicado;
    - dano: dano causado vivo;
    - suporte: cura e escudo em aliados (já medidos depois da 25);
  - o objetivo garantido no `time5`.

  O êxito do aceite é o time vencer com a IA contra a Tática nas mesmas lutas.
  - Os pesos por papel ficam alinhados aos **propósitos** da Rodada 22. Ex.: "proteger o atirador" premia o tempo de
    vida e o dano do atirador. Assim a mesma recompensa serve às guias por propósito da `proposta-site-enxuto.md`.
- **A matriz:** as células são composição inimiga (pela classe dominante) × tipo de luta. O aceite usa a mesma regra
  da 21 (média acima da IA em uso, nenhuma célula pior que o limite), num seed próprio.

## Parte 2 — Quem usa qual IA
- **O Automático** (`AutoBrain.choose`):
  - usa a IA de time quando a luta tem 3 ou mais campeões de cada lado perto (raio no seed);
  - usa a de rota no resto;
  - sem IA de time, cai na de rota, e depois na de classe e na Tática, como hoje.
- **O relatório da luta e o da partida simulada** dizem qual IA cada um usou e por quê.
- **A partida simulada (10):** as lutas de objetivo passam a usar as de time.

## Parte 3 — A prova, antes da campanha
A Rodada 21 mostrou que mais treino pode não ganhar da Tática. Antes de qualquer campanha:
- treine 2 classes (Tanque e Controlador) e 2 campeões (Ornn e um suporte com escudo) no orçamento completo, com 2
  sementes cada;
- só siga para a Parte 4 se pelo menos 3 dos 4 passarem no aceite em `time5` contra a Tática, por mais que o ruído;
- se não passarem, registre e pare. A Tática continua nas lutas em equipe, e a parte do Automático (Parte 2) fica
  valendo para quando houver IA de time.

## Parte 4 — A campanha
- **Em Admin › Campanhas, "Treinar IAs de luta em equipe":**
  - a mesma fila (`ai_training_queue`), com a coluna do objetivo;
  - a mesma ordem;
  - as classes primeiro;
  - a impressão e o "só o que mudou".
  - As IAs de time de um campeão invalidam pela impressão dele **e** quando a de rota dele muda de versão aceita.
- **O orçamento:**
  - rápido e completo, com a estimativa por IA medida numa amostra antes;
  - o 5 contra 5 é bem mais caro que o 1 contra 1: mostre a estimativa total antes de enfileirar.
- **`tools/importar_ias_treinadas.py`:** leva o objetivo novo, com o mesmo teste de duplicata e a mesma renumeração.
- **A rotina diária** (`tools/rotina_diaria.ps1`): o passo "IAs desatualizadas" passa a incluir as de `liga_time`,
  depois das de rota.
- **`docs/treino-em-outro-computador.md`:** a seção "IAs de luta em equipe" e o pedido da API para o notebook, ex.:
  `{"objective":"liga_time","budget":"completo",...}`.

## Parte 5 — Fechamento
🎯 **Testes:**
- as IAs de rota salvas antes desta rodada continuam valendo: `needs` nulo, a mesma impressão;
- uma luta de 2 por lado usa a de rota, e uma de 4 por lado usa a de time;
- sem IA de time, a luta em equipe usa a de rota;
- a matriz `liga_time` é determinística em qualquer número de threads;
- o importador traz uma IA `liga_time` sem duplicar.

**Ao fechar:**
- o doc traz a prova da Parte 3: o êxito contra a Tática no `time5` e no `time3`, os erros-padrão e o tempo por IA;
- o `CLAUDE.md` atualizado;
- a linha desta rodada na `fila-domingo.md`.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão por nome no código.
- O esquema 4 e as IAs de rota não mudam de comportamento.
- Sem push.
