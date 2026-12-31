# Coletor do histórico de partidas

Abre o perfil da conta principal num celular ligado por USB (com a conta secundária logada no jogo) e salva, de cada
partida ainda não coletada, todas as telas do fim da partida. Ele só abre telas, toca e tira print, como uma pessoa
faria. Não lê a memória nem a rede do jogo e não joga.

> Isto vai contra os termos da Riot, que não permitem automação do cliente. O risco recai sobre a conta secundária e
> pode chegar ao aparelho; quem decidiu correr esse risco foi o dono do projeto (01/12/2026). O resto da ferramenta
> continua sem tocar no jogo; o coletor é um script à parte que só roda quando você o chama.

## O que precisa

- O `adb` do Android SDK (`%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`, achado sozinho; ou `ADB=<caminho>`), a
  depuração USB ligada e o computador autorizado no celular.
- Python com `numpy`, `Pillow` e `pyyaml`.
- A configuração, **fora do projeto** (ela tem o link do seu perfil): `%APPDATA%\wrbm-coletor\config.yml` no Windows,
  `~/.config/wrbm-coletor/config.yml` nos outros, ou o caminho em `COLETOR_CONFIG`:

  ```yaml
  link_perfil: https://wildrift.go.link/?type=FriendFinder&params=<o id do perfil>&adj_t=...
  serial: <só se houver mais de um celular ligado>
  retencao_dias: 60       # depois disso as prints são apagadas
  contas:                 # outras contas suas (abaixo)
    smurf: https://wildrift.go.link/?...
  colegas:                # contas de quem deu permissão (abaixo)
    Fulano: https://wildrift.go.link/?...
  ```

- As referências das telas (`tools/coletor/referencias/`, fora do git), recortadas uma vez de três prints do próprio
  celular: a lista de partidas no topo, o placar de uma partida e a tela de Estatísticas.

  ```
  python tools/coletor/coletor.py referencias lista.png placar.png estatisticas.png
  ```

## Como usar

Com o jogo aberto no saguão, na conta secundária, e o celular ligado:

```
python tools/coletor/coletor.py coletar                  # as partidas novas (para na primeira já coletada)
python tools/coletor/coletor.py coletar --todas --ler    # todas as contas da configuração, lendo cada partida enquanto coleta a próxima
python tools/coletor/coletor.py coletar --colegas --limite 20    # só as contas dos colegas, até 20 partidas de cada um
python tools/coletor/coletor.py coletar --conta smurf --conta Fulano     # só estas, nesta ordem
python tools/coletor/coletor.py coletar --dicas essenciais       # só as dicas que os relatórios usam (também: uteis, todas, nenhuma)
python tools/coletor/coletor.py coletar --todos-os-tipos # também as que não são ranqueadas (abaixo)
python tools/coletor/coletor.py coletar --historico --limite 20   # desce a lista atrás das antigas, até a mais antiga já coletada
python tools/coletor/coletor.py coletar --historico --ate-o-fim  # desce a lista inteira, também abaixo da mais antiga coletada
python tools/coletor/coletor.py coletar --devagar 1.5    # celular lento: todas as esperas x 1,5
python tools/coletor/coletor.py limpar                   # apaga as prints com mais de 60 dias (o coletar já faz isso)
python tools/coletor/coletor.py coletar --recoletar --limite 60  # também de novo as coletadas antes das correções
python tools/coletor/coletor.py coletar --com-som        # sem deixar o jogo mudo enquanto coleta (o normal é mudo; o som volta no fim)
python tools/coletor/coletor.py som                      # devolve o som do jogo, se uma coleta caiu no meio
python tools/coletor/coletor.py medir --visao geral --calibrar   # na tela de Estatísticas: cronometra uma visão
```

