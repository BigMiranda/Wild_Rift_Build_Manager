# Proposta: o site dinâmico enxuto ("a caixa")

19/12/2026. **Espera o usuário aprovar** (as decisões estão no fim).

**Revisão do mesmo dia, a pedido do usuário:** a **guia** (a build que muda com a partida) passa a ser o centro do site, e a Arena e
as simulações com as IAs prontas entram nele, mas só depois que o treino e as builds recomendadas forem arrumados. A tela nova das
guias já existe no app local; o treino das IAs para gerar guias ainda não começou.

Se aprovada, substitui o escopo do `prompts/prompt-rodada-26-site-dinamico.md`, que levava quase tudo do app local para o
site, com um "ajudante" instalado no PC do visitante para os cálculos pesados.

## A ideia

| | para quê | regra |
|---|---|---|
| **App local** (:8080) | laboratório: simular, treinar, coletar, experimentar | pode transbordar |
| **Site dinâmico** (a caixa) | escolher e entender uma build | só entra o que foi aprovado; nada pesado |
| **Site estático** (GitHub Pages) | como está | não muda neste plano |

O site responde a **três perguntas**, e só a elas:

1. Que build faço com este campeão, **e quando ela muda**?
2. O que esta build me dá, neste minuto?
3. O que muda contra este tipo de inimigo?

**A trava da tampa.** Um recurso só entra na caixa se:

- ajuda a responder uma das três perguntas;
- termina numa frase de conclusão, e não numa tabela para o visitante interpretar;
- foi conferido com o jogo;
- não repete o que outra tela já mostra;
- cabe nas telas que existem. Para abrir uma aba nova, outra tem de sair.

## O que foi medido em 19/12/2026

### 1. Há telas demais

- São 6 menus e 37 sub-abas (Relatórios tem 10, Simulações tem 7). Eram 34 em 12/12.
- A Arena sozinha tem 23 caixas de seleção.

### 2. As builds da Descoberta não parecem builds de gente

Comparei o primeiro lugar de cada campeão na última campanha completa (7.3f) com as 141 partidas reais, nos 54 campeões
que têm 8 ou mais builds reais.

| de cada 100 itens da build | Descoberta | jogadores reais, entre si |
|---|---|---|
| usados por pelo menos 10% de quem joga o campeão | **18** | **88** |
| nunca vistos naquele campeão | **79** | **8** |

- **Exemplos:** Lulu com Sedenta por Sangue, Sinal de Sterak e Terminus; Jinx com Manamune e Mandíbula de Malmortius.
- **Ornn é a exceção, mas prova pouco.** Na busca de 19/12 (7.3h), os 5 itens do primeiro lugar aparecem nas partidas. Só que
  77 das 80 partidas de Ornn são suas: a build parece com as **suas**. O mesmo vale para o K'Sante (30 de 34).
- **Ressalva:** a campanha é anterior ao filtro de propósito da Rodada 22. Refazer só com ele deve melhorar, mas não muda
  a causa: **a busca inventa, e o juiz dela é um simulador que ainda não passou no teste**.
- O teste está em `rodada-25.md`, parte 6: para prever a parcela de dano de cada jogador, o simulador (0,50) perde para uma
  conta simples com ouro e experiência (0,62).

### 3. O Mordekaiser está errado, e não é só ele

| defeito | causa | alcance |
|---|---|---|
| O valor não muda com o nível | O jogo escreve só "({nível})", sem dizer até quanto vai. A tela deixa esse texto como está (`abilityMath.js`) | **116 valores em 76 campeões** |
| A penetração conta duas vezes | O status dele já vai de 3% a 12%, e a passiva soma mais 3% fixos. O app dá **6% no nível 1 e 15% no 15**; o certo é 3% e 12% | entre os efeitos, **18 campeões** têm algum valor preso no nível 1 |
| O campo da passiva (1% da Vida máxima do alvo por segundo) não existe na luta | A ficha não o tem | em **17 campeões** o texto cita dano por Vida máxima do alvo e a ficha não tem (busca automática, a conferir) |

