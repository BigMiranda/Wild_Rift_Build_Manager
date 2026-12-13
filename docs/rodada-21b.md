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

## Partes 2 a 6: o que o sistema aprende (✅ escrito, testes não rodados; sem dado ainda, vale o seed)

Tudo em `learn/LearnService` (Spring, só local), sobre a matemática pura de `learn/Ml` (padronização, ridge com a
penalidade escolhida por validação cruzada em k partes, k-means com início k-means++ de semente fixa, silhueta,
correlação de Pearson; determinístico, sem dependência nova). O seed é `aprendizado_7_3f.yml` (os pesos à mão e os
mínimos de dado). **"Reaprender"** (`POST /api/aprendizado/reaprender`) refaz tudo e guarda cada parte como JSON na tabela
`aprendizado`; a calibração vai também para `aprendizado_historico`, uma linha por vez.

**Parte 2 — calibração com a realidade.**
- Força simulada por campeão e função: a vitória nas partidas inteiras simuladas (≥ 3 partidas); sem elas, as vitórias
  limpas nas lutas de rota do mapa inteiro (≥ 5). Comparada com a vitória real da meta chinesa (`MetaStats`, o primeiro
  elo do arquivo) na rota correspondente: correlação por função e, por campeão, a discordância em desvios-padrão
  (simulado − real). As 30 maiores viram **suspeitas** com a causa provável (ficha C/D, habilidades EST, lacunas, IA
  sem treino), mostradas na tela nova e com um "?" no mosaico de Admin › Fichas.
- **A correlação no tempo** é a tabela do topo da tela (uma linha por "reaprender").
- **Builds na fonte chinesa:** o `importar_meta.py` usa só `hero_rank_list_v2` e `hero_list.js` (presença, banimento,
  vitória). **Não verificado nesta rodada** se o app de estatísticas tem um endpoint público de itens recomendados:
  fica como pergunta (abaixo).

**Parte 3 — critérios aprendidos.** Por função, o alvo é a vitória do campeão na partida inteira simulada; as
explicativas, a média das 7 medidas das suas lutas curtas (dano/s, sofrido/s, fração vivo, controle/s, cura e escudo/s,
trocas/min, iniciou); cada campeão pesa pelas partidas e **menos quando a simulação discorda da meta** (1 / (1 + |z|)).
Ridge com validação cruzada em 5 partes; o seed vira um preditor (sua soma ponderada, ajustada por uma reta na mesma
validação). **O aprendido só substitui o seed se o erro de validação for menor**; a tela mostra os dois e os erros
(aprendido, seed, média). Com menos de 8 campeões com dado numa função, fica o seed.
- **Uso:** `LearnService.weights(funcao)` / `GET /api/aprendizado/pesos?funcao=` dá os pesos em uso. **Ainda não ligado**
  aos objetivos por classe do Atlas, à composição do draft, à nota da Rodada 22 e a um índice novo da Efetividade:
  enquanto não há dado, os pesos em uso são os do seed e a ligação não mudaria nada; é o primeiro passo quando a
  calibração tiver dado (registrado em "O que falta").

