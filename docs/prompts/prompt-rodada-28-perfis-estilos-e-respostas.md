# Rodada 28 — Estilos e planos de jogo, perfis de ameaça e respostas medidas

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 25** (fichas e calibração corrigidas) e do patch
> 7.3h. Leia o `CLAUDE.md` e os docs das rodadas 14 (subclasses), 19 (progressão), 20.b (contra-mecânicas), 21 (estilos
> das IAs), 21.b, 22 (propósito e guias), 24 e 25.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-28.md`.
> As medidas pesadas podem rodar em lotes que retomam de onde pararam, inclusive na estação de campanhas (21.c), se
> ela existir.

## O que o usuário pediu
Classificar os campeões por **tipo de dano e jeito de jogar**, com os **estilos de jogo viáveis, prováveis e a
efetividade de cada um**, e usar isso **em todo o app**. O exemplo dele, para as guias:

> "Usar Aperto dos Mortos-Vivos + corta-cura + bota de armadura" quando o adversário de rota é de **contato
> repetitivo + dano físico na fase de rotas** (o Sett, por exemplo).

**O mesmo campeão joga de jeitos diferentes conforme a rota, o propósito, a postura e as runas.** O exemplo dele:
- **Malphite tanque, com Aperto dos Mortos-Vivos:** contato repetitivo para ativar o Aperto, e recua para recarregar o
  escudo da passiva. Assim melhora a troca sem correr risco. É parecido com o Garen, o Ornn de Warmog e o Sion com o
  escudo dele.
- **Malphite de cutucada, com Cometa Arcano:** joga seguro, cutucando com a 1ª habilidade sempre que o Cometa está
  pronto, e controla a mana para não faltar.

Ou seja:
- **um perfil de ameaça** de cada **estilo** do campeão: o que ele faz ao adversário, em cada fase;
- **estilos de jogo** por campeão, cada um com a sua página de runas e o seu **plano de jogo**, e o que é viável, o
  que é provável e quanto rende cada um;
- **"como jogar"** apresentado com a build, a guia e o estilo;
- **respostas** (runas, feitiços, bota, itens) a cada perfil, **medidas** e não só escritas, que viram ramos das guias
  e dicas no app.
- **na Arena, uma guia se adapta ao adversário** pelas ramificações dela. Uma build não: ela é fixa de propósito.

## O que já existe (não duplicar)
- **`ChampionProfiles`:** o perfil estático da ficha (alcance, mobilidade, controle, robustez, a divisão de dano
  físico/mágico/verdadeiro, `burstShare`, DPS de ataque e de habilidade) e as subclasses.
- **`contra_mecanicas_7_3f.yml` (20.b):** vulnerabilidades e punições, cada uma valendo 0 ou 1.
- **`propositos_7_3f.yml` (22):** 7 propósitos de build.
- **Os estilos das IAs (21):** padrão, agressivo, cauteloso, farmar, enrolar e fugir.
- **As guias (22):**
  - as condições `adversario_mecanica`, `inimigos_mecanica`, `estilo`, `rota`, dano mágico ou físico...;
  - a montagem pelos casos (`GuideAssembly`), que escolhe as condições que separam os casos.
- **As runas e os feitiços** vêm da build que dá o ritmo, e não da guia. A guia hoje não muda runa pelo adversário.

**Regra:** esta rodada **não cria uma terceira taxonomia paralela**. "Estilo de jogo" é uma combinação do que já
existe, mais o que falta para o exemplo do Malphite: **rota × propósito × postura (o estilo da IA) × página de runas ×
plano de jogo**. "Perfil de ameaça" é uma camada nova, **medida por estilo**, ao lado do perfil estático do campeão.
- **Página de runas:** a runa essencial e as secundárias que mudam o jeito de jogar.
- **Plano de jogo:** quando entrar, quando sair e o que esperar recarregar.
## Parte 0 — O vocabulário, num lugar só
Em `docs/vocabulario-de-jogo.md` (pt e en): cada termo do app, de onde ele vem e quem o usa. Inclui:
- classe e subclasse;
- as mecânicas da 20.b;
- os propósitos, as posturas e os planos de jogo;
- o perfil de ameaça e o estilo de jogo, os dois desta rodada.

A tela de Ajuda do app aponta para ele.
## Parte 1 — Estilos e planos de jogo
**O plano de jogo,** uma camada nova do cérebro, acima da postura. A postura diz o quanto arriscar; o plano diz
**quando** entrar e sair. Os planos são genéricos, ficam num seed novo (`planos_7_3h.yml`, EST) e são lidos dos campos
da ficha e da runa, sem nome no código.

**Planos iniciais:**
- **trocar e recuar:**
  - entra quando o recurso de troca está pronto, troca curto e recua quando ele foi gasto;
  - espera o recurso voltar antes de entrar de novo;
  - recurso de troca: a runa de troca (o Aperto pronto), o escudo da passiva cheio ou a habilidade principal fora da
    recarga;
  - casos do usuário: Malphite de Aperto, Garen, Ornn de Warmog, Sion;
- **cutucar na janela:**
  - cutuca quando a runa de cutucada (o Cometa) ou a habilidade de alcance está pronta e o adversário está no alcance
    dela, mas fora do dele;
  - guarda uma reserva de mana (seed: o custo da fuga ou do combo) e não cutuca abaixo dela;
  - caso do usuário: Malphite de Cometa;
- **entrar na janela:** entra com tudo quando o combo e os feitiços estão prontos e o dano estimado mata ou deixa o
  adversário abaixo de um limiar;
- **troca longa:** fica na luta, para quem vence pelo DPS sustentado ou pelo sustento;
- **segurar:** só farma e responde, para estilos de fim de jogo.

**O recurso de troca de cada campeão:**
- vem de campos novos na ficha (ex.: `recurso_de_troca: escudo_passiva`) e da runa (`janela: true` no Aperto e no
  Cometa, no seed de runas);
- onde a ficha não tiver, o plano usa a recarga da habilidade de mais dano;
- registre quais fichas ganharam o campo.

**Executar o plano:**
- **O que entra:**
  - uma camada de regras acima da Tática, que abre e fecha as janelas (`Arena.Input.plan`);
  - a postura continua dizendo quanto arriscar dentro da janela;
  - a rede da 21 não é treinada de novo nesta rodada. O plano entra como regra, e como entrada da rede fica para
    depois, registrado.
- **Os testes:**
  - um lutador de teste com escudo de passiva, no plano "trocar e recuar", não entra com o escudo vazio e volta quando
    ele recarrega;
  - um de teste com Cometa, no plano "cutucar na janela", não cutuca abaixo da reserva de mana;
  - o relatório da luta mostra as janelas: quando abriu, quando fechou e por quê.

**Os estilos candidatos de cada campeão:**
- as combinações rota × propósito × postura × página × plano coerentes:
  - a rota é a dele (seed);
  - o propósito é coerente (`PurposeModel.purposesOf`);
  - a página vem da meta chinesa, das builds salvas, das partidas reais ou das páginas que o seed liga ao propósito;
  - o plano é compatível com a página e a ficha;
- no máximo ~6 por campeão, os mais prováveis primeiro. O usuário pode criar outros à mão.

## Parte 2 — Perfil de ameaça, medido por estilo e por fase
**O que medir**, para cada estilo candidato (Parte 1) de cada campeão com ficha de qualidade C ou melhor, em cada fase:
- **as fases:**
  - rotas cedo (min 3–6) e rotas tarde (min 6–10), em 1 contra 1 na rota dele ou 2 contra 2 na do Dragão;
  - meio (min 10–16), em escaramuça de 2 contra 2 e 3 contra 3;
  - fim (min 16+), em 5 contra 5;
- **os itens e o nível** saem do modelo de progressão (Rodada 19) pelo minuto, dentro do propósito do estilo; a página
  e o plano são os do estilo;
- **os adversários:** um conjunto fixo por rota (seed), escolhido para cobrir as subclasses. Nada de todos contra
  todos.

**As medidas da luta** (Arena; o que já existe em `Arena.measured` primeiro):
- **tipo de dano:** a parcela física, mágica e verdadeira, e a parcela por % da Vida;
- **entrega:**
  - **contato repetitivo:** trocas por minuto, duração média da troca, parcela do dano por ataque básico e tempo no
    alcance corpo a corpo;
  - **explosão:** a parcela do dano na melhor janela de 3 s;
  - **cutucada:** o dano causado de fora do alcance do adversário;
  - **dano ao longo do tempo:** a parcela de efeitos periódicos;
  - **DPS sustentado:** a parcela depois dos primeiros 5 s;
- **sustento:** cura e escudo por dano sofrido;
- **iniciar e escapar:** avanços usados para entrar e para sair, e os segundos de controle aplicados.

**Rótulos legíveis:**
- **Os rótulos e os limiares** ficam num seed novo, `perfis_ameaca_7_3h.yml`, marcados EST, para o usuário conferir.
  Exemplos de rótulo: contato repetitivo, explosão, cutucada, dano ao longo do tempo, DPS sustentado, sustento na
  troca, iniciador, escorregadio.
- **A forma de um perfil:** cada fase ganha 1 a 3 rótulos e um tipo de dano dominante (físico, mágico, misto ou
  verdadeiro). Ex.: "rotas: contato repetitivo · sustento na troca · físico". Guarde os números atrás do rótulo,
  porque a interface mostra os dois.
- **Rótulo não é verdade:** quando a ficha tem lacuna que afete o rótulo (Parte 2 da Rodada 25), o rótulo sai com
  "⚠ ficha incompleta".

**Conferência:**
- **O que o usuário espera** (tudo EST, a conferir com ele):
  - Malphite de Aperto "rotas: contato repetitivo, sustento (escudo), físico + mágico" e Malphite de Cometa
    "rotas: cutucada, mágico". Os dois estilos do mesmo campeão **têm de sair diferentes**; se não saírem, é o plano
    que não está sendo executado;
  - Sett "rotas: contato repetitivo, físico, sustento",
  Darius "contato repetitivo, físico", Teemo "cutucada, dano ao longo do tempo, mágico", Ziggs "cutucada, mágico", Zed
  "explosão, física", Vayne "DPS sustentado, físico + verdadeiro", Soraka "sustento (aliados)", Ornn "iniciador,
  misto".
  - Se a medida discordar, **investigue a causa** (ficha, cérebro, limiar). Não mude o limiar até bater.
  - Registre em `docs/prompts/pendencias-usuario.md` a tabela para ele marcar concordo/discordo.
- **O perfil do campeão** (para as telas que mostram um só) é o do estilo mais provável, com os outros a um toque.
- **O tipo de dano contra o real:** compare com a divisão por tipo das dicas das partidas reais (Rodada 25, Parte 3),
  onde houver.

**Orçamento:**
- rápido: só as fases de rota e os adversários da rota;
- completo: tudo.

Mostre o tempo estimado. Os lotes retomam.
## Parte 3 — Estilos de jogo: viáveis, prováveis e a efetividade
Para cada estilo candidato da Parte 1. Ex.: Malphite, Barão, "linha de frente que inicia", cauteloso, Aperto, "trocar e
recuar".

**As três notas:**
- **efetividade (medida):**
  - a nota da build do melhor caminho do estilo (`nota_builds`, com os duelos pesando desde a 22) nos casos do
    campeão;
  - os duelos da rota contra o conjunto da Parte 1;
  - a luta de 5 contra 5 no papel do estilo;
  - com o intervalo pelas sementes;
- **probabilidade (observada):** quanto o estilo aparece:
  - na meta chinesa (21.b): rota, builds lidas pelo propósito e páginas de runas;
  - nas builds salvas;
  - nas partidas reais do usuário (Rodada 24), só a contagem, sem expor nada;
- **viável:** a efetividade não fica abaixo da do melhor estilo do campeão por mais que um limiar (seed), com o
  intervalo.

**Os destaques:**
- **"armadilha":** provável e pouco efetivo;
- **"aposta":** efetivo e pouco provável. É o mesmo espírito das naturais e da "ciência" da 22.
- Os dois aparecem com o motivo medido.

Onde existir vitória real da meta, mostre a efetividade simulada ao lado. Use a calibração da 21.b se existir; sem
ela, só o lado a lado.
## Parte 4 — Respostas medidas a cada perfil
**O experimento controlado,** o ponto forte do projeto (ver a tese do xPetu, Rodada 27):
- o mesmo duelo de rota, o mesmo estado e as mesmas sementes;
- **só a resposta muda;**
- mede-se o Δ:
  - quem vence;
  - a Vida que sobra;
  - o tempo até o primeiro abate;
  - a nota da build.

**As respostas candidatas** (sem nome no código; o seed as descreve pelo efeito):
- a runa essencial e as secundárias;
- os feitiços;
- a bota (pela resistência que dá);
- o primeiro item defensivo;
- os efeitos de combate da 20.b: corta-cura (`feridas`), corta-escudo e outros.

**Por perfil, não por campeão:**
- para cada perfil P de adversário e cada estilo meu (agrupado por classe, propósito e plano), junte os pares em que o adversário tem P;
- a resposta entra na receita quando o Δ médio passa do limiar, o intervalo não cruza zero e ela vale em pelo menos
  X% dos pares (seed);
- registre a cobertura e os pares que discordam.

**A receita:**
- vai para `respostas_7_3h.yml`, **gerado**, com a evidência (pares, Δ e intervalo) e a data;
- respostas ruins também são informação: "contra contato repetitivo, a bota de RM piora X";
- o que o usuário escreveu à mão fica separado do gerado e nunca é sobrescrito.

**O caso do usuário como teste:**
- meça "Aperto dos Mortos-Vivos + corta-cura + Botas Galvanizadas de Aço" para lutadores e tanques do Barão contra
  adversários "contato repetitivo · físico · sustento";
- compare com a página e a build padrão de cada um;
- **o doc diz o que a medida mostrou,** concordando ou não com o exemplo, e por quê. Ex.: o corta-cura só vale quando
  o sustento passa de um tanto; o Aperto vale porque o próprio jogador também troca de perto.
## Parte 5 — "Como jogar", apresentado com a build, a guia e o estilo
- **O cartão "Como jogar",** por fase:
  - sai do plano, do perfil e das medidas;
  - os textos são **modelos do seed** (pt e en) preenchidos com números medidos, nunca texto livre inventado;
  - ex.: "Rotas: troque curto com a Q quando o Aperto estiver pronto e recue até o escudo da passiva voltar (~X s).
    Evite a troca longa contra contato repetitivo: medida −Y de Vida".
- **Onde aparece:**
  - **numa build:** o estilo dela pelo propósito, pela página e pela postura salvos; se faltar algum, o mais provável
    do campeão, com "(provável)";
  - **numa guia:** um cartão por ramo, que muda com o ramo;
  - **na página do campeão:** um cartão por estilo viável;
  - **no Draft e partida:** o do estilo escolhido para o aliado, contra o adversário de rota real.
- **Cada frase tem a medida a um toque:** as lutas, o Δ e o intervalo. O que é EST diz que é.

## Parte 6 — Nas guias e na Arena
- **Condições novas:**
  - `adversario_perfil`: o rótulo do adversário de rota na fase;
  - `inimigos_perfil`: a composição, ex.: "3 ou mais com dano físico dominante no meio de jogo".
  - As condições antigas continuam.
- **Pré-partida na guia:**
  - um bloco opcional `pre_partida`, com runas e feitiços por condição;
  - as guias antigas abrem iguais: sem o bloco, vale a página da build que dá o ritmo;
  - a leitura (`GuideGraph`, `Guide.reduce`, o espelho JS do site) e a avaliação passam a usar a página do ramo;
  - lembrete: no jogo, as runas se trocam no draft, depois de ver o adversário.
- **A montagem pelos casos** (`GuideAssembly`) testa as respostas da receita como candidatas e os perfis como
  condições, pelas mesmas regras: cobertura entre 10% e 90%, ganho de 3 pontos, até 4 ramos.
- **O relatório da guia explica o ramo:** "contra contato repetitivo físico nas rotas: Aperto + Botas Galvanizadas;
  medido +X na nota (N pares)".
- **A guia na Arena** (Laboratório, 1 contra 1, 5 contra 5 e a calibração), num lugar onde hoje só entra uma build:
  - a Arena lê a guia contra os adversários daquela luta: as condições de perfil, mecânica, dano, rota, minuto e ouro;
  - entram a página e os feitiços do ramo (`pre_partida`), os itens até o minuto da luta pelo caminho do ramo e o
    plano e a postura do ramo;
  - o relatório da luta diz qual ramo foi lido e por quê. Ex.: "adversário: contato repetitivo físico → ramo 2";
  - **a build continua fixa:** colocada na Arena, ela luta igual contra qualquer um. É de propósito, e a tela diz isso
    numa linha;
  - a partida simulada já relê a guia a cada compra (22) e passa a ler também a página e o plano.

## Parte 7 — Em todo o app
- **Etiquetas do perfil** (rótulo da fase + tipo de dano) ao lado do retrato do campeão em:
  - Draft e partida;
  - Builds e Build;
  - Atlas;
  - Arena;
  - a tela da partida real (Rodada 29; se ela ainda não existir, a revisão das partidas reais);
  - o site.

  Um toque mostra os números e as fases.
- **Filtros** por perfil, estilo e plano nas listas de campeões.
- **Draft:**
  - o resumo de cada time por fase: a mistura de dano e os perfis. Ex.: "rotas: 4 de 5 físicos; meio: 2 iniciadores";
  - a resposta da receita como dica: "adversário de rota: contato repetitivo físico → Aperto + Botas Galvanizadas";
  - a contra-escolha pode usar o perfil como mais uma entrada, pesada no seed, sem substituir a vantagem medida.
- **Partida (dicas ao vivo):** o que o perfil do adversário pede. Ex.: "evite trocas longas na rota; ele vence a troca
  repetida".
- **Página do campeão:** os estilos viáveis, a efetividade e a probabilidade, as armadilhas e as apostas, e o perfil
  por fase.
- **Exportação pública:**
  - perfis, estilos e receitas são dados públicos do jogo e podem ir para o site;
  - as contagens das partidas reais do usuário **não** vão.
## Parte 8 — Fechamento
🎯 **Testes:**
- o rótulo é determinístico com o mesmo seed e as mesmas sementes;
- um campeão de teste só com ataques corpo a corpo e cura sai "contato repetitivo · sustento";
- uma resposta sem efeito nenhum dá Δ zero e não entra na receita;
- uma guia antiga, sem `pre_partida`, lê igual;
- a mesma guia na Arena contra dois adversários de perfis diferentes lê ramos diferentes, e uma build lê igual;
- os dois estilos de um campeão de teste (página de troca × página de cutucada) saem com perfis diferentes;
- `pre_partida` no espelho JS bate com o Java;
- a exportação pública não leva as contagens das partidas reais.

**Ao fechar:**
- o doc traz:
  - a tabela de perfis por fase;
  - os estilos de 10 campeões frequentes nas partidas do usuário, com o Malphite entre eles;
  - a receita do caso dele;
  - o tempo gasto;
- o `CLAUDE.md` atualizado;
- a linha desta rodada na `fila-domingo.md`.
## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas. Python só em `tools/`, com o que já está instalado.
- Nenhuma regra cita campeão, item ou runa por nome no código: tudo vem dos seeds e das medidas.
- **Medido e escrito à mão nunca se misturam:**
  - limiares e rótulos são EST até o usuário conferir;
  - o que é medido fica marcado como medido, com a data e o patch.
- Só dados já existentes. Nada de jogo nem de celular.
- Sem push.
