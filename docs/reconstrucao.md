# A reconstrução (22/12/2026)

O app cresceu por ferramenta: cada rodada somou uma tela. Esta reconstrução organiza tudo em volta de uma pergunta só:
**que build faço com este campeão, e quando ela muda?** Branch `reconstrucao`, worktree `wrbm-reconstrucao`.

## O que foi medido antes

| | em 22/12/2026 |
|---|---|
| telas | 6 menus, 39 sub-abas; a partida real tem mais 12 abas |
| código | 111 mil linhas de Java (núcleo incluído), 47 mil de interface, 406 endpoints |
| sementes | 120 mil linhas de YAML, cerca de 86 mil de patches antigos |
| versões públicas no código | 3: servidor (Rodada 11), site estático (11.b) e caixa (37/38) |
| uso, pelo banco | 151 partidas reais e 56 builds (4 mexidas em dezembro) |
| tabelas vazias | propostas, "e se", aplicações em partidas, comunidade, IA de macro |

## As decisões do usuário (22/12)

1. **O centro é o campeão:** a guia, a build, os números contra cada inimigo e as partidas dele numa página só.
2. **O que não tem uso vai para o Laboratório.** Nada é apagado.
3. **O site público é o mesmo app, com menos lugares.**
4. **Português e inglês continuam.**

## Os lugares

| lugar | o que responde | no site público |
|---|---|---|
| **Campeões** | que build faço, e quando muda | sim |
| **Build** (a bancada) | o que esta build me dá, neste minuto, contra este inimigo | sim |
| **Arena** | como ela luta | sim |
| **Partidas** | o que aconteceu nas minhas partidas | não |
| **Laboratório** | todo o resto: simular, medir, treinar, dados | só Draft, Fichas e Sobre |

Os endereços antigos continuam abrindo: `routes.js › MOVED` leva cada um ao lugar novo.

## As regras da interface

- **Nada começa vazio.** Um campeão abre com a build dele calculada; o ritmo padrão é 700 de ouro e 700 de EXP por minuto.
- **Uma conclusão antes dos números.** O detalhe abre no lugar, ao tocar.
- **Todo conselho mostra a base:** quantas builds, de quem, e se é contado, calculado ou simulado.
- **Sem prova, sem conselho.** Uma regra que não passa no teste não aparece como recomendação.
- **Celular primeiro:** os lugares ficam embaixo, ao alcance do polegar.

## "Quando a build muda": o que as partidas reais sustentam

Item por item, nada: em 686 comparações (item x condição, por arquétipo), a sorte daria cerca de 2 com |z| de 3 ou mais, e
apareceram 2. Pelo **papel** do item, com quatro hipóteses escolhidas antes de olhar (erro padrão por bootstrap de time):

| hipótese | medida | z | entra? |
|---|---|---|---|
| tanques e lutadores: resistência mágica no lugar de armadura, contra dano mágico | 19% da defesa com 1 inimigo mágico, 39% com 4 (407 builds) | 4,6 | sim |
| todos: corta-cura contra times com cura | 22% das builds com 0 inimigos com cura, 39% com 4 (1.424) | 2,9 | sim |
| atiradores e magos: o mesmo da primeira | 30% para 55%, com 24 builds na ponta (252) | 1,7 | não |
| penetração contra tanques | 51% com 0 tanques, 55% com 2 (1.424) | -0,1 | não |

(A leitura do app em 22/12: 146 partidas confirmadas, 1.454 builds.)

As quatro ficam na semente `quando_muda_7_3h.yml` e são medidas de novo a cada partida importada. A que passar do corte
passa a aparecer sozinha; a que cair some. É o que bons jogadores **fazem**, não prova de que vence mais.

## O tronco usa as builds do próprio campeão

O tronco somava ao campeão todos os do mesmo arquétipo. O Ornn, com 81 builds, recebia Bastião da Montanha, um item de
suporte. Agora, com `minimo_builds` builds próprias no arquétipo, a ordem é a das builds dele. Deixando cada build de fora
e prevendo os itens dela (1.069 builds): **62,8% → 71,5%** de acerto (z 15,7). Com menos builds, nada muda.

## A ordem de compra no tronco (23/12/2026)

