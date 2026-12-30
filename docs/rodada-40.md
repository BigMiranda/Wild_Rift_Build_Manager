# Rodada 40 — como cada campeão causa dano e como se mantém vivo

Pedido do usuário (30/12/2026): descrever, com medida, a forma de causar dano e de preservar a vida de cada campeão (e a
de um aliado), sem lutar campeão contra campeão. O fim é recomendar build com propósito: o que a build faz, contra quem
funciona, o que a derruba e em que ordem fechar as defesas.

| Parte | Estado |
|---|---|
| 1. O que já existe e as decisões do usuário | ✅ |
| 2. Catálogo das fontes de dano e de sobrevivência | ✅ |
| 3. Medida curta contra bonecos | ✅ |
| 4. Build com propósito | ✅ passou em parte |
| 5. Proposta da campanha e das telas | ✅ aceita |
| 6. Corki, A Coletora e Warmog | ✅ o Warmog espera dois testes no jogo |
| 7. Campanha dos 144 campeões e telas | ✅ |

## Parte 1 — o que já existe

| Peça | O que já responde | O que falta para esta pergunta |
|---|---|---|
| `CounterMechanics` (Rodadas 20.b e 39) | sim ou não por campeão: cura, escudo, % da Vida, verdadeiro, penetração | quanto; e itens, runas e mapa |
| `ChampionProfiles` | tipo do dano e explosão pela ficha, sem lutar | escala do dano, o que dá para desviar |
| Efetividade (`EffectTestService`, `OffenseTestService`) | 10 alvos que se defendem e uns 25 atacantes, contra uma **build** | nunca foi rodada por campeão |
| Perfis de ameaça (Rodada 28) | campeão contra 5 oponentes fixos por rota | 5 de 10 perfis esperados bateram; "explosão" e "sustento" saem para quase todos |
| Respostas a perfis (Rodada 28) | 71 respostas entram, 14 são ruins, 587 neutras, 969 com poucos pares | não diz por quê |
| "Quando muda" | 2 de 4 regras de papel valem nas builds reais: RM contra dano mágico e corta-cura contra cura | as outras não passaram |
| Partidas reais | 228 partidas, 10.983 pares atacante e vítima com o dano por tipo antes da mitigação | é a régua desta rodada |

Nada disso é refeito: o que é novo é a **assinatura** de cada campeão (de que o dano é feito, de que a sobrevivência é
feita), que se cruza por conta em vez de por luta.

### Decisões do usuário

- **Categorias**: partes em % que somam 100, com uma frase, para o dano e para a sobrevivência.
- **Bonecos que se defendem**, novos: controla quem ataca; foge mantendo distância; fica imune por instantes; cura-se do
  dano que causa; ergue um escudo grande na hora do dano; escapa canalizando quando o oponente não tem mais controle.
- **Bonecos que atacam**: um para cada efeito, tipo e hora do dano, para saber quanto o campeão aguenta tomando **tudo**.
  À parte, a capacidade de fugir, desviar, ganhar tempo e controlar, contra padrões de ataque sem dano definido, anotando
  **só os acertos**; os tipos de dano entram depois, por conta.
- As divisões são as mesmas para campeões, itens, runas, feitiços, estruturas e monstros.
- **Jogo favorável** depende da build: é o jogo que deixa aquela build funcionar, com um mínimo de ouro desde cedo. As
  jogadas conhecidas por pessoas valem mais que hipóteses inventadas pela máquina.
- **Onde aparece**: na página do campeão e na tela de Build.
- **Tempo de PC**: pode levar dias, desde que pause, continue, já sirva com 2 h e aproveite o que mediu num patch anterior.

## Parte 2 — o catálogo

`formas_dano_vida_7_3i.yml`, lido por `arena/signature/SourceCatalog`: 730 passivas e habilidades de 144 campeões, 201
passivas de itens, 52 runas, 9 feitiços e 21 efeitos do mapa. Cada linha diz o que o efeito faz com palavras de um
vocabulário fechado e traz o **trecho literal** do texto do jogo que a prova.

