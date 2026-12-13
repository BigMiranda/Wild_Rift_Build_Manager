# Rodada 28 — Estilos e planos de jogo, perfis de ameaça e respostas medidas

Prompt: `docs/prompts/prompt-rodada-28-perfis-estilos-e-respostas.md`. Um commit por parte, testes limpos, sem push.
Início: 13/12/2026.

## Parte 0 — O vocabulário, num lugar só ✅

- **O arquivo:** `docs/vocabulario-de-jogo.md`, em pt e en. Cada termo com o que é, de onde vem e quem o usa.
- **Os grupos:** o campeão (classe, subclasse, perfil estático, ficha, mecânicas da 20.b), a build (arquétipo,
  propósito, coerência, progressão, guia) e o cérebro (cérebro, postura, estilo de rota).
- **Os termos novos desta rodada:** plano de jogo, recurso de troca, janela, estilo de jogo, perfil de ameaça, fase,
  viável e provável, armadilha e aposta, resposta, pré-partida, EST e medido.
- **A regra do prompt, escrita no topo:** não há uma terceira classificação. O estilo combina o que já existe, e o
  perfil de ameaça é o que um estilo faz, medido.
- **Na tela:** Admin › Sobre (a tela de ajuda do app; Builds › Sobre também) ganha "Vocabulário de jogo", que lê o
  arquivo no idioma da interface (`components/Vocabulary.jsx`, import `?raw`; o Vite passa a servir `..`).

## Parte 1 — Estilos e planos de jogo ✅

**Os planos (`seed/planos_7_3h.yml`, tudo EST):**

| plano | recurso da janela | abre | fecha | postura |
|---|---|---|---|---|
| Trocar e recuar | troca | recurso pronto, depois de recuar ≥ 1,5 s | gasto + 1,0 s, ou 4 s | cauteloso |
| Cutucar na janela | cutucada | a habilidade de alcance pronta, acima da reserva | cutucou + 0,5 s, ou 3 s | cauteloso |
| Entrar na janela | combo | as habilidades de dano prontas, ou o alvo abaixo de 25% | gasto + 1,5 s, ou 5 s | agressivo |
| Troca longa | nenhum | sempre aberta | — | padrão |
| Segurar | alcance | o adversário entra no alcance (+50) | ele sai | farmar |

- **De onde vem o recurso de troca:**
  - o campo novo `recurso_de_troca` da ficha: `habilidade:N`, ou `escudo_passiva` com o bloco `escudo_passivo`;
  - senão, a fundamental com `janela: troca` (o campo novo `janela` do seed de runas: Aperto → troca, Cometa →
    cutucada);
  - senão, a habilidade sem ser a ultimate com o maior dano base.
  - O resultado guarda de onde veio (`GamePlan.tradeSource`).
- **Fichas que ganharam o campo:**
  - Malphite: `escudo_passiva`, e `escudo_passivo` (10% da vida máxima, volta depois de 8 s sem dano). A Arena
    passa a modelar o Escudo de Granito: ele começa a luta de pé e volta sozinho, com o evento
    `escudo_passiva_recarregou`.
  - Garen: `habilidade:1`.
  - Sion: `habilidade:2`.
  - As outras fichas usam a runa ou o maior dano.
- **A camada na Arena:** fica acima do cérebro (`Arena.Input.plan`, `Arena.planDecide`) e não muda a rede.
  - Fora da janela: as ações de ataque saem da máscara, e parado perto do alcance do adversário vira recuar.
  - Dentro dela: o cérebro decide sozinho. Na cutucada, só a habilidade de alcance ataca, e só acima da reserva.
  - As habilidades da reserva (as de mobilidade, senão as de dano) ficam guardadas para a fuga abaixo de 35% de
    vida.
  - Apanhando há `revida_apos` s sem sair, abre por "encurralado". Fecha `saiu_apos` s sem apanhar.
  - A postura da IA continua valendo dentro da janela.
  - O plano ainda não é uma entrada da rede (fica para depois).
  - Sem plano, a luta é idêntica à de antes, e os arquivos dourados não mudam.
- **O relatório da luta:**
  - `FighterStats.plan` e `planWindows`: cada janela com quando abriu e fechou, por quê e o que foi gasto;
  - eventos `plano:janela_abriu` e `plano:janela_fechou`;
  - na tela, "Plano de jogo: as janelas" em Mais;
  - um seletor "Plano" em cada lutador da Arena, que aparece quando o cérebro não é o roteiro.
- **Os testes (`GamePlanTest`):**
  - com um escudo de passiva, "trocar e recuar" não entra com o escudo vazio: cada janela abre por "escudo de pé"
    ou "encurralado", recua no intervalo e espera a recarga;
  - um lutador de Cometa com mana, na cutucada, cutuca duas vezes e não gasta a mana da fuga;
  - a mesma luta duas vezes dá as mesmas janelas.
- **Uma luta de verdade:** Malphite (Aperto) x Darius, minuto 6, campo aberto, cérebro tático.

  | plano | resultado |
  |---|---|
  | trocar e recuar | o Malphite perde (troca curta aos 0–4 s, encurralado aos 5,5 s, morre) |
  | troca longa | empate com o Darius a 27 de vida; igual ao cérebro sem plano |

  - Em campo aberto, contra quem persegue, recuar não tem para onde ir. O plano precisa de rota (tropas e torre), e
    é lá que a parte 2 mede.
  - Na primeira versão, o "encurralado" esquecia o aperto 0,6 s depois do golpe e nunca abria. Um básico lento vem a
    cada ~1,4 s, então os dois tempos foram para o seed (`encurralado: golpe_recente 1,6 s, saiu_apos 2,5 s`).
- **Os estilos candidatos (`arena/style/StyleService`, `GET /api/estilos?campeao=`, só local):**
  - Combinam:
    - rota (as duas primeiras do campeão);
    - propósito (os três primeiros da Rodada 22);
    - plano (os que o propósito lista no seed, e os outros com peso `fora_do_proposito` 0,15);
    - página: a fundamental conhecida com a janela do plano; senão a mais usada; senão a primeira do seed com a
      janela.
  - Um plano só entra quando é compatível: a página ou a ficha abrem a janela. "Entrar na janela" também aceita a
    classe Assassino e as subclasses Explosivo e Assassino, porque a explosão estática da ficha (Zed 0,22) não separa
    quem troca pela ultimate.
  - De onde vêm as páginas:
    - as builds salvas;
    - os kits da Descoberta;
    - as runas lidas das partidas reais (só a contagem);
    - o meta chinês importado não tem páginas de runa (`meta.json` só tem presença, banimento e vitória), e a tabela
      `meta_build` está vazia.
  - O provável é o peso a priori. São até 6 estilos, um lugar para cada jeito de jogar (plano × página) primeiro.
- **Os estilos à mão:** a tabela `estilo_jogo` (esquema v46, privada, fora da exportação), com `POST` e `DELETE`
  em `/api/estilos`. Vêm depois dos candidatos.
