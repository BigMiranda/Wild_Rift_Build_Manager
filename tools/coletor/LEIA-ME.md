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
python tools/coletor/coletor.py coletar --sem-dicas      # sem tocar nas barrinhas da aba Dados
python tools/coletor/coletor.py coletar --todas-as-dicas # toca em todas as barrinhas (~25 minutos por partida)
python tools/coletor/coletor.py coletar --historico --limite 20   # desce a lista atrás das antigas, até a mais antiga já coletada
python tools/coletor/coletor.py coletar --historico --ate-o-fim  # desce a lista inteira, também abaixo da mais antiga coletada
python tools/coletor/coletor.py coletar --devagar 1.5    # celular lento: todas as esperas x 1,5
python tools/coletor/coletor.py limpar                   # apaga as prints com mais de 60 dias (o coletar já faz isso)
python tools/coletor/coletor.py coletar --recoletar --limite 60  # também de novo as coletadas antes das correções
python tools/coletor/coletor.py medir --visao geral --calibrar   # na tela de Estatísticas: cronometra uma visão
```

**Recoletar:** `--recoletar` coleta de novo as partidas já coletadas antes de 02/12/2026 22:50, quando o coletor ainda
salvava às vezes a dica anterior com o nome da barra seguinte (o dano pré-mitigação dos inimigos 2 e 3 se perdia) e
era quase três vezes mais lento. Desce a lista como `--historico` e, no caminho, também coleta as que faltam.
`--recoletar 2026-12-05` ou `--recoletar 2026-12-05T18:00` usa outro corte: o que conta é quando a pasta mais nova da
partida foi coletada (o `coletado_em` do manifesto, ou o nome da pasta). A pasta antiga fica e o índice ganha a nova;
o app trata as duas pastas como uma partida só, e a nova não é recoletada uma terceira vez. Em 02/12/2026 eram 33
partidas para recoletar e umas 16 que faltavam: umas 3 h 20 min no total (cerca de 4 min cada).

Com as dicas úteis e sem a aba Progresso, uma partida leva uns 4 minutos (223 s nas telas da partida, mais uns 15 s na
lista) e ocupa uns 8 MB. Até 02/12/2026 levava uns 11 minutos.

**Por que ficou mais rápido (02/12/2026):** o tempo ia quase todo nas prints e nas esperas, não nos toques (um toque
custa ~0,1 s). Medido no celular do mapeamento:

| etapa | antes | agora |
|---|---|---|
| print | 1,8 s (PNG feito no celular) | 0,86 s (os pixels crus por `gzip -1`); 0,54 s só a faixa de linhas onde a dica pode estar |
| esperas de uma dica | 0,6 s para abrir + 0,6 s depois de fechar | 0,3 + 0,1 s |
| toques | um comando adb cada | o toque que fecha a dica anterior, o toque na barra, a espera e a print num comando só |
| salvar em WebP | 1,1 s por tela inteira, no meio da coleta | ao lado, enquanto o celular trabalha |
| uma dica | ~4,3 s | 1,22 s |

As esperas foram medidas, não chutadas (`medir --calibrar` e a tela em resolução cheia contra a mesma tela parada): a
dica fecha na hora e abre inteira em 0,3 s (com 0,2 s a barra ainda se desenha e a divisão por tipo muda); a tela de
outro jogador para em 0,1 s; uma aba em 0,3 s; o gráfico em 0,5 s. **A aba Dados conta os números e as barras até
~1,1 s depois de trocar de visão:** uma print tirada antes disso dá células erradas e estraga o recorte de todas as
dicas da visão (o primeiro teste rápido saiu assim: as dicas somavam 1,5-2,5% a mais que a célula). Por isso a visão
espera 1,4 s e o coletor ainda relê as linhas da tabela até nada mudar antes de usar a print (`settled`). Comparar telas
reduzidas não vê essa contagem; resolução cheia vê (duas telas paradas diferem em 0 pixels).

Na partida de 24/11 21:18 coletada assim, todas as dicas que dá para conferir somaram a célula da aba Dados (a única
exceção foi uma célula que a aba Dados leu errado), sem nenhuma repetida, e a leitura da aba Dados ficou no nível das
partidas coletadas devagar.

Ele para sozinho, sem tocar em mais nada, se outro app estiver na frente ou se uma tela esperada não aparecer; a última
tela vista fica em `capturas/coletadas/ultimo-erro.png`. Uma notificação (uma mensagem do WhatsApp, por exemplo) tira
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

Pela **data e hora** da linha no histórico (duas partidas não começam no mesmo minuto). `linha.py` lê a data com
modelos dos dígitos da fonte da lista (`glifos-data.json`, treinados de 35 linhas, 35/35 certas também nas que ficaram
fora do treino). `capturas/coletadas/indice.json` guarda, de cada partida coletada, `data_hora`, `tipo` e a imagem
reduzida da linha; a imagem só decide quando a data não for lida.

A chave só pela imagem, usada antes, errava nos dois sentidos numa lista de 50 partidas: uma faixa de luz do fundo fez
a mesma partida parecer duas, e partidas diferentes com a mesma cara (mesmo campeão, itens parecidos) pareceram a
mesma. Ela achou só 35 das 50.

O **tipo** da partida sai do rótulo abaixo de VITÓRIA/DERROTA. Ranqueadas e Ranqueadas Lendárias têm níveis
diferentes, por isso ficam separadas. O catálogo é `tipos.json`: a imagem de cada rótulo, comparada pela máscara do
texto. Um rótulo que nunca apareceu vira `tipo-N`, com a imagem em `referencias/tipo-N.png`. Para dar nome a ele:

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
