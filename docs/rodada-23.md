# Rodada 23 — Draft e partida (etapa Partida): posição no mapa, conselho da situação e leitura de prints

Prompt: `docs/prompts/prompt-rodada-23-mapa-e-prints.md` (reescrito em 01/12/2026 para o coletor do histórico,
`tools/coletor/`). Exemplos: `capturas/casos-leitor/` (duas partidas coletadas e os títulos das colunas) e
`capturas/medidas-2026-11-24/`.

## Parte 1 — Posições no mapa ✅

Na etapa **Partida** da tela Draft e partida, o **mapa do Rift** (`LiveMapPanel`): o desenho da Rodada 12
(`GET /api/arena/rift-map`, o `RiftMap.drawing()` que a partida simulada já usava), com os 10 campeões.
- **Posicionar:** um toque no campeão da lista e depois no mapa, ou arrastar a ficha dele. As coordenadas são as do mapa
  da Arena (as mesmas da Parte 2).
- **Por campeão (opcionais):**
  - a Vida em quatro toques (cheia, ¾, ½, ¼); a ficha fica mais clara quanto menos Vida;
  - "sem Flash" e "sem ultimate", com o segundo em que foram usados. O Flash volta sozinho em 150 s (feiticos_7_3f.yml).
    A ultimate usa 90 s, que é **EST**: a recarga de cada ultimate por nível ainda não entra.
- **Os objetivos no relógio** (`liveMap.js › objectiveClocks`):
  - o próximo dragão e o Barão, pelos tempos de `objetivos_7_3d.yml` (aparece e renasce) e pelos eventos informados
    (dragão, arauto e barão já são botões da barra);
  - o Arauto pelo Guia do Rift: surge aos 6:00, uma vez, some aos 11:30 (o seed registra, sem modelar nas lutas).
- **Fica tudo na partida guardada** (o `map` de cada jogador, no JSON de `live_game`); não houve mudança de banco.

🎯 `frontend/test/liveMap.test.mjs`: os relógios pelos tempos do seed e pelos eventos (dragão renasce, Arauto some ou é
pego, Barão aparece) e o estado de um jogador no mapa.

## Parte 2 — "Qual a melhor forma de jogar agora?" ✅

Na etapa Partida, com um aliado escolhido e posicionado no mapa, o botão "Avaliar as opções" (`LiveSituationPanel`,
`POST /api/draft/situacao`, `SituationService`, seed `situacoes_7_3f.yml`, tudo EST). As opções saem ordenadas pelo valor
para o **time**, em ouro equivalente.

**As lutas** (lutar, fugir já, enrolar, farmar a onda e sair):
- a Arena com o mapa (paredes, torres; sem tropas nem selva) e os campeões a até 2.600 do aliado, nas posições
  informadas (um ponto dentro de parede vai para o chão livre mais próximo);
- a Vida informada, os itens da partida (sem itens, a build provável pela progressão), o nível informado e "sem Flash"
  (o Flash sai dos feitiços);
- **cada opção é a IA do campeão (`auto`) com o estilo pedido** (agressivo, fugir, enrolar, farmar, os da Rodada 21).
  Nada de regra por opção: o estilo é a única diferença;
- 3 sementes (o mesmo ponto com deslocamentos pequenos).

**O valor:**
- os abates feitos (o ouro do abate pelo KDA do inimigo);
- menos a morte, vezes a chance de morrer: os segundos morto, pelo tempo de renascer do `macro_7_3d.yml`, mais o abate
  entregue;
- mais os inimigos presos x s (o que o time ganha em outro lado);
- mais a onda (no "farmar").

**As contas:**
- **morrer rápido:** se a morte é provável (≥ 60% lutando ou fugindo), renasce antes ou depois do próximo objetivo
  (dragão, Arauto, Barão, pelos tempos do seed e pelos pegos). Ex.: "morrer agora: renasce aos 10:48, 12 s antes do
  barao";