- **Os do Malphite hoje (base local):**
  - Suporte e Barão: "Linha de frente que inicia" com trocar e recuar com Aperto (3 partidas reais), segurar com
    Ímpeto Gradual (9 kits da Descoberta) e troca longa;
  - a cutucada com Cometa entra em 6º, com peso 0,007 (nenhuma página conhecida a usa; a janela do seed a põe na
    lista, e `StyleServiceTest` cobra que ela esteja lá).
- **O que o commit leva da parte 2:**
  - o medidor de entrega na Arena, desligado (`Arena.Input.delivery`, `ArenaModel.Slot.delivery`), com os arquivos
    dourados iguais;
  - o esquema v46 já com as tabelas `perfil_luta` e `resposta_luta` (partes 2 e 4).
- **Testes:** suíte inteira 668 testes, 0 falhas (30 pulados); `npm run build` limpo.

## Parte 2 — O perfil de ameaça por estilo e fase ✅

- **A luta de um perfil (`arena/style/ThreatProfileService`):**
  - o campeão no estilo: página, plano e postura (a postura vai à IA treinada por `ArenaModel.Slot.style`);
  - os itens da progressão natural no minuto da fase, restritos ao arquétipo do propósito do estilo (o
    `arquetipos` do seed de propósitos, ao contrário);
  - um oponente fixo da rota (`perfis_ameaca_7_3h.yml › oponentes`, 5 por rota, cobrindo as subclasses);
  - o cérebro `auto`.
- **As fases:**

  | fase | minuto | lutas | orçamento |
  |---|---|---|---|
  | rota (início) | 4,5 | 1x1 na rota do mapa inteiro, com tropas e torres; Selva em campo aberto; Dragão e Suporte com o par da rota (2x2) | rápido e completo |
  | rota (fim) | 8 | as mesmas | rápido e completo |
  | meio de jogo | 13 | 2x2 e 3x3 | completo |
  | fim de jogo | 18 | 5x5 | completo |

- **O medidor (`Arena.Delivery`, `FighterStats.delivery`, só com `Input.delivery`):** conta o dano a campeões
  inimigos:
  - por como chegou: ataques, habilidades, itens, ao longo do tempo, reflexo;
  - o de habilidades e itens de fora do alcance do alvo;
  - os melhores 3 s e os melhores 10 s;
  - o que vem depois dos primeiros 5 s;
  - as trocas (2 s sem acertar encerram uma), o tempo corpo a corpo e o tempo vivo;
  - os avanços e piscadas que aproximam e que afastam;
  - a regeneração passiva;
  - o tipo de dano.

  É descritivo: os arquivos dourados não mudaram.
- **Os rótulos (`ThreatProfileModel`, puro):** as medidas da fase são somas das lutas, e os rótulos vêm do seed (EST).
  - Todas as condições de um rótulo valem. A força é o menor valor sobre o limiar, e entram até 3 rótulos, os mais
    fortes primeiro.
  - O tipo de dano: um tipo só acima de 70%; senão os acima de 20%, juntos; três é "misto".
  - "⚠ ficha incompleta": uma lacuna da ficha com uma das palavras do rótulo, ou a ficha de qualidade D.
  - Os números ficam atrás de cada rótulo: na tela, ao passar o mouse, e nas medidas de cada fase.
- **O perfil do campeão** é o do estilo mais provável. O tipo de dano das partidas reais vem das barras "Dano causado"
  dos textos de dano (`medidas.dicas`), lido pela mesma regra.
- **Os lotes:**
  - em segundo plano, com orçamento rápido (fases de rota, 2 sementes) ou completo (as quatro fases, 3 sementes);
  - a estimativa de lutas e de tempo aparece antes;
  - cada luta fica na tabela `perfil_luta`, com patch e chave, e um lote parado retoma dali. A chave leva
    `ThreatProfileService.RULES`, as regras de hoje; o perfil só lê as lutas da chave de hoje.
- **Na tela:** Relatórios › Estilos e perfis.
  - Os estilos do campeão: provável, plano, página e postura.
  - O perfil das rotas, e as quatro fases com as medidas.
  - Um estilo à mão.
  - Os lotes.
  - A tabela de esperados.
- **Tempo** (8 linhas, os 10 campeões da tabela de esperados, que são 9 campeões e 54 estilos):

  | orçamento | lutas | tempo medido | estimativa do seed |
  |---|---|---|---|
  | rápido | 848 | 75 s | 127 s |
  | completo | +2332 | 404 s | 310 s |

  A estimativa do seed passa a usar a média medida no processo depois do primeiro lote.
- **O que a investigação mudou, antes de ler a tabela.** Cada mudança corrige o que a medida media; nenhuma mexe nos
  limiares.
  1. **A cura da regeneração passiva não é sustento.** O Ziggs saía com 61% de sustento só de regenerar vida.
  2. **Um ataque básico à distância não é cutucada.** A Vayne saía com 80% de cutucada contra atiradores de alcance
     menor. A cutucada passa a contar só habilidades e itens.
  3. **A explosão é sobre os melhores 10 s, não sobre a luta inteira.** Numa luta de 30 s com uma ou duas trocas, os
     melhores 3 s eram quase todo o dano de qualquer um.
  4. **Na janela de cutucar, o cérebro não dá ataque básico.** Antes ele trocava normalmente quando o adversário
     chegava; a janela de revide "encurralado" segue livre.
  5. **A página do estilo de troca.** Com o escudo da passiva na ficha, o estilo pegava a página mais usada (Ímpeto
     Gradual) em vez da que abre a janela de troca (Aperto).
  6. **O perfil só lê as lutas das regras de hoje.** Antes ele misturava as lutas de uma versão anterior das regras.
  7. **A linha do Malphite com Aperto diz a rota (Barão).** É a do caso do usuário na parte 4; sem ela, a tabela pegava
     o estilo do Suporte.
- **A tabela esperado × medido:** 5 de 10 concordam (Malphite com Aperto no Barão, Sett, Darius, Ziggs, Zed).
  - A tabela inteira, com o porquê de cada linha, está em `docs/prompts/pendencias-usuario.md`, para o usuário marcar
    concordo ou discordo.
  - Os desacordos que contam algo:
    - O Teemo e a Soraka são jogados pelo estilo que a Rodada 22 dá a eles ("Dano sustentado por ataques"): itens de
      ataque, e a Soraka causando dano em vez de curar.
    - O tipo de dano do Teemo e da Vayne difere das partidas reais. O mais provável é que seja pela fase: a rota mede os
      minutos 4,5 e 8, e as partidas reais somam o jogo inteiro.
    - Dois rótulos aparecem em quase todos: explosão em 9 de 10 e sustento em 8 de 10. Ficam como proposta para o
      usuário, sem mudança.
