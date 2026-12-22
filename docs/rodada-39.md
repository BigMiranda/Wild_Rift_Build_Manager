# Rodada 39 — a guia explica, compra com hora marcada e troca builds com o app

Pedido do usuário (22/12/2026), para a tela de guias do app e a do site (as duas são a mesma, `pages/Guides.jsx`).

| Pedido | Estado |
|---|---|
| Penetração, redução de resistência e tipo de dano em "Tem" | ✅ parte 1 |
| As imagens de todas as runas na árvore | ✅ parte 2 |
| "Abrir esta build" ao lado de "Ler numa partida" | ✅ parte 3 |
| Momentos de compra e ramo com a build aberta | ✅ parte 3 |
| Explicações com exemplos de campeões | ✅ parte 4 |
| Condição do tempo de poder do campeão | proposta, à espera do usuário (parte 5) |
| Enviar guias e denúncias do site para revisão no app | proposta, à espera do usuário (parte 6) |

## Parte 1 — penetração, redução e tipo de dano

- Em "Tem" há dois blocos novos: **Penetração e redução** (penetração em %, penetração fixa, redução de resistência em %,
  redução fixa) e **Tipo de dano** (AD, AP, verdadeiro). Com mais de um marcado, basta o campeão ter um deles.
- De onde sai cada um: a seção `atributos` de `contra_mecanicas_7_3f.yml`. O texto das habilidades, os status e os
  efeitos dos itens da build comum e a parte de cada tipo no dano do kit (a partir de um terço). Nenhuma regra cita um
  campeão ou um item pelo nome.
- O motivo fica guardado (`CounterMechanics.Evidence`): a habilidade com o texto, o item ou a parte do dano. É o que a
  explicação da parte 4 mostra.
- As condições `inimigos_mecanica`, `adversario_mecanica` e `aliados_mecanica` leem mecânicas e atributos juntos. O
  espelho do navegador é `guideShape.js` (fixture `guia-respostas.json`).
- A frase "recupera o custo de Mana" contava como cura no texto que explica o motivo. Agora só vale "recupera" ou
  "restaura" seguido de Vida.

## Parte 2 — a página de runas inteira

O passo de runas da árvore mostra a runa principal, as três da árvore primária e a secundária, sem abrir nada. O
cartão "Antes da partida" e o rodapé do caminho aceso mostram a página inteira e os feitiços.

## Parte 3 — momentos, vendas e a build aberta

- **Momento de compra** (`decision: 'momento'`): minuto exato, ou um tempo depois da compra anterior, como no montador de
  build. **Vender um item** (`'venda'`): um dos que o caminho já comprou.
- **Usar a build aberta aqui** (no "+") põe os passos dela que faltam. **Ramo com a build aberta** (no topo) faz da build
  um caminho inteiro: escolhe-se a condição, e o que a guia já tinha fica em "Nos outros casos".
- A build entra **como está na tela, mesmo sem salvar**: runas, feitiços, compras, momentos, vendas, ritmo de ouro e XP,
  ordem das habilidades e efeitos ligados (o passo `'ajustes'`). É uma cópia: editar a build depois não muda a guia.
- **Abrir esta build**: o caminho aceso vira a build aberta do app, ainda sem salvar. Com mudanças não salvas na build
  atual, o app pergunta antes.
- No servidor, a leitura de uma guia como build respeita momentos, vendas e ajustes. **A partida simulada ainda não
  espera pelos momentos**: ela compra quando o ouro dá, como antes.

## Parte 4 — explicações com exemplos

- Cada caminho da árvore tem um "i", e cada bloco do menu de condição tem "o que é?". A gaveta traz um texto curto, a
  lista dos campeões que se encaixam, o motivo de cada um, e a build comum com runas e feitiços. Ao ler uma partida, os
  campeões dela vêm primeiro.
- `GET /api/guides/exemplos` (`ChampionExamples`): build da progressão natural; página e feitiços mais usados por aquele
  campeão nas partidas reais confirmadas (só a contagem). Quem não tem nenhuma usa os de campeões da mesma subclasse, e a
  tela diz isso.