- **morrer para a torre ou para tropas:** não entrega o abate nem a participação ao inimigo que mais lucraria. O valor
  do abate vem do KDA ("sem a recompensa visível": marcado como estimativa).

**A confiança** é baixa quando uma ficha envolvida é de qualidade C ou D (geometria EST) ou quando falta posição ou
itens.

**Não feito:**
- "sem ultimate" ainda não tira a ultimate da IA: só o roteiro respeita a prioridade sem R. Fica registrado na resposta;
- a partida simulada não entra no valor dos inimigos presos: é a tabela do seed.

🎯 `SituationServiceTest` (3 situações montadas):
- **1 contra 3 longe da torre, com o Barão em 40 s** (o dragão e o Arauto já pegos): "morrer rápido" ou "enrolar" à
  frente de "lutar";
- **1 x 1 com vantagem de itens:** "lutar" à frente de "fugir";
- **o carregador inimigo sem abates e o aliado sem fuga** (sem Flash, 25% de Vida): "morrer para a torre" considerado,
  com o abate negado no porquê.

Uma correção no caminho: uma luta de menos de 1 s (o aliado com pouca Vida cai na hora) não gera as linhas de medida
da Arena. A morte e os abates passaram a vir do resultado da luta.

## Parte 3 — Leitura das prints e das partidas coletadas ✅ (o essencial; o resto fica em recortes)

**O leitor** (`tools/leitor/ler_print.py`, numpy + Pillow; o OpenCV não está nesta máquina):
- lê uma pasta coletada pelo manifesto (`ler <pasta>`, ou `ler-tudo` para as que ainda não têm `dados.json`);
- grava o **registro compacto** `dados.json` ao lado das prints (leitor, versão, data, avisos).

**Números por modelos de dígito, não OCR genérico:**
- cada célula é cortada nas regiões fixas de `tools/coletor/telas.yml` e binarizada (texto claro no painel escuro);
- os glifos são separados por colunas e cada um é comparado com os modelos de `glifos.json` (14 caracteres: dígitos,
  ponto, vírgula, %, k);
- os modelos saem das próprias prints com um gabarito escrito à mão: `treinar <pasta> casos/gabarito-treino.json`, as
  visões Geral e Equipe da partida de 30/11 23:51 e o rótulo do gráfico.

**Regras do próprio formato** (corrigiram os erros do primeiro treino, que acertava 54%):
- o espaço entre palavras é proporcional à altura da linha (o "1" estreito deixa vão);
- separador seguido de 3 dígitos é o ponto de milhar, de 1 ou 2 é a vírgula decimal;
- um glifo que começa na metade de baixo da linha é sempre separador;
- nada vem depois do "%", e o "%" partido em dois é juntado.

**Taxa de acerto** (texto inteiro da célula):

| conjunto | acertos |
|---|---|
| **visões que o leitor nunca viu** (Dano causado e Ouro) | **100 de 100** |
| as visões do treino | 99 de 100 |

A outra partida coletada sai coerente (o ouro do jogador, 16.269, bate com o histórico).

**O que lê agora:**
- **Dados:** as 7 visões, cada célula com o texto, o número, a % e a confiança, e o título da coluna;
- **Gráficos de ouro e EXP:** a escala pelo rótulo do eixo (7,5k, 4,5k, 38,0k...) e os pontos minuto a minuto pela
  posição (o de ouro da partida de 30/11: 0, 0, +1.000... +7.800 no fim).

**Fica em recortes** (listados em `dados.json › recortes`, para uma próxima rodada ou para a pessoa):
- o placar (KDA, feitiços, itens);
- as dicas das barrinhas;
- as abas Runa e Item.

Elas têm o mesmo tipo de número, mas com posições que variam por linha; o caminho é o mesmo (regiões + glifos).

