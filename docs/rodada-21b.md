# Rodada 21.b: critérios aprendidos

Prompt `docs/prompts/prompt-rodada-21b-criterios-aprendidos.md`, a partir do `main` em 6ad7e65 (30/11/2026), com o
usuário presente (pediu para seguir até o fim da fase 21 sem parar e sem rodar os testes a cada parte).

**Ponto de partida:** o banco local quase não guarda lutas: `ai_result` 67, `ai_validation` 0, `macro_policy` 0, nenhuma
partida. Os critérios aprendidos desta rodada nascem com o seed como reserva e passam a valer quando houver dado e a
validação disser que preveem melhor.

## Parte 1: o conjunto de dados único (✅, testes não rodados)

- **`learn/Samples`**: o coletor. A Arena (`Arena.run`) e a partida inteira (`MatchService.run`) oferecem linhas **só
  quando há um destino** (o app local liga o `SampleStore`); sem ele (testes, versão pública) nada é montado e a luta não
  muda (o golden não muda por isto). Enquanto grava, a Arena acompanha o comportamento a cada 0,1 s
  (`Arena.trackBehavior`): distância ao inimigo mais próximo, tempo no alcance, recuos, trocas e quem iniciou.
- **`learn/SampleStore`**: grava fora da linha de quem gera — uma parte das lutas (`planner.learn.fight-share`, 0,2) e
  todas as partidas entram numa fila limitada (cheia, descarta e conta), e uma thread grava em lotes; cada tabela fica
  com no máximo `planner.learn.max-rows` (200.000) linhas, as mais antigas saem. Não existe no perfil `publico`.
- **Tabelas** (schema **v34**): `amostra_luta` (uma linha por campeão por luta: contexto, 15 medidas, resultado),
  `amostra_partida` (composições, builds, estilos, vencedor, duração, ouro do azul − vermelho aos 10/15/20 min),
  `aprendizado` e `aprendizado_historico` (o que foi aprendido e a calibração no tempo). O exportador público as apaga.
- **De onde vem cada luta** (`kind`): `treino` (o `Gym`: liga e campanhas de IA), `efetividade`, `luta`, `partida`,
  `ficha`, `arena`.
- **Exportação:** `python tools/aprender/exportar_amostras.py` → `tools/aprender/saida/` (CSV e JSON, fora do git), com
  o dicionário em `tools/aprender/dicionario.md`.