- **Dano**: tipo, de que cresce (Vida máxima, atual ou perdida do alvo, a própria Vida, acúmulos...), como chega (junto do
  ataque, dá para desviar, certeiro, em volta, devolvido), em que ritmo e em quantos.
- **Sobrevivência**: 20 formas, para si ou para um aliado, e quando acontece.
- **Combate**: o que anula a sobrevivência do outro (corta-cura, corta-escudo, penetração, revelação...).
- **Relações**: o que cada forma de sobreviver responde, o que passa por ela e o que a cancela. É regra de mecânica, sem
  número; quanto vale é medido.

Como foi feito: leitura do Sonnet em 15 lotes, um texto por vez. O validador recusava texto sem leitura, palavra fora
do vocabulário e trecho que não existe. Depois, uma busca por palavras do texto sem a classificação correspondente (cerca de
140 suspeitas lidas, uma real: a execução da ultimate de Draven), uma amostra de 60 textos lida por inteiro, quatro por
lote (nenhum erro), e a comparação com as fichas de luta.

**209 linhas ou textos têm `conferir`**: o texto não resolve (de quem é a "Vida máxima", se um projétil dá para desviar, se
a cura inclui quem usa). A leitura escolhida está escrita na linha.

Diferenças com as fichas de luta (o teste só aceita estas; a do Corki foi corrigida, ver a Parte 6):

| Onde | Catálogo | Ficha | Situação |
|---|---|---|---|
| Sivir, 3 | bloqueio (escudo de feitiço) | escudo | a mesma coisa com nomes diferentes |
| Kennen, 2 | sem controle | controle | o atordoamento vem da passiva |