A frequência escolhia os itens e também os ordenava: o Ornn saía com o Coração de Aço, que acumula, por último (23:00).
Agora a frequência só escolhe **quais** itens entram (o núcleo continua sendo os 2 mais frequentes), e a **ordem** vem das
partidas: o jogo enche os espaços da tela final na ordem das compras, menos a bota, que fica sempre no último (o caminho
que o usuário anotar numa partida vale no lugar). De cada par de itens, conta quem veio antes, nas builds do campeão,
puxadas para as de todos quando são poucas. Item que vale mais quanto mais tempo se tem (lido de `efeitos_itens`, nunca
pelo nome) não passa do 2º lugar (`ordem` em `trilho_7_3h.yml`). O tronco, a página do campeão, a guia do trilho e o site
usam a mesma regra (`TrackModel.order`).

Medido deixando cada build real de fora (1.317 builds, `TrackOrderReportTest`):

| | antes | depois |
|---|---|---|
| itens da build que estão no tronco | 69,9% | 69,9% (os mesmos) |
| pares na ordem certa (2.732) | 69,4% | **88,3%** |
| 1º item igual ao da partida | 42,7% | 54,7% (62,0% com 8+ builds próprias) |
| item de acúmulo: lugar médio no tronco | 2,35 | 1,34 |
| item de acúmulo do 3º em diante | 29 de 83 | 0 |

Exemplos: Ornn, antes `Desespero Eterno > Armadura de Espinhos > ... > Coração de Aço`, agora `Coração de Aço >
Desespero Eterno > Mobilização Blindada > Coração Congelado > Armadura de Espinhos > Duplaguarda`; Kai'Sa (ao acertar)
só troca os dois primeiros (Mata-Cráquens antes da Guinsoo); magos passam o Rabadon para o fim.

Limites:
- A "ordem certa" é a dos espaços da tela final: um item feito de um componente guarda o espaço de quando foi começado, e
  um item vendido abre espaço para outro depois.
- O lugar da bota continua estimado (depois de 2 itens).
- O pedido original falava em 71,5% de acerto dos itens (outra base de builds, 1.069); a escolha não mudou, então o acerto
  é o mesmo antes e depois.

## Andamento

✅ **Os lugares** (`frontend/src/routes.js`, puro; `casca.css`, os estilos da casca e das telas novas). Cinco lugares no
app, quatro no site. No celular a barra fica embaixo. Os endereços antigos do app e da caixa abrem no lugar novo.

✅ **A página do campeão** (`#/campeoes/ORNN`; `pages/Champion.jsx`, `championPage.js`, `components/Enemies.jsx`). A build do
trilho com o minuto de cada compra, runas e feitiços, "Quando a build muda" com a base de cada regra, os números contra os
inimigos escolhidos e, só no app local, as suas partidas com ele. Um clique numa partida traz o time inimigo dela. No
backend: `arena/page/` e `GET /api/campeoes`, `/api/campeoes/{code}`. Dr. Mundo e Irelia ainda não têm build do trilho.

✅ **A bancada** (`pages/Bench.jsx`): as abas de Build e as de Relatórios viraram seis telas. O detalhe fica recolhido
(`components/Fold.jsx`) e abre no lugar; `?ver=` abre um deles direto.

✅ **A Arena** começa por "Uma luta": a build aberta contra um inimigo, um botão. A montagem completa e o treino de IA
continuam na mesma tela, recolhidos.

✅ **Partidas:** a entrada das prints e a coleta saíram de "Ao vivo" e ficam na Lista ("Adicionar partidas",
`components/MatchIntake.jsx`). "O que parece pesar na vitória" e a calibração foram para Relatórios. "Ao vivo" ficou só com
o draft e a partida acompanhada; a segunda lista de partidas saiu.

✅ **O Laboratório** (`pages/Lab.jsx`): uma página com as outras telas em quatro grupos (simular, medir, treinar, dados).

✅ **O site é o app** (`npm run build:caixa`): uma página só, a mesma entrada (`src/main.jsx`). A porta própria da caixa
(`src/caixa/*.jsx`, `dados.js`, `rotas.js`) saiu, com os dados que só ela lia; `app.html` leva para a página nova.
O site tem 18 MB e a primeira página, 2,2 MB comprimida.

✅ **Os dois idiomas:** 189 textos só existiam em português. Agora todo texto existe nos dois (`test/i18n.test.mjs`
garante), e nenhum nome se repete: "Casos reais" mostrava o título de outra tela por isso.

✅ **Celular:** nenhuma tela passa da largura de 390 px; as tabelas largas rolam dentro de si.

