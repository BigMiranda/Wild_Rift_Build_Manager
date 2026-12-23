# O coletor rápido e as contas de colegas (22/12/2026)

Pedido do usuário: "vou começar a coletar partidas de colegas que me deram permissão. Pode melhorar a parte de coletar
partidas 10x". Como usar: `tools/coletor/LEIA-ME.md`. Aqui ficam as decisões, as medidas e o que falta.

## O que mudou

| | antes | agora |
|---|---|---|
| uma partida, dicas `uteis` (~150) | 233 s | 109 s |
| uma partida, dicas `essenciais` (~50; o padrão dos colegas) | — | 54 s |
| uma partida sem dicas | — | 30 s |
| ler as prints | depois da coleta, 17 a 25 s por partida | ao lado da coleta (`--ler`) |
| contas numa execução | uma | todas, em fila |
| uma tela que não veio | a coleta parava | volta ao perfil e segue |

**As 10 vezes não saíram no tempo de uma partida.** O piso agora é o jogo: a dica leva 0,48 s para abrir, a aba Dados conta
os números por ~1 s e cada partida tem 20 telas de Runa e Item. O resto do ganho está em não precisar ficar olhando.

## Decisões

- **Um programa no celular em vez de comandos do adb.** `Agent.java` roda por `app_process` como o usuário `shell`, com os
  mesmos poderes do `input` e do `screencap`. Nada é instalado. O risco com a Riot é o mesmo de antes (automação do cliente,
  sobre a conta logada): nada aqui tenta esconder a automação.
- **Esperar a tela parar, não um tempo fixo.** Os limites estão em `telas.yml › ritmo`. O da dica foi apertado até falhar (uma
  em 147 capturada ainda transparente) e voltou um passo.
- **`essenciais` para os colegas:** só as dicas que alguma análise lê. Nas contas do usuário continuam as `uteis`, porque a
  tela da partida as mostra.
- **Conta principal logada: para.** Aconteceu no teste: o celular estava na principal, e houve um toque para acordar a tela e
  dois no perfil antes de parar. Agora o coletor reconhece pela barra do perfil de quem é a conta aberta.
- **A mesma partida é conta + minuto.** Antes era só o minuto: a partida de um colega no mesmo minuto **substituía** a do
  usuário no banco. Duas contas só são a mesma partida quando 8 dos 10 ouros batem.
- **`colega` é uma coluna, sem versão nova do esquema** (acrescentada se faltar), para não disputar o número com os outros
  trabalhos em andamento.
- **O que é do jogo usa as partidas dos colegas; o que é do usuário, não.** Trilhos, calibração, impacto dos itens e o relatório
  "Todas, com colegas" somam. Relatórios próprios, "o que pesa na vitória", aplicações e o peso 3 dos trilhos ficam só com as dele.
- **Apagar é de verdade:** pastas, índice, banco, simulações e propostas feitas da partida, elo, imagem do nome e link. A partida
  que o usuário também jogou fica, pelo lado dele.

## Verificado

- No celular, com a smurf logada: `essenciais` em três partidas seguidas, `uteis` e `nenhuma`, duas contas numa execução, o elo
  das duas, a economia de energia, o programa do celular morto no meio de uma partida (recolheu a mesma partida sozinho) e
  o caminho sem o motor.
- Contra as coletas antigas das mesmas seis partidas: resultado, jogador e campeões iguais; ~740 itens, runas e feitiços iguais
  e um a mais; as diferenças nos números foram olhadas uma a uma na print, e a leitura errada era a antiga (8 células numa das
  partidas).
- Testes: `ColleagueMatchesTest`, `test_coletor.py` (contas, índice, trava, apagar, dicas, o jar), e as telas abertas sobre uma
  cópia do banco com um colega inventado.

## Não verificado

- **Nenhum link real de colega.** O caminho é o mesmo da outra conta do usuário, que funcionou.
- Um perfil com o histórico fechado ou sem partidas: o coletor deve dizer que a lista não abriu e passar à conta seguinte.
- Outro celular ou outra resolução.