**Recoletar:** `--recoletar` coleta de novo as partidas já coletadas antes de 02/12/2026 22:50, quando o coletor ainda
salvava às vezes a dica anterior com o nome da barra seguinte (o dano pré-mitigação dos inimigos 2 e 3 se perdia) e
era quase três vezes mais lento. Desce a lista como `--historico` e, no caminho, também coleta as que faltam.
`--recoletar 2026-12-05` ou `--recoletar 2026-12-05T18:00` usa outro corte: o que conta é quando a pasta mais nova da
partida foi coletada (o `coletado_em` do manifesto, ou o nome da pasta). A pasta antiga fica e o índice ganha a nova;
o app trata as duas pastas como uma partida só, e a nova não é recoletada uma terceira vez. Em 02/12/2026 eram 33
partidas para recoletar e umas 16 que faltavam: umas 3 h 20 min no total (cerca de 4 min cada).

## O motor rápido (22/12/2026)

Medido no celular do mapeamento, por partida, com as mesmas telas salvas:

| dicas | antes | agora |
|---|---|---|
| `uteis` (umas 150; o padrão nas suas contas) | 233 s | 109 s |
| `essenciais` (umas 50; o padrão nas dos colegas) | não existia | 54 s |
| `nenhuma` | não medido | 30 s |

Com `--ler`, a leitura das prints (17 a 25 s por partida) corre ao lado da coleta da partida seguinte.

O tempo ia embora em um comando do adb por toque, em prints de 0,86 s e em esperas fixas. Agora um programa pequeno roda
no celular enquanto o coletor trabalha (`agente/Agent.java`, enviado para `/data/local/tmp` e iniciado pelo adb com
`app_process`: não instala app, não pede root e acaba junto com o coletor). Ele faz o que o `input` e o `screencap` já
faziam, sem abrir um processo a cada vez: toca, olha a própria tela e devolve a print quando ela **para de mudar**. Assim
não há espera chutada, e uma fila inteira de dicas vai num pedido só.

- `motor.py` é a conversa com ele; `rapido.py`, as mesmas etapas de `coletor.py` por esse caminho. As pastas saem com os
  mesmos arquivos e nomes.
- Uma dica leva ~0,5 s (antes 1,22 s), e é quase só a animação do jogo: ela aparece aos 0,23 s e só fica parada aos
  0,48 s. Pegar a print antes, no fim da animação, dava 0,36 s por dica, mas uma em 147 saiu ainda transparente e perdeu
  as linhas; por isso `ritmo.dica` em `telas.yml` espera ela parar de vez.
- Cada dica é conferida: a caixa tem de estar onde a dica daquela barra abre. As que não abriram são tocadas de novo, mais
  devagar; a que continuar fora do lugar fica marcada `suspeita` no manifesto.
- Depois das dicas de uma visão, a tabela tem de estar igual à print guardada; se os números ainda contavam, a visão é
  refeita.
- O `manifesto.json` ganhou `etapas` (os segundos de cada tela), `motor`, `dicas` e `ouro_da_linha`.
- Se o motor não começar (outro Android, por exemplo), o coletor avisa e segue pelos comandos do adb. `--sem-motor`
  força esse caminho.
- `agente.jar` vai no repositório para ninguém precisar do SDK. Mudou o `Agent.java`? `python tools/coletor/agente/compilar.py`
  (um teste confere que o jar é o do fonte). `python tools/coletor/motor.py` cronometra as prints.

**Qualidade, contra as coletas antigas das mesmas partidas** (6 partidas, 22/12/2026): os números lidos foram os mesmos,
menos uns poucos em que a leitura **antiga** estava errada (conferidos na print: "29.114" lido como 29,1; um retrato
trocado numa dica). Campeões, itens, runas e feitiços iguais; um item a mais, que a leitura antiga não tinha visto.

### Deixar rodando sozinho

- **Várias contas numa execução**, uma depois da outra. Se a lista de uma não abre, as outras seguem, e o resumo do fim diz
  onde parou.
- **O fim da lista é visto pelas linhas (27/12/2026):** no fim o jogo faz a lista quicar, e o coletor tomava isso por mais
  linhas e rolava sem parar. Agora ele compara a data e a posição das linhas: se não mudaram em duas roladas, acabou.
- **Uma tela que não veio não derruba a coleta:** o coletor joga fora a partida pela metade, abre o perfil de novo pelo
  link e continua; depois de duas falhas na mesma partida, pula ela; depois de três seguidas, desiste da conta.
