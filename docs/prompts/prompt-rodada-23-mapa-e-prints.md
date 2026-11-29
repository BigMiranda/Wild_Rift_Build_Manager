# Rodada 23 — Draft e partida (etapa Partida): posição no mapa, conselho da situação e leitura de prints

> Prompt para o Claude Code, no branch `main`, **depois das Rodadas 20.b, 21 e 22**. Leia o `CLAUDE.md` e os docs das
> rodadas 10, 12, 20, 20b e 21 (os estilos como entrada da IA); e os scripts `tools/mapa_minimapa.py` e `tools/capturas_receitas.py` (leitura de imagem já usada no projeto).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-23.md`.
>
> **Antes da Parte 3:** os prints de exemplo do usuário em `capturas/ao-vivo/`:
> - placar (TAB) com itens, ouro e KDA;
> - minimapa;
> - tela de carregamento;
> - detalhes de uma partida do histórico.
>
> Se a pasta estiver vazia, faça as Partes 1 e 2 e deixe a 3 com o pedido no doc.

Mesma regra da Rodada 20: a ferramenta é para quem assiste. Ela usa só o que o usuário informa (cliques e prints que
ele mesmo tira). Não lê a tela do jogo sozinha e não mostra recompensas.

## Parte 1 — Posições no mapa
- Na etapa **Partida** da tela "Draft e partida" (Rodada 20.b), o **mapa do Rift** (o desenho da Rodada 12) com os 10 campeões.
- O usuário toca num retrato e depois no mapa para posicionar, ou arrasta.
- Opcionais, por campeão:
  - a Vida em % (toque rápido: cheia, ¾, ½, ¼);
  - "sem Flash" e "sem ultimate", com o tempo em que foi usado.
- Objetivos no relógio: o próximo dragão, o arauto e o barão, pelos tempos de `objetivos_7_3d.yml` e pelos eventos
  informados.

## Parte 2 — "Qual a melhor forma de jogar agora?"
O usuário escolhe um aliado. O app avalia as opções e ordena pelo valor para o **time**, não só por não morrer.

**Opções** (lista e pesos no seed `situacoes_7_3f.yml`):
- **lutar:** a troca ou o all-in contra quem está perto;
- **fugir já:** o caminho para a torre ou para os aliados;
- **enrolar:** prender os inimigos perto de si pelo maior tempo, para o time cobrar em outro lado (objetivo, torre ou
  onda);
- **farmar a onda e sair:** pegar o ouro da onda antes de recuar ou de morrer;
- **morrer rápido:** se a morte é provável, morrer **agora** para renascer antes do próximo objetivo (barão ou dragão),
  pelo tempo de renascer (`renascer_base` + `renascer_por_nivel` do `macro_7_3d.yml`; confira os números do Wild Rift
  e marque `EST`);
- **morrer para a torre ou para tropas:** evitar entregar o abate e a participação a um carregador inimigo, ou um
  abate valioso.
  - Sem bounty visível, estime o valor do abate pelo KDA e pela vantagem de ouro informados.
  - Registre que é estimativa.

**Como avaliar:**
- **Luta local:** a Arena com mapa, a partir das posições, das Vidas, dos itens, dos níveis e das recargas
  informados.
  - Cada opção é a IA do campeão (Rodada 21) com o **estilo pedido** na entrada: agressivo (lutar), fugir, enrolar,
    farmar.
  - Nada de regra nova por modo: se um estilo não existir na IA, registre e use o Tático parametrizado só como
    reserva.
  - Algumas largadas, 10 a 20 s de luta.
- **Valor no mapa, convertido em ouro equivalente:**
  - ouro e XP entregues ou ganhos;
  - tempo morto e quanto dele cai sobre o próximo objetivo;
  - inimigos presos × segundos (o que o time ganha em outro lado, pela partida simulada se der, ou por tabela no
    seed);
  - a onda perdida ou ganha.
- **Saída:**
  - as opções ordenadas, com o valor e a frase do porquê. Ex.: "morrer agora: renasce aos 19:40, 20 s antes do barão;
    o abate vale pouco porque o Darius já está com 8/0";
  - a confiança, que é baixa quando as fichas envolvidas têm geometria `EST` ou quando faltam informações.
- 🎯 **Testes com situações montadas:**
  - 1 contra 3 longe da torre, com o barão em 40 s: "morrer rápido" ou "enrolar" à frente de "lutar";
  - 1x1 com vantagem de itens: "lutar" à frente;
  - carregador inimigo sem abates e o aliado sem fuga: "morrer para a torre" considerado.

## Parte 3 — Leitura de prints (precisa dos exemplos do usuário)
**Leitor local em Python** (`tools/ler_print.py`), com OpenCV, numpy e Pillow. Esses pacotes já são usados pelos
scripts de `tools/`; o app não ganha dependência. O backend chama o script por subprocesso, só na versão local, ou o
usuário roda pela linha de comando.
- **Placar (TAB):**
  - **Regiões fixas:** por resolução, calibradas nos prints de exemplo e guardadas num seed de layout (vários tamanhos
    de tela).
  - **Ícones:** campeões, itens, feitiços e runas, por casamento de modelo com os ícones de `seed/icones`,
    `seed/runas`, `seed/feiticos` e os retratos. Use várias escalas, como no `capturas_receitas.py`.
  - **Números:** ouro, abates, mortes, assistências e nível. Use modelos de dígito recortados dos próprios prints
    (a fonte do jogo é fixa), não OCR genérico.
  - Mesmo que o print mostre bounties, **não leia** essa região.
- **Minimapa:** os retratos dos campeões nas posições, pela cor do anel (azul ou vermelho) e pelo retrato, convertidos
  para as coordenadas do mapa (a calibragem do `mapa_minimapa.py`).
- **Tela de carregamento:** os 10 campeões, os feitiços e as runas mostradas. Preenche a etapa Carregamento (Rodada
  20.b), inclusive as rotas, se a tela as mostrar.
- **Na tela:**
  - "colar print" (Ctrl+V), arrastar ou escolher arquivo;
  - o resultado aparece campo a campo com a confiança;
  - o usuário confirma ou corrige antes de gravar, como na voz.
- **Telas de exemplo já disponíveis**, em `capturas/medidas-2026-11-24/`. O leitor primeiro diz **qual tela é** e
  **qual detalhe está aberto**, depois lê. Os prints `06` a `20` são de uma partida inteira:
  - **`06` — tela de carregamento:** 10 cartões (campeão, skin, elo, feitiços, fundamental) e o aviso do lado dos
    dragões e do Barão.
  - **`07` a `12` — replay:**
    - o relógio;
    - o ouro e os abates por time;
    - o minimapa;
    - os 10 retratos com nível, feitiços e fundamental;
    - a barra de linha do tempo com os eventos;
    - o placar de baixo com itens, KDA e ouro de cada um;
    - os timers de objetivo, como "00:18" ou "VIVO".
    - Seis momentos da mesma partida (0:10, 1:12, 5:41, 7:21, 10:36, 14:20) dão **a curva de ouro e de itens real por
      minuto**. Isso alimenta o ritmo de ouro da Rodada 19 e os casos da 22.
  - **`13` — replay com o detalhe de um campeão aberto:** ficha completa, habilidades com rank, runas, itens e ouro.
  - **`14` — placar final.**
  - **`15` a `18` — estatísticas, aba Dados, em quatro visões** (Geral, Equipe, Dano causado, Dano sofrido). O `18`
    tem a dica aberta ("Dano pré-mitigação causado por Campeões inimigos", por inimigo). O leitor identifica a visão
    pelo seletor do canto.
  - **`19` — aba Runa:** os números de cada runa do jogador selecionado. Ex.: Aperto 493 de dano, 321 de cura, +112 de
    Vida.
  - **`20` — aba Item:** os números de cada item. Ex.: Armadura de Espinhos 1.162 de dano mágico e 1.947 de
    regeneração reduzida.
  - **`19` e `20` são medidas reais do valor de runas e itens numa partida.** Grave-as na partida importada e use na
    calibração com a realidade da Rodada 21.b.
  - Faltam as abas **Gráfico** e **Progresso**: registre o pedido de prints.
  - **Tela de status do campeão** (modo de treino, prints `01` a `04`, `21` e `22`): campeão, nível e os 18 status.
    - **Conferidor de status:** ao ler um print desta tela, o app compara com o seed (campeão + nível + itens e runas
      informados) e mostra as diferenças.
    - Se o print é "sem itens" e diverge, propõe a correção do seed com a fonte do print, para o usuário aprovar.
    - Assim cada print que o usuário tirar confere um campeão. É o jeito de achar outros casos como o do Ornn sem
      depender de revisão manual.
- **O mapeamento sai só dos prints que o usuário tira.** Nada de automação do celular nem do cliente, nem mesmo fora da
  partida: os termos da Riot proíbem programas de automação que interajam com o jogo, para qualquer fim. Se faltar uma
  tela ou um detalhe, liste quais prints pedir.
- **Primeiro exemplo de detalhes do histórico:**
  - `capturas/ao-vivo/placar-ornn-akshan.png` (também em `medidas-2026-11-24/00d`);
  - o gabarito dos itens está em `docs/casos/caso-ornn-21min-akshan.yml`;
  - os campeões, depois que o usuário confirmar.
  - **Os retratos do print usam skins:** o casamento com os retratos do PC falhou. Para os campeões, use o casamento
    por ícone das habilidades ou feitiços, quando aparecerem; senão, peça a confirmação na tela. Não force um palpite.
- 🎯 **Testes:** os prints de exemplo viram casos, com o gabarito escrito à mão no teste. Taxa de acerto por campo
  registrada (ícones, dígitos, posições).

## Parte 4 — Importar partidas do próprio histórico por print
O mesmo leitor, para a tela de **detalhes de uma partida** do histórico do jogo. O usuário tira os prints e importa.
- Lê os 10 jogadores: campeão, rota, KDA, ouro, dano, itens, runas e feitiços, mais a duração e o resultado.
- Grava como uma partida acompanhada "encerrada". Isso alimenta o modelo de progressão (fonte `historico`, com peso no
  seed), os casos reais da Rodada 22 e os exemplos das dicas.
- Campo opcional no perfil do usuário: o **link de amigo** do Wild Rift (`wildrift.go.link/...FriendFinder...`). Só
  guardado e mostrado como atalho para abrir o perfil no celular. O app não acessa o link.

## Restrições
- Sem dependência nova no app.
- O leitor de prints é uma ferramenta local (como os outros scripts de `tools/`).
- Nada automatiza nem lê o cliente do jogo.
- Textos em pt e en.
- Nenhuma regra cita campeão por nome no código.
