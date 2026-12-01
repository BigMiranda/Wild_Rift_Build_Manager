# Rodada 23 — Draft e partida (etapa Partida): posição no mapa, conselho da situação e leitura de prints

> Prompt para o Claude Code, no branch `main`, **depois das Rodadas 20.b, 21 e 22**. Leia o `CLAUDE.md` e os docs das
> rodadas 10, 12, 20, 20b e 21 (os estilos como entrada da IA); os scripts `tools/mapa_minimapa.py` e `tools/capturas_receitas.py` (leitura de imagem já usada no projeto); e o **coletor do histórico** (`tools/coletor/LEIA-ME.md`, `telas.yml`, `coletor.py`), feito em 01/12/2026.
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

Mesma regra da Rodada 20: a ferramenta é para quem assiste. Durante a partida ela usa só o que o usuário informa
(cliques e prints que ele mesmo tira) e não mostra recompensas. **Fora da partida**, por decisão do usuário em
01/12/2026, há uma exceção: o coletor do histórico (`tools/coletor/`), que percorre por adb, numa conta secundária, as
partidas **já terminadas** da conta principal e salva as telas do fim de cada uma. Ele nunca roda durante uma partida
do usuário e nunca existe na versão pública.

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

## Parte 3 — Leitura de prints e das partidas coletadas
**Leitor local em Python** (`tools/ler_print.py`), com numpy e Pillow (o OpenCV não está instalado nesta máquina; o
coletor já resolve o casamento de modelo em numpy, reaproveite). O app não ganha dependência. O backend chama o script
por subprocesso, só na versão local, ou o usuário roda pela linha de comando.

**Duas entradas, um só leitor:**
- **Partidas coletadas** (`capturas/coletadas/<AAAA-MM-DD_HHMMSS>/`): o `manifesto.json` já diz o que cada arquivo
  mostra (tela, visão, jogador, coluna e o título dela), então o leitor não precisa adivinhar a tela. As coordenadas são
  as de `tools/coletor/telas.yml` (resolução 2756 x 1268, escaladas para outras). Exemplo completo:
  `capturas/casos-leitor/2026-12-01_020352` (todas as dicas e a aba Progresso) e `capturas/casos-leitor/2026-12-01_023609`
  (só as dicas úteis), copiadas para fora de `coletadas/`, onde a limpeza de 60 dias não chega; os títulos das colunas
  estão em `capturas/casos-leitor/titulos`.
- **Prints avulsas** que o usuário tira (placar TAB, carregamento, minimapa, detalhes do histórico): o leitor primeiro
  diz qual tela é e qual detalhe está aberto, depois lê.

**O resultado é um registro compacto, não as prints.**
- **Por partida:** `dados.json` na pasta, com o leitor, a versão e a confiança de cada campo. Ele também marca a partida
  como lida, o que a limpeza usa.
- **No banco local:** tabelas novas, numa migração do `SchemaManager`:
  - a partida: data e hora, duração, resultado, placar, patch;
  - os 10 jogadores: campeão, rota, KDA, ouro, dano, itens, runas, feitiços e cada número das abas;
  - os eventos do gráfico: diferença de ouro e de EXP por minuto, abates e objetivos com o minuto e a equipe.
- **Exportação** para CSV e Parquet (`tools/aprender/`), ao lado das amostras simuladas da Rodada 21.b, para as
  análises e o aprendizado de máquina.
- **As prints são backup temporário:** o coletor as apaga depois de 60 dias (`retencao_dias` na configuração do
  usuário) e guarda só o manifesto. Se o leitor mudar, o comando "reler" refaz o `dados.json` de toda pasta que ainda
  tem prints.

**O que ler de cada tela coletada** (cada número com a sua confiança):
- **Linha do histórico** (`00`): data e hora da partida, KDA, ouro, itens. Ela também é a chave contra duplicatas.
- **Placar** (`01`): duração, abates por equipe, resultado, e de cada jogador:
  - nome, KDA, ouro, pontuação e MVP/SVP;
  - os dois feitiços: um ao lado do KDA, o Flash no começo da linha de itens;
  - a runa fundamental e os itens.
- **Dados** (`10`, 7 visões): os números e as % de cada coluna, com os títulos de `telas.yml`.
- **Dicas das barrinhas** (`11`, só as colunas úteis; tabela no LEIA-ME do coletor):
  - o dano a cada inimigo, separado em físico, mágico e verdadeiro (barras coloridas: meça a proporção de cada cor);
  - o dano sofrido de cada inimigo;
  - cura e escudos;
  - as fontes de ouro;
  - controle forte e leve;
  - dragões, Barão, Ancião e Arauto (participou e roubou);
  - quem abateu quem;
  - dano a torres e à base;
  - as sentinelas.
- **Runa** (`20`) e **Item** (`30`): os números de cada runa e de cada item, por jogador. Grave como medidas reais e use
  na calibração com a realidade da Rodada 21.b.
- **Gráfico** (`40`, `41`): o toque não abre dica. Leia:
  - a diferença minuto a minuto pela posição dos pontos, com a escala pelos rótulos do eixo;
  - os totais de ouro das equipes no topo;
  - a trilha de baixo: abates e objetivos com o minuto e a equipe pela cor, e os dragões no topo pelo ícone (os ícones
    da Rodada 21.a).
- **Progresso** (`50`): por padrão não é coletada, porque repete as colunas da aba Dados (por par de rota e somadas
  por equipe). Se uma pasta a tiver (`--com-progresso`), use-a só para conferir as somas.