**Nomes de jogadores:** não são lidos; ficam no recorte. **Campeões:** não são lidos (os retratos usam skins). A
importação pede a confirmação na tela (Parte 4).

🎯 `tools/leitor/test_ler_print.py` (`python -m unittest`), pulado sem `capturas/casos-leitor/`:
- ≥ 98% nas visões que o leitor nunca viu;
- ≥ 97% nas de treino;
- o formato dos números;
- o gráfico de ouro (20 pontos, começa perto de 0, termina em ~7,8k).

## Parte 4 — Importar as partidas do fim: prints avulsas e o coletor ✅

Na tela **Draft e partida**, a área dobrável **"Fim da partida"** (`LiveEndPanel`; só local:
`/api/partidas-importadas`, `ImportedMatchService`).

**Enviar prints:**
- escolher ou arrastar as telas do fim da partida que o usuário tirou;
- elas vão para `capturas/enviadas/<data>/`;
- o leitor reconhece cada uma (`ler_print.py identificar`): o placar, a aba de Estatísticas pelo subtítulo, a visão de
  Dados pelo rótulo do menu (as referências das abas: `ler_print.py referencias-abas <pasta coletada>`, uma vez). Depois
  escreve o manifesto e lê como uma pasta do coletor. Conferido com 5 prints de uma pasta coletada, renomeadas: todas
  reconhecidas.

**Coletar do celular:**
- o botão abre o aviso do prompt (os Termos da Riot, o risco de banimento da conta, do aparelho e do IP, o controle total
  pela depuração USB, nunca durante uma partida, processo invasivo). Ele só libera com a caixa "Entendo os riscos"
  marcada, e volta a cada sessão do app; a API também recusa sem o `entendoOsRiscos`;
- **antes de rodar, confere e diz o que falta** (`coletor.py verificar`): o adb, um celular autorizado, o Wild Rift em
  primeiro plano, a configuração com o link e as referências;
- roda `coletor.py coletar --limite N` como tarefa (o sino e o log ao vivo) e depois `ler_print.py ler-tudo`.

**Confirmar antes de gravar:**
- uma pasta lida mostra a visão Geral dos 10 (números e %), a curva de ouro, e pede os 10 campeões (os retratos usam
  skins: não são lidos), quem é o usuário e o resultado;
- grava em `partida_importada` e `partida_importada_jogador` (schema **v36**, fora da exportação pública: são dados de
  outros jogadores), com cada número por visão e coluna.

**A lista das partidas importadas** tem o filtro por campeão e por resultado.

**O link do perfil fica fora do projeto e do banco:** a tela lê e grava `%APPDATA%\wrbm-coletor\config.yml` (o link e
a retenção das prints) e mostra o caminho.

**Exportação** (`tools/aprender/exportar_partidas.py`):
- `partidas.csv`: as curvas de ouro e EXP;
- `partidas_jogadores.csv`: cada número como `<visão>.<coluna>`;
- Parquet quando houver pandas e pyarrow;
- o banco é aberto só para leitura.

**Não feito** (registrado):
- **a partida importada ainda não vira uma partida acompanhada `live_game` "encerrada"**, nem alimenta a progressão
  (fonte `historico`), os casos reais ou a calibração da 21.b. Falta ler os itens do placar (ficaram em recortes, Parte
  3), e sem eles a progressão não tem o que aprender;
- **o conferidor de status pela tela do Treino** e a leitura do minimapa e da tela de carregamento continuam como o
  prompt pede, sem código ainda. As prints delas existem em `capturas/medidas-2026-11-24/` e o caminho é o mesmo do
  leitor (regiões + glifos).

🎯 `ImportedMatchServiceTest`: uma pasta lida confirmada e gravada aparece na lista com o filtro por campeão e resultado,
com os 10 jogadores e os números; gravar de novo substitui.

### Parte 4.b — A partida pela data e hora, e o tipo dela ✅ (01/12, pedido do usuário)