- **A economia de energia do jogo** (a tela que escurece sozinha) é reconhecida, e um toque a tira.
- **Conta principal logada no celular: ele para** antes de tocar no histórico, porque o risco recai sobre a conta logada
  (`--mesmo-na-principal` segue mesmo assim).
- **De quem é o perfil aberto:** na primeira vez, o coletor guarda a imagem do nome de cada conta em
  `%APPDATA%\wrbm-coletor\perfis\`; depois confere. Um link que não abriu deixaria o perfil anterior na tela, e as partidas
  dele entrariam com o nome errado.
- Um coletor por vez no celular (`coletor.trava`), e uma pasta interrompida no meio é apagada na execução seguinte.

## Antes do motor: as esperas medidas (02/12/2026)

Vale para `--sem-motor`. Até 02/12/2026 uma partida levava uns 11 minutos; com as esperas medidas passou a uns 4:

| etapa | antes | depois |
|---|---|---|
| print | 1,8 s (PNG feito no celular) | 0,86 s (os pixels crus por `gzip -1`); 0,54 s só a faixa de linhas onde a dica pode estar |
| esperas de uma dica | 0,6 s para abrir + 0,6 s depois de fechar | 0,3 + 0,1 s |
| toques | um comando adb cada | o toque que fecha a dica anterior, o toque na barra, a espera e a print num comando só |
| salvar em WebP | 1,1 s por tela inteira, no meio da coleta | ao lado, enquanto o celular trabalha |
| uma dica | ~4,3 s | 1,22 s |

**A aba Dados conta os números e as barras até ~1,1 s depois de trocar de visão:** uma print tirada antes disso dá células
erradas e estraga o recorte de todas as dicas da visão. Por isso o coletor relê as linhas da tabela até nada mudar antes de
usar a print. Comparar telas reduzidas não vê essa contagem; resolução cheia vê (duas telas paradas diferem em 0 pixels).

Ele para sozinho, sem tocar em mais nada, se outro app estiver na frente; a última tela inesperada
fica em `capturas/coletadas/ultimo-erro.png`. Uma notificação (uma mensagem do WhatsApp, por exemplo) tira
o jogo do primeiro plano por alguns segundos: ele espera até 30 s, sem tocar em nada, e só para se o jogo não voltar.
Deixar o celular no modo Não perturbe evita até essa espera. A partida interrompida não entra no índice: na próxima
execução ela é coletada de novo, numa pasta nova.

## O que salva

Uma pasta por partida em `capturas/coletadas/<AAAA-MM-DD_HHMMSS>/` (a hora da coleta) com um `manifesto.json` que diz
o que cada arquivo mostra. As prints são **backup temporário**: ficam em WebP (qualidade 90, lê igual ao PNG e ocupa
um décimo) e são apagadas depois de `retencao_dias` (60 por padrão, na configuração), ficando o manifesto. O que fica
de verdade são os dados que o leitor da Rodada 23 tira delas (`dados.json` e o banco local). A limpeza não toca em
`capturas/casos-leitor/`: lá ficam as prints dos gabaritos dos leitores e as das leituras que você denunciou na tela da
partida (`casos-leitor/denuncias/<pasta>/`, com o índice `denuncias.json`), para ensinar o leitor depois.

| arquivo | tela |
|---|---|
| `00-linha-da-lista.webp` | a linha inteira da partida no histórico: resultado, tipo, KDA, ouro, itens, data e hora |
| `01-placar.webp` | o placar: duração, abates por equipe, KDA, ouro, os dois feitiços, a runa e os itens dos 10 |
| `10-dados-<n>-<visão>.webp` | a aba Dados nas sete visões: geral, equipe, dano causado, dano sofrido, ouro, visão, EXP |
| `11-dica-<visão>-<a\|i><linha>-col<n>.webp` | o recorte da dica das barrinhas que trazem detalhe (abaixo) |
| `20-runa-<a\|i><n>.webp` | a aba Runa de cada jogador (os números de cada runa) |
| `30-item-<a\|i><n>.webp` | a aba Item de cada jogador (os números de cada item) |
| `40-grafico-ouro.webp`, `41-grafico-exp.webp` | a diferença de ouro e de EXP minuto a minuto, com a trilha de abates e objetivos de cada equipe |
| `50-progresso-<quem>-<categoria>-<a\|b>.webp` | só com `--com-progresso`: a aba Progresso (as mesmas colunas da aba Dados, por par de rota e somadas por equipe) |

O gráfico não abre dica ao toque: os valores saem da posição dos pontos no print em resolução cheia.

## Como sabe que uma partida já foi coletada

Pela **conta** e pela **data e hora** da linha no histórico (as partidas de uma conta não começam no mesmo minuto; as de
duas pessoas, sim). `linha.py` lê a data com
modelos dos dígitos da fonte da lista (`glifos-data.json`, treinados de 35 linhas, 35/35 certas também nas que ficaram
fora do treino). `capturas/coletadas/indice.json` guarda, de cada partida coletada, `data_hora`, `tipo` e a imagem
reduzida da linha; a imagem só decide quando a data não for lida.

A chave só pela imagem, usada antes, errava nos dois sentidos numa lista de 50 partidas: uma faixa de luz do fundo fez
a mesma partida parecer duas, e partidas diferentes com a mesma cara (mesmo campeão, itens parecidos) pareceram a
mesma. Ela achou só 35 das 50.

**Só as ranqueadas (22/12/2026):** o coletor pega Ranqueadas e Ranqueadas Lendárias e pula o resto (personalizadas,
normais...), em qualquer conta e modo. No fim, diz quantas pulou e de que tipo. `--todos-os-tipos` (no app, "também as não
ranqueadas") coleta todas.

O **tipo** da partida sai do rótulo abaixo de VITÓRIA/DERROTA. Ranqueadas e Ranqueadas Lendárias têm níveis
diferentes, por isso ficam separadas. O catálogo é `tipos.json`: a imagem de cada rótulo, comparada pelo desenho do texto,
qualquer que seja o brilho da linha (nas 191 linhas coletadas em resolução cheia, 0,96 ou mais com o próprio rótulo e 0,69 ou
menos com outro nome; o corte é 0,85). Até 22/12/2026 uma linha apagada na borda da lista perdia metade das letras: os
`tipo-1` e `tipo-2` do catálogo são "Ranqueadas" e "Ranqueadas Lendárias" lidas assim. Um rótulo que nunca apareceu vira `tipo-N`, com a imagem em `referencias/tipo-N.png`. Para dar nome a ele:

    python tools/coletor/linha.py nomear tipo-3 "Normal"

A data e o tipo vão para o `manifesto.json` e o `dados.json`. No app, a mesma partida vinda de duas pastas (coletada
duas vezes, ou enviada e coletada) é um registro só.

    python tools/coletor/linha.py ler <print-da-lista.png>     # data, hora e tipo de cada linha

## Outra conta sua (smurf)

As partidas de outra conta sua entram pelo mesmo coletor. Na configuração, cada conta a mais tem um nome e o link do
perfil dela (o app escreve a `smurf` pelo campo "Link do perfil da smurf"):

```yaml
link_perfil: https://wildrift.go.link/?...   # a conta principal
contas:
  smurf: https://wildrift.go.link/?...
