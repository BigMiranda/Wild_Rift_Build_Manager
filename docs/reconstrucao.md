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

### O que falta

- **Os perfis de ameaça** guardados são de uma regra de luta antiga (a parte 7 da Rodada 39 mudou o nível nas lutas). A
  rotina diária os refaz; exportar o site antes disso sai sem eles.
- **O nome** "Forja" vale na tela; o repositório e os documentos antigos continuam com o nome de antes.
- **As versões públicas antigas** (servidor da Rodada 11 e site da 11.b) continuam no código, sem uso.