**A identidade da partida é a data e a hora da linha no histórico.** Antes era a imagem reduzida da linha. Numa lista
de 50 partidas (22/11 a 30/11), essa imagem errava nos dois sentidos:
- uma faixa de luz do fundo fez a mesma partida (26/11 00:52) parecer duas;
- partidas diferentes e parecidas foram tomadas pela mesma (a de 22/11 22:39 sumiu).

A imagem separou só 35 partidas das 50.

**A leitura da linha** (`tools/coletor/linha.py`):
- **data e hora:** os glifos da fonte da lista (`glifos-data.json`, inclusive `/` e `:`) e o formato `dd/mm/aaaa hh:mm`,
  validado como data. Treinado com metade das 35 linhas recortadas, acertou 35/35; o modelo final usa todas;
- **tipo:** o rótulo abaixo de VITÓRIA/DERROTA, por um catálogo de máscaras do texto (`tipos.json`: Ranqueadas,
  Ranqueadas Lendárias). A pior distância dentro do mesmo tipo foi 0,033 e a menor até o outro tipo foi 0,074; o corte
  ficou em 0,05;
- um rótulo que nunca apareceu vira `tipo-N`, que o usuário nomeia (`linha.py nomear`).

**O coletor:**
- o índice guarda `data_hora` e `tipo`, e a imagem fica só como reserva para quando a data não for lida;
- as entradas antigas ganham a data lida da linha salva, e o tipo quando a lista as mostra de novo;
- o manifesto e o `dados.json` levam `data_hora` e `tipo`;
- `00-linha-da-lista` passa a ser a linha inteira (com o tipo);
- o toque em PARTIDAS é repetido quando o perfil ainda carrega.

**O app** (schema **v37**: `partida_importada.data_hora` e `tipo`, com índice):
- gravar a mesma partida a partir de outra pasta substitui o registro (um registro por partida);
- a lista de pastas mostra a data, o tipo e "partida repetida";
- a das importadas ordena pela data da partida e filtra por tipo;
- a exportação CSV leva as duas colunas.

🎯 `test_coletor.py`:
- o índice reconhece pela data mesmo com a imagem mudada, e separa partidas de cara igual;
- o tipo chega a uma entrada antiga;
- as 35 datas e tipos das linhas, e uma print da lista inteira, são lidos certos.

`ImportedMatchServiceTest`: duas pastas da mesma partida viram um registro, filtrado por tipo.

**Só um campeão** (`coletar --campeao Ornn`): o retrato da linha (a skin), normalizado pelo brilho, contra as
referências de `referencias/campeoes/` (`linha.py retrato`). Das 50 partidas da temporada, 21 são de Ornn, todas
achadas; o rosto de barba das partidas recentes é K'Sante. Coletar as 21, com as dicas úteis, leva umas 5 h (cerca de
15 min por partida). A coleta ficou para o usuário rodar (01/12).

**Só um dia** (`coletar --dia 2026-11-22`): pula as linhas de outras datas e para ao passar do dia. As 2 de Ornn de
22/11, sem dicas, levaram 166 s e 168 s cada.

**A lista ao voltar de uma partida:** o jogo a mostra onde ela ficou. O coletor antes subia ao topo e descia de novo
(uns 90 s entre uma partida e outra, no fim da lista). Agora segue dali: se todas as linhas visíveis forem mais velhas
que a partida que acabou de coletar, sobe um pouco (`lista.subir`); se a lista estiver acima, desce como sempre, porque
as linhas já coletadas são puladas. Isso foi observado pelo usuário e ainda não rodou numa coleta.

**A escala dos gráficos:** os rótulos do eixo têm fonte própria. Os dígitos da aba Dados liam 10,5k como "70,5k" e
9,0k como "0,0k", e a curva de ouro saía 6,7 vezes maior. A fonte do eixo ganhou modelos próprios
(`glifos-grafico.json`, `ler_print.py treinar-grafico`), treinados com os 24 rótulos dos 8 gráficos (ouro e EXP de 4
partidas). Os três rótulos acima do zero (3, 2 e 1 degraus) votam no degrau: a escala é a que dois deles confirmam.
Cada gráfico lido sem ter entrado no treino deu a escala certa (8/8).

