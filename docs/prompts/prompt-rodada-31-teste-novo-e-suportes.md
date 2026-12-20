# Rodada 31 — Um teste novo com as partidas de depois de 12/12, e a cura e os escudos dos suportes

> Prompt para o Claude Code, no branch `main`. Leia o `CLAUDE.md` e os docs das rodadas 24, 25 (a régua, a divisão e
> o veredito), 28 (planos e o cérebro de proteger) e 29 (as abas Item e Runa, os números que o jogo contou).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-31.md`.

## Por que
A Rodada 25 terminou com "não acompanha": no teste (22 partidas), o dano simulado deu 0,50 de Spearman, contra 0,62 da
regressão por ouro e EXP. A cura dos Controladores ficou 15 pontos abaixo do real. Desde então o usuário confirmou umas
70 partidas que nenhum ajuste viu. Isso dá:
- um **veredito honesto** da configuração atual, em dados novos;
- uma amostra maior para ver se o "não acompanha" é real ou falta de partidas.

**O que o usuário explicou dos escudos (20/12)** é a base da Parte 3:
- **Os suportes dão escudo por precaução,** pelo perigo e não só pelo dano que já entrou. Ex.: um assassino que surge
  do nada, ou um mago soltando habilidades de longe.
- **Também dão escudo pela velocidade de movimento,** para ter presença no mapa. Com boa aceleração de habilidade e
  fonte de mana, o "peel" fica quase constante.
- **O jogo conta dois tipos de escudo:**
  - **"Dano bloqueado"** (ex.: Medalhão dos Solari): o que de fato absorveu;
  - **"Escudo concedido":** o que foi dado, mesmo que não absorva nada.
- **Um escudo que não absorve ainda vale:** desestimula a jogada inimiga e aplica efeitos. Ex.: o Turíbulo Ardente dá
  o bônus a quem recebeu o escudo, mesmo que o escudo não absorva.

## Parte 0 — A divisão nova, antes de mexer
- **Dois conjuntos novos:**
  - as partidas confirmadas depois da divisão da Rodada 25 (ids fora de `divisao.teste` e do ajuste de 12/12)
    formam o **teste 2**, separado pela data em duas metades: **2a** (as mais antigas) e **2b** (as mais novas);
  - os ids ficam no seed (`divisao.teste2a`, `divisao.teste2b`) e no doc.
- **O antigo teste da Rodada 25** já foi visto uma vez: ele **entra no ajuste**.
- **Partidas confirmadas daqui em diante** entram num conjunto "novas" e ficam fora desta rodada. Elas servem de
  teste da próxima.
- **A conta smurf:** a partida guarda a conta (`partida_importada.conta`). Registre quantas de cada conta há em cada
  conjunto. Nos relatórios, mostre o veredito também só com a conta principal, se a smurf for muitas.

## Parte 1 — O veredito da configuração atual em dados novos (uma vez)
- Rode a calibração atual (variante B, cura "dada", 3 sementes), **sem mudar nada**, no **2a**, uma vez.
- **O doc traz:**
  - o lado a lado com o ajuste e o teste da Rodada 25;
  - as linhas de base;
  - os intervalos pelo bootstrap;
  - os vieses por classe;
  - e com o ajuste + o teste antigo + o 2a juntos, o intervalo de cada medida, para ver se ele estreitou.
- **Depois disso, o 2a entra no ajuste.** O **2b fica guardado até a Parte 5.**
- A tela mostra o veredito de cada conjunto com o número de partidas.

## Parte 2 — O que o jogo contou, item a item e runa a runa
As abas Item e Runa do fim da partida já são lidas (Rodada 29, `estatisticas.py`): "Causou 2.719 de Dano Físico", "O
escudo absorveu", "Bloqueou", "Cura"...
- **Junte por item e runa,** nas partidas de ajuste, o que o jogo contou contra o que a Arena conta para o mesmo item
  na luta da calibração. Escala: por minuto de partida e pela parcela no time. Prioridade para os itens e runas de cura
  e escudo dos suportes: Medalhão dos Solari, Redenção, Turíbulo Ardente, Guardião, Revestimento...
- **Classifique cada número pelo que o jogo escreve:**
  - **absorvido/bloqueado** (o que entrou);
  - **concedido** (o que foi dado);
  - **causado / curado.**

  Ponha o tipo no seed de itens e runas (`conta: absorvido | concedido | causado`). A Arena passa a medir os dois
  lados de cada escudo: o concedido e o absorvido.
- **"Cura e escudo" no Dados:**
  - confira, com estes números, se a soma da tela de Dados bate com o concedido ou com o absorvido de cada fonte;
  - a pendência da Lulu e da Soraka (`pendencias-usuario.md`) continua; use os dados se eles decidirem antes.
- **A tabela dos 10 itens e runas mais fora** (simulado ÷ real), com a causa provável, vai no doc.

## Parte 3 — Escudo por precaução, por velocidade e o peel constante
O cérebro de proteger (Rodada 25, Parte 2) hoje cura e protege **por dano já recebido** ou no começo da luta. Acrescente,
com os pesos e limiares no seed (`ia_cuidar_*.yml` ou o que existir):
- **Precaução pelo perigo:** proteger o aliado mais exposto quando:
  - um inimigo de explosão (perfil da Rodada 28) entra no alcance dele, ou aparece de fora da visão;
  - um inimigo conjura uma habilidade de dano em direção a ele;
  - ele está sob controle;
  - ele é o carregador do time (o maior dano previsto) e há ameaça perto.
- **Velocidade e presença:** nos escudos e bônus que dão velocidade de movimento (texto da ficha), usar para encostar
  ou fugir com o time, e não só para absorver.
- **O peel quase constante:** com aceleração de habilidade e mana suficientes (a reserva de mana dos planos da Rodada
  28), manter o escudo ou o bônus no carregador ao sair da recarga, enquanto houver ameaça a uma distância (seed).
- **O efeito do item no escudo concedido:** confira que os efeitos que pegam carona num escudo ou numa cura são aplicados
  mesmo que o escudo não absorva nada. Ex.: o Turíbulo Ardente (velocidade de ataque e o dano ao atacar do aliado), a
  Redenção, o Medalhão. Se algum só aplica quando absorve, corrija.
- **Não desperdiçar:** sem ameaça e sem nada a ganhar (velocidade, item), não protege. O relatório da luta mostra o
  escudo dado, o absorvido e o motivo de cada um (dano, perigo, velocidade, peel, item).
- 🎯 **Testes:**
  - um suporte de teste com escudo e o Turíbulo protege o atirador quando um assassino surge a 600 de distância, antes
    de qualquer dano, e o atirador recebe o bônus do item;
  - sem ameaça, ele não gasta o escudo;
  - com mana abaixo da reserva, ele não mantém o peel constante.

## Parte 4 — A partida inteira para quem cura e protege
Os suportes curam e protegem a partida toda, e a calibração luta três momentos de 40 s.
- **Fora das lutas:** meça um componente "fora das lutas" para cada jogador, com uma sequência curta de trocas na rota
  do Dragão (2 contra 2, com a política nova da Parte 3), nos minutos da fase de rotas. Ele é somado às três lutas, com
  o peso do tempo de rota no seed.
- **Variantes,** no máximo 3, decididas antes de olhar o 2b:
  - **B:** como hoje;
  - **B + fora das lutas;**
  - **B + fora das lutas + a política nova da Parte 3 desligada** (para separar o efeito do cérebro do efeito do
    tempo).
- **Escolha pelo ajuste:** o Spearman da cura e o viés dos Controladores, sem perder o dano e o sofrido. Mostre o custo
  de tempo.

## Parte 5 — O teste 2b, uma vez
- Rode a configuração final no **2b**, uma vez.
- **O doc traz:**
  - o lado a lado: ajuste, 2a (a configuração antiga) e 2b (a nova);
  - as linhas de base;
  - os intervalos;
  - os vieses por classe, com o Controlador em destaque;
  - o veredito pelo critério da Rodada 25.
- **Ponto de parada** (da `docs/proposta-site-enxuto.md`): se o dano continuar abaixo da conta simples de ouro e EXP
  pelo intervalo inteiro, registre isso como a 2ª rodada seguida. O simulador passa a ser tratado como ferramenta de
  laboratório até nova decisão do usuário: os ramos gerados por IA e a Arena no site ficam esperando.
- **Ao fechar:**
  - o `CLAUDE.md` atualizado;
  - a linha desta rodada na `fila-domingo.md`;
  - a pendência do Lulu/Soraka atualizada.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão ou item por nome no código: o tipo de cada número fica no seed.
- **Só os dados já importados:**
  - não mexa no coletor;
  - não abra o jogo nem automatize o cliente.
- **Fora da exportação pública:** as partidas reais e tudo o que sai delas.
- Sem push.