- **Testes:**
  - `ThreatProfileTest`:
    - um campeão de teste corpo a corpo que se cura ao acertar lê "contato repetitivo · sustento (cura) · físico";
    - o mesmo campeão de teste, em troca longa e cutucando na janela, dá dois perfis diferentes, e só a cutucada tem
      "cutucada";
    - os rótulos são determinísticos;
    - uma lacuna da ficha marca só o rótulo que toca;
    - a regra do tipo de dano.
  - A suíte inteira e `npm run build` estão no commit.

## Parte 3 — Estilos viáveis, prováveis e a efetividade ✅

- **A efetividade, medida (`StyleRatingModel`, puro, e `ThreatProfileService.rate`).** Ela vem das mesmas lutas da
  parte 2.
  - Cada luta guarda a **margem de vida**: a fração de vida que sobra ao time do campeão menos a do outro time, com
    morto valendo 0. Cada luta vale 50 + 50 × a margem.
  - Guarda também a vida final, o empate e o tempo até o primeiro abate (este para a parte 4).
  - Três partes, com os pesos do seed (`perfis_ameaca_7_3h.yml › efetividade`, EST), reescalados sobre as partes
    medidas:
    - **duelos**: as fases de rota, peso 0,45;
    - **equipe**: o meio e o fim de jogo, peso 0,35;
    - **nota da build**: a nota robusta (`nota_builds`) da build do caminho do estilo, peso 0,20. A build é a
      progressão até o minuto 20, no arquétipo do propósito, com a página do estilo. Só entra no orçamento completo,
      uma por estilo.
  - O intervalo é a média ± 1,96 erro padrão das lutas (oponentes × sementes). As partes somam os erros em quadratura.
  - `RULES` foi para 4. As lutas são determinísticas: os perfis da parte 2 não mudaram com a nova medida.
- **A probabilidade, observada:** o peso do estilo da parte 1 inclinado por duas fontes.
  - O peso já vinha dos propósitos e das páginas das builds salvas, da Descoberta e das partidas reais, essas só pela
    contagem.
  - **A parte da rota na meta:** a presença em cada rota sobre a do campeão, mais 0,05, no lugar do fator de rota da
    parte 1.
  - **As builds salvas lidas pelo propósito:** (as do propósito + 1) / (a média + 1).
  - Não há builds da meta chinesa importadas (`meta_build` vazia nos dois bancos): essa fonte fica vazia, e a tela diz
    o que inclinou.
- **Viável, armadilha e aposta:**
  - **viável:** o topo do intervalo do estilo não fica abaixo da base do intervalo do melhor estilo por mais que o
    limiar (6 pontos, EST);
  - **armadilha:** provável (a partir de 20%) e não viável;
  - **aposta:** viável, rara (até 10%) e a até 3 pontos do melhor.

  O motivo sai em palavras, com os números.
- **A vitória real da meta** fica ao lado, por rota. A calibração da 21.b não existe em nenhum dos dois bancos
  (`aprendizado › calibracao`), então é só o lado a lado, e a tela diz isso.
- **Na tela** (Relatórios › Estilos e perfis), colunas novas:
  - Efetividade (com o intervalo, "viável" ou "N abaixo do melhor", e o destaque; as partes ao passar o mouse);
  - Observada;
  - Vitória real (meta).

  Embaixo, de onde veio a probabilidade.
- **O lote completo** dos 9 campeões levou **492 s**: 3229 tarefas, das quais 54 notas de build de ~20–35 s cada. Os
  lotes agora rodam as lutas primeiro e as notas no fim.
- **O que a medida mostrou (7.3h, 13/12/2026):**

  | campeão | estilo mais provável (observada) | efetividade | melhor estilo | destaques | vitória real (meta) |
  |---|---|---|---|---|---|
  | Malphite | Suporte · Trocar e recuar · Aperto (33%) | 58,2 (55,0–61,4) | Barão · Trocar e recuar · Aperto, 62,5 | — | 51,6% |
  | Sett | Troca longa · Agilidade nos Pés (69%) | 46,5 (41,6–51,5) | Segurar · Agilidade, 56,1 | — | 50,5% |
  | Darius | Barão · Troca longa · Conquistador (62%) | 63,7 (59,2–68,1) | Selva · Troca longa, 73,9 | aposta: Selva · Segurar (4%) | 51,1% / 53,9% |
  | Teemo | Barão · Troca longa · Agilidade (42%) | 62,9 (60,0–65,7) | Meio · Segurar, 65,3 | — | 51,9% |
  | Ziggs | Entrar na janela · Guardião (62%) | 70,4 (67,3–73,6) | Segurar · Guardião, 72,6 | apostas: Segurar (9%), Trocar e recuar · Aperto (0%) | 47,5% |
  | Zed | Entrar na janela · Guardião (52%) | 43,6 (37,2–49,9) | Segurar · Guardião, 51,1 | aposta: Segurar (8%) | 49,3% |
  | Vayne | Troca longa · Primeiro Ataque (62%) | 41,8 (37,4–46,2) | Cutucar na janela · Cometa, 50,7 | aposta: Cometa (0%) | 47,6% |
  | Soraka | Dano sustentado · Troca longa (48%) | 45,7 (40,2–51,1) | Trocar e recuar · Aperto, 50,6 | aposta: Aperto (0%) | 52,8% |
  | Ornn | Barão · Trocar e recuar · Aperto (56%) | 47,6 (42,8–52,4) | Dano contínuo · Segurar · Suserano, 51,0 | aposta: esse (0%) | — |

  - Com o limiar de 6 pontos e os intervalos largos, quase tudo é viável: só o Darius com Aperto não é (14 abaixo do
    melhor). Nenhuma armadilha apareceu.
  - O caso mais perto de armadilha é o Sett: o estilo de 69% fica 9,6 pontos abaixo do melhor, mas os intervalos se
    tocam.
  - O plano "Segurar" é o melhor em 4 dos 9 campeões e aparece pouco nas fontes. Isso conta das IAs (que ganham mais
    trocando menos) tanto quanto do campeão: fica como achado para o usuário, sem mexer.
  - A simulação e a meta real não andam juntas: Ziggs 70 contra 47,5% reais, Vayne 42 contra 47,6%. É por isso que a
    vitória real fica ao lado e não se mistura.
  - **Achado sobre a parte 1:** a meta põe o Ornn 100% no Suporte, mas os estilos dele são do Barão, pela rota do
    perfil do campeão. Por isso não há vitória real ao lado para ele. Um próximo passo é tirar as rotas dos estilos da
    meta quando ela existir; isso não foi feito aqui, porque muda as chaves e todas as lutas.
- **Testes:** `StyleRatingModelTest`:
  - o intervalo encolhe com mais lutas;
  - os pesos se reescalam sobre as partes medidas;
  - provável e fraco é armadilha, raro e forte é aposta, e a probabilidade soma 1;
  - um estilo mal medido mas perto segue viável pelo intervalo;
  - as inclinações mexem na probabilidade.

## Parte 4 — Respostas medidas a cada perfil ✅