🎯 `ChartAxisTest`: os 24 rótulos e o voto que corrige um rótulo mal lido.

### Parte 4.c — O que as dicas trazem: o dano por tipo e por inimigo ✅ (02/12, pedido do usuário)

O coletor já guardava o recorte de cada dica útil (`11-dica-<visão>-<a|i><linha>-col<n>.webp`), mas ninguém o lia.
`tools/leitor/dicas.py` lê as três formas de dica e grava o resultado em `dados.json › dicas`
(`{jogador: {visão: {título da coluna: dica}}}`):

- **barras** (dano causado, dano sofrido, pré-mitigação): um retrato, uma barra empilhada e o total em amarelo. O
  retrato é comparado aos 10 retratos da aba Dados (rosto 16 x 16 normalizado, em algumas escalas e deslocamentos, e a
  melhor permutação entre as linhas): diz de qual inimigo é cada linha. A barra é medida pelas cores: físico (222, 145,
  71), mágico (119, 108, 246), verdadeiro (237, 230, 214), trilho (28, 39, 51). A maior barra enche o trilho, então a
  parte preenchida de cada uma é o número dela sobre o maior: na amostra, erro mediano de 0,46% (95% abaixo de 1,4%).
  A proporção de cada cor vezes o total dá o **dano numérico de cada tipo** (`dano: {fisico, magico, verdadeiro}`,
  arredondado pelos maiores restos para somar o total exato).
- **abates** (abates de campeões, abates solo): o retrato do jogador, o da vítima e a contagem; o cabeçalho "Total de
  abates" não vira linha.
- **rotulos** (equipe, ouro, visão, cura): rótulos fixos com números amarelos, na ordem de `KINDS`.

Os números amarelos têm fonte própria (`glifos-dicas.json`, modelos tirados por agrupamento e nomeados a olho; dois 7
encostados têm modelo "77", e dígitos encostados são partidos pela largura). Cada dica é conferida contra a célula da
aba Dados que ela explica (`SUMS`): a soma tem de ser igual (dano causado, ouro, controle...), no máximo a célula (o
dano sofrido também conta tropas e torres) ou o primeiro rótulo (sentinelas). `confere` e os avisos dizem quando não
bate.

**Resultado nas 22 partidas de 02/12:** em 485 de 504 dicas de barras as linhas somam a célula; das 19 que não
somam, 17 são cópias (abaixo) e 2 são de dano sofrido com tropas e torres. As outras formas não dão aviso, salvo 13 de
sentinelas posicionadas (9 da pasta antiga de 01/12, cuja dica é o texto da pontuação de visão, e 4 em que a aba Dados
lê ",2" em vez de 12) e 3 de abates, de células "1 1" que agora a aba Dados lê como 11.

**A dica que não fechou:** o toque fixo para fechar às vezes caía sobre a dica aberta; o toque seguinte salvava a
mesma dica com o nome da linha seguinte. O leitor marca a cópia (`repetida_de`: mesma visão, mesma coluna, mesmo
recorte e imagem quase igual), e o app a deixa de fora. O coletor agora fecha do lado oposto ao da linha e, se o
recorte novo é a dica velha, toca no meio e no outro lado e abre de novo (`tools/coletor/LEIA-ME.md`). Isso ainda não
rodou no celular. O pré-mitigação dos inimigos 2 e 3 das partidas já coletadas ficou perdido.

**No app:** `ImportedMatchService.save` guarda as dicas de cada jogador em `medidas.dicas`, com o campeão confirmado
de cada linha (`campeao`) e o dano por tipo; sem mudar o esquema. O leitor passou à versão 2 (`ler-tudo` relê as
pastas lidas pela versão anterior).