E o quadro geral das 144 fichas: **11 são A ou B**, 115 são C e 18 são D; 135 não têm a passiva modelada.

A prova de vida das fichas também erra por isso. Ela acusa a Q do Mordekaiser por "310 de dano x 84 do texto", mas 84 é o
valor do nível 1. Parte dos 136 avisos de dano dela pode ser alarme falso.

**Depois de corrigir (19/12):** só esse aviso era valor de nível 1. Nos outros, o texto dá um acerto e a prova soma a
conjuração inteira.

### 4. As IAs não morrem demais; o resto da partida é que está errado

| mediana por partida | real | simulada (7.3h) |
|---|---|---|
| partidas | 137 a 140 | 403 |
| duração | 21 min | **16 min** |
| abates por minuto | 2,4 | 2,4 |
| mortes do pior jogador, a cada 10 min | 4,7 | 5,0 |

- **A quantidade de mortes está próxima da real.** (As mortes reais são estimadas pelo dano sofrido por morte; a duração,
  pelos pontos do gráfico de ouro.)
- **A partida acaba cedo e dispara cedo:** +2.000 de ouro aos 5 min vale 67% de vitória no simulador e 57% no real
  (`rodada-27.md`).
- **O plano quase não chega à partida.** Os planos da Rodada 28 agem nas lutas da Arena; na partida inteira, o código só
  aproveita deles o estilo de rota.
- **Mais treino não deve resolver.** A Rodada 21 já concluiu que a rede ganha pouco sobre as regras táticas.

## As telas

Cinco lugares: **Campeões**, **Guia**, **Build**, **Comparar** e **Sobre**. Em vez de 37 sub-abas. A Arena entra depois, como o sexto
(ver "As etapas").

### Campeões (a entrada)

Os retratos, com busca e rota. Ao abrir um campeão: **a guia dele**, com de onde veio e em quantas partidas foi vista. Um
caminho da guia abre na Build com um toque. "Começar do zero" também está ali.

### Guia (a build que muda com a partida)

**Feita em 19/12 no app local** (Build › Guias); o site usa a mesma tela.