```

    python tools/coletor/coletor.py coletar --conta smurf
    python tools/coletor/coletor.py coletar --conta smurf --historico --limite 20

A conta vai para o índice e o `manifesto.json` (as partidas de antes são da principal). O `--historico` para na
partida mais antiga já coletada **da mesma conta**. No app, a partida guarda a conta (`partida_importada.conta`), a lista
mostra a etiqueta e os relatórios filtram por conta.

## Colegas que deram permissão (22/12/2026)

Só com a permissão da pessoa, e só com o link que ela mesma mandou. Cada colega entra em `colegas:` na configuração com um
nome ou apelido (no app: Draft e partida › Fim da partida › "Colegas que deram permissão"):

```yaml
colegas:
  Fulano: https://wildrift.go.link/?...
```

    python tools/coletor/coletor.py coletar --colegas --limite 20 --ler
    python tools/coletor/coletor.py coletar --conta Fulano --historico
    python tools/coletor/coletor.py coletar --todas

O coletor só **vê** o perfil do colega, com a sua conta secundária logada: ninguém entra na conta dele, e ela não toca em
nada. Avise a pessoa de que as partidas trazem os números dela e dos outros nove jogadores e ficam só neste computador; o
que sai para o site público são contagens de itens, sem partida, data nem nome.

- **As partidas dela nunca contam como suas.** Somam no que é do jogo (trilhos, calibração, impacto dos itens, o relatório
  "Todas, com colegas"), e ficam fora do que fala de você: os relatórios "As suas juntas", o que pesa na sua vitória, as
  builds aplicadas às suas partidas, a ligação com a partida que você acompanhou.
- **Duas pessoas no mesmo minuto:** é a mesma partida só se o ouro bater (o da linha está entre os dez da outra, no
  coletor; 8 dos 10, no app). Se um colega jogou com você, a partida fica com o seu lado e não é coletada duas vezes; se a
  dele chegou antes, a sua a substitui (o que você já anotou nela fica).
- **Um nome por pessoa:** o mesmo nome em `contas` e em `colegas`, ou o mesmo link duas vezes, é recusado.
- **Se a pessoa retirar a permissão:** "Apagar tudo", ao lado do nome no app, apaga as pastas, as partidas no banco com tudo o
  que foi feito delas, o elo, a imagem do nome e o link. Sem o app, `python tools/coletor/coletor.py esquecer Fulano` apaga
  o que é do coletor.

## O elo (14/12/2026)

A linha do histórico e o placar não mostram o elo; o perfil mostra. No começo de cada coleta, o coletor toca no emblema
de baixo à direita do perfil (no mesmo lugar em qualquer conta), vai à aba "Estatísticas da temporada" (na conta que
não está aberta no celular, vem antes o hall das temporadas) e tira a print. Ela traz as duas filas: Ranqueada (elo,
divisão, marcas, partidas e taxa de vitória da temporada) e Ranqueada Lendária (elo, divisão, pontos, partidas, taxa).

    python tools/coletor/coletor.py elo                 # só o elo da principal
    python tools/coletor/coletor.py elo --todas         # de todas as contas da configuração
    python tools/coletor/coletor.py coletar --sem-elo   # as partidas sem abrir a tela da temporada

As prints e as leituras ficam em `capturas/coletadas/elo/` (`elo.json`); o app as importa (tabela `elo_conta`) e mostra o
elo de cada conta em Partidas › Lista, com a etiqueta do elo em cada partida ranqueada: o da conta naquela fila no
primeiro registro **depois** da partida (o elo com que ela deixou a conta).

`tools/coletor/elo.py` lê a tela: os números com modelos dos dígitos daquela fonte (`glifos-elo.json`, treinados das
prints de `capturas/casos-leitor/elo/` com o `gabarito.json` delas: `elo.py treinar`); o elo pelo **emblema** da fila e a
temporada pelo rótulo, num catálogo das imagens (`rotulos-elo.json`), como os tipos de partida; a divisão (I a V) pela
forma das letras, então "Mestre I" e "Mestre IV" são o mesmo emblema "Mestre". Um emblema nunca visto vira `elo-N`, com
a imagem em `referencias/`, até ser nomeado (no app, ou `elo.py nomear elo-3 "Grão-Mestre"`). Os dígitos 7, 8 e 9 têm
duas amostras cada: se um número sair errado, acrescente a print ao gabarito, treine de novo e `elo.py reler` lê de novo
as prints já tiradas (o app pega as leituras novas).

A tela aparece aos poucos e o fundo é a skin da conta (neve, a luz da tocha): o texto do rótulo do elo não ficava igual
de uma print para outra, o emblema fica (a mesma fila a até 0,12; filas diferentes a 0,43 ou mais).

## Da mais antiga para a mais nova

    python tools/coletor/coletor.py coletar --conta smurf --da-mais-antiga --limite 200

Desce ao fim do histórico e coleta subindo: as partidas mais antigas são as primeiras que o histórico do jogo perde. As
já coletadas são puladas; para no topo da lista (ou no limite). No app, "Da mais antiga" no painel da coleta.

## Só as partidas de um campeão

    python tools/coletor/coletor.py coletar --historico --campeao Ornn

Para um dia só, pela data lida de cada linha (a lista vai da mais nova para a mais velha, então para ao passar do dia):

    python tools/coletor/coletor.py coletar --dia 2026-11-22 --campeao Ornn --sem-dicas

O coletor sempre leva a lista ao topo antes de começar e ao voltar de cada partida, porque o jogo guarda a lista onde
ela ficou, até no fim.

O coletor reconhece o campeão pelo retrato da linha, que é a skin usada. A referência fica em
`referencias/campeoes/Ornn.png`. Uma skin nova ganha a sua referência, tirada de uma print da lista (a linha 1 é a de
cima):

    python tools/coletor/linha.py retrato Ornn <print-da-lista.png> 2

O retrato é comparado depois de normalizado pelo brilho, porque as linhas apagam nas bordas da lista. Na temporada até
30/11/2026, as 21 linhas de Ornn ficaram a no máximo 0,33 da referência, e todos os outros campeões a 0,92 ou mais
(corte: 0,6).

Os testes:

    python -m unittest tools/coletor/test_coletor.py

## As barrinhas da aba Dados

Os títulos das colunas foram lidos uma vez (`coletor.py titulos`, na tela de Estatísticas) e estão em
`telas.yml › estatisticas.dados.visoes.<visão>.titulos`. Por padrão o coletor só toca nas barrinhas cuja dica traz
algo que o print da tela não mostra (`dicas` de cada visão, análise de 01/12/2026), e pula as barras vazias (valor 0):

| visão | colunas tocadas | o que a dica traz |
|---|---|---|
| Geral | Dano causado, Total de dano sofrido, Total de cura e Escudo, Total de ouro | o dano a cada inimigo e por tipo (físico, mágico, verdadeiro); o dano sofrido de cada inimigo; autocura, cura em aliados, escudo em si e em aliados; renda passiva, tropas, campeões, monstros, torres e outras fontes |
| Equipe | Duração do Controle de Grupo, Participação no controle de Dragões, Roubos de Dragão | controle forte e leve; dragões elementais, Barão, Ancião e Arauto (participou e roubou) |
| Dano causado | Abates de Campeões, Abates solo, Dano a estruturas | quem abateu quem (abates e abates solo por vítima); dano a torres e à base |
| Dano sofrido | Dano pré-mitigação sofrido | o dano sofrido de cada inimigo antes da mitigação |
| Ouro | Abates de Campeões, Abates de tropas, Abates de monstros, Torres destruídas | ouro por abate, recompensa e assistência; tropas e o resto; monstros épicos e outros; torres e objetivos |
| Visão | Sentinelas posicionadas, Sentinelas destruídas | sentinelas de controle e comuns |
| EXP | nenhuma | as dicas só repetem os números da tela |

As **essenciais** (`essenciais` de cada visão) são as que alguma análise do app lê: Dano causado, Total de dano sofrido e
Total de cura e Escudo (Geral), Abates de Campeões (Dano causado) e Dano pré-mitigação sofrido (Dano sofrido). As outras
úteis só aparecem na tela da partida.

As outras repetem o número da barra, uma conta com ele (ex.: "14/23", "25045/1 (dano sofrido/mortes)") ou a dica de
outra visão. `--todas-as-dicas` toca em todas.

**Fechar a dica (02/12/2026):** a dica de um aliado chega até x 1822 e a de um inimigo começa em x 1108, então um
toque fixo para fechar às vezes caía em cima da dica aberta, que não fechava, e o toque seguinte salvava a mesma dica
de novo (em 17 partidas, o "Dano pré-mitigação sofrido" do inimigo 2 era cópia do inimigo 1). Agora o coletor fecha
tocando do lado oposto ao da linha (`fechar_dica_lados` em `telas.yml`), e, se o recorte novo sai no mesmo lugar e
quase igual ao anterior, toca no meio e no outro lado e abre a dica de novo. O leitor marca as cópias que já estão nas
pastas antigas (`repetida_de`), e o app as deixa de fora; essas dicas perdidas não voltam sem coletar a partida de novo.

## Telas e coordenadas

`telas.yml` tem o mapa das telas na resolução do celular do mapeamento (2756 x 1268); em outra resolução o coletor
escala as coordenadas. Se o jogo mudar a interface, é ali que se ajusta.