- **O experimento controlado (`ResponseService`):**
  - o duelo da fase `rota_fim` da parte 2 (minuto 8, rota do mapa inteiro), com o mesmo par, o mesmo estado e as
    mesmas sementes;
  - meu campeão no seu estilo mais provável naquela rota, contra cada outro campeão da mesma lista de oponentes (5 por
    rota, 100 pares);
  - uma vez como é e uma vez com cada resposta. `ThreatProfileService.duel` é a luta da parte 2 com um "muda o meu
    lado" antes de começar.
- **As candidatas** estão em `respostas_candidatas_7_3h.yml` (EST), descritas pelo efeito. O código não cita nome: elas
  são achadas no catálogo.
  - **Runa essencial:** as que abrem uma janela de plano e as das páginas conhecidas, até 4.
  - **Secundária:** as 2 mais usadas.
  - **Feitiço:** troca o 2º pelos do Rift que o campeão não leva.
  - **Bota:** a de mais armadura, ou de mais RM.
  - **1º item:** de armadura, de RM ou de vida.
  - **Corta-cura (`feridas`) e corta-escudo:** o item terminado com o efeito, o mais parecido com os itens do campeão.
  - Um item troca o primeiro item terminado que o campeão segura (sem um, o mais caro), e a bota troca a bota. O item
    e o custo ficam nas medidas.
- **As medidas:** o Δ de pontos (50 + 50 × a margem de vida), das vitórias, da vida que sobra e do tempo até o
  primeiro abate. Cada uma é a média nas sementes de cada par.
- **A nota da build** só ficou para o caso do usuário e não foi medida nesta rodada: são ~25 s por build, vezes 4
  variantes, vezes 7 campeões. Fica pendente.
- **A receita (`ResponseModel`, puro):**
  - por perfil do adversário (cada rótulo das rotas e o tipo de dano, da parte 2) e por grupo meu (classe ·
    propósito · plano);
  - **entra** quando o Δ médio ≥ 3 pontos, o intervalo (1,96 erro padrão dos pares) não cruza zero e ela melhora em
    ≥ 60% dos pares;
  - **ruim** pelo mesmo critério com o sinal trocado;
  - menos de 3 pares: sem veredito;
  - os pares que discordam ficam listados.
- **O arquivo gerado:** `respostas_7_3h.yml`, com a evidência (pares, Δ, intervalo, vale em, outras medidas) e a data.
  O bloco `a_mao` é do usuário e nunca é sobrescrito; o teste reescreve o arquivo com uma linha à mão dentro.
- **O lote rápido:** as 2 sementes levaram **814 s**.
  - Primeiro, os perfis de 29 campeões (os oponentes e os do caso), cerca de 8 min.
  - Depois, 4526 lutas de resposta, 0 falhas.
  - O lote retoma pelas chaves em `resposta_luta`.
- **A tela:** Relatórios › Estilos e perfis, embaixo. Tem o lote, a receita filtrável por veredito e perfil (os pares
  que discordam ao passar o mouse) e o caso do usuário.
- **O que a medida mostrou (7.3h, 13/12/2026, orçamento rápido):**
  - 1641 combinações (perfil × grupo × resposta):
    - 71 entram;
    - 14 são ruins;
    - 587 são neutras;
    - 969 têm poucos pares. Cada grupo tem poucos campeões: 5 por rota.
  - **Entram mais:**
    - Incendiar (10);
    - bota de armadura (9);
    - bota de RM (8);
    - Fantasma (7);
    - corta-cura (6);
    - Curar (6);
    - Exaustão (5);
    - 1º item de vida (4).
  - **Ruins:**
    - 1º item de RM contra adversários físicos, para tanques que seguram: −14,7 pontos;
    - Flash no lugar do 2º feitiço para atiradores: −7,8 em 20 pares;
    - corta-escudo para tanques.
  - **Cuidado com o feitiço, um achado da medida e não uma regra:** Fantasma, Golpear, Incendiar e Teleporte dão o
    mesmo Δ (+19,7) para os magos de dano contínuo contra sustento. O cérebro não usa esses feitiços no duelo de rota,
    então o Δ é o de tirar o 2º feitiço original. A resposta "feitiço" mede a perda do que estava lá tanto quanto o
    ganho do novo. Fica anotado para o usuário; a parte 8 não muda isso.
- **O caso do usuário:** "Aperto dos Mortos-Vivos + corta-cura + Botas Galvanizadas de Aço", para Darius, Malphite,
  Jax, Fiora, Sett, Garen e Ornn no Barão. Os oponentes do caso, pela parte 2, são todos "contato repetitivo", quase
  todos com sustento e físicos.

  | resposta | Δ em todos os pares (44) | Δ contra o perfil do caso (25) |
  |---|---|---|
  | as três juntas | +2,7 (−2,6 a 8,0) | +0,7 (−7,5 a 8,8) |
  | só o Aperto | −1,1 (−1,9 a −0,2) | −0,5 (−1,4 a 0,4) |
  | só o corta-cura | +2,5 (−1,9 a 6,8) | **+5,7 (−0,8 a 12,3)** |
  | só a bota | +4,1 (−1,1 a 9,3) | +3,2 (−4,4 a 10,8) |

  - **A medida não confirma a receita inteira:** as três juntas não passam do limiar, e o intervalo cruza zero.
  - **O corta-cura é o que mais rende contra o perfil do caso:** +5,7, o dobro do que rende contra todos. Isso combina
    com o motivo do exemplo, de que o corta-cura vale quando o adversário se sustenta. Mas o intervalo ainda toca zero.
  - **O Aperto sozinho piora um pouco contra todos:** o intervalo fica abaixo de zero. A ideia de que "o Aperto vale
    porque o próprio jogador troca de perto" não apareceu no minuto 8, contra estes oponentes.
  - **A bota ajuda, sem certeza.**
  - Com 3 sementes (orçamento completo), os intervalos estreitam. Essa é a próxima medida que vale a pena.
- **Testes:** `ResponseModelTest`:
  - uma resposta sem efeito dá Δ 0, fica de fora, e o arquivo sai com a receita vazia;
  - um ganho firme entra e uma perda firme fica como ruim;
  - uma resposta mista lista os pares que discordam, e poucos pares ficam sem veredito;
  - a parte escrita à mão sobrevive à reescrita.

## Parte 5 — O cartão "Como jogar" ✅

- **O que é:** um cartão por fase (Rotas, Meio de jogo, Fim de jogo).
  - As frases são modelos do seed `como_jogar_7_3h.yml` (pt e en), preenchidos com números já medidos (`HowToPlayModel`,
    puro).
  - Um modelo que pede um campo sem medida não vira frase: nada de texto livre.
  - Cada frase guarda a sua medida (fonte, lutas ou pares, média, intervalo, medido ou EST). Um clique na frase mostra
    essa medida.
