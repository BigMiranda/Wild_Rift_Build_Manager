# Rodada 25 — Calibração dirigida: curas e escudos em aliados, o dano dos Especialistas e a Rek'Sai

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 24** (partidas reais e calibração) **e do patch
> 7.3h** (`prompt-patch-7-3h.md`). Leia o
> `CLAUDE.md` e os docs das rodadas 21.d (revisão das fichas), 23 (as dicas) e 24 (a calibração).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-25.md`.

## Por que agora
A Rodada 24 lutou 60 partidas reais confirmadas na Arena:
- o vencedor da luta acerta 73% (chutar o mais comum: 58%);
- a parcela de cada jogador no time, Spearman: dano 0,41, sofrido 0,52, cura e escudo 0,28. Ainda "não acompanha"
  (o critério é dano ≥ 0,5), então "Cada item de fora" ainda não diz nada do item;
- os vieses maiores: cura e escudo dos Controladores 19 pontos abaixo do real; dano dos Especialistas 7 abaixo.

**Uma causa provável já aparece nas fichas** (`kits_7_3g.yml`): 46 das 143 citam nas `lacunas` ou na `nota` uma cura,
escudo ou efeito em aliado que ficou de fora. Exemplos:
- Soraka ("as curas só nela");
- Janna, Karma, Lulu, Lux, Milio, Morgana, Nami, Senna e Sona, com o efeito nelas mesmas;
- Yuumi (D, "luta sozinha");
- Zilean, Rakan e Bardo.

O motor já sabe mirar um aliado: `alvo: aliado` (o de menor parcela de Vida no alcance) e `alvo: aliados`
(`Arena.buffTargets`). Só a W do Taric e a E da Janna usam isso. Então o −19 deve vir mais da ficha que do motor, e a
correção é, antes de tudo, preencher as fichas.

## Regras desta rodada (valem para todas as partes)
- **Separar o teste antes de mexer:** antes de qualquer mudança, separe o terço mais recente das partidas
  confirmadas, pela data, como **teste**, e registre os ids no doc. Todo o diagnóstico usa só as outras (o
  **ajuste**). O teste roda **uma vez**, na Parte 6. Com 60 partidas, ajustar e medir nas mesmas engana fácil.
- **A calibração aponta onde olhar; não escolhe números.** Todo valor novo de ficha vem:
  - do texto do jogo (`campeoes_7_3g.yml`);
  - das notas de patch;
  - de uma medida da Rodada 21.a;
  - ou de um print do usuário.

  Estimativa continua marcada `EST`. Proibido mexer num número só porque aproxima a parcela simulada da real.
- **Mecânica nova no motor só se servir a 2 fichas ou mais,** ou a uma ficha que aparece muito nas partidas do
  usuário. O resto vira lacuna registrada.
- **Nenhuma regra cita campeão ou item por nome no código.**
- **Os testes de ouro vão mudar.** Regrave-os uma vez por parte, com a lista das fichas que mudaram e o porquê.

## Parte 0 — A régua: linhas de base e o ruído
Antes de corrigir, saiba quanto 0,41 vale. Nas partidas de ajuste, deixando uma partida de fora por vez:
- **Linhas de base, sem simulador:**
  - a parcela média da classe do jogador (tirada das outras partidas), normalizada no time;
  - a parcela de ouro ou de EXP do jogador no time (o que a tela de Dados e a de EXP derem);
  - as duas juntas numa regressão linear pequena.
- **O ruído:**
  - o Spearman entre dois conjuntos de sementes do próprio simulador (o teto que a Arena consegue com ela mesma);
  - o intervalo de confiança do Spearman por bootstrap das partidas.
- **Como o Spearman é contado hoje:** juntando todos os jogadores ou dentro de cada time? Registre os dois. A
  ordem dentro do time é a que importa para "Cada item de fora".
- **Critério novo de "acompanha" (proposto; não aplicar sem a Parte 6):** dano ≥ 0,5 **e** acima da melhor linha de
  base, com o intervalo do bootstrap. Se a média da classe já der 0,6, o simulador a 0,41 está abaixo de um chute
  informado. Isso precisa aparecer na tela.
- Mostre na `CalibrationPanel` a linha de base ao lado do simulado e o intervalo.

## Parte 1 — O que o jogo conta em "Cura e escudo", e o que a Arena conta
A comparação só vale se as duas medidas forem a mesma coisa.
- **A Arena:**
  - hoje `curas = u.r.healed` e `escudos = u.r.shieldAbsorbed`. Confira:
    - se a cura conta o excesso (curar um aliado de Vida cheia);
    - se a cura própria (roubo de vida, Coração de Aço, regeneração) entra;
    - se o escudo é creditado **a quem deu** ou a quem recebeu, e se conta o valor dado ou o absorvido;
  - registre e, se preciso, separe as medidas (cura própria, cura em aliados, escudo dado, escudo absorvido).
    Nada muda nos golden só por renomear.
- **O jogo:** descubra pelos dados de ajuste o que entra. Exemplos:
  - atiradores com roubo de vida e sem cura em aliado: se a parcela deles é alta, a cura própria conta;
  - suportes de escudo (Lulu, Janna) contra os de cura (Soraka, Sona): a diferença diz se o escudo entra pelo valor
    dado.
  - Se as dicas da Rodada 23 (`medidas.dicas`) tiverem a barra de cura e escudo dividida, use.
- **Se os dados não decidirem:** escreva em `docs/prompts/pendencias-usuario.md` um teste curto para o usuário fazer
  à mão numa partida personalizada (ex.: comprar um item de roubo de vida, bater em tropas e ver se "Cura e escudo"
  sobe), com o que olhar no fim.
- Alinhe a medida da Arena com a do jogo e recalcule a calibração no ajuste. Registre quanto do −19 era só a medida.

## Parte 2 — As curas, escudos e efeitos em aliados nas fichas
- **A lista:**
  - refaça a lista das fichas com cura, escudo ou efeito em aliado nas `lacunas` ou na `nota` (eram 46 em 07/12);
  - ordene por quantas vezes o campeão aparece nas partidas confirmadas do usuário e, depois, por classe
    (Controladores primeiro).
- **Cada ficha:**
  - os efeitos em aliado pelo texto do jogo, com `alvo: aliado` ou `alvo: aliados`, o alcance e a duração;
  - tire a lacuna que foi resolvida;
  - suba a `qualidade` se a ficha inteira ficou coberta.
- **Mecânicas que hoje faltam,** pela regra acima (2 fichas ou mais, ou muito presente nas partidas):
  - **anexar a um aliado (Yuumi):** a Arena já tem "junta-se ao aliado mais próximo e não pode ser alvo"
    (`Arena`, perto de "Joins the nearest ally"). Ligue a ficha a isso antes de inventar outra coisa;
  - auras contínuas em aliados (Sona);
  - escudo de feitiço em aliado (Morgana);
  - estase ou não morrer em aliado (Bardo, Kindred, Zilean);
  - a ultimate num aliado (Lulu).
- **O cérebro:** confira quando o Automático (`AutoBrain`, `TacticalPolicy`) usa uma cura ou escudo em aliado.
  - Use quando o aliado perde Vida rápido ou fica abaixo de um limiar, ou no início de uma luta, para o escudo.
  - Não use a cada recarga: em aliado de Vida cheia é desperdício.
  - Os limiares ficam num seed.
  - Registre a cura desperdiçada (o excesso) por campeão no relatório.
- **Prova de vida** (`KitProofOfLife`): toda habilidade com `alvo: aliado`/`aliados` tem de curar ou proteger um
  aliado ferido num 2 contra 1. O teste falha se nada chega ao aliado.

## Parte 3 — O dano dos Especialistas e o dano por tipo
- **Especialistas:**
  - liste os Especialistas (classe do seed) das partidas de ajuste, com a parcela real e a simulada por partida;
  - olhe as lacunas deles: tropas e torretas, zonas no chão, dano ao longo do tempo, acúmulos;
  - corrija as causas gerais, pela regra de mecânica nova.
- **Dano por tipo, para todas as classes:** as dicas da Rodada 23 trazem o dano de cada jogador separado em físico,
  mágico e verdadeiro, e por inimigo.
  - Compare a divisão real com a simulada por campeão (só onde a dica foi lida).
  - Liste os 10 piores, com a causa provável. Exemplos: ficha que dá dano mágico onde o jogo dá físico, ou o dano
    verdadeiro que falta.
  - É um teste das fichas que não depende de a partida inteira caber numa luta.
  - Corrija o que tiver fonte.
- **Quem bateu em quem:** compare o dano por inimigo real com o simulado nas partidas de ajuste. É um teste do alvo
  que o cérebro escolhe. Só registre: mudar o cérebro por isso fica para outra rodada.

## Parte 4 — A ficha da Rek'Sai
Duas partidas confirmadas ficaram de fora por ela.
- Antes, confira que o adendo (`docs/prompts/adendo-reksai-2026-12-08.md`) e o `prompt-patch-7-3h.md` já entraram.
  A ficha sai com os números do 7.3h: VdM 350 (a Escavada soma 25 a 40) e os novos danos, recargas e cura. A
  página padrão não tem Inabalável.
- A ficha vem do texto do 7.3g (`campeoes_7_3g.yml`), com as duas formas: na superfície e escavada, trocadas pela W.
  Siga o padrão de `forma_inicial` do Jayce e do Gnar.
- Qualidade C basta. O que não couber vira lacuna (ex.: Sentido Sísmico, túneis).
- Prova de vida, impressão digital nova no golden e a classe do seed.
- Tire a Rek'Sai da lista de quem fica de fora na calibração.

## Parte 5 — Uma luta só no fim não é a partida inteira (experimento medido)
As parcelas reais cobrem a partida toda (rotas, trocas, objetivos); a Arena luta 40 s, 5 contra 5, no minuto final.
Parte do erro pode ser essa e nenhuma ficha a corrige. Nas partidas de ajuste, **no máximo 3 variantes**, decididas
antes de olhar o teste:
- **A.** como hoje: a luta de 5 contra 5 no fim;
- **B.** três lutas de 5 contra 5, a 1/3, a 2/3 e no fim da partida:
  - o nível de cada jogador pela curva de EXP;
  - os itens pela ordem do modelo de progressão (Rodada 19), até o ouro daquele minuto (a curva de ouro e a parcela
    de ouro do jogador);
  - tudo marcado `EST`;
- **C.** B mais as rotas no começo: um 1 contra 1 no topo e no meio e um 2 contra 2 no Dragão, com os pares pela
  rota lida.

Para cada variante: o Spearman e o erro de cada medida, o tempo por partida e o acerto do vencedor. Escolha pelo
ajuste. O peso de cada luta fica num seed, sem procurar o peso que mais acerta.

## Parte 6 — O teste, uma vez
- Rode a configuração final nas partidas de teste, **uma vez**.
- **Registre, lado a lado com o ajuste:**
  - as linhas de base;
  - os intervalos;
  - os vieses por classe;
  - as três medidas.
- **Na tela:**
  - aplique o critério novo de "acompanha" (Parte 0);
  - se o teste disser que acompanha, "Cada item de fora" vale para as partidas confirmadas;
  - se não, a tela diz onde ainda erra (medida e classe).
- O doc diz o que mudou e o que ficou de lacuna, e lista as fichas mexidas.
- **Ao fechar:**
  - o `CLAUDE.md` atualizado;
  - a linha desta rodada na `docs/prompts/fila-domingo.md`;
  - todos os testes rodados.

## Restrições
- **Stack:** Java 11 / Spring Boot 2.7, sem dependências novas. O Python fica em `tools/`, com o que já está
  instalado (numpy e o XGBoost da Rodada 24).
- **Só os dados já importados:**
  - não mexa no coletor;
  - não abra o jogo nem automatize o cliente.
- **Fora da exportação pública:** as partidas reais, as anotações, a calibração e tudo o que sai delas, como na
  Rodada 24.
- **Sem push.**
