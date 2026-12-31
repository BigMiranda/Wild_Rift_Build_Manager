# Rodada 39 — a guia explica, compra com hora marcada e troca builds com o app

Pedido do usuário (22/12/2026), para a tela de guias do app e a do site (as duas são a mesma, `pages/Guides.jsx`).

| Pedido | Estado |
|---|---|
| Penetração, redução de resistência e tipo de dano em "Tem" | ✅ parte 1 |
| As imagens de todas as runas na árvore | ✅ parte 2 |
| "Abrir esta build" ao lado de "Ler numa partida" | ✅ parte 3 |
| Momentos de compra e ramo com a build aberta | ✅ parte 3 |
| Explicações com exemplos de campeões | ✅ parte 4 |
| Condição do tempo de poder do campeão | ✅ parte 5 |
| Enviar guias e denúncias do site para revisão no app | ✅ parte 6 |
| Corrigir as lutas presas no nível 5 | ✅ parte 7 |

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

## Parte 5 — o tempo de poder

### Na guia

| Opção | O que diz |
|---|---|
| Domina cedo, cai depois | forte no começo, perde força diante dos colegas de rota |
| Forte o tempo todo | muda pouco e está na média da rota ou acima |
| Forte no meio | melhor com 2 ou 3 itens |
| Fraco cedo, forte no fim | ganha força diante dos colegas de rota |

Além da opção: **pico** (nível e itens), **precisa de vantagem** e **cresce com acúmulos**. Quem muda pouco e fica abaixo
da média não recebe opção: a tela diz "Sem momento claro".

- Condições: `adversario_poder`, `inimigos_poder`, `aliados_poder`, `meu_poder`; `se_demorar` (nós, eles ou tanto faz: a
  média da mudança dos dois times, com 3 ou mais campeões medidos de cada lado); `meu_pico` (nível **e** itens terminados;
  começa no pico medido e pode ser mudado). O espelho do navegador é `guideShape.js`.
- A explicação de cada condição mostra os campeões que se encaixam, o pico e se a medida é firme, razoável ou fraca.

### Como foi medido

`PowerCurveService` e `PowerCurveReportTest` (sob demanda, `-Dpower.report=<cópia do banco> -Dpower.out=<arquivo>`): 23.040
lutas, 160 por campeão, sempre com o mesmo ouro e XP dos dois lados.

- **Cedo:** duelos de rota nos minutos 4,5 e 8, e a luta em equipe do minuto 5. **Meio:** equipe em 9 e 13. **Fim:** equipe
  em 17 e 21. O campeão toma o lugar da rota dele num time fixo.
- **Vantagem:** a luta do minuto 13 com 3 minutos de ouro e XP a mais e a menos.
- A leitura (`PowerCurveModel`, cortes em `poder_7_3h.yml`) compara cada campeão com os colegas de rota nas mesmas lutas.
  Os cortes são estimativas nossas (EST). O resultado fica em `poder_medido_7_3h.yml`, gerado por `-Dpower.write=<arquivo>`.
- Os acúmulos por minuto de Veigar, Senna, Swain, Thresh e Kindred são EST.

### O quanto confiar

- **A medida se repete:** dividindo as lutas ao meio, as duas metades concordam (correlação 0,84; estimada em 0,92 com
  todas). Nenhum campeão troca de "cai" para "cresce" entre as metades.
- **Com o jogo real a concordância é fraca.** A referência foi o LoL de PC (lolstats.gg, 26.24: vitórias em partidas curtas
  e longas), que não é o Wild Rift. Contando todos os campeões listados lá, a direção bate em 20 de 41: igual
  ao acaso. Só na mesma rota, 12 de 19 (AUC 0,58), mas esse recorte foi escolhido depois de ver o primeiro número. Erros
  claros: Gragas e Hecarim aparecem crescendo, e no PC caem; Yuumi e Maokai, o contrário.