- **As frases, na ordem:**
  - **plano:** só na primeira fase. Vem do `planos_7_3h.yml` e é EST.
  - **ritmo:** troca média, trocas por minuto, tempo colado. Das lutas de perfil da parte 2.
  - **resultado:** vence e sobrevive. Das lutas de perfil da parte 2.
  - **efetividade:** a nota do estilo, da parte 3. Duelos na rota; equipe no meio, sem repetir no fim, que é a mesma
    medida.
  - **ameaça:** os rótulos do adversário na fase e o tipo de dano.
  - **respostas:** até 3 da receita da parte 4, só na rota (foi lá que a receita foi medida); a de maior |Δ| primeiro.
    "entra" diz o ganho; "ruim" diz "evite".
  - **sem medida:** quando a fase não teve lutas.
- **O estilo, nesta ordem:**
  - a chave pedida (página do campeão: um cartão por estilo viável);
  - senão, o estilo mais provável com a fundamental da página (a build, o ramo da guia, o aliado no Draft);
  - senão, o mais provável do campeão, marcado "(provável)".
- **As respostas** saem do `respostas_7_3h.yml` que o lote da parte 4 escreve (`ResponseModel.read`), sem medir de novo.
  - Medir a receita inteira de novo levava cerca de 3 min; ler o arquivo leva menos de 1 s.
  - Com adversário, entram só as linhas do grupo do campeão contra o perfil de rota do adversário; sem adversário,
    as do grupo contra qualquer perfil.
- **Onde aparece** (`HowToPlayCard.jsx`, `GET /api/como-jogar`, só local):
  - **Build › Runas e feitiços:** o estilo pela página da build.
  - **Relatórios › Campeão:** um cartão por estilo viável, com a rota no título (Darius tem o mesmo estilo no Barão
    e na Selva).
  - **Guias:** "como jogar" em cada caminho, com a página do ramo (o passo "runas" da guia).
  - **Draft e partida:** painel "Como jogar" com o aliado escolhido contra o inimigo da mesma rota.
- **Conferido na cópia do banco:**
  - Darius pela build (Conquistador): rota com 24 lutas, vence 62,5%, efetividade 60,6 (51 a 70,2).
  - No Draft, Ornn (provável, Aperto dos Mortos-Vivos) contra Mordekaiser: o perfil "contato repetitivo · explosão;
    dano físico + mágico" e duas respostas ruins (1º item de RM −6,3; Ímpeto Gradual −3,1).
  - O ramo de uma guia de Ornn com Suserano do Gelo leu o estilo desse ramo.
  - O primeiro cartão de um campeão leva cerca de 14 s (as lutas de perfil dele e do adversário); depois fica em cache.
- **Testes:** `HowToPlayModelTest`:
  - a rota soma as duas fases pelas lutas;
  - uma fase sem lutas diz que não tem medida;
  - um modelo sem o seu campo fica de fora;
  - a resposta neutra fica de fora, e a de maior |Δ| vem primeiro;
  - a receita escrita volta igual pelo `read`.

## Parte 6 — Guias e Arena ✅

- **Duas condições novas** (`Guide.holds`):
  - `adversario_perfil`: perfis separados por vírgula, qualquer um deles;
  - `inimigos_perfil`: quantos inimigos têm um deles.
  - O perfil de um inimigo é o da parte 2 na rota (rótulos e tipo de dano), as mesmas chaves que a receita usa.
  - É lido só quando uma condição pede (`Guide.profileOf`, uma vez por inimigo), com cache de 10 min por campeão
    em `GuideService.profileReader`.
  - Sem leitor (a versão pública), a condição é falsa.
  - As duas entram em `Guide.DRAFT`: o draft as decide.
- **O bloco `pre_partida`, opcional:** linhas de runas e feitiços por condição.
  - Lido em ordem: vale a primeira linha cuja condição vale; uma linha sem condição sempre vale.
  - Sem linha que valha, ficam a página e os feitiços da build.
  - Guarda-se na coluna nova `build_guide.pre_partida` (schema v47). As guias antigas não têm o bloco e abrem e leem
    iguais.
  - Um passo "runas" da árvore, quando o caminho tem, vem depois e prevalece.
- **Quem usa a página do ramo:**
  - `GuideService.resolve` (a leitura dá `preMatch` e `spells`);
  - `Guide.reducePre` junto do `reduce`: as linhas do draft decididas; as de ouro e minuto ficam para o jogo;
  - o espelho em JS (`guideShape.js`: `holds`, `preMatch`, `reducePre`, `DRAFT`), com paridade pela fixture
    `frontend/test/guia-pre-partida.json` (60 casos);
  - as duas avaliações:
    - `GuideService.evaluate`: as linhas dividem cada caminho como uma condição sem frequência;
    - `GuideMeasureService.matrix`: cada caso com a linha que lê; o rótulo ganha "· pré-partida: …".
- **`GuideAssembly`:**
  - tenta as condições de perfil dos casos (adversário e inimigos, 1 a 3);
  - a montagem (`GuideAssemblyService`) traz a receita do grupo do campeão, pelo estilo da página da build.
  - **Respostas de item e bota** viram candidatas (o núcleo com o item da resposta, até 3), medidas nos casos como as
    outras. Ficam com o mesmo critério: cobertura de 10 a 90%, ganho de 3 pontos, até 4 ramos.
  - **Respostas de página e feitiço** viram linhas de pré-partida, com `adversario_perfil` = o perfil da linha da
    receita.
    - Entram onde o perfil cobre de 10 a 90% dos casos: a maior Δ primeiro, uma por perfil, no espaço que os ramos
      deixam até 4.
    - O ganho de 3 pontos é o limiar da própria receita, que já as mediu. O porquê fica na nota da linha.
- **O relatório da guia** ganhou a seção "Os ramos e o porquê":
  - cada ramo com a condição, o que compra no lugar do núcleo e a nota nos casos que o leram;
  - de onde vem o perfil, quando há condição de perfil;
  - as linhas de pré-partida com o porquê (modelos em `relatorio_guia_7_3f.yml`).
- **A guia na Arena:** `ArenaModel.Slot.guideId`, e o seletor "Guia" no lutador da Arena.
  - É lida contra os campeões do outro lado (`ArenaService.GuideReader`, `GuideService.read`). O adversário de rota é
    o do mesmo lugar no outro lado, senão o primeiro.
  - A ordem, a página e os feitiços dela substituem os da build.
  - Sem plano escolhido, vale o plano do estilo mais provável com aquela fundamental (`StyleService.withKeystone`).
  - Vale para o 1 x 1 e o 5 x 5 da tela da Arena. O Laboratório usa o mesmo preparo de cenário, mas ainda não tem o
    seletor.
  - Na calibração, o "e se" com guia (`WhatIfService`) lê a guia reduzida contra os adversários reais, perfis
    incluídos, e usa a linha de pré-partida.
- **A partida simulada:**
  - uma vaga com guia recebe a ordem, a página e os feitiços dela;
  - sem estilo de rota, recebe o do plano da página (`planos_7_3h.yml › estilo_rota`, EST);
  - a releitura ao vivo também lê os perfis.
