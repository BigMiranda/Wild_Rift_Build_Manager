# Rodada 40 — como cada campeão causa dano e como se mantém vivo

Pedido do usuário (30/12/2026): descrever, com medida, a forma de causar dano e de preservar a vida de cada campeão (e a
de um aliado), sem lutar campeão contra campeão. O fim é recomendar build com propósito: o que a build faz, contra quem
funciona, o que a derruba e em que ordem fechar as defesas.

| Parte | Estado |
|---|---|
| 1. O que já existe e as decisões do usuário | ✅ |
| 2. Catálogo das fontes de dano e de sobrevivência | ✅ |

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

Diferenças com as fichas de luta (o teste só aceita estas):

| Onde | Catálogo | Ficha | Situação |
|---|---|---|---|
| Corki, ultimate | Dano Físico (texto do 7.3i) | Dano Mágico | **a ficha parece desatualizada**; mudar é regra de luta, fica para o usuário decidir |
| Sivir, 3 | bloqueio (escudo de feitiço) | escudo | a mesma coisa com nomes diferentes |
| Kennen, 2 | sem controle | controle | o atordoamento vem da passiva |

O contrário também importa: cerca de 30 habilidades crescem com a Vida do alvo no texto e não na ficha (Vayne 2 e Gnar 2 podem
estar noutro campo da ficha; Darkin de Kayn, Jhin, Veigar, Kog'Maw e Riven não estão). O simulador mede essas a menos.

Os status fixos dos itens (Vida, armadura, penetração) continuam na loja; o catálogo não os repete.

`SourceCatalogTest`: cobertura exata do patch, trechos, caminhos do mapa, vocabulário, relações e acordo com as fichas.
Num patch novo, o teste aponta os textos que mudaram; só esses precisam ser relidos.