✅ **Testes:** 866 do backend (nenhuma falha, 36 opcionais pulados), 113 da interface, os do site e o de privacidade.

✅ **Junção com a main (23/12):** o coletor rápido e as partidas de colegas entraram. O painel deles, que era o
`LiveEndPanel.jsx`, está no `MatchIntake.jsx`; a página do campeão não conta partida de colega como sua, e o trilho não dá
a ela o peso das próprias.

✅ **A ordem de compra** (23/12, seção acima) e as larguras: o draft e a gaveta passavam da tela do celular; as tabelas da
Lista de partidas e dos troncos rolam dentro de si perto de 1.024 px. O site saiu com a ordem nova e os perfis de ameaça.

✅ **O comparador de itens subiu** (23/12, pedido do usuário). Em Build › Compras o ⇄ da loja só mostrava um aviso no fim da
página, e a comparação ficava em outra aba. Agora ela abre ali mesmo, entre a sequência de compras e a loja, pelo ⇄ de um
item, pelo ⇄ de uma compra ou por "Comparar itens". A aba Comparar continua, com runas e builds.

✅ **O comparador calcula no site** (23/12). No site a caixa abria e respondia "só no app local". O cálculo foi do app para o
núcleo comum (`arena/QuickCompare`, `arena/BuildDelta`, `arena/SeenBy`, `BuildPlanner.withItem`; no navegador,
`nucleo/ComparacaoCaixa`), e o app usa as mesmas classes. `ComparacaoCaixaParityTest`: 30 perguntas (comparar, sugerir, o que
cabe, a troca inteira e os valores das passivas), o mesmo texto no app e no navegador; a mais lenta leva 1,3 s. Com isso a
comparação de runas e os valores das passivas na barra da build também passam a funcionar no site. O índice básico
continua só no app (são lutas de efetividade), e o botão dele não aparece no site.

✅ **A explicação do ramo inteiro** (23/12, pedido do usuário). O "i" de um nó da guia falava só dele. Agora mostra o ramo
desde o começo: cada decisão, quantos campeões sobram a cada uma, o que a guia leva no caminho, e os campeões que reúnem
tudo, com o motivo de cada parte (Atirador → dano por % da Vida → dano verdadeiro: 24, 5 e 1, a Vayne). Sem nenhum, mostra
a quem falta só uma parte. "Só este nó" ficou recolhido. `guideTree.branchAt`, `conditionHelp.js` (`asked`, `funnel`,
`almost`, `common`), `ConditionHelp.jsx › WayHelp`.

✅ **O que o app assume de cada campeão** (23/12, pedido do usuário). A página do campeão tem "Como o app classifica": classe,
tipo, dano, o que tem, perfil de ameaça, propósito, tempo de poder e rotas. Um toque diz o que é e o porquê.
- No site dá para denunciar uma classificação errada ou uma que falta (`alvo: classificacao` na caixa de entrada).
- Em Recebidos a denúncia aparece em palavras, com "Aceitar e corrigir o campeão".
- No app local a correção também é direto na página, com volta; o que foi tirado fica riscado.
- A correção é uma camada por cima do que foi lido (`arena/guide/ClassificationService`, `aprendizado ›
  classificacao_correcoes`): vale nas guias, na página, no draft e, pela exportação, no site. As lutas, as IAs e os trilhos
  continuam com a classe oficial: uma palavra trocada nunca manda uma IA treinar de novo.
- Perfil de ameaça e tempo de poder são medidos, e propósito e rotas vêm de outras regras: dá para denunciar, não corrigir ali.

✅ **O patch no site** (24/12, pedido do usuário). Mais › Patches abre com o patch em palavras: cada campeão e item que mudou,
o antes e o depois, e o que a simulação mediu (dano das habilidades, dano e resistência da build, lutas na rota com a
margem do acaso). O veredito só diz "mais forte" ou "mais fraco" quando passa da margem, e "medido em parte" quando a
simulação não tem alguma das mudanças. Cada item mostra em quais builds do site ele está, e a página do campeão avisa quando o
patch novo mexeu nele ou na build dele. No app local, a ferramenta de medir fica recolhida embaixo. Semente
`notas_patches.yml`, `arena/impact/PatchNotes`, `pages/Patches.jsx`.

### O que falta

- **O nome** "Forja" vale na tela; o repositório e os documentos antigos continuam com o nome de antes.
- **As versões públicas antigas** (servidor da Rodada 11 e site da 11.b) continuam no código, sem uso.