- **Uma árvore, de cima para baixo.** As compras ficam no tronco. Cada decisão faz uma pergunta ("O que eu quero fazer?", "Como é o
  time inimigo?") e abre os caminhos lado a lado. O caminho aceso aparece numerado, e em baixo fica a build dele com o ouro.
- **Sete assuntos para variar:** propósito, estilo na rota, oponente de rota, time inimigo, **meu time** (novo), momento da partida e
  rota.
- **Sem formulário.** O "+" de uma linha adiciona ali mesmo, buscando pelo nome. Clicar num item troca, anota ou cria uma
  variação: só desta compra, ou daqui até o fim. Salva sozinho e tem desfazer.
- **Ler numa partida:** você põe os retratos dos dois times e a árvore acende o caminho certo.
- **No site,** a guia publicada abre só para leitura, e o visitante pode copiar para editar a dele (guardada no navegador).

### Build (a bancada: uma tela, sempre na mesma ordem)

```
┌───────────────────────────────────────────────────────────────┐
│ Ornn   [item][item][item][item][item][bota]   min 15 ──●────  │  fixo no topo
│ Contra:  (ninguém) (tanque) (lutador) (atirador) (mago) (meu) │
├───────────────────────────────────────────────────────────────┤
│ 1 Em resumo      "Aguenta bem dano físico; fraca contra mago" │
│ 2 Status         Armadura   ~~550~~ → 250                     │
│ 3 Habilidades    P  Q  W  E  R   já no nível e com a build    │
│ 4 Itens          o que cada um dá; trocar abre a loja ao lado │
│ 5 Ordem          o que comprar e em que minuto                │
└───────────────────────────────────────────────────────────────┘
```

- **Um relatório só.** "Análise da build", "Status do campeão", "Campeão: passiva e habilidades", "Relevância", "Ouro
  efetivo", "Gráfico" e "visão sob efeitos" viram estas cinco seções. Os números detalhados abrem ao tocar, no próprio
  lugar.
- **O contexto muda os números onde eles estão.** Sem inimigo, aparece `550`. Com inimigo, ~~550~~ → **250**, e ao tocar
  aparece quem tirou quanto.
- **O alvo não é mais uma lista de textos.** São cinco cartões com ícone e uma linha ("Atirador: ataca rápido e fura
  armadura"). "Meu" guarda um inimigo montado pelo visitante.
- **Nenhuma caixa de seleção com mais de 7 opções.** Campeão, item e runa se escolhem por imagem.
- As builds do visitante ficam no navegador dele, como hoje. Qualquer lugar que pede uma build usa **o mesmo seletor**:
  recomendadas, minhas ou a aberta agora.

### Comparar

Duas builds lado a lado, com as mesmas cinco seções e só as diferenças em destaque.

### O que fica de fora

Atlas, Descoberta, Calculadora, Laboratório, Casos reais, Estilos, Probabilidade de vitória, Ranking, Draft e Partidas reais.
**Nada é apagado: continuam no app local.** Cada um entra depois, se passar na trava da tampa.

**A Arena e o que usa as IAs prontas entram numa segunda leva**, não na primeira: o visitante só vê luta simulada quando as IAs e as
builds recomendadas passarem na prova da seção "IAs que geram guias". O visitante usa IAs já treinadas; nada treina no site.

## Builds de verdade: inverter a busca

Hoje o simulador inventa a build e dá a nota. A proposta é **partir do arquétipo e do que se joga, e deixar o simulador só
ajustar**.

### O arquétipo como trilho (ideia do usuário, testada em 19/12)

As partidas são limitadas: só as que você jogou. Por campeão, quase sempre faltam dados. Por arquétipo, não: todo atirador
de crítico ensina algo sobre os outros. Testei **sem olhar as builds do próprio campeão**, só as dos outros com o mesmo
arquétipo (1.116 builds reais):

| | builds reais | Descoberta (7.3f) |
|---|---|---|
| o arquétipo da build é usado por pelo menos 10% de quem joga o campeão | **94%** | **56%** (30 de 54 campeões) |
| itens usados por pelo menos 5% das builds do mesmo arquétipo, em **outros** campeões | **87%** | **48%** |
| o mesmo, pela subclasse do campeão em vez do arquétipo | 73% | 40% |

- **O arquétipo separa melhor que a subclasse**, porque lê a build, e não só quem a usa.
- **Pega os casos absurdos:** a Descoberta deu uma build de lutador à Jinx (16 de 16 jogadores fazem crítico), à Lulu, à Nami e
  à Morgana, e uma de tanque à Sona.
- **Por que não segurava até hoje:** os arquétipos existem, mas na Descoberta só pesam quando alguém escolhe um no seletor.
- **Ressalvas:** o teste usou as regras de arquétipo de antes da revisão de 19/12 (sem o ADCaster) e repete o seu viés de
  elo. "Híbrido" só tem 19 builds e não serve de trilho.

### Como a build é montada

1. **Que arquétipos o campeão joga.** Das builds dele nas partidas; com menos de 8, dos campeões da mesma subclasse. Você pode
   corrigir a lista à mão: são 1 a 3 por campeão.
2. **De que itens.** Dos que aparecem no mesmo arquétipo, em todos os campeões. O que o próprio campeão usa pesa mais.
3. **Em que núcleo.** Os 2 primeiros itens mais frequentes. Conta a **frequência**, não a vitória: com tão poucas partidas, a
   taxa de vitória de um item é quase só sorte.
4. **O ajuste do simulador:** **uma** troca por vez, dentro do mesmo arquétipo. Ela aparece como "sugestão", separada, e nunca
   toma o lugar da build base.
5. **A trava:** build fora dos arquétipos do campeão, ou com menos de 70% dos itens dentro do trilho, não é publicada (o
   limite é uma proposta). Isso vira teste fixo.

O visitante vê o arquétipo como nome da build: "Tanque", "Mago contínuo". É o mesmo caminho para o Ornn e para os outros.

**A build do trilho é o tronco da guia.** Os ramos vêm da seção seguinte.

## IAs que geram guias

Pedido do usuário: em vez de devolver uma build, a IA devolve uma guia, que varia com o estilo de jogo, o oponente de rota, o time
inimigo, o próprio time e o propósito (proteger o atirador; entrar sozinho na retaguarda; absorver o engaje com cura em área).

### O que já existe e o que falta

| peça | hoje | falta |
|---|---|---|
| montar uma guia por simulação | "Montar por simulação" testa trocas contra o oponente, o time inimigo e, desde 19/12, **o próprio time** | partir do trilho do arquétipo, e não dos itens que a Descoberta inventou |
| propósito | cada propósito tem medidas próprias (Rodada 22), e a guia já pode ter um ramo por propósito | montar **um tronco por propósito** e juntá-los na pergunta "O que eu quero fazer?" |
| a IA jogar o propósito | a IA recebe um de seis estilos de jogo (Rodada 21) | receber o **propósito** e ser premiada por ele |
| estilo na rota | a partida inteira já usa o estilo pedido | medir que itens mudam com o estilo |

### Como funcionaria

1. **O tronco:** para cada propósito do campeão (1 a 3), a build do trilho do arquétipo.
2. **A IA joga aquele propósito.** O prêmio deixa de ser só vencer a luta. Proteger: quanto tempo o atirador viveu e quanto dano ele
   causou. Retaguarda: matar o alvo frágil e sair. Absorver: dano recebido no lugar do time e cura entregue.
3. **As partidas de treino variam** oponente, time inimigo, time aliado e estilo, sorteados pelo que aparece nas partidas reais.
4. **Um ramo só nasce se valer a pena:** a troca precisa ganhar do tronco nas mesmas partidas, por mais do que a sorte explica, e
   vir do mesmo trilho. No máximo 3 perguntas por caminho, para a guia caber na cabeça.
5. **Cada ramo mostra por que existe**, num texto como: "com 2 ou mais magos, +6% de tempo de vida do atirador, em 240 lutas".

### A prova, antes de qualquer treino longo

Mais treino já deu pouco ganho uma vez (Rodada 21), então isto começa pequeno: **Ornn, 3 propósitos, execução curta**. Só vira
campanha se, em partidas que a IA não viu:

- a guia ganhar do próprio tronco sem ramos;
- a IA com o propósito ganhar das regras táticas **nas medidas daquele propósito**;
- pelo menos 70% dos itens da guia estiverem no trilho;
- você ler a guia do Ornn e reconhecer as decisões.

Se a IA com propósito não ganhar das regras, as regras táticas jogam e só a montagem dos ramos fica. A guia existe do mesmo jeito.

**Dependência:** os ramos são medidos pelo simulador, que ainda perde para a conta simples de ouro e experiência. Por isso os números
certos e a fila de defeitos (abaixo) vêm antes, pelo menos nos campeões do teste.

## O que fazer com a limitação das partidas

| builds reais do campeão | campeões hoje | o que o site mostra |
|---|---|---|
| 8 ou mais | 77 | builds dele, com "visto em N partidas" |
| menos de 8 | 67 | "build do arquétipo": montada com o que campeões parecidos usam, e escrito assim |

- **Separar as suas.** Ornn e K'Sante são quase só você. No site elas aparecem como "builds do autor", e não como
  consenso.
- **A cobertura ainda sobe rápido:** com 35 partidas, 4 campeões tinham 8 ou mais builds; com 70, 27; com 105, 55; com 141, 77.
  São cerca de 5 partidas por dia.
- **Fontes de fora** completam o que falta: a seção seguinte.
- **O viés fica escrito no site:** partidas de elo alto, das suas contas. Só saem números agregados; nenhuma partida nem nome
  de jogador.
- A mesma limitação vale para corrigir o simulador: com poucas partidas, o erro por campeão é ruído. Por isso a fila de
  defeitos (abaixo) agrupa por arquétipo quando o campeão tem menos de 15 partidas.

## Fontes de fora: ranking global, China e LoL de PC

Pesquisado e testado em 19/12/2026, a pedido do usuário.

### O que existe

| fonte | o que tem | como pode ser usada |
|---|---|---|
| **[WrTrueMeta](https://wrtruemeta.com)** (o site que o usuário lembrou) | Os ~30 melhores de cada campeão na Europa, América do Norte e Sudeste Asiático, lidos do ranking de dentro do jogo: 12.649 registros, patch 7.3h, cerca de 2 coletas por mês. Itens, botas e runas com % de uso. Da China, núcleos de 3 itens com uso e vitória | Os [termos](https://wrtruemeta.com/terms) **proíbem coleta automática em massa** e republicar as estatísticas sem permissão; citar com crédito pode. Não achei API nem exportação. Caminho: **pedir** ao dono (formulário de contato ou Discord), ou consultar à mão |
| **Ranking dentro do jogo** | A mesma origem do WrTrueMeta | Você pode olhar e anotar. Automatizar vai contra os termos da Riot, e hoje o coletor só tem a sua autorização para as suas partidas |
| **Tencent (China)** | Presença, banimento e vitória por campeão, rota e faixa de elo | Já importado (`tools/importar_meta.py`). Não traz itens |
| **LoL de PC: API oficial da Riot** | Partidas completas, com itens e linha do tempo | Produto público exige registro e aprovação; a chave pessoal não serve para site aberto. A regra pede **dar opções**, e não ditar uma build. Nada encontrado sobre treinar IA com os dados: perguntar no registro. Nenhuma página lida cita o Wild Rift |
| **LoL de PC: bases abertas** | [renecotyfanboy](https://huggingface.co/datasets/renecotyfanboy/leagueData) (3,0 milhões de linhas, 2024, licença MIT), [AngryBacteria](https://huggingface.co/datasets/AngryBacteria/league_of_legends) (1,3 GB de partidas e 14,5 GB de linhas do tempo, licença Apache) | Serve para estudo. São de patches antigos e trazem identificação de jogadores, que não deve ser guardada |

### O PC ajuda? Sim, para a ideia da build; menos para os itens

- **143 dos 144 campeões** existem no PC (só falta a Norra). Dos 115 itens completos do Wild Rift, **94 estão na loja do PC de
  hoje com o mesmo nome**. Nome igual não garante efeito igual.
- Testei com 11.000 jogadores do PC (início de 2024, todos os elos), contra as suas partidas e a Descoberta:

| o LoL de PC, no mesmo campeão, prevê... | builds reais do Wild Rift | Descoberta (7.3f) |
|---|---|---|
| o arquétipo (usado por pelo menos 10% no PC) | **79%** | 57% |
| os itens que existem nos dois (usados por pelo menos 5% no PC) | **65%** | 18% |

- **O arquétipo principal é o mesmo em 32 de 51 campeões.** As diferenças são quase sempre vizinhas (mago explosivo e contínuo,
  crítico e ao acertar), mas há trocas de verdade: Lee Sin, Kayn e Wukong são de letalidade no Wild Rift e lutadores no PC.
- **Os itens transferem pior:** 29% dos itens das builds reais não apareceram na amostra do PC (Mobilização Blindada,
  Duplaguarda de Amaranto...). O trilho do arquétipo com dados do próprio Wild Rift acerta mais (87%).
- **Onde o PC vale:** dizer que arquétipos tentar em **72 campeões** com menos de 8 builds reais. Nunca a lista de itens final.

### O ranking global confirma o Ornn

Nos 90 melhores Ornn do WrTrueMeta: Duplaguarda de Amaranto 66%, Armadura de Espinhos 61%, Desespero Eterno 56%, Warmog 44%,
Coração de Aço 31%. Quatro desses cinco estão entre os seus cinco itens completos mais usados. A busca de 19/12 da
Descoberta só tem dois deles. Era a conferência de fora que faltava ao Ornn.

### A ordem de confiança

1. Wild Rift, jogadores do ranking global, **se o dono do WrTrueMeta autorizar**.
2. Wild Rift, as suas partidas (as suas builds à parte).
3. Wild Rift, o mesmo arquétipo em outros campeões.
4. LoL de PC, só para escolher o arquétipo.

Cada build mostra de qual delas veio.

### E uma IA que gere builds para os dois jogos?

Dá para fazer, em dois tempos:

- **Agora, sem rede neural:** o trilho acima já é um gerador. Campeão → arquétipo → núcleo → itens, com frequências. É fácil de
  conferir e de explicar ao visitante.
- **Depois, um modelo que aprende a ideia, e não o item:** em vez de "comprar Gume do Infinito", ele aprende "segundo item,
  crítico, contra dois tanques" e traduz para a loja de cada jogo pelos status e pelas passivas. Aprende com o volume do PC e é
  ajustado com o Wild Rift. O PC é o único com dados para isso.
- **Só entra se ganhar do trilho simples** em builds reais do Wild Rift que ele não viu. A régua é a mesma desta página.
- **Não copia do PC:** a ordem de compra por minuto, porque ouro, preços e duração da partida são outros.

## Fichas confiáveis: corrigir por tipo de defeito

Não é preciso revisar 144 campeões à mão. Cada defeito vira uma **checagem automática** que roda em todos, e a correção é
feita uma vez por tipo.

**Dois selos, porque são duas coisas diferentes:**

| selo | o que garante | quem precisa |
|---|---|---|
| **Números** | status, valores por nível e por posto, fórmulas: iguais aos do jogo nos níveis 1 e 15 | o site (status e habilidades) |
| **Luta** | alcance, tempos, passiva e controles funcionam na Arena | só as simulações |

**O site precisa só do selo Números**, que é bem mais barato. Sem ele, a habilidade aparece com o texto do jogo e o aviso
"não conferido", em vez de um número errado.

**Como chegar lá:**

1. Corrigir a causa comum: o valor por nível passa a ter início e fim, e a tela calcula o do nível escolhido. O formato dos
   efeitos já aceita isso (`valor_nv15`); faltam os dados e a tela.
2. Checagem nova: um bônus que já está no status não pode ser somado pela passiva.
3. Preencher o valor do nível 15 pelo que já se sabe (o status do jogo, a wiki) e listar o que sobrar.
4. O que sobrar pede **uma print por campeão**, no Treino, nível 15, com a passiva aberta: no pior caso, 76.
5. Refazer a prova de vida com o texto no nível certo e ver quantos dos 136 avisos somem.

**Ordem:** Ornn, Mordekaiser e os outros que você mais enfrenta. Os 30 campeões mais vistos somam 46% dos jogadores das
partidas; 60 somam 70%.

## Os defeitos do simulador: as partidas reais apontam

Também não é um por um. É uma **fila ordenada pelo tamanho do erro**, no app local, fora do caminho do site:

1. Para cada campeão, a diferença entre o simulado e o real em dano, dano sofrido e cura, vezes quanto ele aparece.
2. Para cada item, o que o jogo contou ("Causou 2.719 de Dano Físico") contra o que a Arena conta.
3. Para a partida: a duração, quanto vale uma vantagem cedo e as mortes por minuto.
4. Corrige-se o topo da fila. Uma correção só fica se o erro cair nas partidas de ajuste; as de teste ficam guardadas para o
   fim.

**Ponto de parada:** se em duas rodadas o simulador não ganhar da conta simples de ouro e experiência, ele fica como
ferramenta de laboratório. A primeira versão do site não depende disso: as guias saem do trilho e do que você escrever. A Arena e os
ramos gerados por IA dependem.

## IAs com níveis

- **Primeiro, seguir o plano.** Levar os planos da Rodada 28 para a partida inteira e medir: quantas vezes lutou fora do
  plano, largou a onda ou entrou em desvantagem.
- **Depois, níveis por limitação**, e não por mais treino: tempo de reação, erro de mira, quanto enxerga do mapa e com que
  frequência larga o plano.
- **O nome do nível se ganha.** Primeiro "fácil, médio, difícil", confirmados jogando uns contra os outros. "Bronze" ou
  "Mestre" só com partidas reais daquele elo para comparar. As suas são de Desafiante, Grão-Mestre e Lendária, então hoje só
  o topo pode ser conferido.

O treino é do app local. O site recebe só as IAs prontas, na segunda leva, com a Arena.

## Como fica por dentro

- **Um frontend novo e pequeno** em `frontend/src/caixa/`, como o do site estático (`src/site/`), com build próprio. Não é o
  app local com partes escondidas: assim um recurso novo do laboratório não aparece no site por acidente.
- **O mesmo backend**, no perfil `publico`, com a lista de endpoints (`PublicApi`) reduzida ao que as quatro telas usam.
- **O banco exportado** só com o aprovado. O de hoje é de 17/11 e não abre mais (esquema 31; o app usa o 50).
- **Sem ajudante no PC do visitante.** Na primeira versão não sobra cálculo pesado. A Arena, na segunda leva, roda uma luta por vez no
  servidor, com limite por visitante; o tamanho do servidor sai de uma medida com visitantes simulados.

## As etapas

Cada uma termina em algo que você abre e julga.

| # | etapa | pronto quando |
|---|---|---|
| ✅ | **A tela das guias** em árvore, com criar e editar, no app local | feita em 19/12 |
| ✅ | **Números certos:** os valores por nível, a soma dupla e as checagens | feita em 19/12 (`docs/fichas/revisao.md`). As leituras do celular estão todas nas fichas (`docs/fichas/conferir-no-celular.md`), e as fichas da luta foram comparadas com o texto do jogo |
| 2 | **Builds pelo arquétipo:** o trilho e o teste de exotismo, que dão o **tronco** das guias | você confere 10 campeões, 5 deles com poucas partidas, e reconhece as builds. As fontes de fora entram aqui |
| 3 | **IAs que geram guias:** a prova curta com o Ornn e 3 propósitos, e a fila de defeitos dos campeões do teste | os quatro pontos da prova passam, ou se sabe qual não passou |
| 4 | **A bancada:** a tela Build com as cinco seções e os cartões de inimigo, rodando aqui | você monta uma build do Ornn e entende o relatório sem ajuda |
| 5 | **O site:** Campeões, Guia, Build e Comparar, celular, exportação nova e a lista reduzida de endpoints | abre em `localhost:5178`, com os testes limpos |
| 6 | **Seu teste:** uma semana de uso; o que você não usou sai | você diz "pode subir" |
| 7 | **Hospedagem:** o pacote, a medida de carga e o passo a passo | pronto para o serviço que você contratar |
| 8 | **A segunda leva:** a Arena e as IAs prontas no site, e a campanha de guias para os outros campeões | a etapa 3 passou na prova |

A etapa 3 não segura o site: se demorar, ele sai com as guias do trilho e as escritas por você.

A limpeza das abas do app local (`proposta-simplificar.md`) fica para depois da etapa 6: o uso da caixa vai mostrar o que faz
falta.

## Decisões suas

1. ~~A Arena fica fora da primeira versão?~~ **Decidido em 19/12:** a Arena e as simulações com IAs prontas entram, depois de o
   treino e as builds recomendadas serem arrumados.
2. **As builds recomendadas podem vir das suas partidas reais?** Só a contagem agregada ("visto em 33 partidas"), com
   as suas marcadas como "do autor". Sem isso, o site sai com as builds que você aprovar à mão.
3. **Quem aprova as builds?** Recomendo você aprovar as dos campeões que joga, e o resto passar pela trava do arquétipo.
4. **Você escreve ao dono do WrTrueMeta?** É a melhor fonte para os outros campeões. O pedido: a % de uso de itens, botas e
   runas por campeão, com crédito e link no site. Posso redigir a mensagem; quem envia é você.