- **Conferido na cópia do banco:**
  - Uma guia de Darius foi lida contra Garen e Jax ("contato repetitivo": a linha com Aperto dos Mortos-Vivos) e contra
    Teemo ("explosão · sustento": sem linha).
  - Na Arena, contra Irelia (sem perfil medido), ficou com a build "(guia …)" e o plano Troca longa da página.
  - O relatório no orçamento rápido (32 lutas) explicou o ramo: Coração Congelado no lugar do Manto da Meia-noite
    quando o adversário tem explosão, nota 63 em 16 casos (núcleo 58).
  - A guia de teste foi apagada depois.
- **Testes:**
  - `GuidePreMatchTest`:
    - a guia antiga lê igual;
    - a mesma guia contra dois perfis lê ramos diferentes;
    - o perfil é lido uma vez e só quando preciso;
    - a primeira linha que vale e o draft que reduz;
    - a montagem tenta os perfis;
    - a fixture do espelho.
  - `frontend/test/guidePreMatch.test.mjs`: a paridade em JS.

## Parte 7 — Em todo o app ✅

- **Etiquetas do perfil:** o perfil de ameaça do estilo mais provável, ao lado do retrato.
  - Mostram os rótulos da fase "rotas" e o tipo de dano. Um toque abre as fases, os números das rotas e os outros
    estilos.
  - Componente `components/ProfileTags.jsx`, que agora também guarda `ProfileText`, `Measures` e `Rating`, antes da
    página Estilos e perfis.
  - Os pedidos dos campeões na tela vão juntos (`profileTags.js`, um pedido a cada 30 ms) para
    `GET /api/etiquetas-perfil?campeoes=`.
  - Aparecem em:
    - Draft e partida: cada cartão, e o resumo do time;
    - Builds: a prévia da build;
    - Build: o cabeçalho;
    - Atlas: os dois lados da execução;
    - Arena: cada lutador;
    - a partida real (Rodada 29): a tabela de jogadores;
    - o site: os cartões de campeão e a página do campeão.
- **`ThreatProfileService.tags`:**
  - Só campeões com luta guardada no patch. Os outros não têm etiqueta, e nenhum perfil é calculado à toa.
  - Cache por campeão, até mudarem as lutas guardadas ou passarem 30 min.
  - Um perfil leva cerca de 1 s (6 s com a suíte rodando junto). Por isso as etiquetas de todos são aquecidas em segundo
    plano depois da partida do app; com 27 campeões perfilados, ficaram prontas em menos de 40 s.
- **Filtros por perfil, estilo e plano** nas listas de campeões:
  - o seletor de campeão da build;
  - a grade do draft;
  - a lista do site.
  - Perfil = um rótulo da rota. Estilo = o propósito; plano = o plano de jogo de algum estilo viável (ou de qualquer um,
    se nenhum for viável). A parte pura está em `profileSummary.js`, testada por `npm test`.
- **Draft:**
  - **Resumo de cada time por fase** (`TeamProfileSummary`). Ex. medido no jogo salvo 1: "Rotas: 2 de 5 físicos ·
    1 de 5 mágicos · 2× explosão (3 sem perfil)".
  - **A receita como dica** (`TipsService`, tipo `perfil`, chave `receita`), contra o adversário de rota: "Adversário de
    rota contato repetitivo físico → Aperto + … (receita: +Δ pontos em n pares, grupo)".
    - Vale para o grupo do campeão aliado, pelo estilo da fundamental que ele leva, senão o mais provável.
    - Ornn contra Mordekaiser no jogo 1 não tem resposta que entra (só as ruins da parte 5), então essa dica não aparece
      lá.
  - **Contra-escolha:**
    - O perfil é mais uma entrada da punição (`DraftModel.punishes`): `contra.perfis: 0.15` × 1 quando um rótulo do
      perfil de quem pune vence um rótulo de quem é punido (`contra.perfis_vencem` em `draft_7_3f.yml`, EST).
    - Isso se soma à vantagem medida e às mecânicas, sem substituí-las.
    - O draft lê só as etiquetas já aquecidas (`tagsIfReady`), como as mecânicas: antes disso, nenhum perfil conta.
- **Dicas ao vivo** (`tip.perfil.pede`): o que cada rótulo do perfil do inimigo pede, numa frase do seed por rótulo
  (`dica` / `dica_en` em `perfis_ameaca_7_3h.yml`, EST). Ex. contra Mordekaiser: "contato repetitivo: evite trocas
  longas na rota; ele vence a troca repetida. Troque curto e saia."
- **Página do campeão:**
  - todos os estilos com a efetividade e o intervalo, a probabilidade, o destaque (armadilha / aposta) e o perfil de
    cada fase;
  - depois, os cartões "como jogar" dos estilos viáveis.
- **Exportação pública:**
  - `PublicExporter` escreve na cópia a tabela `public_profile`: as etiquetas de todos os perfilados (`tag:<campeão>`)
    e a receita (`receita`).
  - A etiqueta (`ThreatProfileService.Tag`) carrega só o que a Arena mediu e o seed diz. Não carrega:
    - `pageSources` (as contagens de partidas reais e de builds);
    - `notes`;
    - o dano real (`real`);
    - as builds por propósito.
  - `perfil_luta` e `resposta_luta` saem da cópia (`DROPPED`), e as tabelas das partidas reais já saíam.
  - `ProfileTagsController` (`/api/etiquetas-perfil` e `/receita`) funciona nos dois modos: lê `public_profile` quando o
    banco é uma exportação, senão calcula. Está no `PublicApi`, e `tools/site_estatico.py` grava os dois arquivos.
- **Testes:**
  - `ProfileTagsExportTest`: a etiqueta sem as contagens reais, nenhuma etiqueta sem perfil, `DROPPED`;
  - `DraftModelTest`: o perfil como entrada pesada no seed, sem tirar a vantagem medida;
  - `frontend/test/profileSummary.test.mjs`.
- **Conferido na cópia do banco (backend-r28):**
  - Draft e partida, jogo salvo 1: as etiquetas em cada cartão, o resumo dos dois times, o toque com as fases de Ornn
    e a dica de Mordekaiser.
  - O cabeçalho da build de Darius.
  - O filtro "cutucada" no seletor (Leona, Ziggs).
  - A página do campeão de Darius: seis estilos, com "★ aposta" no Segurar da Selva.
- **Corrigido no caminho:**
  - Um ciclo de importação (ChampionPicker ↔ ProfileTags) fazia o Vite recarregar sem parar.
    `loadChampions` foi para `championList.js`.
  - As etiquetas apertavam o nome no cartão da partida; agora ficam numa linha própria.

## Parte 8 — Fechamento ✅