**Regras de leitura:**
- **Números:** modelos de dígito recortados dos próprios prints (a fonte do jogo é fixa), não OCR genérico. Os
  separadores de milhar são pontos.
- **Nomes de jogadores:** guarde o recorte, não o texto. Leia o texto só se der com segurança.
- **Campeões:** os retratos usam skins. Identifique pelo ícone de habilidade, pelos feitiços ou pela página de Runa; se
  não der, peça a confirmação na tela, sem palpite forçado.

O que havia sobre as telas avulsas continua valendo:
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
  - As abas **Gráfico** e **Progresso** já existem nas partidas coletadas.
  - **Tela de status do campeão** (modo de treino, prints `01` a `04`, `21` e `22`): campeão, nível e os 18 status.
    - **Conferidor de status:** ao ler um print desta tela, o app compara com o seed (campeão + nível + itens e runas
      informados) e mostra as diferenças.
    - Se o print é "sem itens" e diverge, propõe a correção do seed com a fonte do print, para o usuário aprovar.
    - Assim cada print que o usuário tirar confere um campeão. É o jeito de achar outros casos como o do Ornn sem
      depender de revisão manual.
- **Telas que faltam:** se faltar uma tela ou um detalhe, liste quais prints pedir ao usuário, ou proponha o passo no
  `telas.yml` do coletor.
- **Primeiro exemplo de detalhes do histórico:**
  - `capturas/ao-vivo/placar-ornn-akshan.png` (também em `medidas-2026-11-24/00d`);
  - o gabarito dos itens está em `docs/casos/caso-ornn-21min-akshan.yml`;
  - os campeões, depois que o usuário confirmar.
  - **Os retratos do print usam skins:** o casamento com os retratos do PC falhou. Para os campeões, use o casamento
    por ícone das habilidades ou feitiços, quando aparecerem; senão, peça a confirmação na tela. Não force um palpite.
- 🎯 **Testes:** os prints de exemplo viram casos, com o gabarito escrito à mão no teste. Taxa de acerto por campo
  registrada (ícones, dígitos, posições).

## Parte 4 — Importar as partidas do fim: prints avulsas e o coletor
Na tela **Draft e partida** (só na versão local), uma área "Fim da partida" com duas formas de trazer uma partida:

- **Enviar prints:** colar, arrastar ou escolher as telas do fim da partida que o usuário tirou (placar, Dados, Runa,
  Item, Gráfico, Progresso). O leitor da Parte 3 identifica cada uma, mostra campo a campo com a confiança e o usuário
  confirma antes de gravar.
- **Coletar do celular:** um botão que roda `tools/coletor/coletor.py coletar` como tarefa em segundo plano (o sino de
  `tasks.js`, com o progresso por partida), depois o leitor e a importação. Antes, um aviso que só libera o botão com a
  caixa marcada. Texto (pt; faça o en):

  > **⚠ Coleta automática pelo celular. Use por sua conta e risco.**
  >
  > Este recurso **controla o seu celular** pela depuração USB. Ele abre o Wild Rift numa **conta secundária**, entra
  > no histórico da sua conta principal e toca nas telas de cada partida para salvar os dados.
  >
  > - **É contra os Termos de Serviço da Riot**, que proíbem programas que automatizam o jogo. A conta usada na coleta
  >   pode ser **suspensa ou banida**. A punição pode alcançar também o **aparelho e a sua conexão (IP)**, atingindo
  >   outras contas jogadas neles, inclusive a principal.
  > - **A depuração USB dá a este computador controle total do celular.** Ligue-a só para a coleta e desligue depois.
  > - **Nunca use durante uma partida sua.** Enquanto a coleta roda, não mexa no celular.
  > - É um **processo invasivo**: só continue se você sabe o que está fazendo e aceita esses riscos.
  >
  > ☐ Entendo os riscos e quero continuar  ·  [Cancelar]  [Coletar]

  - **Antes de rodar, o botão confere e diz o que falta:** o adb, um celular autorizado, o Wild Rift em primeiro plano,
    a configuração com o link e as referências das telas.
  - O aviso volta a cada sessão do app, não só na primeira vez.
- **O link do perfil fica fora do projeto e do banco.** Ele fica em `%APPDATA%\wrbm-coletor\config.yml`, junto com a
  retenção das prints. A tela pode ajudar a preencher esse arquivo, mas nunca o grava no banco: o banco vai para a
  exportação pública.
- **Cada partida importada vira uma partida acompanhada "encerrada".** Ela alimenta:
  - o modelo de progressão (fonte `historico`, com peso no seed);
  - os casos reais da Rodada 22;
  - os exemplos das dicas;
  - a calibração da Rodada 21.b.
- A tela lista as partidas importadas, com o filtro por campeão e o resultado, e abre o registro de cada uma.

## Restrições
- Sem dependência nova no app.
- O leitor de prints e o coletor são ferramentas locais (como os outros scripts de `tools/`).
- **O único automatismo é o coletor:** fora da partida, sobre partidas já terminadas, chamado pelo usuário e com o
  aviso. Nada lê o cliente do jogo ao vivo.
- **Na versão pública:** nada de coletor, leitor nem botão. `PublicApi` não libera os endpoints, e o `PublicExporter`
  descarta as tabelas das partidas importadas (dados de outros jogadores).
- Textos em pt e en.
- Nenhuma regra cita campeão por nome no código.
