# Forja · Wild Rift Build Manager

> **Que build faço com este campeão, e quando ela muda?** Desde a reconstrução (`docs/reconstrucao.md`) o app tem cinco
> lugares: **Campeões**, **Build**, **Arena**, **Partidas** e **Laboratório**. As seções abaixo descrevem as regras de cada
> ferramenta; as que falam de "aba" antiga (Efetividade, Ranking, Partida, Calculadora) ficam em Build › Números ou no
> Laboratório, e os endereços antigos continuam abrindo.

Ferramenta pessoal, 100% local, para planejar e comparar a **ordem de compra de itens do Ornn** (tank/suporte) no
League of Legends: Wild Rift. Ela **não interage com o jogo** (sem ADB, leitura de tela ou automação; as duas exceções só
rodam quando o usuário liga: o coletor do histórico, `tools/coletor/`, veja o seu LEIA-ME, e o leitor do Ao vivo,
`tools/aovivo/`, `docs/ao-vivo-celular.md`): é uma
calculadora que mostra **em que minuto e nível** cada compra acontece e quais os **status efetivos** naquele ponto,
calculando passivas percentuais **de forma dinâmica**, no contexto real da build.

## Como rodar

Pré-requisitos: **Java 11+** e **Node 18+** (o frontend usa Vite 5; com nvm: `nvm use 24`). Não precisa de Maven
instalado — o projeto usa o Maven Wrapper.