- Por isso a opção é "o que a simulação mede", não um fato do jogo. A explicação da condição
  avisa: "use como pista, não como certeza".
- **Ficha incompleta.** Kayle aparecia dominando cedo porque a ficha não joga o que a passiva dela ganha por nível. Os casos
  de `lacunas_que_mudam` (Kayle, Tristana, Senna, Kha'Zix) só recebem opção se já crescem sem essa parte; hoje, só Senna.
  Aurelion Sol e Smolder crescem mesmo sem os acúmulos contarem. A ressalva aparece escrita. Ficha de qualidade D fica
  sempre como medida fraca.
- **Resultado:** 144 campeões; 28 dominam cedo, 33 fortes o tempo todo, 9 fortes no meio, 37 fortes no fim e 37 sem momento
  claro.

### Achado: lutas no nível 5

`LeagueService.base` monta uma build sem compras para quem não tem build salva. A linha do tempo dela acabava no minuto 3, e a
luta usava **nível 5 em qualquer minuto**. Corrigido na parte 7.

## Parte 6 — receber guias e denúncias do site

O site é só arquivos no GitHub Pages: ele não manda e-mail sozinho. O usuário escolheu um **script do Google**, na conta
dele, que guarda cada envio numa planilha e avisa por e-mail. As outras opções (issues do GitHub, serviço de formulário)
ficaram de fora: a primeira pede conta do GitHub ao visitante, a segunda deixa a senha do e-mail no PC.

**No site** (`frontend/src/inbox.js`, `components/SendInbox.jsx`):

- No menu da guia, **Recomendar esta guia** e **Denunciar esta guia**. Em Fichas, **Relatar falha** vai para a mesma caixa,
  com as marcações do visitante (antes abria uma issue no GitHub).
- A gaveta diz o que vai sair e mostra o conteúdo inteiro. Nada sai antes do clique em "Enviar".
- A guia vai sem número interno, data ou nota. Uma build chamada por ela só existe no navegador do visitante: os itens
  dela entram como passos.

**No app** (Admin › **Recebidos**, `inbox/InboxService`, `/api/recebidos`, só local):

- Lista os envios, abre a guia desenhada e oferece aprovar, recusar ou voltar para novos.
- **Aprovar uma guia salva uma cópia privada** nas guias do app. Publicar continua sendo uma escolha à parte.
- O que chega é de desconhecidos. `ReceivedGuide` aceita só os campos de uma guia, com limites de tamanho e itens e campeão
  do catálogo; notas, medidas, "pública" e autoria são descartadas; uma chamada a build do banco é recusada. Na tela, tudo
  aparece como texto.
- **A chave de leitura** fica em `backend/data/chave-recebidos.txt`, fora do Git. O usuário cola a chave ali. Ela só vai no
  corpo do pedido ao script: nunca à tela, a um erro, ao export ou ao site.

O endereço do script é público e está em `application.properties` e em `inbox.js`: por ele só se envia. O código do script
está na conta do Google do usuário; ainda não há cópia dele aqui.

**31/12/2026, a caixa bloqueada.** O Google passou a recusar o endereço do script (403, "viola nossos Termos de Serviço"),
então nenhum envio chega. Só o dono da conta resolve: pedir a revisão no Google. Enquanto isso, a gaveta do site oferece
**Baixar como arquivo** quando o envio falha.

**Guia em arquivo no app.** Guias › **Importar guia (.json)** abre um arquivo exportado pelo site ou pelo app, de qualquer
campeão, e o menu da guia ganhou **Exportar**. O arquivo passa pela mesma checagem dos envios (`ReceivedGuide`, `POST
/api/recebidos/arquivo`) e vira uma guia privada: notas, medidas e hipóteses do arquivo ficam de fora. Builds chamadas
vão no arquivo como itens.

## Parte 7 — o nível da luta

**O erro.** A linha do tempo de uma build acaba 3 minutos depois da última compra. Uma luta mais tarde usava o último nível
dela. Quem não tem build salva (cerca de 135 campeões) lutava sempre no nível 5. Uma build salva também parava: 10 minutos
depois da última compra, nível 8 em vez de 12.

**A correção** fica no núcleo (`FighterForge.resolve`): se a luta é depois do fim da linha do tempo, ela é refeita até aquele
minuto. As lutas gravadas de referência não mudaram. `LateFightLevelTest` falhava antes.

**O que mudou na calibração** (101 partidas do conjunto de ajuste, 2 sementes, a mesma cópia do banco; intervalo de 95% por
sorteio de partidas):

| Medida | Antes | Depois | Mudança |
|---|---|---|---|
| Dano sofrido, erro médio | 5,7 | 5,3 | −0,42 [−0,69; −0,14] |
| Cura, erro médio | 14,3 | 13,2 | −1,14 [−1,57; −0,73] |
| Cura, ordem (Spearman) | 0,314 | 0,363 | +0,049 [+0,018; +0,079] |
| Dano causado, erro médio | 9,3 | 9,1 | −0,18 [−0,51; +0,16] |
| **Dano causado, ordem** | 0,470 | 0,431 | **−0,039 [−0,065; −0,012]** |
| **Acerto do vencedor** | 77% | 68% | 4 ganhas, 13 perdidas (p = 0,049) |

Duas medidas **pioraram**. A correção fica porque o nível 5 aos 20 minutos é falso, não porque a calibração melhorou. A
causa está em "Investigação da piora", abaixo.

**As IAs em uso** foram aceitas com lutas no nível errado. As 7 de classe, medidas de novo no banco fixo (êxito menos o das
regras táticas, em pontos):

| Classe | Antes | Depois |
|---|---|---|
| Assassino | +5,6 | +3,6 |
| Atirador | +11,3 | +3,0 |
| Controlador | +2,8 | +8,9 |
| Especialista | +2,4 | +8,1 |
| Lutador | +8,7 | +5,2 |
| Mago | −1,6 | +4,8 |
| Tanque | +9,9 | +7,5 |

Todas ganham das regras táticas no nível certo, até a de Mago, que antes perdia. As dos campeões ficam para o passo "remedir".

**O que envelheceu e quem refaz.** `seed/regras_luta.yml` (o mesmo número de `LeagueModel.FIGHT_RULES`, conferido por teste)
entra na impressão dos dados que a rotina diária lê. Quando o app subir com este código, ela refaz sozinha: perfis de ameaça,
respostas, tabelas do draft, calibração, troncos e impacto dos itens.

- **Remedir** (`LeagueRevalidation`, `/api/ai-campaign/remedir`) é um passo novo, antes de "ias": mede de novo as IAs em uso
  e guarda a medida nova. O cérebro automático lê a mais recente, então uma IA que cair abaixo das regras táticas sai de uso.
  **Nada é treinado de novo por causa disto.**
- Não são refeitos: descobertas, atlas e aplicações antigas. São registros de quando rodaram.

### Investigação da piora (22/12/2026)

Só no conjunto de ajuste: 101 partidas, 2 sementes, intervalos de 95% por sorteio de partidas.

**Dano causado: o desvio próprio de cada campeão.** Descontado o desvio médio de cada campeão (sem usar a própria partida),
a ordem dá 0,535 antes e 0,538 depois: diferença de +0,003 [−0,022; +0,035]. Toda a piora está nesse desvio, que junta os
números da ficha e o jeito como o campeão joga a luta. No nível 5 as habilidades pesavam menos e o escondiam: a ordem só
com o dano das habilidades caiu de 0,332 para 0,267, e só com o dos ataques foi de 0,281 para 0,294.

**O que não é a causa:**

- **O ritmo de EXP.** Com 600 ou 500 por minuto em vez de 700, a ordem dá 0,435 (0,431 com 700). Num replay de 24/11/2026 a
  média dos níveis na tela foi 7,6 / 8,7 / 10,6 / 12,4 aos 5:41 / 7:21 / 10:36 / 14:20; a 700 por minuto o simulador dá
  7 / 9 / 11 / 13. É uma partida só, e não diz nada depois dos 14 minutos.
- **A EXP de cada jogador.** Ela ajuda: com todos iguais, a ordem cai para 0,395 e o vencedor para 61%.

**Vencedor: em aberto.** 17 palpites mudaram (4 a favor, 13 contra; p = 0,049), em lutas mais parelhas (vantagem mediana 0,7,
contra 1,4 a 1,6 nas outras). Antes o palpite seguia o time com mais ouro em 65% delas, agora em 35%, e o ouro sozinho acerta
85% das partidas. É compatível com a causa acima, mas não está provado.

**Os maiores desvios** (parte do dano do time, depois da correção; 32 dos 87 campeões com 5 ou mais jogos passam de 3 erros
padrão):

| Campeão | Jogos | Real | Simulado |
|---|---|---|---|
| K'Sante | 31 | 22,7% | 5,4% |
| Ekko | 8 | 21,5% | 2,4% |
| Gwen | 7 | 24,5% | 4,6% |
| Pantheon | 6 | 13,3% | 1,7% |
| Poppy | 12 | 23,1% | 8,7% |
| Ornn | 46 | 22,6% | 15,6% |
| Twitch | 7 | 22,9% | 45,2% |
| Jinx | 12 | 24,8% | 40,6% |
| Miss Fortune | 9 | 21,0% | 38,6% |

- **Entram e morrem sem agir.** Pantheon causa menos de 150 de dano em 72% das lutas, Ekko em 60%, Nautilus em 57%. Já era
  assim antes da correção. Por classe, caiu de 16% para 13% nos Tanques e de 14% para 8% nos Assassinos.
- **Atiradores causam dano demais**, quase todo de ataques básicos.
- **Quanto há a ganhar:** descontar o desvio de cada campeão leva a ordem de 0,431 a 0,538 (+0,107 [+0,073; +0,139]) e o erro
  de 9,1 a 7,0. É um teto para orientar o trabalho, não uma correção a aplicar: esconderia o defeito.

**Outro erro, corrigido:** "abrir no planejador" dividia a "EXP total" da tela pelos minutos, mas ela está em outra escala
(mediana de 169 mil), e a build chegava ao nível 15 antes dos 2 minutos. Agora usa 700 por minuto vezes a parte do jogador na
média da partida, como a calibração (`RealMatchOpenTest`).

## Parte 8 — a luta em equipe (23/12/2026)

**Por que morriam sem agir.** Eram duas causas:

1. **O cérebro era o da rota.** Sem IA de luta em equipe (a prova da Rodada 30 não passou), o Automático usava a IA de rota,
   treinada e medida em lutas de até 2 contra 2. Num 5 contra 5 algumas param de conjurar: a de Tanque não usou nenhuma
   habilidade em 48 de 72 lutas, a do Ekko em 7 de 8. Um K'Sante viveu 34,8 s assim.
2. **Entravam sozinhos.** A regra tática anda direto ao inimigo mais perto. O Pantheon corria na frente e morria em 1,2 s.

**A correção:**

- **Luta em equipe sem IA de equipe é da Tática** (`AutoBrain`). Só joga a IA de rota que já venceu aquele cenário ou um
  parecido. Em lutas de até 2 contra 2 nada muda, e as IAs continuam valendo nelas.
- **Quem é frágil e de perto espera a linha de frente** (`Arena.holdsEntry`, `entrada_em_equipe` em `kits_7_3h.yml`, `EST`).
  Vale com 3 ou mais de cada lado, para quem não está entre os 2 mais resistentes do time. Entra 1,5 s depois de um aliado
  apanhar, já se o alvo está abaixo de 40% da Vida, ou depois de 5 s. Um plano de jogo escolhido manda mais que a espera.

**A medida** (101 partidas do conjunto de ajuste, 2 sementes; o conjunto de teste não foi usado; 95% por sorteio de partidas):

| Medida | Antes | Depois | Mudança |
|---|---|---|---|
| Dano causado, erro médio | 9,1 | 8,1 | −1,04 [−1,51; −0,54] |
| Dano causado, ordem | 0,431 | 0,448 | +0,017 [−0,040; +0,068] |
| Dano sofrido, erro médio | 5,3 | 4,9 | −0,44 [−0,86; −0,05] |
| Dano sofrido, ordem | 0,561 | 0,609 | +0,048 [+0,009; +0,089] |
| Cura, erro médio | 13,2 | 11,3 | −1,94 [−2,49; −1,35] |
| Cura, ordem | 0,362 | 0,476 | +0,113 [+0,070; +0,147] |
| Acerto do vencedor | 68% | 74% | 15 ganhas, 9 perdidas (p = 0,31: pode ser sorte) |

Os três erros caem também em cada metade das partidas, separadas. Cada parte faz falta: só com a Tática, a ordem do dano
caía (0,433 para 0,387, com 1 semente), e a espera a devolve (+0,045 [+0,014; +0,071]). Só com a espera, quase nada mudava.

**Lutas com menos de 150 de dano:** Ekko 60% → 4%, Nautilus 57% → 5%, Galio 25% → 0%, K'Sante 14% → 2%, Pantheon 72% → 28%.
Tanques 13% → 3%, Assassinos 8% → 3%, Lutadores 2% → 5%. A luta mediana foi de 15 para 25 s.

**Testado e descartado:** começar mais longe (1.100 ou 1.500 em vez de 700) aumenta o erro do dano.

**O que falta:** K'Sante (9,6% do dano do time, 22,7% no real) e Gwen (10,6%, 24,5%) ainda causam pouco. Os Atiradores ainda
causam demais (Twitch 41,6%, 22,9% no real). São os números das fichas ou o alvo que cada um escolhe.

**O que envelheceu:** `FIGHT_RULES` e `regras_luta.yml` foram a 3, e a rotina refaz sozinha o mesmo da Parte 7 (em 23/12 ela
mediu de novo as 151 IAs: 4 das 215 medidas ficaram abaixo das regras táticas).

**O tempo de poder, medido de novo** (23/12, as mesmas 23.040 lutas com as regras novas; a rotina não o refaz). Agora são 24
que dominam cedo, 41 fortes o tempo todo, 7 fortes no meio, 29 fortes no fim e 43 sem momento claro. 80 dos 144 ficam com a
mesma leitura e nenhum passa de "cedo" para "fim" ou o contrário. As duas medidas concordam em 0,71.

- **Repete-se um pouco menos:** as metades concordam em 0,73 (0,86 na medida antiga, pela mesma conta). As lutas em equipe são
  mais longas e disputadas.
- **Menos leituras firmes:** 21 (antes 42). Das 42 antigas, 26 mantêm a forma. O Smolder perde a dele: sem os acúmulos, já
  não cresce o bastante na medição.
- **Continua sem prever o jogo real:** a direção bate em 21 de 41 (antes 20), igual ao acaso. O aviso "use como pista, não
  como certeza" continua valendo. Os números da Parte 5 são os da medida antiga.

## Testes

- Java: `ChampionExamplesTest`, `GuideAnswersParityTest` (condições com atributos).
- Navegador: `test/guideBuild.test.mjs` (a build vai para a guia e volta igual; ramo com a build aberta; motivos).
- Java: `InboxServiceTest` (a guia de um desconhecido, a aprovação, a chave que não sai). Navegador: `test/inbox.test.mjs`.
- Java: `PowerCurveModelTest`, `GuidePowerTest`. Navegador: `test/guidePower.test.mjs`; as condições novas entram na fixture
  `guia-respostas.json`.
- Java: `LateFightLevelTest`, `LeagueRevalidationTest`, `ArenaTeamEntryTest`, `AutoBrainTest` (luta em equipe sem IA).