- **Testes** (o que o prompt pede e onde está):

  | pedido | teste |
  |---|---|
  | o rótulo é determinístico com o mesmo seed e as mesmas sementes | `ThreatProfileTest.theLabelsAreDeterministic` |
  | corpo a corpo + cura sai "contato repetitivo · sustento" | `ThreatProfileTest.aMeleeChampionThatHealsReadsRepeatedContactAndSustain` |
  | resposta sem efeito dá Δ zero e não entra na receita | `ResponseModelTest.aResponseWithNoEffectGivesZeroAndStaysOut` |
  | guia antiga, sem `pre_partida`, lê igual | `GuidePreMatchTest` |
  | a mesma guia na Arena contra dois perfis lê ramos diferentes; uma build lê igual | `GuideArenaProfileTest` (novo) |
  | dois estilos (página de troca × de cutucada) com perfis diferentes | `ThreatProfileTest.twoStylesOfTheSameChampionReadTwoProfiles` |
  | `pre_partida` no espelho JS bate com o Java | `frontend/test/guidePreMatch.test.mjs` (fixture de 60 casos) |
  | a exportação não leva as contagens das partidas reais | `ProfileTagsExportTest` |

  - **`GuideArenaProfileTest`:**
    - Roda a Arena de verdade (1 x 1, 4 s) com a mesma guia de Ornn contra Darius ("contato repetitivo") e contra Ziggs
      ("cutucada").
    - Os perfis vêm de uma tabela do teste (`GuideService.profileOverride`), porque o banco de teste não tem lutas de
      perfil.
    - A leitura da guia aparece no resultado (`FighterStats.guide`, novo e só descritivo, fora da impressão digital das
      lutas): "…cutucada: não" e a linha de pré-partida contra Darius; "…cutucada: sim" e nenhuma linha contra Ziggs.
    - Sem guia, a mesma build lê igual contra os dois.