- O site lê o mesmo arquivo, exportado por `tools/caixa_api.py`.
- **Mais rápido no caminho:** os perfis de ameaça liam, para cada campeão, os resultados da Descoberta de todos os
  outros. Agora leem só os dele (`DiscoveryRepository.doneOf`). O cálculo que roda depois de ligar o app passava de cinco
  minutos numa cópia do banco e caiu para menos de um.

## Parte 5 — proposta: o tempo de poder

### As opções

| Opção | O que diz | Exemplo de plano na guia |
|---|---|---|
| Domina cedo, cai depois | forte na rota, perde força relativa com o tempo | itens de pressão, terminar antes do fim de jogo |
| Forte o tempo todo | nunca fica muito atrás | a build padrão |
| Forte no meio | melhor com 2 ou 3 itens | lutar pelos objetivos do meio |
| Fraco cedo, forte no fim | precisa de itens e níveis | defesa cedo, segurar a partida empatada |

Para "forte no meio" e "forte no fim", a tela também diz **quando**: o item e o nível em que o campeão passa a ganhar
mais da metade das lutas (por exemplo, "4º item e nível 13").

A condição valeria para **o meu campeão**, **o adversário de rota**, **o meu time** e **o time inimigo**. E uma opção
direta junto: **"se a partida demorar, quem ganha com isso: nós ou eles?"**, que é a pergunta que muda a compra.

### De onde sairia

Do que se mede, não de opinião: o campeão contra os mesmos oponentes fixos, em vários minutos, com a build natural de
cada minuto. O formato da curva dá a opção.

O que já existe no banco e o que falta (cópia de 22/12):

- **Duelos de rota nos minutos 4,5 e 8**, de 135 campeões. Mostram quem cresce dentro da rota: Darius vai de 52% para 85%
  de vitórias, Ornn de 28% para 52%; Jayce cai de 63% para 38%, Sett de 65% para 42%.
- **Partidas simuladas por duração** (6.524). Separam bem alguns: Galio vence 38% das curtas e 63% das longas, Veigar 33%
  e 55%, Cho'Gath 47% e 58%; Yasuo cai de 94% para 77%, Draven de 67% para 52%. Mas só 39 campeões têm partidas
  bastantes, e as simulações quase não passam de 23 minutos.
- **Falta** medir o meio e o fim de jogo (minutos 13 e 18, e um tardio). A campanha dos perfis de ameaça já tem essas
  fases escritas, mas nunca rodou com elas.

Cuidado: duelo de rota não mede bem quem joga em equipe (Jinx e Vayne perdem quase todos os duelos medidos). Por isso o
meio e o fim precisam ser lutas em equipe.

## Parte 6 — proposta: receber guias e denúncias do site

O site é só arquivos no GitHub Pages: ele não manda e-mail sozinho. Precisa de alguém do outro lado que receba.

| Caminho | Visitante precisa de conta? | O que o usuário faz | Problema |
|---|---|---|---|
| **A. Script do Google** (recomendado) | não | cria a conta de e-mail e cola um script pronto nela | limites diários do Google |
| B. Issues do GitHub | sim, do GitHub | nada | quase nenhum jogador tem conta |
| C. Serviço de formulário + leitura do e-mail | não | cria conta no serviço e uma senha de aplicativo | a senha do e-mail fica no PC |

**Como seria o A:**

1. No site, dois botões: "Enviar esta guia para revisão" e "Denunciar" (build troll, erro na ficha). O visitante vê o que
   vai sair: a guia ou o ponto denunciado, um comentário e, se quiser, um apelido. Mais nada.
2. O script guarda cada envio numa planilha da conta nova e avisa por e-mail.
3. No app, a aba **Admin › Recebidos** lê a planilha, abre a guia proposta na própria tela de guias e oferece aprovar ou
   recusar. Aprovar cria uma guia pública local; ela só vai ao site na publicação seguinte.
4. Proteções: tamanho máximo, limite de envios, conferência do formato e nenhum envio publicado sem aprovação.

O usuário cria a conta e autoriza o script. A chave de leitura fica só no PC dele, fora do repositório.

## Testes

- Java: `ChampionExamplesTest`, `GuideAnswersParityTest` (condições com atributos).
- Navegador: `test/guideBuild.test.mjs` (a build vai para a guia e volta igual; ramo com a build aberta; motivos).