**Parte 4 — estilos descobertos.** As lutas com comportamento (≥ 3 s) agrupadas por k-means nas 6 medidas
(distância, no alcance, recuos, trocas/min, iniciou, ultimate); **k de 2 a 6 pela silhueta das linhas ímpares nos centros
achados nas pares**. Cada grupo tem um nome sugerido pelas duas medidas mais marcadas ("de longe e recua", "colado e
inicia"...) e o usuário renomeia na tela (`estilos_nomes`). A matriz estilo pedido × grupo marca **"não aprendido"** um
estilo cuja distribuição nos grupos fica a menos de 0,15 (variação total) da do padrão. **Classificar:**
`LearnService.classify` (o centro mais próximo). **Decidir:** por estilo pedido, a vitória limpa pelo minuto, nível e
ouro (ridge); `GET /api/aprendizado/melhor-estilo` responde em milissegundos (para a 1ª resposta do Draft, Rodada 23).

**Parte 5 — busca guiada.**
- **Substituto:** ridge da vantagem no fim da luta pela presença dos 80 itens e 40 runas mais frequentes, mais minuto e
  nível; os pesos por item e runa ficam guardados (`surrogateScore`).
- **`BuildSearch.guidedBeam`:** a cada profundidade, todos os filhos ordenados pelo substituto; luta de verdade só os
  `keep` melhores e um a cada `exploreEvery` do resto (exploração); seguem os `width` melhores medidos. 🎯
  `LearnToolsTest`: num oráculo aditivo com um substituto ruidoso, acha a mesma melhor ordem com menos da metade das
  medidas.
- **Propósitos descobertos:** as builds vencedoras (vantagem > 0,3, ≥ 3 itens) agrupadas pelos itens, cada grupo com os
  itens típicos e os campeões em que funcionou (para o seed da Rodada 22).
- **A medida pedida** (mesmo orçamento, 3 campeões de rotas diferentes, busca guiada × atual, tempo) **não foi rodada**:
  precisa do substituto treinado com dado e de lutas longas; fica para depois dos testes (a tela mostra "a medir").

**Parte 6 — tela Admin › "O que aprendeu"** (`pages/Learned.jsx`, `/api/aprendizado`): o tamanho do conjunto de dados,
o botão "reaprender" com a data, a correlação por função no tempo e as suspeitas, os pesos por função ao lado do seed com
a validação, os estilos (renomeáveis) e a matriz estilo pedido × grupo, o substituto e os propósitos. Textos em pt e en.
Sem o replay de exemplo por estilo (as amostras não guardam a luta inteira): registrado.

## Para o futuro (registrado, não feito)

Aprendizado profundo de verdade (PPO, redes grandes, PyTorch) para a IA de luta só vale quando a rede pequena chegar no
limite. **A medida que indica o momento:** na liga (Rodada 21), a média da matriz de validação de uma IA para de subir —
menos de 1 ponto percentual de ganho em 3 rodadas seguidas de treino com o dobro de gerações — enquanto ainda perde para o
Tático em alguma célula (classe × tipo de luta). Exigiria rodar o simulador Java como ambiente de um treinador em Python.

## Limite: viés de seleção nos dados reais (Rodada 27)

O que se aprende das partidas reais (fatores de vitória da Rodada 24, as escolhas do usuário) é **associação, não causa**.
Quem escolhe um item ou um campeão já está numa partida que ia bem ou mal. A tese de referência da Rodada 27 (Jalovaara,
Aalto, 2024) mostra o efeito: o item mais popular contra dano mágico pareceu o pior, porque era comprado em partidas já
perdidas.

A Rodada 27 deixa o limite à vista:
- os fatores da Rodada 24 são lidos com o ouro aos 10 min ao lado, e as partidas são separadas por ele;
- os itens e os campeões aparecem com o W médio aos 10 min das partidas em que foram escolhidos.

O valor causal de uma escolha só sai das bifurcações no simulador (`docs/rodada-27.md`, parte 2). Ali o W0 é o mesmo para
todas as opções.

## O que falta, na ordem

1. Juntar dado: rodar a campanha de IAs, a liga, partidas inteiras e a Efetividade com o app local (a gravação está
   ligada por padrão) e apertar "reaprender".
2. Ligar `LearnService.weights` aos objetivos por classe do Atlas, à composição do draft (a calibração da 20.b) e a um
   "Índice aprendido" da Efetividade ao lado do atual; e o substituto à Descoberta e à calculadora (`guidedBeam`).
3. Medir a busca guiada (3 campeões, mesmo orçamento) e guardar em `aprendizado.busca_guiada`.
4. Um replay de exemplo por estilo (guardar a semente e o cenário de uma luta por grupo).

**Perguntas ao usuário:** a fonte chinesa tem builds por campeão num endpoint público (o app mostra itens
recomendados)? Se sim, qual a tela, para eu achar o endpoint.