- **A tabela de perfis por fase.** São os 10 campeões perfilados mais frequentes nas partidas do usuário (74
  partidas), com o Malphite. Os mais frequentes de todos (K'Sante 31, Sylas 15, Lulu 14, Jhin 13) ainda não têm luta de
  perfil e ficam de fora. Tudo medido na cópia do banco (backend/data/r28), patch 7.3h, 13/12/2026, rótulos EST:

| campeão | nas partidas | estilo mais provável | rotas | meio de jogo | fim de jogo |
|---|---|---|---|---|---|
| Ornn | 24 | Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | contato repetitivo · escapista · explosão; físico + mágico | escapista · iniciador · contato repetitivo; físico + mágico | escapista · contato repetitivo · sustento (cura); físico + mágico |
| Kai'Sa | 21 | Dano sustentado por ataques · Troca longa · Ritmo Fatal | explosão; físico | — | — |
| Ezreal | 14 | Dano sustentado por ataques · Troca longa · Conquistador | explosão; físico | — | — |
| Nami | 13 | Dano sustentado por ataques · Troca longa · Ímpeto Gradual | explosão; físico + mágico | — | — |
| Darius | 12 | Duelista de rota lateral · Troca longa · Conquistador | contato repetitivo · explosão · sustento (cura); físico | contato repetitivo · sustento (cura) · explosão; físico | contato repetitivo · sustento (cura) · explosão; físico |
| Lux | 12 | Dano sustentado por ataques · Troca longa · Ímpeto Gradual | DPS sustentado; físico + mágico | — | — |
| Ahri | 10 | Dano sustentado por ataques · Troca longa · Agilidade nos Pés | sustento (cura) · explosão; físico + mágico | — | — |
| Jinx | 10 | Dano sustentado por ataques · Troca longa · Guardião | explosão; físico | — | — |
| Mordekaiser | 8 | Dano contínuo por habilidades · Troca longa · Agilidade nos Pés | contato repetitivo; físico + mágico | — | — |
| Malphite | 3 | Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | sustento (escudo) · iniciador · explosão; físico + mágico | sustento (escudo) · contato repetitivo · iniciador; mágico | sustento (cura) · contato repetitivo · iniciador; mágico |

  - "—" = a fase não foi medida. Estes campeões só rodaram o orçamento rápido, que mede as fases de rota; Ornn,
    Darius e Malphite rodaram o completo.
  - **A conferir pelo usuário:**
    - o estilo mais provável de Nami, Lux e Ahri sai "Dano sustentado por ataques", pelo propósito que a parte 1 leu
      das builds salvas;
    - Kai'Sa sai só "física".

- **Os estilos dos mesmos campeões** (a efetividade da parte 3, com o intervalo; a probabilidade; viável; o destaque):

| campeão | estilo | rota | efetividade (intervalo) | probabilidade | viável | destaque |
|---|---|---|---|---|---|---|
| Ornn | Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | Barão | 47,6 (42,8–52,4) | 56% | sim | — |
| Ornn | Dano contínuo por habilidades · Troca longa · Suserano do Gelo | Barão | 47,6 (42,8–52,5) | 1% | sim | — |
| Ornn | Linha de frente que inicia · Segurar · Suserano do Gelo | Barão | 48,9 (45,2–52,6) | 30% | sim | — |
| Ornn | Linha de frente que inicia · Troca longa · Suserano do Gelo | Barão | 46,8 (42,0–51,6) | 12% | sim | — |
| Ornn | Dano contínuo por habilidades · Segurar · Suserano do Gelo | Barão | 51,0 (46,2–55,7) | 0% | sim | aposta |
| Ornn | Dano contínuo por habilidades · Cutucar na janela · Cometa Arcano | Barão | 44,9 (40,5–49,3) | 0% | sim | — |
| Kai'Sa | Dano sustentado por ataques · Troca longa · Ritmo Fatal | Dragão | 39,1 (34,3–43,9) | 62% | sim | — |
| Kai'Sa | Dano sustentado por ataques · Segurar · Ritmo Fatal | Dragão | — | 37% | não | — |
| Kai'Sa | Dano sustentado por ataques · Cutucar na janela · Cometa Arcano | Dragão | — | 0% | não | — |
| Kai'Sa | Dano sustentado por ataques · Trocar e recuar · Aperto dos Mortos-Vivos | Dragão | — | 0% | não | — |
| Ezreal | Dano sustentado por ataques · Troca longa · Conquistador | Dragão | 34,7 (31,9–37,6) | 57% | sim | — |
| Ezreal | Dano sustentado por ataques · Segurar · Conquistador | Dragão | — | 34% | não | — |
| Ezreal | Dano sustentado por ataques · Entrar na janela · Conquistador | Dragão | — | 8% | não | — |
| Ezreal | Dano sustentado por ataques · Cutucar na janela · Cometa Arcano | Dragão | — | 0% | não | — |
| Ezreal | Dano sustentado por ataques · Trocar e recuar · Aperto dos Mortos-Vivos | Dragão | — | 0% | não | — |
| Nami | Dano sustentado por ataques · Troca longa · Ímpeto Gradual | Suporte | 59,9 (49,8–69,9) | 46% | sim | — |
| Nami | Dano sustentado por ataques · Segurar · Ímpeto Gradual | Suporte | — | 27% | não | — |
| Nami | Controle e proteção · Segurar · Ímpeto Gradual | Suporte | — | 16% | não | — |
| Nami | Dano sustentado por ataques · Entrar na janela · Ímpeto Gradual | Suporte | — | 7% | não | — |
| Nami | Controle e proteção · Cutucar na janela · Cometa Arcano | Suporte | — | 3% | não | — |
| Nami | Dano sustentado por ataques · Trocar e recuar · Aperto dos Mortos-Vivos | Suporte | — | 0% | não | — |
| Darius | Duelista de rota lateral · Troca longa · Conquistador | Barão | 63,7 (59,2–68,1) | 62% | sim | — |
| Darius | Duelista de rota lateral · Troca longa · Conquistador | Selva | 73,9 (71,9–75,8) | 15% | sim | — |
| Darius | Duelista de rota lateral · Segurar · Conquistador | Barão | 68,4 (64,0–72,7) | 16% | sim | — |
| Darius | Duelista de rota lateral · Segurar · Conquistador | Selva | 73,3 (71,5–75,1) | 4% | sim | aposta |
| Darius | Duelista de rota lateral · Trocar e recuar · Aperto dos Mortos-Vivos | Barão | 59,8 (54,9–64,6) | 3% | não | — |
| Darius | Duelista de rota lateral · Cutucar na janela · Cometa Arcano | Barão | 64,2 (60,5–67,9) | 0% | sim | — |
| Lux | Dano sustentado por ataques · Troca longa · Ímpeto Gradual | Meio | 62,6 (52,7–72,4) | 26% | sim | — |
| Lux | Dano sustentado por ataques · Segurar · Ímpeto Gradual | Meio | — | 16% | não | — |
| Lux | Rajada · Entrar na janela · Ímpeto Gradual | Meio | — | 16% | não | — |
| Lux | Dano sustentado por ataques · Troca longa · Ímpeto Gradual | Suporte | — | 39% | não | — |
| Lux | Rajada · Cutucar na janela · Cometa Arcano | Meio | — | 4% | não | — |
| Lux | Dano sustentado por ataques · Trocar e recuar · Aperto dos Mortos-Vivos | Meio | — | 0% | não | — |
| Ahri | Dano sustentado por ataques · Troca longa · Agilidade nos Pés | Meio | 81,7 (73,5–89,8) | 47% | sim | — |
| Ahri | Dano sustentado por ataques · Segurar · Agilidade nos Pés | Meio | — | 28% | não | — |
| Ahri | Dano contínuo por habilidades · Troca longa · Agilidade nos Pés | Meio | — | 17% | não | — |
| Ahri | Dano sustentado por ataques · Entrar na janela · Agilidade nos Pés | Meio | — | 7% | não | — |
| Ahri | Dano contínuo por habilidades · Cutucar na janela · Cometa Arcano | Meio | — | 1% | não | — |
| Ahri | Dano sustentado por ataques · Trocar e recuar · Aperto dos Mortos-Vivos | Meio | — | 0% | não | — |
| Jinx | Dano sustentado por ataques · Troca longa · Guardião | Dragão | 30,8 (24,8–36,7) | 62% | sim | — |
| Jinx | Dano sustentado por ataques · Segurar · Guardião | Dragão | — | 37% | não | — |
| Jinx | Dano sustentado por ataques · Cutucar na janela · Cometa Arcano | Dragão | — | 0% | não | — |
| Jinx | Dano sustentado por ataques · Trocar e recuar · Aperto dos Mortos-Vivos | Dragão | — | 0% | não | — |
| Mordekaiser | Dano contínuo por habilidades · Troca longa · Agilidade nos Pés | Barão | 36,4 (24,9–47,8) | 38% | sim | — |
| Mordekaiser | Duelista de rota lateral · Troca longa · Agilidade nos Pés | Barão | — | 45% | não | — |
| Mordekaiser | Dano contínuo por habilidades · Troca longa · Agilidade nos Pés | Selva | — | 2% | não | — |
| Mordekaiser | Dano contínuo por habilidades · Segurar · Agilidade nos Pés | Barão | — | 9% | não | — |
| Mordekaiser | Dano contínuo por habilidades · Cutucar na janela · Cometa Arcano | Barão | — | 2% | não | — |
| Mordekaiser | Duelista de rota lateral · Trocar e recuar · Aperto dos Mortos-Vivos | Barão | — | 3% | não | — |
| Malphite | Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | Suporte | 58,2 (55,0–61,4) | 33% | sim | — |
| Malphite | Linha de frente que inicia · Segurar · Ímpeto Gradual | Suporte | 52,0 (48,7–55,2) | 32% | sim | — |
| Malphite | Linha de frente que inicia · Troca longa · Ímpeto Gradual | Suporte | 59,3 (55,6–62,9) | 13% | sim | — |
| Malphite | Linha de frente que inicia · Trocar e recuar · Aperto dos Mortos-Vivos | Barão | 62,5 (58,7–66,3) | 11% | sim | — |
| Malphite | Linha de frente que inicia · Segurar · Ímpeto Gradual | Barão | 59,2 (53,9–64,5) | 11% | sim | — |
| Malphite | Linha de frente que inicia · Cutucar na janela · Cometa Arcano | Suporte | 52,8 (49,9–55,7) | 1% | sim | — |

- **A receita do caso do usuário:** "Aperto dos Mortos-Vivos + corta-cura + Botas Galvanizadas de Aço", contra rotas
  "contato repetitivo", quase todas com sustento e físicas (Darius, Malphite, Jax, Fiora, Sett, Garen e Ornn no Barão).
  Medido na parte 4:
  - as três juntas: +0,7 contra o perfil do caso, intervalo cruzando zero. **Não entram na receita.**
  - o que mais rende é o corta-cura sozinho: +5,7 (−0,8 a 12,3);
  - depois a bota: +3,2;
  - o Aperto sozinho não muda nada: −0,5.

  A guia pode levar isso como linha de pré-partida e ramo (parte 6), mas a montagem só põe o que passa do limiar
  medido.
- **O tempo gasto** (pelo relógio dos commits, 13/12/2026):

  | parte | commit | hora |
  |---|---|---|
  | 0 | 7016575 | 03:03 |
  | 1 | f41973d | 03:35 |
  | 2 | e850b88 | 04:11 |
  | 3 | d1cb234 | 04:34 |
  | 4 | 4d40a84 | 05:05 |
  | (pedido do usuário: a tela da partida real) | 7a4c27d | 08:04 |
  | 5 | 4570cf0 | 08:31 |
  | 6 | 69b9ac2 | 08:49 |
  | 7 | 37f116b | 09:37 |
  | 8 | o commit desta parte (suíte: 700 testes, 0 falhas; npm test 31/31) | ~10:30 |

  - Entre a parte 4 e a 5 vieram o pedido da tela da partida e uma pausa pelo limite de uso.
  - As suítes completas levam de 20 a 30 min cada e rodaram em segundo plano, junto com o trabalho.
- **Fechamento:**
  - `CLAUDE.md` com a Rodada 28;
  - a linha 12 da `fila-domingo.md`;
  - as entradas `backend-r28` / `frontend-r28` saem do `.claude/launch.json`, que não é versionado.
  - Nada foi enviado (sem push).