Backend (API REST em http://localhost:8080; cria `backend/data/ornn-planner.db` e popula o banco na primeira execução):

```bash
cd backend && ./mvnw spring-boot:run
```

Frontend em modo de desenvolvimento (http://localhost:5173, faz proxy de `/api` para o backend):

```bash
cd frontend && npm install && npm run dev
```

Opcional — servir tudo pelo backend: `npm run build` no `frontend/` gera o SPA em
`backend/src/main/resources/static/`; depois disso basta o `./mvnw spring-boot:run` e abrir http://localhost:8080.

Opcional, no Windows: a rotina diária. Com o computador ligado entre as 6h e as 20h, ela sobe o backend e deixa o app
treinando IAs, medindo lutas e simulando partidas; às 20h para tudo. O que roda e como pausar está em
`docs/rodada-29.md`, "a rotina diária":

```powershell
powershell -ExecutionPolicy Bypass -File tools\agendar_rotina_diaria.ps1
```

Testes do motor de cálculo e da consistência do catálogo:

```bash
cd backend && ./mvnw test
```

## Stack e decisões

| Camada | Escolha | Por quê |
|---|---|---|
| Backend | Java 11 + **Spring Boot 2.7** (web + jdbc) | A máquina tem JDK 11; Spring Boot 3 exige Java 17. Migrar para 3.x é trocar a versão do parent quando houver JDK 17+. |
| Persistência | **SQLite** (`org.xerial:sqlite-jdbc`) + **`JdbcTemplate` puro**, sem JPA/Hibernate | Hibernate não tem dialect oficial de SQLite (só o community dialect). O modelo é pequeno e as consultas são simples, então SQL direto evita toda essa aresta. `SchemaManager` aplica migrações (versão em `PRAGMA user_version`) e depois o `schema.sql` idempotente; pool Hikari com 1 conexão (SQLite tem um único escritor; uso monousuário). |
| Frontend | React 18 + Vite 5 + Recharts | SPA simples, sem roteador. Gráfico com paleta categórica validada para daltonismo, cor fixa por build. |

## Estrutura

```
backend/
  src/main/java/com/ornnplanner/
    engine/      motor de cálculo puro (sem Spring): TimelineEngine, GoldPricing, Model, Stats
    seed/        SchemaManager (migrações), CatalogImporter (YAML -> SQLite), ReferenceSeeder (Ornn, Forja Viva, XP)
    repo/        acesso a dados com JdbcTemplate
    service/     PlannerService (monta dados de referência e roda o cálculo)
    api/         PlannerController (/api/...), AdminController (/api/admin/...), ItemImageController (ícones)
  src/main/resources/
    schema.sql, application.properties
    seed/        loja_7_3.yml (catálogo da loja), precos_status.yml, icones/ (1 PNG por item + manifest.json)
  src/test/...   testes do motor, do catálogo e da réplica da eficiência estática
    resources/referencia/   YAMLs do changchiyou usados só para testar a metodologia + LICENSE
frontend/src/
  pages/         Planner (pastas, editor, loja, linha do tempo, comparação), Admin, About
  components/    Shop (loja), BuildBar, FolderTree, TimelineTable, StatChart, ItemIcon
tools/           capturas_receitas.py, capturas_icones.py (extração a partir dos prints da loja)
capturas/        prints da loja (fora do git, só o LEIA-ME é versionado)
```

## Catálogo de itens (transcrito da loja do jogo)

A fonte dos itens é a própria loja do Wild Rift, em português: [`seed/loja_7_3.yml`](backend/src/main/resources/seed/loja_7_3.yml)
traz os **171 itens** do patch 7.3 (todas as abas), com custo, abas e seção da loja, se é ativável, o selo do patch
(novo / reformulado / alterado), o resumo, os status, o texto das passivas, a receita, e a forma evoluída dos itens que
se transformam sozinhos (Fimbulwinter, Muramana, Abraço de Seraph, Diadema de Canções, Foice da Névoa Negra, Bastião
da Montanha). O cabeçalho do arquivo documenta cada campo.

Como ele foi montado (e como repetir num patch novo):

1. **Prints** da loja em `capturas/<patch>/` (instruções em [`capturas/LEIA-ME.md`](capturas/LEIA-ME.md)): uma lista
   “Resumos” por aba e, por item, a descrição + a árvore de construção.
2. **Transcrição** dos textos pela IA (nome, custo, status, passivas, receita lida da árvore).
3. **Conferência automática das receitas** com `tools/capturas_receitas.py`: ele reconhece os ícones de cada árvore
   e da lista “Fabrica” por comparação de imagem. No 7.3, as receitas transcritas e as listas “Fabrica” de todos os
   itens bateram entre si.
4. **Ícones** recortados dos mesmos prints com `tools/capturas_icones.py` → `seed/icones/`.
5. O teste `LojaCatalogTest` confere que todo componente existe, que os componentes custam menos que o item e que
   todo status tem preço definido.

Os scripts precisam de `opencv-python-headless`, `numpy` e `pyyaml` (de preferência num ambiente virtual):

```bash
python tools/capturas_receitas.py capturas/7.3
```
```bash
python tools/capturas_icones.py loja_7_3.yml capturas/7.3
```

### Passivas modeladas

O texto das passivas é guardado como na loja. Só as que **mudam status** ganham uma modelagem numérica (campo
`efeitos` do YAML), que é o que o cálculo usa — 17 itens no 7.3, por exemplo:

| Item | Efeito modelado |
|---|---|
| Duplaguarda de Amaranto | +30% da Armadura e da RM **adicionais** (condicional: 5 acúmulos em combate) |
| Manto da Aurora | +20% da Armadura e da RM **totais** (condicional) |
| Manto da Meia-noite | +200–300 de Vida conforme o nível (condicional: vida baixa) |
| Armadura Sangrenta do Suserano | Dano de Ataque = 2,5% da Vida **adicional** |
| Sinal de Sterak | +50% do Dano de Ataque **base** |
| Aproximação Invernal / Fimbulwinter | Vida = 15% do Mana máximo |

Escopos: `total` (base + bônus), `bonus` (o que a loja chama de “adicional”) e `base`. Efeitos **condicionais**
(acúmulos, combate, vida baixa, carga de mana) são ligados ou desligados **em cada compra** da build (botão “cond.” na
sequência de compras), e itens que evoluem podem ser contados já evoluídos (botão “evoluído”). Status adaptativos
(Grevas Vorazes, Passos Imortais, Foice Espectral) foram modelados como Dano de Ataque, que é o que o Ornn recebe.

### Status efetivos (escudos, curas, aceleração da ultimate, estase)

Passivas e ativos que não mudam status da ficha, mas valem numa luta, entram como **status efetivos** de
[`seed/efeitos_itens_7_3.yml`](backend/src/main/resources/seed/efeitos_itens_7_3.yml) (74 efeitos em 67 itens), de
efeitos novos das runas e das passivas de campeões. Eles nunca mudam a Vida máxima nem a Aceleração mostradas e têm
preço próprio em `precos_status.yml` (`alias` × `factor`, editável no Admin):

| Status | O que conta | Preço por ponto |
|---|---|---|
| Escudo / Cura | vida extra temporária numa luta (um acionamento, ou "acionamentos por luta" na opção) | o da Vida |
| Escudo / Cura em Aliados | o mesmo dado a aliados (opção "aliados") | o da Vida |
| Aceleração da Ultimate | soma-se à AH só na ultimate (medido: Ornn nível 15, ult de 70s; 10 AH + 10 da Zeke = 58,3s, igual a 20 AH) | 1/4 da AH (1 de 4 habilidades) |
| Aceleração de Habilidade Básica | Lança de Shojin, Mandato Imperial, Ímpeto Gradual | 3/4 da AH |
| % Redução de Recarga das Básicas / da Ultimate / da Habilidade N | cortes da recarga restante, em média: Ímpeto Gradual (20%), Transcendência (8% no nível 9), Navori (14% por ataque), Arcanista do Axioma (7% da ult no abate), Investida do Ornn no pilar (25% na 3), Bumerangue apanhado do Gnar (40% na 1), Desintegrar com abate da Annie (50% na 1) | 1% ≈ 1,25 de AH, pela parte das habilidades (3/4, 1/4, 1/4) |
| % Redução de Dano (todo dano / Físico / Mágico / de Ataques / Crítico) | dano sofrido a menos depois da Armadura e da RM: Botas Galvanizadas de Aço e Mobilização Blindada (10% dos ataques), Presságio de Randuin (30% dos críticos) e habilidades condicionais (Alistar, Garen, Braum, Galio, Gragas, Irelia, Master Yi, Warwick, Nilah, Ambessa, Jarvan IV, K'Sante) | todo dano = a Armadura; um tipo = metade; ataques = a Armadura; críticos = 0,4 da Armadura |
| Estase | segundos invulnerável em que as recargas correm (Zhonya, Armaguarda, Anjo Guardião) | 5× a AH (1s numa luta de ~20s) |
| Vampirismo Universal | Hemodrenário, Grevas Vorazes, Conquistador, Lenda: Linhagem... | o do Roubo de Vida |

Exemplos: Placa Gargolítica = Escudo de 100 + 90% da Vida adicional; Manto da Meia-noite ganha, além da Vida do
Salva-Vidas, 10% de VdM e 20% de Tenacidade e uma restauração de 200–400 + 120% da Armadura e da RM adicionais + 15%
da Vida (efeito à parte, para simular um dano explosivo que não dá tempo à cura); Armadura de Warmog amplifica escudos
e curas em 30%; Coração de Aço cresce com "golpes carregados por minuto" (21 + 0,525% da Vida por golpe), como o
Aperto dos Mortos-Vivos. Cada efeito é ligado ou desligado **na build**, para todas as compras do item (painel
"Efeitos modelados dos itens", abaixo da sequência de compras), com sua opção e taxa. A ficha do momento mostra a
**Vida efetiva numa luta** (Vida + escudos + curas), a aceleração total da ultimate e das básicas e quanto de recarga
cada uma tem a menos ao todo.

**Recarga** (Rodada 17): Aceleração da Ultimate, Aceleração de Habilidade Básica e as reduções em % são subtipos da
Aceleração de Habilidade, como o Escudo Mágico / Físico são do Escudo. A recarga de uma habilidade é
`base / (1 + AH / 100) × (1 − redução / 100)`, com AH = Aceleração + a da ultimate ou das básicas e a redução das
básicas (ou da ultimate) combinada com a da própria habilidade; as reduções em % se multiplicam entre si (cada uma
corta o que sobrou, como a Tenacidade). O gráfico de Aceleração de Habilidade desenha, além da AH, a da ultimate, a das
básicas e a de uma habilidade com redução própria, já com as reduções em % convertidas na AH que cortaria o mesmo; as
habilidades do campeão no modo "momento" mostram a recarga efetiva. Na Arena, os cortes que a luta faz de verdade
(Ímpeto Gradual, Transcendência, Navori, abate do Arcanista, pilar do Ornn) ficam fora da ficha e só as escolhas da
build (Gnar apanhando o bumerangue) entram como redução em %.

**Redução de dano** (Rodada 17, parte 2): reduções em % do dano sofrido, depois da Armadura e da RM, de todo o dano, de
um tipo, dos ataques de Campeões e dos acertos críticos; as fontes se multiplicam. Os gráficos de Redução de Dano Físico
e Mágico desenham, além da redução pela resistência, a redução com os efeitos (e, no físico, contra ataques e contra
críticos), e a ficha do momento mostra quanto dano de cada tipo a build sofre a menos. Na Arena, a redução de todo o dano
e a de um tipo valem pela ficha do lutador; as de ataques e de críticos são os efeitos de combate dos itens, e as que a
ficha do campeão já faz (Coragem do Garen, Irelia e K'Sante segurando) ficam fora da ficha. Dano, redução de
resistências, Feridas Dolorosas, corte de escudo e redução de dano sofrido dependem do inimigo e ficam para as
lutas da Arena.

### Importação

`CatalogImporter` lê o catálogo e [`seed/precos_status.yml`](backend/src/main/resources/seed/precos_status.yml)
(itens-base do preço por ponto de cada status, com o nome do status na loja). Roda quando o banco está vazio e pela tela
**Admin → Reimportar catálogo**. A reimportação faz *upsert* pelo nome (ids das builds salvas não mudam) e **preserva
itens corrigidos à mão** no Admin, a menos que se marque “sobrescrever”. Para um patch novo: gere o `loja_<patch>.yml`
e ajuste `planner.seed.catalog` em `application.properties`.

> A migração para este catálogo (schema v2) substituiu os itens da base antiga; sequências de compra de builds salvas
> antes dela são esvaziadas (pastas e builds continuam).

## Campeões

[`seed/campeoes_7_3.yml`](backend/src/main/resources/seed/campeoes_7_3.yml) traz os 142 campeões do 7.3: passiva e
habilidades transcritas da Coleção do jogo, e os status dos níveis 1 e 15 medidos no modo Treino (sem itens, sem
habilidades aprendidas, com o efeito da página de runas padrão descontado). Cada campeão vira uma **unidade** do
planejador, com status base que crescem em linha reta entre os dois níveis; o Ornn mantém o perfil calibrado dele.
O campeão da build é escolhido numa grade com pesquisa (nome, título ou nome de uma passiva/habilidade; Enter escolhe
o primeiro); por enquanto cada um aparece com as iniciais, sem retrato. O painel do campeão mostra os status, a passiva
e as habilidades, uma aba por habilidade, com os valores em três modos: **texto do jogo** (rank 1, nível 1, status
crus), **momento selecionado** no gráfico (status totais daquele minuto, com itens, runas e passivas, e o rank do plano
de habilidades) ou **nível sem itens**. As fórmulas do texto ("57 de Dano Físico (10 + 75%{DdA})") são recalculadas
quando todos os termos são entendidos (número, que segue a tabela por rank, ou % de um status total / adicional);
passe o mouse no valor para ver a conta e o valor do jogo. Os números que crescem com o nível do campeão (o jogo só
escreve o do nível 1) são mostrados no nível escolhido; os poucos cuja faixa ninguém confirmou aparecem apagados, com
"(nível 1)" ao lado ([a lista do que falta conferir](docs/fichas/conferir-no-celular.md)). Os números de uma conta
seguem o rank escolhido, mesmo os que a tabela do jogo não traz (as 3 e 5 agulhas da ultimate da Gwen); "(posto 1)" marca os
poucos sem fonte. Cada habilidade pode mostrar outro rank (R1–R4).

**Passivas e habilidades que mudam status** (bloco `efeitos`, 94 efeitos em 76 campeões) entram no cálculo como as
runas: presentes desde o início, sem custo nem espaço, no bloco do campeão do ouro efetivo.

- **Pontos de habilidade** (por build): uma ordem de prioridade preenche o plano (os níveis 1–3 aprendem as três
  básicas nessa ordem, a ultimate sobe nos níveis 5, 9 e 13 e os demais pontos vão para a primeira que ainda não está
  no máximo), e a grade nível × habilidade permite escolher ponto a ponto: clicar numa célula dá o ponto daquele nível
  à habilidade, trocando com outro nível dela, dentro das regras do jogo (rank k de uma básica a partir do nível
  2k − 1, ultimate a partir dos níveis 5/9/13). Um efeito de habilidade só conta depois de aprendida, com o valor do
  rank naquele nível (ex.: Trovoada do Malphite, +25/30/35/40% da Armadura total).
- **Condicionais** (formas, ativos, acúmulos, Vida baixa) são ligados por build no painel do campeão, desligados por
  padrão (a forma Martelo do Jayce, a Esfera na Orianna, o Mover Depressa do Teemo e a Conexão da Yuumi começam
  ligados). Ex.: Forma Irrestrita do K'Sante (perde 30% da Vida e 75% da Armadura/RM adicionais), Mega-Gnar,
  Bola Curva Defensiva do Rammus, Poppy com menos de 40% de Vida.
- **Opções** (Vida perdida, acúmulos) e **acúmulos por minuto em períodos** (almas do Thresh, Poder Maligno do Veigar,
  Banquete do Cho'Gath, Névoa da Senna, abates do Sion...), como nas runas.
- Conversões especiais: Vladimir (PdH ↔ Vida adicional, sem acumularem entre si) e Pyke (Vida adicional vira DdA e
  ele não ganha Vida) leem só o adicional de itens e runas (`ref_pre`).
- Conferido no modo Treino em 10/10/2026: Malphite (51 → 64 de Armadura com a Trovoada), Poppy (+12% da Armadura e
  RM totais), Rammus ((Armadura + 30) × 1,3 com a Bola Curva Defensiva). Gnar e Jayce tinham sido medidos na forma
  Mega / Martelo: a base agora é a da forma padrão, e a outra forma é um efeito.
- Fica só no texto: dano, cura, escudos, vampirismo, alcance, penetração sobre a armadura adicional e acelerações de
  poucos segundos. Os valores “({nível})” crescem com o nível do campeão, por igual ou em
  degraus (`_nv15` e `_degraus` no seed); os poucos sem faixa conhecida usam o do nível 1 (anotado no efeito). Um bônus que o
  painel já mostra e a passiva também dá (a Penetração do Mordekaiser, 3% a 12%) entra uma vez só.

## Regras de cálculo

Implementadas e documentadas em [`TimelineEngine`](backend/src/main/java/com/ornnplanner/engine/TimelineEngine.java).

- **Tempo**: ouro no minuto *t* = 500 + ouro/min × *t*. A compra *i* acontece quando o ouro acumulado cobre o total
  pago até ela. **Nível**: XP = XP/min × *t*, comparado com a tabela de XP acumulado (máximo nível 15).
- **Supor meios itens / itens menores comprados instantaneamente** (opções da build): antes de cada item da
  sequência, o motor compra sozinho os componentes que faltam para ele (meios itens e/ou itens básicos, na ordem da
  receita), cada um assim que o ouro alcança o seu preço. O ouro total não muda; os status dos componentes entram
  antes. Na linha do tempo elas aparecem como "suposto" (↳) logo abaixo do item a que levam, e podem ser recolhidas
  por item (▾) ou todas de uma vez; não entram na sequência. Uma compra suposta que quebraria uma regra da loja
  (ex.: sem espaço no inventário) não é feita.
- **Momento de compra** (marcador fino na sequência, "+ momento de compra"): volta à base num minuto exato ou um tempo
  depois da compra anterior. Os itens depois do marcador só são comprados a partir desse minuto (ou mais tarde, se o
  ouro ainda não der); os componentes supostos continuam instantâneos. Sem marcador, cada item sai assim que o ouro
  dá. A sequência, a linha do tempo (coluna **Mochila**) e o painel da compra mostram o ouro que sobrou na mochila
  depois de cada compra; o marcador mostra o ouro na mochila ao voltar à base.
- **Status do Ornn** no nível L: `base + crescimento × (L − 1)`.
- **Por compra**, sobre o inventário inteiro naquele momento:
  1. soma dos status planos de todos os itens;
  2. status base da unidade no nível do minuto da compra;
  3. **conversões** (um status vira outro: Mana → Vida, Vida adicional → DdA…) leem o valor **final** do status de
     origem; por isso os status são resolvidos em ordem de dependência (Mana antes de Vida, Vida antes de DdA/PdH);
  4. multiplicadores de itens e **Forja Viva**, regra ajustada a 8 dicas de status medidas no jogo (Ornn nível 15
     com 6 itens de tanque, todas batendo dentro de ~1 ponto):
     - a **Forja** multiplica planos + conversões + o ganho dos percentuais **de adicional**;
     - **% do adicional** (ex.: Duplaguarda) é contínuo: lê todo o adicional, inclusive a Forja e os bônus de % do
       total, e a Forja amplifica o ganho;
     - **% do total** (ex.: Manto da Aurora, Rabadon) lê o total já com a Forja e o ganho dos percentuais de
       adicional (sem contar o bônus de % do total que eles recebem depois) e **não** é amplificado pela Forja.
       No jogo o resultado é o mesmo ativando o Manto antes ou depois de a Duplaguarda acumular (testado em
       06/10/2026): o jogo recalcula numa ordem fixa, independente do momento da ativação;
     - **% da base** (ex.: Sterak): proporção × base.
     Faixas por nível (“200–300”) são interpoladas entre o nível 1 e o 15;
  5. o resultado **não depende da ordem de compra**, só do que está no inventário. Referência: wiki do League of
     Legends, notas do Capuz da Morte de Rabadon (o multiplicador “stacks additively” com outros e “stacks recursively
     with other sources of ability power”);
  6. valor em ouro = quantidade × preço por ponto do status.
- **Eficiências** da compra:
  - *estática*: fórmula do site changchiyou (passiva só sobre os status do próprio item) — o teste
    `GoldPricingReferenceTest` garante que a implementação reproduz os valores publicados por eles;
  - *dinâmica*: (valor dos status planos + valor da passiva calculada no passo 3) ÷ custo do item;
  - *marginal* (extra): ganho de valor em ouro de **toda** a build (inclui Forja Viva e passivas de outros itens)
    ÷ ouro efetivamente pago.
- **Componentes**: componentes já possuídos são consumidos (recursivamente) e descontados do preço, como na loja.
- **Regras da loja** (checadas pelo motor sobre o inventário logo após cada compra, já com os componentes consumidos):
  nenhum item finalizado repetido; só um item por grupo exclusivo (penetração de armadura %, penetração mágica % — com a Maldição Sanguinária —,
  Lâmina Arcana, Lágrima da Deusa, Salva-Vidas, item de suporte — campo `exclusivo` do catálogo; botas ficam fora dos
  grupos de penetração); só um item ativável; 5 itens + 1 bota. A interface não deixa adicionar uma compra que quebre
  uma regra, exceto o limite de itens: uma compra sem espaço no inventário naquele ponto da ordem é mantida na
  sequência, mas **desconsiderada** (sem ouro, tempo nem status) e aparece esmaecida com ⊘. A linha do tempo mostra os
  6 espaços do inventário a cada compra, com os itens finalizados em destaque.
- **Troca de bota**: comprar botas **do mesmo tier** com outras botas no inventário (que não são componente das novas)
  troca as botas — nunca há dois pares. Botas de outro tier, maior ou menor, não podem ser compradas por cima (a loja
  as bloqueia; só o aprimoramento da mesma linha fica liberado): a compra é bloqueada, como as outras regras da loja. Como no jogo, as antigas são vendidas (70% do custo) e as novas compradas pelo preço cheio:
  Grevas Vorazes e Botas Ionianas da Lucidez custam 1.000 (tier médio) e 2.000 (aprimoradas); as demais, 1.200 e 2.200.
  Com Passos de Mercúrio (vende por 840), a loja mostra 160 para as botas de 1.000 e 360 para as de 1.200 (conferido
  no jogo). A compra aparece com o aviso "⇄ troca de bota" na sequência e na linha do tempo; uma troca não supõe
  componentes comprados antes.
- **Vender um item** (botão $ no item da sequência): adiciona uma venda no fim da sequência, que se arrasta para o
  momento dela (Chamado do Carrasco, Mejai, item de suporte, Anjo Guardião, itens de Salva-Vidas, ativos...). A venda
  tira o item do inventário e devolve 70% do custo; vender um item que não está no inventário naquele ponto fica de
  fora (⊘). **Quando vender** (botão na venda):
  - **próximo item inteiro** (padrão das vendas novas): a venda acontece no primeiro minuto em que `ouro em mãos +
    reembolso ≥ custo do próximo item − componentes dele já no inventário` (o mesmo desconto da compra; numa troca de
    bota, também o crédito da bota antiga), e o próximo item é comprado inteiro no mesmo instante. Até lá nenhum
    componente dele é suposto: o ouro fica guardado. O "próximo item" é a primeira compra depois da venda (vendas
    puladas). Se o ouro não chega antes do fim da partida, a venda e a compra ficam de fora (⊘), com o motivo. A
    venda, a linha do tempo e a barra fixa mostram a conta ("Vender X devolve R. Para comprar Y (custo C, já tem D em
    componentes), precisa de C − D − R de ouro em mãos. Chega a isso aos mm:ss"), o ouro em mãos no momento
    inspecionado e quanto falta; o gráfico marca o minuto da venda;
  - **logo depois da compra anterior** (ou do último momento de compra): o comportamento antigo, e o de toda venda
    salva antes da Rodada 5.
- **Trechos de suposição** ("+ trecho de suposição" na sequência): da compra *a* até a *b*, vale "só itens inteiros",
  "meios itens" ou "itens pequenos" no lugar do padrão da build (fora dos trechos, o padrão). A escolha fica em cada
  compra (`build_step.assume`), então acompanha o item ao reordenar. A venda "próximo item inteiro" funciona como um
  trecho "só itens inteiros" para aquele item; um trecho manual que o cubra prevalece, e a venda diz isso.
  Venda conferida no jogo: Passos de Mercúrio 1.200 → 840, Anjo Guardião 3.200 → 2.240. As taxas ficam em
  [`seed/regras_loja.yml`](backend/src/main/resources/seed/regras_loja.yml).
- **Botas aprimoradas só a partir dos 10:00** (`regras_loja.yml`, `botas_aprimoradas.a_partir_do_minuto`; informado
  pelo usuário em 28/10/2026): uma bota de tier 3 (seção "aprimorado" da aba Botas) que teria ouro antes espera os
  10:00; o ouro fica guardado e a compra sai no primeiro minuto permitido, com o aviso "Esperou os 10:00 (regra da
  loja)". As compras seguintes (e os meios itens supostos delas) vêm depois dela; os componentes da própria bota saem
  quando houver ouro. A loja mostra o selo "10:00" nessas botas. Uma checagem única (`ShopRuleCheck`) serve a todo
  lugar que monta builds (planejador, Efetividade); o inventário hipotético do "snapshot" não a aplica.
- **Sequência de compras**: arraste os itens para reordenar; clique num item para selecioná-lo, e o painel da loja
  mostra o que aquela compra traz à build (minuto, ouro pago, valor em ouro somado e eficiências).
- Clique numa linha da linha do tempo para ver o **detalhamento**: base/itens/passivas/forja por status, fórmula de
  cada passiva e de cada eficiência.
- **Barra da build** (fixa no topo da página): os 6 espaços do inventário no momento inspecionado (o minuto clicado no
  gráfico, ou a última compra) e, recolhível, os status desse momento (com os status efetivos e a Vida efetiva). Clicar
  num item abre a leitura completa dele ali mesmo — status, passivas com os status coloridos e com ícone como no jogo,
  efeitos modelados e quanto ele vale naquele momento —, sem voltar à loja; os nomes de itens do relatório de
  relevância, das passivas e do ouro efetivo abrem a mesma leitura. A linha do tempo fica recolhida (com um resumo) e
  abre num clique; a escolha fica salva no navegador.
- **Preparações (runas e feitiços)**: logo após o campeão, como a tela de Preparações do jogo. Runas: página com
  1 fundamental + 1 runa por linha da árvore principal + 1 runa de outra árvore, editável em lista (com descrição) ou
  em grade, como no jogo. Catálogo transcrito do jogo (patch 7.3) em `seed/runas_7_3.yml`, ícones coloridos e apagados
  em `seed/runas`. As runas com efeito de status entram no cálculo como "itens" presentes desde o início (sem custo nem
  espaço), com opção por build (ex.: Inabalável, 3% + 2% por campeão inimigo próximo da Armadura/RM adicionais) e efeitos
  condicionais ligáveis; no ouro efetivo elas se somam à Forja Viva no bloco do campeão. Feitiços (2 por build) em
  `seed/feiticos_7_3.yml`, só texto, numa lista com descrição como a de runas.
  - **Runas que escalam sem limite pela ação do jogador** (Aperto dos Mortos-Vivos: +10 de Vida por ativação;
    Crescimento Excessivo: +3 de Vida por acúmulo e +3% de Vida máxima ao chegar a 30): informadas como **ativações /
    acúmulos por minuto, em períodos** ("a partir de 10:00, 1 por minuto"), como ouro/min e XP/min, já que há fases
    de mais farm e outras de mais lutas. O valor de cada ativação é o do jogo. O editor mostra quanto de Vida isso dá
    em vários momentos e quando os 30 acúmulos chegam, e converte a partir do relatório de runas do fim da partida
    ("Aumento de Vida: 410" em 22:00 → taxa média).
  - **Runas de acúmulo** seguem o mesmo jeito, com o limite do jogo: Coleção de Olhos (+1,5 de Dano de Ataque por
    abate, até 8), Sentinela Zumbi (+3 por sentinela destruída, até 5), Caça Incansável (10 + 2 de Velocidade de
    Movimento por abate, até 5, fora de combate), as três Lendas (Espontaneidade 18% de VdA, Aceleração 15 de AH,
    Linhagem 7% de Vampirismo Universal, estimadas em 10 acúmulos) e Húbris (5 + 1 de Dano de Ataque por abate, por
    30s depois de um abate). Colheita Sombria (+11 de dano por alma) e Cometa Arcano (+2 de dano por acerto) não dão
    status: os acúmulos do minuto da luta entram no dano delas na Arena, somados aos da própria luta.
  - **Inabalável**: o número de campeões inimigos próximos muda com o minuto da partida, em degraus que a build pode
    mudar (padrão: 1 até 5:00 na rota, 2 até 14:00 nas emboscadas, 3 depois nas lutas em equipe).
  - **Arcanista do Axioma** vale só para a própria ultimate (dano, também ao longo do tempo, cura e escudo dela): passivas
    de itens que a ultimate aciona, como a Virtude Radiante, não são amplificadas.
  - **Tempestade Crescente** cresce sozinha com o tempo de jogo (2, 5, 9, 14, 20... de Dano de Ataque a cada 3 min a
    partir de 6 min, sem limite).
  - **Runas que rendem ouro** (Demolir, Primeiro Ataque, Especialista em Botânica): a build informa quanto ouro entrou
    e em que minuto; esse ouro adianta as compras.
  - Limites que existem no jogo continuam (Coleção de Olhos 8, Sentinela Zumbi 5, Caça Incansável 5, Faixa de Fluxo de
    Mana 300 de Mana, Inabalável até 3 inimigos).
- **Fim da partida** (m:ss, no cabeçalho da build): a linha do tempo e os gráficos vão até ele (sem ele, até um pouco
  depois da última compra).
- **Passivas adquiridas**: no gráfico, o chip "Passivas" troca as linhas por barras empilhadas (um bloco por passiva
  que você tem, uma pilha por build); no painel do momento, a aba "Passivas" lista as passivas por item, desde quando
  você as tem. Por enquanto uma passiva vale 300 de ouro em item médio ou bota tier 2 e 900 de ouro em item completo
  ou bota tier 3 (100 em item básico; estimativa provisória, `PASSIVE_GOLD_BY_TIER` em `frontend/src/passives.js`);
  passivas únicas com o mesmo nome contam uma vez.
- **Ouro efetivo**: no gráfico, o chip "Ouro efetivo" mostra barras empilhadas por build, um bloco por item (ouro dos
  status dele pelo preço por ponto) com um bloco mais claro em cima para as passivas, e o campeão (Forja Viva + runas) no
  topo. Passivas já modeladas valem o ouro do que dão; as ainda não catalogadas valem a estimativa por tier acima (300
  em item médio / bota tier 2, 900 em item completo / bota tier 3). A legenda e a aba "Ouro efetivo" do painel do momento mostram, lado a lado por
  build, o valor de cada status e passiva de cada item, o ouro gasto contra o aproveitado e o lucro (ouro e %) por item
  e da build.
- No gráfico, a faixa de eventos mostra cada compra (ícone do item) e cada subida de nível. Clicar no gráfico ou num
  evento escolhe o momento exibido no **painel de status do campeão** (total com base + adicional, como na aba de
  status do jogo) e no **relatório de relevância** (valor em ouro de cada item e de cada passiva, mais a Forja Viva).
- **Repassar as passivas que escalam com outros status** (no relatório de relevância): uma ficha por fonte (Forja
  Viva e cada passiva com `ref`). Uma fonte ligada é dividida entre os itens (e o campeão) que dão o status que ela lê,
  na proporção do que cada um dá: a Forja de cada item é a Forja sobre os status dele; uma passiva de "x% da Armadura
  adicional" dá a cada item `valor × (Armadura adicional dele ÷ total)`, a base e o nível vão para "Campeão (base e
  nível)" e a parte de outra passiva vai para ela (ou através dela, se também estiver ligada; um ciclo é seguido até
  não sobrar nada). A conta é a do motor (`TimelineEngine.relevance`), a fonte perde o que repassa e o total geral
  não muda.
- Interface em português ou inglês, com siglas de status em qualquer dos dois (DdA/AD, PdH/AP, RM/MR…), escolhidas
  no cabeçalho. Nomes e textos dos itens continuam em português, como na loja.

## Regras de dano e efeitos de combate

Valem para todas as lutas da Arena (cenários, laboratório e treino) e para os painéis do planejador que rodam lutas.
A aba "Confronto" (luta rápida sem posições) saiu na Rodada 4: a Arena e o planejador cobrem o mesmo papel.

- **Dano**: bruto × (1 + amplificações) × 100 / (100 + resistência), com resistência = resist × (1 − redução %) ×
  (1 − penetração %) − penetração fixa; depois a redução de dano do alvo, seus escudos e a Vida. Crítico pelo valor
  esperado. Roubo de vida nos ataques e vampirismo universal em todo dano.
- **Tipos de escudo**: escudos só contra Dano Mágico (Rookern Lamúrico, Mandíbula de Malmortius, Esmagadores
  Acorrentados, passiva do Kassadin) e só contra Dano Físico (Mobilização Blindada) absorvem apenas aquele dano; no
  valor em ouro valem metade da Vida (status Escudo Mágico / Escudo Físico), e a ficha mostra a Vida efetiva contra
  cada tipo de dano.
- **Efeitos de combate** dos itens em [`seed/combate_7_3.yml`](backend/src/main/resources/seed/combate_7_3.yml):
  Feridas Dolorosas (cortam curas e roubo de vida), corte de escudo (Presa da Serpente, Tridente da Oceânide: cortam
  os escudos que o alvo tem e os que receber), redução de resistência em % (Cutelo Negro, Maldição Sanguinária),
  amplificação (Máscara Abissal, Mandato Imperial, Lembranças do Lorde Dominik, Liandry, Criafendas...), redução de
  dano (Botas Galvanizadas, Mobilização Blindada, Presságio de Randuin), redução de velocidade de ataque (Coração
  Congelado), dano ao contato, Lâmina Arcana, queimaduras, auras, golpes periódicos e ativos de dano.
- **Uma recarga por fonte**: uma runa ou item com várias partes (efeito modelado, gatilho, linhas de status) dispara
  tudo junto, numa recarga só, e conta uma ativação (o Suserano do Gelo, por exemplo: campo de gelo e defesas).
- **Relatório por item**: o dano dos efeitos do item; o dano extra que ele deu ao time (redução de resistência e
  amplificação); o dano que evitou; os escudos e curas do inimigo que **anulou**; o escudo e a cura que ele deu e o
  quanto deles o inimigo **anulou**; e, com "Calcular o valor de cada item", a mesma luta sem ele (vencedor, Δ dano
  causado, Δ tempo vivo, Δ Vida + escudos do time) — o que o item valeu naquela luta.
- **Leitura dos textos**: o dano de habilidades de campeões sem ficha na Arena é o primeiro "N de Dano
  Físico/Mágico/Verdadeiro (fórmula)" do texto do jogo, com a tabela por rank (427 de 463 habilidades com dano no
  texto são lidas).

## Testar a build no planejador

Na barra fixa da build e na aba **Testar** dos detalhes de um momento, para a build aberta (a versão salva):

- **Testar na Arena** (com o oponente num seletor ao lado): abre a Arena num cenário novo, sem salvar, com a build no
  minuto escolhido no gráfico e o cérebro **Tático**, contra o **boneco de pano** (padrão: 10000 de vida, 100/100,
  comportamento "ataca": um ataque básico de 100 a cada 1 s, para os efeitos "em combate" e "ao sofrer dano"
  dispararem), **outra build salva no mesmo minuto** ou **um cenário salvo** (a build entra no slot do seu campeão).
  A luta roda e toca sozinha ao abrir; o rascunho pode ser salvo como cenário. (Antes era o painel "Testar esta build
  num cenário ou combo"; o resultado compacto e o peso de cada item continuam no relatório da Arena.)
- **Visão sob efeitos:** os status desta build no início de uma luta sob os efeitos que você escolher, de itens
  (Cutelo Negro, Maldição Sanguinária, Feridas Dolorosas, Presa da Serpente, Tridente da Oceânide, itens de
  penetração) e de passivas e habilidades de campeões (penetração de Ambessa, Darius, Mordekaiser, Nilah e Pantheon;
  redução de Armadura do Renekton e de RM do Rumble). Cada efeito começa no valor dos arquivos (no rank máximo, para
  habilidades) e pode ser editado. Os que dependem de um status trazem um campo para ele, e o valor segue a fórmula até
  o limite: o corte de escudo da Tridente é 40% + 0,05% por PdH e o da Presa é 40% + 0,1% por DdA adicional, até 60%;
  a penetração da Nilah é 28% da Taxa de Crítico. Mostra a armadura e a RM efetivas com o motivo de cada queda, o dano
  que passa por tipo, a vida efetiva contra físico, mágico e mista (com a parte física do dano escolhida), escudos
  depois do corte e cura depois das Feridas. As penetrações % se somam; reduções, cortes e Feridas valem pelo mais
  forte. Em barras: o que cada efeito tira da vida efetiva (a build sob todos os outros, menos sob todos) e o que cada
  item da build segura sob os efeitos (com ele, menos sem ele). Um minigráfico traz a vida efetiva física e mágica ao
  longo da partida, sob os mesmos efeitos.

## Ranking de builds

A aba **Ranking** põe lado a lado, no mesmo minuto, as builds de uma pasta (ou de todas), com uma lista de caixas para
tirar as que não devem entrar. Dois modos:

- **Sob efeitos escolhidos:** os mesmos efeitos da "Visão sob efeitos", com o valor de cada um. Ordena pela vida
  efetiva escolhida (mista, física ou mágica), com a barra sem os efeitos e sob eles e o item que mais segura. Um mapa
  de calor mostra a parte da vida efetiva que cada efeito tira de cada build (e a média por efeito), e uma faixa por
  build mostra o que cada item dela soma sob os efeitos, o mais forte primeiro. Clicar numa build abre as barras dela.
- **Num cenário da Arena:** cada build entra no slot do seu campeão (as de outro campeão ficam de fora) e o cenário
  roda como no "Testar". Ordena por vitória, vida que sobra do lado, tempo viva e dano causado, e mostra o item de cada
  build que mais segurou o cenário (mudar o vencedor primeiro; depois a vida do lado na vitória, ou os segundos viva na
  derrota).

As builds rodam uma a uma e as linhas aparecem conforme ficam prontas; "Parar" interrompe. A escolha fica salva no
navegador. Os status base de cada build e minuto ficam em cache no backend, então refazer o ranking com outros efeitos
é rápido; o modo cenário roda uma luta por item de cada build e demora mais.

## Comparador rápido de itens

No planejador, "⇄" numa compra da sequência compara itens para aquele espaço (o item que está lá é a referência) e a
caixa ⇄ dos itens da loja marca até 4 candidatos, que entram no espaço aberto ou, sem espaço, como próximo item (depois
do minuto selecionado no gráfico, ou da última compra). Cada candidato passa pela linha do tempo e pelas regras da loja
(ouro, meios itens supostos, grupos exclusivos, botas aos 10:00), pela mesma troca da comparação da Efetividade
(`PlannerService.withItem`), sem luta. Os cartões mostram custo, minuto pronto, atraso nos itens seguintes, o que o item
soma ao ficar pronto e no minuto comparado, vida efetiva física, mágica e mista (base do `SeenBy`, corrida de 0 s em
cache; "sob efeitos" usa os efeitos da Visão sob efeitos), valor das passivas e eficiência de ouro (a da relevância),
com o melhor de cada linha marcado e um veredito pelo critério escolhido. Todos são comparados no mesmo minuto: o
escolhido, ou 5 minutos depois de o último ficar pronto. "Pontuação Básica" roda o relatório da Efetividade só nos
candidatos. "Sugerir" testa os itens da mesma aba da loja que cabem no espaço e traz os 5 melhores, pela ficha do
planejador (sem a corrida de 0 s): o ganho % é uma triagem, e os cartões dão o número final.

## Efetividade por cenários de teste

A aba **Efetividade** (e a aba "Efetividade" do momento, no planejador) mede a build em **cenários de teste**: lutas
padrão na Arena, pelas mesmas regras de uma luta, em que a build (Tático sem fuga, condicionais disparando de verdade)
enfrenta de 1 a 5 **bonecos de pano atacantes**, com até 4 bonecos aliados. A build nunca recua nem usa o Flash para escapar:
a rota é reta, e fugir até a parede mediria a caminhada, não a resistência. Os presets ficam em
[`seed/efetividade_7_3d.yml`](backend/src/main/resources/seed/efetividade_7_3d.yml) (o cabeçalho documenta cada campo);
os cenários do usuário, na tabela `effect_test`.

- **Boneco**: status (DdA, PdH, velocidade de ataque, crítico, penetrações, letalidade, Vida, Armadura, RM, roubo de
  vida), itens reais da loja (status, passivas e efeitos de `combate_7_3d.yml`, como na luta), ataques básicos e
  **pulsos** de habilidade genéricos (base + razões, tipo, a cada N s: dano no inimigo, ou escudo / cura no aliado com
  menos Vida). A **função** (atirador, mago, lutador, assassino, tanque, suporte) decide só o padrão e a posição.
  Os atacantes **não morrem** (ficam em 1 de Vida: a Vida deles serve ao que lê a Vida do alvo); os aliados morrem. A
  luta acaba quando a build morre. Os presets se curam como um campeão, por itens reais (Sedenta por Sangue, Hemodrenário,
  Criafendas).
- **O que muda com o minuto**: só a build. O atacante tem os status fixos do preset, e por isso builds em minutos
  diferentes se comparam. O cenário pode ligar "Escala com o minuto" (fator = minuto ÷ 25, entre 0,2 e 1,4, sobre Vida, DdA,
  PdH e base dos pulsos).
- **Medidas**: tempo até morrer ("> duração" se não morre, sem estimativa); **taxa líquida** (dano depois das mitigações,
  menos a cura e o escudo recebidos, por segundo); vida efetiva (o dano bruto recebido até morrer); dano mitigado %; escudo
  absorvido; cura e a perdida para Feridas; dano devolvido aos atacantes, separado em reflexo, aura e queimadura, e golpes;
  a cura dos atacantes que as Feridas cortaram; controle aplicado neles; com aliados, a % do dano inimigo que a build
  absorveu e o tempo vivo deles.
- **Pontuação**: quanto da taxa líquida da referência a build cancela: 100 × (taxa da referência − taxa da build) ÷ taxa da referência,
  em % da Vida máxima de cada um por segundo. 0 = igual à referência, 50 = dura o dobro, 75 = 4 vezes, 90 = 10 vezes, 100 = não perde
  Vida, acima de 100 = se cura mais do que apanha, abaixo de 0 = pior que a referência. Toda luta tem um número, sem teto, morrendo
  ou não. **Notas** (`indice.notas`, no YAML), contra a referência padrão: Perfeito (100), Ótimo (90), Bom (75), Regular (50), Ruim (25), Péssimo.
  Referência padrão: o mesmo campeão, no mesmo nível, sem itens, com as runas da build, contra o mesmo atacante (roda
  no primeiro minuto do nível; ou uma build escolhida, ou a média de uma pasta). No comparativo, todas usam a referência da
  build aberta.
- **Relatórios**: Básico (os cenários 1×1 com pesos: tabela, barras e pontos fracos) e Completo (mais os de equipe e as
  varreduras: 5 estágios de um atributo do atacante de referência, com o ponto de quebra, o estágio em que a pontuação cai
  mais de 25% em relação ao anterior). Configuráveis e salvos, com "Restaurar o padrão". A penetração % vai de 0 a
  75% (0, 10, 30, 50, 75); um estágio acima disso usa 75%. Com "comparar" ligado no planejador, o relatório roda também
  nas builds comparadas, com a tabela lado a lado e uma linha por build nas varreduras.
  Os gráficos das varreduras também mostram as outras builds salvas (todas, as do mesmo campeão ou as do mesmo arquétipo), em
  linhas finas, contra a referência da build aberta, com uma legenda que esconde cada uma.
- **Por item**: com × sem o item; com × só os status planos dele (passivas e ativos desligados: o valor da passiva);
  com × o mesmo ouro em status puros (Vida, Armadura e RM em terços, pelos preços de `precos_status.yml`, a mistura que
  mais rende). **Comparar candidatos** troca uma compra da build por outro item, com o ouro e as regras da loja.
- **Modo de leitura** (por item, candidatos, comparador rápido e valor medido das passivas): **comportamento fixo** (padrão: as
  decisões da build como está, gravadas e reproduzidas nas duas lutas), **média de largadas** (8 largadas, distância e lado
  variados) ou **como joga** (cada luta decide por si).
- O **Ranking** ganhou o modo "Efetividade": ordena pela pontuação ponderada, com o mapa de calor cenário × build. Cada arquétipo
  tem o próprio ranking por padrão (tanque contra tanque), com "Comparar todas juntas".

Lutas sem quadros, com cache por (build, minuto, cenário, estágio, variante, modo), em paralelo. O Básico de uma build leva
2 a 6 s; o Completo, uns 4 a 7 s a mais; a leitura por item, uns 6 a 20 s.

## Classificação de campeões e de builds

- **Campeões** (`campeoes_7_3d.yml`): `classes` (Classe/Subclasse), `funcoes`, `rotas`, `alcance_ataque` e `fonte_classes`, das
  páginas `WR:` da wiki e das páginas oficiais do Wild Rift. O **perfil calculado** (`GET /api/champions/profiles`) lê a ficha e os
  status: alcance, mobilidade, controles, resistência, dano por tipo, explosão ou contínuo. Ele sugere uma classe, avisa quando diverge
  muito da oficial e alimenta os cenários parecidos da IA automática. Palavras e pesos ficam em
  [`seed/classificacao_7_3d.yml`](backend/src/main/resources/seed/classificacao_7_3d.yml).
- **Builds**: cada build, num minuto, tem um **arquétipo** (Tanque, Lutador, Crítico, Ao acertar, Letalidade, ADCaster, Mago
  explosivo, Mago contínuo, Suporte, Híbrido), calculado pelo ouro dos status dos itens e pelos tipos de efeito, sem lista de itens. Aparece na lista de
  builds, no Ranking e na Efetividade.

## Arena

Aba **Arena**: a luta é um **cenário** salvo — campeões (build salva num minuto de jogo, lado, posição
inicial, alvo) e uma **linha do tempo de ordens** (habilidade, reconjurar, ativo de item, feitiço, mover, focar, parar)
— que o backend executa num mapa 2D: o Howling Abyss como uma rota reta entre paredes, os campeões nascendo junto ao
Nexus (ou onde você os colocar).

- **Fichas de habilidades** em [`seed/kits_7_3.yml`](backend/src/main/resources/seed/kits_7_3.yml) para Ornn, Darius,
  Renekton, Rumble, Vayne e K'Sante: recargas, conjuração, durações e dano da wiki do Wild Rift; alcance, largura,
  raio e velocidades da wiki de PC quando a do Wild Rift não tem; estimativas marcadas como EST. Cada habilidade é uma
  forma genérica (projétil em linha, área, cone, canal, avanço, alvo, ataque fortalecido, efeito próprio, campo no
  chão) com seus efeitos (lentidão, atordoamento, arremesso, puxar, empurrar contra parede, Frágil, Hemorragia, Dardos
  de Prata, marcas, fúria e calor); a ultimate do Ornn, o Condenar da Vayne e a Forma Irrestrita do K'Sante têm
  tratamento próprio. Os efeitos de forma (Poder de Noxus, Superaquecido, Forma Irrestrita) entram pela diferença de
  status calculada pela build. Campeões sem ficha usam o dano lido do texto do jogo numa habilidade com alvo.
- **Ordens**: uma ordem em recarga espera ficar pronta (e o registro mostra quanto esperou); fora de alcance, o
  campeão anda até o alvo. Sem ordens, ele persegue e ataca, e (com "auto") usa as habilidades prontas na prioridade.
  A reconjuração da ultimate do Ornn espera o elemental chegar perto para a cabeçada. O elemental é um retângulo de
  480 de comprimento (`comprimento` da ficha; o ponto que anda é o meio do corpo) por 340 de largura, o mesmo no
  desenho, no acerto, nas previsões, no alcance da cabeçada e no desvio.
- **Cérebro** de cada campeão (o que ele faz quando a linha do tempo não dá ordem): **Automático** (padrão dos lugares
  novos), **Roteiro** (o descrito acima), **Tático**, que também desvia de projéteis, recua quando perde a troca com pouca vida
  (Flash e Fantasma para fugir), faz kite se ataca à distância, reconjura e usa ativos de dano e feitiços (Barreira/Curar com
  pouca vida, Incendiar num alvo enfraquecido, Exaustão), ou uma **IA treinada** daquele campeão.
- **Automático**: a cada luta escolhe, nesta ordem, a melhor IA do campeão que venceu este cenário; a melhor em cenários parecidos
  (os mesmos adversários ou as mesmas classes, minutos próximos); a melhor IA geral do campeão; a melhor IA da classe dele; o Tático.
  "Melhor" é uma ordem de critérios em [`seed/ia_automatica_7_3d.yml`](backend/src/main/resources/seed/ia_automatica_7_3d.yml): vencer
  sem morrer e com todos os adversários mortos, vencer sem morrer, vencer, mais rápido, mais Vida no fim. O histórico fica na tabela
  `ai_result`, gravado a cada luta na tela e no treino. A tela mostra a escolha e o motivo, com "Fixar esta". Cenários salvos mantêm o
  cérebro que têm. Numa luta em equipe (3 ou mais de cada lado), sem IA treinada para isso, joga a Tática; e quem é frágil e de
  perto entra depois da linha de frente (`entrada_em_equipe` em `kits_7_3i.yml`).
- **Treinar automaticamente**: se o Automático jogou e não venceu, a tela oferece um treino em segundo plano, a partir da melhor IA do
  campeão ou da classe, com parada na **Vitória limpa** (o lado vence, o campeão termina vivo e todos os adversários morrem) ou no fim do
  orçamento. Um treino por vez, com a fila na tela e "cancelar". "Sempre treinar sozinho" fica lembrado no navegador.
- **IAs de classe**: treinadas com vários campeões da classe, guardadas como `class:Tanque` no lugar do campeão. Servem de partida quente
  para um campeão novo e de reserva do Automático.
- **Treinar IA**: ensina ao campeão uma política que reage à luta. Uma rede neural pequena parte do cérebro Tático e
  uma estratégia evolutiva (Java puro, sem dependências) guarda as mudanças que melhoram o objetivo, em lutas do
  cenário com inícios, minutos das builds e oponentes variados (Roteiro, Tático, IAs salvas dos inimigos, ela mesma
  num espelho). Validada em lutas nunca usadas no treino; cada versão fica salva com o quanto supera o Roteiro e o
  Tático. "→ linha do tempo" transforma o que o cérebro fez em ordens editáveis, e o relatório mostra as decisões da
  IA com seus placares. Detalhes em [docs/proposta-ia-arena.md](docs/proposta-ia-arena.md).
- **Recargas em cada instante**: embaixo da faixa de cada campeão, uma listra por habilidade, ativo de item e feitiço
  mostra quando está em recarga, com o slot (ou o ícone) logo antes dela. **Clicar numa listra** abre um cartão junto
  ao ponto clicado: o estado naquele segundo ("pronta" ou "em recarga: falta x s de y s", cargas), quando foi usada e o
  que fez naquele uso (dano por alvo, controle, escudo), o próximo uso e "Mais detalhes" (a descrição da habilidade
  como no planejador: rank do plano no nível, valores com os status da build no minuto dela e a recarga com Aceleração
  de Habilidade; para itens, a leitura do item; para feitiços, o texto). "Pausar ao clicar" (ligado por padrão,
  lembrado no navegador) pausa no segundo clicado; desligado, o cartão acompanha a reprodução.
- **Mapa**: círculos para os campeões (com vida e escudo) e formas simples para o resto (projéteis, áreas, cones,
  campos, pilar de magma, elemental). Clicar (ou tocar) numa forma ou num campeão abre o mesmo cartão (do campeão, o
  que ele conjura ou o último uso) e destaca a listra; o cartão aberto destaca a forma no mapa. Pausado, passar o mouse
  identifica cada forma; nos campeões mostra vida, estado, marcas e recargas.
- **Efeitos do planejador na luta**: todo efeito condicional da build (passivas e ativos dos itens, linhas
  condicionais da loja, runas, efeitos do campeão) liga pelo seu **gatilho**, escrito em `gatilhos` de
  [`seed/combate_7_3.yml`](backend/src/main/resources/seed/combate_7_3.yml), em vez de valer a luta toda. Exemplos:
  Salva-Vidas abaixo de 35% de Vida, Duplaguarda depois de 5s em combate, Conquistador no 6º acerto, Esmagadores ao
  sofrer Dano Mágico, Hexoplaca ao usar a ultimate, Anjo Guardião no dano letal, Zhonya / Placa / Medalhão pela ordem
  ou sozinhos com a Vida baixa, Mercurial ao ser imobilizado. O status que cada um dá é a build com ele ligado menos
  desligado (com a Forja Viva e o resto da build). Os que dependem da partida (abates, acúmulos, mana) seguem a escolha
  da build. As **runas** também agem na luta (`runas` do mesmo arquivo): Eletrocutar, Aperto dos Mortos-Vivos,
  Fortalecimento, Ritmo Fatal, Primeiro Ataque, Cometa, Brutal, Tirano, Golpe de Misericórdia, Zelo de Combate e as
  demais. A regeneração de Vida corre o tempo todo, e os ataques do Ornn num alvo Frágil o empurram e quebram o
  Frágil. O relatório lista cada efeito: quando conta, quantas vezes ativou, quanto tempo ficou ligado e o que deu.
- **Status ao longo da luta** (relatório da luta): cada quadro guarda os status efetivos de cada campeão (Vida máx.,
  Armadura, RM, DdA, PdH, ataques por segundo, velocidade de movimento com lentidões, escudo e redução de dano), só
  quando mudam, e quando cada efeito condicional liga e desliga. A seção mostra, por campeão, a "foto" no segundo do
  cursor da reprodução (os status e os efeitos ligados), um gráfico por status que muda com as faixas de cada efeito
  ("Suserano do Gelo: 2,5–5 s", "Duplaguarda: liga aos 5,9 s") e a comparação com a ficha do planejador: tudo ligado,
  tudo desligado, a média na luta e o pico real (o segundo em que os status estão mais altos juntos). Sem quadros
  (treino, busca) nada disso é calculado.
- **Minuto da build no slot**: "aos mm:ss" ao lado da build e, embaixo, o que ela tem nesse minuto (nível, itens, ouro
  gasto) e a vida ao longo da partida, em que clicar escolhe o minuto.
- O motor anda em passos de 0,02s para movimento e colisões, com cada efeito no seu segundo exato; é determinístico
  (o mesmo cenário dá sempre o mesmo resultado), o que permite comparar linhas do tempo automaticamente. Uma luta de
  40s roda em menos de um segundo.

- **Busca automática** (tentativa e erro): escolha um campeão e um objetivo (vencer o quanto antes, mais dano, ficar
  vivo mais tempo, vida do lado menos a do inimigo). Cada tentativa muda a linha do tempo dele — põe uma ordem num
  segundo ao acaso, tira, move ou troca uma de lugar, ou muda a habilidade — e a luta roda sem quadros; a mudança fica
  se o objetivo melhorar. ~6ms por luta: 300 tentativas em ~2s. A melhor linha do tempo pode substituir as ordens do
  campeão no cenário. Mesma semente, mesmo resultado (`POST /api/arena/search`, pronto para ser chamado por um
  assistente).

Limites: o mapa é uma rota reta (medidas estimadas em `kits_7_3.yml`, `mapa`); custo de mana não é cobrado; campeões
não colidem entre si; parte da geometria vem do LoL de PC (conferir no Treino).

### Mapa completo

Cada cenário escolhe o mapa: **Rota única** (a de sempre) ou **Summoner's Rift**, com tropas, torres, selva, plantas, moitas e objetivos, cada um ligável. "Novo a partir de um modelo" traz x1 nas três rotas, lutas no rio e lutas de equipe no Barão e no Dragão. Cada lado pode começar com acúmulos de dragão, alma, Ancião e Mão do Barão; no planejador, o seletor "Objetivos" da barra fixa muda a ficha e a Efetividade.

As fichas dos campeões descrevem hitboxes por zonas (`forma: zonas`) e as mecânicas dos demais campeões; o formato está no cabeçalho de `kits_7_3d.yml`. Fontes e estimativas do mapa: `docs/dados-mapa-objetivos.md`. **A geometria do mapa é um esquema, e boa parte dos números de tropas e torres é estimativa**, marcada em `fonte`.

## Partida inteira

A aba **Partida** simula 5 contra 5 desde o minuto 0. A macro por função, as ondas em lote e o ouro e a XP do mapa rodam em passo de 0,25 s; cada luta roda na Arena no passo fino e pode ser aberta lá. As compras seguem a build e as regras da loja. Jogam todos os campeões com ficha; os de ficha C ou D (alcances e áreas estimados, e na D mecânicas faltando) jogam com um aviso ⚠ na tela, e a Descoberta continua usando só os de ficha A ou B. Ao fim, a tabela compara ouro e XP por minuto com os da build.

## Calculadora de builds

A aba **Calculadora** procura a ordem de compra que vai melhor contra um relatório da Efetividade ou contra a build de um adversário, pelas regras da loja. Mostra a melhor ordem, alternativas, a importância cedo de cada item e o minuto da bota aprimorada. Com "Os dois lados escolhem", monta a matriz de respostas, com maximin, frequência de vitória e equilíbrio misto. Há estimativa de tempo, progresso e "Parar".

## Aproximações assumidas

- **Tabela de XP por nível é uma estimativa**: não há fonte pública confiável para o Wild Rift. Os valores iniciais
  são os 15 primeiros níveis da curva do LoL de PC (280 XP para o nível 2, +100 por nível). Editável no Admin.
- O minuto de compra considera só ouro acumulado (não modela a volta à base nem ouro gasto em outras coisas).
- Escudos e curas entram no valor em ouro como vida extra temporária de uma luta (status efetivos); dano e efeitos
  que dependem do inimigo entram nas lutas da Arena, não no valor em ouro.
- O preço do Mana mantém a razão da metodologia original (Lágrima carregada: 400 de ouro por 900 de Mana), porque a
  Lágrima da loja mostra só os 200 de Mana iniciais.

## Créditos

- Itens, textos e ícones: League of Legends: Wild Rift, Riot Games — transcritos de capturas da loja do jogo.
- Metodologia de preço por status e eficiência de ouro estática:
  [changchiyou/wildrift-gold-efficiency](https://github.com/changchiyou/wildrift-gold-efficiency), licença MIT —
  Copyright (c) 2024 changchiyou. Aviso completo em
  [`backend/src/test/resources/referencia/LICENSE-wildrift-gold-efficiency.txt`](backend/src/test/resources/referencia/LICENSE-wildrift-gold-efficiency.txt).
- Status base do Ornn: medidos no jogo (aba de status nos níveis 1 e 15); Forja Viva: wiki.leagueoflegends.com/en-us/WR:Ornn.