🎯 `test_dicas.py` (recortes em `capturas/casos-leitor/dicas/`, não versionados; gabarito em
`tools/leitor/casos/gabarito-dicas.json`): os números, jogadores e partes de três dicas de barras, a barra contra o
número, o cabeçalho de abates, duas dicas de rótulos (painel translúcido e recorte largo) e a dica salva duas vezes.
`test_coletor.py › StaleTooltipTest`: a dica velha faz o coletor fechar dos dois lados e tocar de novo.
`ImportedMatchServiceTest`: o campeão e o dano mágico de uma linha chegam às medidas; a cópia fica de fora.

### Parte 4.d — A coleta três vezes mais rápida ✅ (02/12, pedido do usuário)

Uma partida com as dicas úteis levava ~660 s nas telas da partida; agora leva ~223 s (uns 4 minutos com a lista). O
tempo não estava nos toques (~0,1 s) e sim nas prints e nas esperas. A print passou do PNG feito no celular (1,8 s)
aos pixels crus por `gzip -1` (0,86 s), e a de uma dica lê só a faixa de linhas onde ela pode estar (0,54 s). O
toque que fecha a dica anterior, o toque na barra, a espera e a print vão num comando adb só, e o WebP é salvo numa
linha de execução ao lado. As esperas foram medidas no celular (`coletor.py medir --calibrar`, e a tela em resolução
cheia contra a tela parada): dica 0,3 s para abrir e 0,1 s depois de fechar (eram 0,6 + 0,6), jogador 0,3 s (1,5), aba
0,6 s (3), visão 0,5 + 1,4 s (1,2 + 1,5), gráfico 0,8 s.

Uma dica passou de ~4,3 s a 1,22 s. Numa visão (Geral, 39 dicas) com 0,3/0,1 s, a leitura ficou igual à da coleta
lenta em 38 de 39 dicas, o mesmo que duas coletas lentas entre si; com 0,2/0 s, 33 de 39 (a barra ainda se desenha).

**A contagem da aba Dados:** depois de trocar de visão, os números e as barras sobem até o valor por ~1,1 s. O primeiro
teste da partida inteira, com a visão a 0,8 s, tirou a print no meio: as dicas somavam 1,5-2,5% a mais que a célula, os
abates um a mais, e o recorte das dicas pegou a tabela inteira. A comparação em tela reduzida da calibração não tinha
visto isso. Agora a visão espera 1,4 s e `select_view › settled` relê as linhas da tabela até nada mudar (duas telas
paradas diferem em 0 pixels). Coletada de novo, a mesma partida (24/11 21:18) teve todas as dicas conferíveis somando a
célula, salvo uma célula que a aba Dados leu errado ("15.95619,77"), nenhuma repetida, e a aba Dados no nível das
partidas coletadas devagar.

🎯 `test_coletor.py › StaleTooltipTest`: o toque que fecha a dica vai junto com o da barra seguinte, a print é só da
faixa de linhas da dica, e o recorte é salvo ao lado.

**Recoletar** (`coletar --recoletar [corte]`): coleta de novo as partidas cuja pasta mais nova foi coletada antes do
corte (padrão `FIXED_AT` = 02/12/2026 22:50, antes das correções do fechar dica e da velocidade). A decisão de cada
linha da lista ficou numa função só (`decide`: novo, de novo, pula, fim); a pasta antiga fica, o índice ganha uma
entrada por pasta (`Index.entries`) e o app já trata as duas pastas como um registro. Em 02/12: 33 das 34 partidas do
índice seriam recoletadas. Ainda não rodou no celular (o usuário pediu para não acessar o celular até liberar).

🎯 `test_coletor.py › RecollectTest`: só as antigas voltam, uma vez; sem a opção nada muda; a data da pasta vem do
manifesto ou do nome.