O contrário também importa: cerca de 30 habilidades crescem com a Vida do alvo no texto e não na ficha (Vayne 2 e Gnar 2 podem
estar noutro campo da ficha; Darkin de Kayn, Jhin, Veigar, Kog'Maw e Riven não estão). O simulador mede essas a menos.

Os status fixos dos itens (Vida, armadura, penetração) continuam na loja; o catálogo não os repete.

`SourceCatalogTest`: cobertura exata do patch, trechos, caminhos do mapa, vocabulário, relações e acordo com as fichas.
Num patch novo, o teste aponta os textos que mudaram; só esses precisam ser relidos.

## Parte 3 — a medida curta

`arena/signature/SignatureFights` luta, `SignatureModel` lê (puro), `assinatura_7_3i.yml` guarda o protocolo. Uma **célula** é
um campeão, um minuto (6, 12 ou 20) e uma build sorteada da progressão natural, com ouro e XP iguais para todos. Cada célula
tem 40 lutas contra bonecos:

- **Como causa dano** (8): alvo de 20 mil e de 40 mil de Vida, inteiro e com 30%, para separar o que é fixo do que cresce com a
  Vida máxima, atual ou perdida; alvo com 100 de resistência (penetração); alvo que anda, que avança e que foge.
- **O que atrasa o abate** (7): alvo frágil sem nada, fugindo, com roubo de vida, com controle, com imunidade, com escudo grande na
  hora do dano em massa e com fuga canalizada, que um controle interrompe.
- **Quanto aguenta se tomar tudo** (8): por tipo, ritmo e escala.
- **Quantos golpes chegam** (15: 5 padrões, contra um boneco parado, lutando e fugindo): só acertos.
- **Um aliado sob ataque** (2): frágil e parado, com um corpo a corpo em cima. O desenho desta parte é escolha minha: a
  pergunta sobre ela ficou sem resposta.

Campeão contra campeão deixa de ser luta e vira conta: `SignatureModel.seconds`, `edge`, `pressure` e `closes`.

**Custo**: 900 células (75 campeões) em 38 s com 10 threads em prioridade baixa. Os 144 campeões dão 1.728 células, pouco mais
de um minuto. É retomável por célula, e a chave leva patch e regras.

### O que passou e o que não passou

Dois grupos: 39 campeões com 20 jogos ou mais nas 228 partidas reais, usados para ajustar, e outros 36, **reservados**. Os
intervalos são de 95%, sorteando campeões.

| Pergunta | Resultado | Situação |
|---|---|---|
| O tipo do dano (físico, mágico, verdadeiro) bate com o jogo? | Reservados: 12,4% do dano no tipo errado, contra 25,5% da média da classe (diferença de −20,1 a −6,0 pontos) | **passou** contra a classe |
| ... e contra o perfil da ficha, que o app já calcula sem luta? | Reservados: 12,4% contra 16,0% (−7,5 a **+0,3**) | **não passou** nos reservados; nos 75 juntos passa, mas ali há campeões do ajuste |
| A conta acerta quem vence um duelo do simulador? | Conta simples: 78,5% (70 a 86) em 741 pares e 75,4% (66 a 83) nos 630 reservados. Só a Vida: 67% e 59% | **passou**, simulador contra simulador |
| Quanto cada campeão aguenta por morte, nas partidas reais? | Correlação 0,58, contra 0,49 da classe e 0,54 de só olhar a Vida | acrescenta pouco; não dá para separar da Vida |
| Cura e escudo por minuto, nas partidas reais? | 0,64; além da classe, 0,61 (0,44 a 0,76) | **passou** |
| Parte do dano que passa pelas resistências, nas partidas reais? | Além da classe, −0,20 (−0,43 a 0,02) | **falhou** |
| Dano por minuto a campeões, nas partidas reais? | Além da classe, 0,19 (−0,06 a 0,41) | **não passou**: depende de quanto se luta, e não do kit |

Os ataques básicos precisaram de um peso. O boneco fica parado e deixa bater, então magos e suportes saíam com metade do dano
físico. Contando 15% dos ataques de quem não é atirador, o erro cai. O número foi ajustado nos 39 e só conferido nos 36.

### O dano verdadeiro d'A Coletora não existe

O jogo mostra 40% a 54% de dano "verdadeiro" para atiradores no "Dano pré-mitigação sofrido". Quase tudo é a execução d'A Coletora, que
ele soma como cerca de 7.000 por abate. No dano que de fato entrou, a parte verdadeira é igual com e sem o item (7,5% em 221
leituras e 7,8% em 2.018). **Todo relatório que lê o tipo do dano pelo número pré-mitigação está inflado** quando há Coletora
no time; o certo é tirar o verdadeiro do "Total de dano sofrido". Corrigido depois (Parte 6).

## Parte 4 — a build com propósito

### Quanto rende o Coração de Aço de verdade

Vida ganha até o fim, nas partidas reais, por ouro do dono em relação à média da partida:

| | Terço com menos ouro | Do meio | Terço com mais ouro | Diferença (IC95) |
|---|---|---|---|---|
| Todos (137) | 429 (46 jogos) | 496 (45) | 617 (46) | 86 a 408 |
| Você (61) | 530 (21) | 735 (20) | 636 (20) | 14 a 401 |

Sua mediana é 604. Em 10% dos seus jogos passou de 1.090, e em 10% ficou abaixo de 360. São associações: ter mais ouro também é
consequência de estar bem.

**"Favorável" pela composição inimiga não apareceu.** Testei nove traços do time inimigo (tanques, corpo a corpo, % da Vida
máxima, verdadeiro, controle, avanço, atirador, mago, itens de corta-cura) em 139 compras no 1º ou 2º lugar. Só um passou da
sorte: mais corta-cura inimigo, mais acúmulo. Deve ser o contrário do que parece, porque compram corta-cura contra quem já está
grande. O adversário de rota não foi testado.

### Ajuda a aguentar o time inteiro?

Oito tanques e lutadores, sozinhos contra 24 times reais, com um item a mais no minuto 12. A conta não luta; a coluna da direita lutou.

| Item | Tempo de pé previsto | Nas lutas |
|---|---|---|
| Duplaguarda de Amaranto | ×1,38 | ×1,70 |
| Coração de Aço com 617 de Vida ganha | ×1,39 | ×1,62 |
| Virtude Radiante | ×1,37 | ×1,59 |
| Presságio de Randuin | ×1,25 | ×1,53 |
| Força da Natureza | ×1,29 | ×1,51 |
| Coração Congelado | ×1,16 | ×1,46 |
| Armadura de Espinhos | ×1,20 | ×1,39 |
| Coração de Aço recém-comprado | ×1,27 | ×1,35 |
| Égide de Fogo Solar | ×1,21 | ×1,34 |
| Desespero Eterno | ×1,25 | ×1,30 |

- Tempo de pé mediano: 8,6 s previstos, 9,1 s lutados.
- **A ordem dos itens passou**: 0,61 (0,48 a 0,74). As lutas repetidas concordam entre si em 0,67, que é o teto.
- **Escolher o item conforme o time inimigo não passou**: +0,3% de tempo sobre comprar sempre o mesmo (−0,8% a +1,4%).
- O duelo é a prova errada para defesa: ali a mesma conta fica em 0,22 (−0,05 a 0,46) nos cinco tanques reservados.

No seu exemplo: recém-comprado, o Coração de Aço está entre os piores da lista; com o acúmulo de um jogo bom, entre os
melhores. Nos 51 times inimigos seus em que os cinco campeões foram medidos, o dano que cresce com a Vida máxima é 7% do total na
mediana e 15% nos 10% piores. O raciocínio "eles têm pouco dano na Vida máxima" costuma valer.

### Em que ordem fechar as defesas

`SignatureModel.closes`: quantas vezes mais tempo de pé por 1.000 de ouro só em Vida, só em armadura ou só em resistência mágica. Se as três
ficam perto de 1, nenhum status responde, e restam escudo, cura e não ser acertado: é o seu caso do dano verdadeiro na Vida
máxima. Para o Ornn no minuto 12, contra 132 times reais: armadura primeiro em 60, resistência mágica em 55 e Vida em 17. A melhor passa a
segunda por só 1,6% na mediana, então a ordem pesa apenas contra times desequilibrados. É conta, não foi conferida em luta.

### Para causar dano

Um item a mais em atiradores, conta contra duelos. A primeira versão falhou (0,26): media o dano num alvo sem resistência, e
penetração não valia nada. Com penetração e Vida atual separadas, em cinco atiradores **reservados** (Ashe, Lucian, Tristana, Sivir e
Twitch):

- **A ordem dos itens passou**: 0,82 (0,77 a 0,87), com teto de 0,89.
- **Trocar o item conforme o adversário não rendeu**: o mesmo item sempre dá igual.
- Essa versão não melhora quem vence o duelo: +0,5 ponto (−1,9 a +2,9) nos 39 e −4,4 (−10,1 a +1,2) nos 36.
- A Espada do Rei Destruído sai no topo até para a Jinx, porque o duelo é de pé e sem fuga. **Não vire isso em recomendação**
  sem conferir com o que os jogadores compram.

## Limites

- Os testes de item usam um só minuto (12) e um item somado, sem descontar o preço: um item mais caro parte na frente.
- O alvo e o atacante são do simulador. Só o tipo do dano, o que aguenta e a cura foram comparados com partidas reais.
- As ~30 habilidades que crescem com a Vida do alvo e não estão nas fichas (Parte 2) saem a menos aqui também.
- Magos, assassinos e suportes não tiveram a ordem de itens testada.
- "Quantos golpes chegam", "o que atrasa o abate" e o aliado sob ataque foram medidos e não têm prova contra o jogo.

## Parte 5 — a proposta (aceita: "1 pode rodar")

### A campanha

Muito menor do que você autorizou. Estimativas pela velocidade medida, com 10 threads em prioridade baixa:

| Passo | O que dá | Tempo |
|---|---|---|
| 1. Assinatura dos 144 campeões (6, 12 e 20 min) | porcentagens, frase e a conta campeão × campeão | pouco mais de 1 min |
| 2. Cada campeão com cada um de ~25 itens candidatos | quanto cada item rende para sobreviver e para causar dano | cerca de 30 min |
| 3. Conferência contra 24 times reais em luta | quais campeões têm a ordem de itens confiável; os outros aparecem sem recomendação | cerca de 1 h 45 |

Pausa e continua por célula. Num patch novo, só refaz os campeões cujos números mudaram.

### As telas (PT e EN)

- **Página do campeão**: duas faixas que somam 100%, "de que é feito o dano" e "de que é feita a sobrevivência", cada uma com uma
  frase, e o que responde a ela, vindo do catálogo. Mais o rendimento real de itens de acúmulo, com o número de jogos.
- **Build**: contra os inimigos escolhidos, quanto tempo a build fica de pé, qual tipo de dano pesa mais e quanto rendem mais
  1.000 de ouro em Vida, armadura e resistência mágica. Se a diferença entre eles for pequena, a tela diz que tanto faz.
- **Não entra**: "troque este item por causa deste adversário". A medida não mostrou ganho.

## Parte 6 — o que o usuário respondeu

### Corki

Ele é refeito no Wild Rift e a ultimate é física. A ficha de luta passou a seguir o texto do 7.3i: ultimate física (dois
mísseis e um Grandão, na média), Fragmentação Hextec como 16% do DdA em Dano Verdadeiro nos ataques, e a Metralhadora
tirando 12% a 18% das duas resistências. **A recarga das cargas da ultimate é estimada** (6 s: 16 s menos 2 s por ataque, a
um ataque por segundo). As lutas do Corki mudam; os goldens não.

### A Coletora nos relatórios

`PreMitigation` tira da conta a parte verdadeira que é execução d'A Coletora (`estatisticas_partida.yml › execucoes`) e a mostra
à parte, na aba Dano da partida. Numa cópia do banco com 228 partidas:

| | Antes | Depois |
|---|---|---|
| Leituras de vítimas que mudam | | 710 de 2.262 |
| Total sofrido dessas vítimas | | cai 25% na mediana |
| Parte do dano mirado que vem de quem tem o item | 38,8% | 24,0% |

Os números da tabela são só d'A Coletora. Ao contar o tipo do dano de cada campeão, apareceu o mesmo erro nos **campeões que
executam**: a parte verdadeira do Pyke caiu de 66% para 13% quando trocada pela que de fato passou, a do Urgot de 37% para
7%, e as de Aurelion Sol, Smolder e Syndra de 18% ou 19% para 1% a 4%. São campeões que o catálogo já marcava com execução. Eles entraram na mesma
lista da semente.

A **análise de depois da partida** (Ao vivo, `AfterMatchService`) lia a mesma coluna direto da tela do jogo e passou a usar a mesma
conta: das 228 partidas guardadas, 164 mudam (827 jogadores). Os itens são os lidos da tela; as correções do usuário não entram ali.

### O tipo do dano passa a ser contado

Na tela, o Ornn aparecia com 90% de dano mágico, e nas partidas reais ele tem 58%. O número contado é melhor do que o
simulado: com 5 partidas, o erro contra as demais partidas do mesmo campeão é de 2,9% do dano (22 campeões com 25 ou mais); o do simulador é
de 12,4%. Então, com 5 partidas ou mais (134 dos 144 campeões), a página mostra o **contado**, e na conta contra os inimigos
o total de cada um continua simulado, repartido pelos tipos contados. Sem partidas, fica o simulado, e a tela diz isso.

### Proteger um aliado

O usuário aceitou o teste como está ("Serve"). Ele segue sem prova contra o jogo e por isso não aparece nas telas.

### A cura da Armadura de Warmog

O item não conta a própria cura fora de combate. Ele conta "Bênção: cura adicional", e a Bênção é 30%: esse número
dividido por 0,3 é **toda a cura recebida depois de fechar o item**. São 5.500 na mediana de 41 partidas de campeões sem cura própria, e
10.550 em 13 partidas de Ornn. Descontando as outras curas contadas e a regeneração natural estimada, **não sobra
nada**: o resto fica negativo em 38 das 41. Então a regeneração natural sozinha já explicaria o número, se o jogo a
contar, e isso não se sabe. A estimativa não fecha sem um teste no jogo:

1. **Com o Warmog fechado** e 1.250 ou mais de Vida adicional, sem runa nem item de cura: tomar dano de torre até metade
   da Vida e sair. Anotar a Vida, quantos segundos sem dano até a cura começar (o texto do item diz **5 s**; o usuário lembra 4 s)
   e quanto tempo até encher. Terminar a partida e ler "Bênção: cura adicional" e "Total de cura e Escudo".
2. **O mesmo sem o Warmog**: só a regeneração natural. Se "Total de cura e Escudo" ficar em zero, o jogo não a conta, e o
   número da Bênção do primeiro teste dividido por 0,3 passa a ser a cura do Warmog.

A passiva continua fora da Arena, que não tem momentos fora de combate.

## Parte 7 — a campanha e as telas

`SignatureCampaignTest`: 306 mil medidas e lutas em **17 minutos**, com 6 threads em prioridade mínima (a estimativa era de mais de
duas horas: preparar cada campeão uma vez só, e não a cada luta, fez a diferença). Pausa com um arquivo e continua de onde
parou. A chave de cada luta leva os números de quem luta, então num patch novo só se refaz quem mudou. O resultado é a semente gerada `assinatura_medida_7_3i.yml`.

Para cada campeão com 8 ou mais itens candidatos, a ordem calculada, por ouro, foi comparada com lutas. Ela só é
**confirmada** quando a concordância é de 0,5 ou mais e os 3 primeiros da conta ficam acima da média dos candidatos (z de 2,5 ou mais):

| | Contra | Campeões com ordem | Confirmadas | Concordância mediana | Teto (as lutas com elas mesmas) |
|---|---|---|---|---|---|
| Ficar de pé | 24 times reais | 94 | 68 | 0,84 | 0,92 |
| Duelo de pé, sem fuga | 12 campeões | 125 | 82 | 0,67 | 0,76 |

Dividir os dois lados pelo mesmo preço poderia fabricar concordância. Sem o preço, ela não cai: 0,87 e 0,72. Não passaram,
por exemplo, a defesa de quase todos os magos (os três primeiros da conta não ficam acima da média) e o duelo de Aatrox e Akshan.

O que as telas dizem:

- **Página do campeão**: do que são feitos o dano e a sobrevivência, em partes que somam 100, com uma frase; o que segura
  esse dano; os itens que mais rendem por ouro, só se a ordem foi confirmada e só entre os que os jogadores compram; e o que os itens de
  acúmulo renderam nas partidas reais. Coração de Aço, em 137 jogos: 425 de Vida para quem estava atrás em ouro, 530 com ouro
  parecido e 608 na frente.
- **Build › Números**: contra os inimigos escolhidos, quanto tempo a build fica de pé, que tipo de dano mais derruba e quanto rendem
  mais 1.000 de ouro em cada defesa. Com menos de 3% entre as duas melhores, a tela diz que tanto faz.
- **Não dizem**: que troque um item por causa de um adversário, nem quem vence a luta.

Limites desta parte: "o que mais derruba" e "mais 1.000 de ouro" são **conta, não conferida em luta**; o tempo de pé supõe que todos
acertam tudo; a ordem é medida só no minuto 12; o duelo é de pé e sem fuga, o que favorece itens de ataque contínuo.

As telas saem também para o site (`caixa_api.copiar_assinaturas`), sem os números do usuário. Nada foi publicado.

Ainda com o usuário: os dois testes do Warmog e descrever as jogadas conhecidas (gelinho sincronizado com Coração de Aço,
Manopla com time de poke, Máscara Abissal com aliados mágicos) antes de medir. Se as telas não servirem, vão para o Laboratório.
