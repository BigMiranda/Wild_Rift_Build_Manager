# Ao vivo: da partida à análise e ao próximo draft (30/12/2026)

Pedido do usuário: anotar a partida enquanto ela acontece (ouro, nível, itens), animar cada compra dele, mostrar as runas e o
plano na tela de draft em vez do carregamento, e, no fim, ocupar a espera com uma análise da partida que ele comanda com o
mouse, até ele escolher ir para o próximo draft. Só no app local, como todo o Ao vivo.

## O caminho de uma partida

| Momento | O que o app mostra | Quem muda |
|---|---|---|
| Draft | o draft; quando o usuário mexe no plano, a build sendo montada (12 s depois da última mudança volta ao draft) | sozinho |
| Carregamento | o draft continua, com as runas surgindo sobre cada retrato conforme são lidas, e o plano ("Cobrir o carregamento", ligado de início) | sozinho |
| Partida | o jogo; cada compra do usuário na bigorna | sozinho |
| Fim | a **análise** da partida que acabou | sozinho |
| Próximo draft | a análise em cima e o draft novo numa faixa embaixo, sem os detalhes | sozinho |
| "Ir para o draft" | só o draft novo, já aberto no app | o usuário |

Se ele não sair da análise, ela sai do ar quando a próxima partida começa. Isto depende de "Ler do celular" ligado; sem ele,
"Mostrar a análise" numa partida aberta faz o mesmo. A ordem está em `obsScene.js › onAir`.

## O que é anotado durante a partida

Só olhando a janela do scrcpy (`docs/ao-vivo-celular.md`, "Durante a partida"). Fica em `Game.progress` (`LiveProgress`, puro):

- `pontos`: ouro na mão a cada 15 s e quando cai 250 ou mais, abates do usuário e dos times;
- `compras`: o que ele comprou ou vendeu, com o segundo. O que foi desfeito sai da lista;
- `loja`: a build dele cada vez que abriu a loja;
- `acumulos`: o que o Coração de Aço juntou, cada vez que mudou (`docs/ao-vivo-celular.md`);
- `quadros`: o placar dos dez cada vez que o abriu: nível, abates, ouro e itens.

**O placar só é lido quando o usuário o abre**: o app não toca no jogo na partida. Os níveis e o ouro dos outros têm, por
isso, os minutos em que ele olhou, e não uma linha contínua.

## A compra na bigorna

`components/obs/Purchase.jsx`, 3 s: o item é martelado três vezes, com som e faíscas, e aparecem os status e os nomes das
passivas. Fica no lugar já coberto (o mapa), senão na coluna, senão num cartão pequeno no alto do jogo. Desfazer e vender só
são ditos, em 1,5 s. "Animar a compra de item", na Cena do OBS, desliga, tira o som e tem um "Ver e ouvir".

Com a loja aberta, ou logo depois de o ouro cair, a janela é olhada até 5 vezes por segundo; fora disso, uma vez. Uma compra
só é contada depois de 0,6 s sem mudar. **O que não é visto**: um item comprado pelo botão rápido ao lado do ouro, com a loja
fechada, só é notado quando a loja ou o placar é aberto; se foi há mais de 5 s, entra na lista sem animação.

## A análise

`matchAnalysis.js` (puro) diz o que mostrar; `components/obs/Analysis.jsx` desenha, igual no app e no OBS. Seis partes:

1. **Build**: o plano contra a build feita, com os acúmulos sobre os itens, e as compras na linha do tempo;
2. **Itens e runas**: o que o jogo contou de cada um;
3. **Linha do tempo** (era "Ouro"; ver "A linha do tempo" abaixo): a diferença de ouro com o que aconteceu em cima dela;
4. **Dano**: o que veio, o que parou na build, o que passou e de quem veio; ao lado, em quem o usuário causou. Os dois por
   tipo (físico, mágico, verdadeiro), dos balões do jogo;
5. **Os dez**: dano causado, também por tipo (só quando as partes somam o total do jogo: 2.230 de 2.238 leituras), recebido antes da defesa, ouro e participação;
6. **Destaques**: as frases da partida.

A primeira vem do que foi lido na partida; as outras precisam da coleta. Sem ela, a parte de ouro usa o placar que o usuário
abriu, se houver, e as demais ficam apagadas. Cada parte fica 20 s; um toque do usuário para o rodízio por mais 20 s.

- `arena/draft/AfterMatchService`: as telas do fim, da partida real ligada a esta (`partida_importada.live_game_id`), sem
  nome de jogador nenhum. `GET /api/draft/obs › analise`. O dano que veio sai sem as
  execuções (`PreMitigation`, `docs/rodada-40.md`).
- O usuário comanda no app (`components/AnalysisPanel.jsx`): a parte, o ponto escolhido e o mouse vão à página do OBS por
  `POST /api/draft/palco` e um canal aberto (`api/StageCast`), sem esperar a pergunta de cada segundo. O mouse é um martelo
  nos dois lugares, e o clique solta faíscas. Nada disso é guardado.
- Embaixo dela, no app, "Para a próxima vez": as variações do plano, que voltam num draft parecido (`docs/ao-vivo-obs.md`).

### 31/12: por campeão, por item, e o que cabe na tela

- **Os dez** mostra, de cada campeão, o dano causado por tipo, o que veio nele, o que passou, a **% que a defesa segurou**, o ouro e
  a participação.
- **Itens e runas**: os números da Armadura de Espinhos e da passiva da bota (Mobilização Blindada) ficavam por baixo de outra linha de
  texto na tela do jogo e não eram lidos; agora são (`estatisticas.py`, versão 5; 137 de 139 linhas no gabarito de treino e 35 de 35
  no de teste). O que o jogo não conta, como a Warmog, aparece como estimativa (≈), com o símbolo e a cor do atributo.
- Uma parte mais alta que o lugar dela é desenhada menor (`Fit`): não cobre mais as abas.
- Partidas já guardadas ganham os números novos ao **reler as importadas**; só as novas vêm assim sozinhas.

### 31/12: a linha do tempo

Pedido do usuário: a análise não pode mostrar menos do que o próprio jogo. O gráfico do fim da partida tem os objetivos e os
combates embaixo da curva, e o app só lia a curva. Passo 1 do `docs/plano-ao-vivo.md`.

**O que o leitor lê** (`tools/leitor/eventos.py`, formas em `glifos-eventos.json`, só sobre o print já coletado, sem tocar no
celular): as duas faixas de baixo do gráfico, em `graficos.eventos`.

- `objetivos`: segundo, time e qual (primeira torre, Arauto, dragão, Barão, dragão ancião).
- `lutas`: segundo, time e se a marca é grande. **Uma marca é um combate, não um abate**: conferido com o relógio do leitor ao
  vivo em 4 partidas (89 marcas), toda marca tem abate por perto (mediana de 2 s) e nenhum abate fica fora de uma marca.
- O jogo desenha os símbolos meio transparentes, um por cima do outro. Por isso o leitor não procura cada símbolo: ele explica
  cada monte de tinta como uma pilha de símbolos.
- A curva ganhou o segundo de cada ponto (`curva: [[segundo, valor]]`). O primeiro ponto é 0:00, os outros 0:30, 1:30, 2:30...;
  **em partida de menos de 15 minutos há um ponto a cada 30 s**, e o último é sempre o fim. Antes o leitor contava um ponto por
  minuto: a duração dessas partidas curtas saía dobrada, e pontos no topo da área se perdiam. `pontos` segue com um por minuto
  para quem já lia, agora certo nas curtas depois de reler.

**Medido nos 267 gráficos guardados**: 261 têm eixo (os outros 6 são partidas refeitas ou curtas demais); os gráficos de ouro e
de experiência da mesma partida, lidos à parte, deram as mesmas marcas nas 261; 24 pilhas conferidas a olho, todas certas
(`casos/gabarito-eventos.json`). Falta: uma curva termina 24 s antes da última marca. Cerca de 60 partidas não têm marca
nenhuma de torre no gráfico do jogo.

**A tela** (`matchTimeline.js` puro, `components/obs/Timeline.jsx`, `eventShapes.js`): objetivos em cima, na cor do time, ligados
à curva; os combates e as compras do usuário embaixo; o ouro aos 5, 10 e 15 minutos. O mouse num instante abre: placar, ouro, o
que se ganhou ou perdeu nos 2 minutos seguintes, o que aconteceu ali e os dez, com ouro, KDA e itens, pelo placar mais próximo
(até 75 s) que o usuário abriu; sem placar perto, a tela diz isso. A página do OBS acompanha o mesmo instante. A aba Gráficos da
partida (Partidas › Partida) usa o mesmo desenho, também nas antigas depois de "reler importadas"
(`ler_print.py graficos`: só os gráficos, sem reler o resto).

"Ganhamos X nos 2 min seguintes" é o que veio depois do objetivo, não o que ele causou. Quem matou quem ainda não é lido: só
aparece no jogo segurando o dedo em cada marca, e isso espera o usuário.

## A coleta ao fim

"Coletar esta partida", na análise, depois de aceitar o aviso de risco: roda o coletor de sempre para uma partida, com as
telas de dicas essenciais (`POST /api/draft/analise/coletar`). Enquanto isso o OBS mostra a análise, e não o celular. Ela
continua sendo iniciada pelo usuário, continua recusando a conta principal logada no celular e não roda no meio de uma
partida.

Cobrir a coleta com uma tela é escolha de transmissão, como cobrir o carregamento. **Não muda o risco com a Riot**: quem
decide lá não é a live, e nada no projeto tenta esconder a automação do jogo (`docs/coletor-rapido.md`).

Desde 31/12 a coleta feita pela análise **não lê o elo** (`--sem-elo`), para a análise sair antes, e o **jogo fica mudo** enquanto o
coletor anda pelas telas (`coletor.py › Quiet`): o som do celular volta ao que era no fim, também se a coleta falhar, e
`coletor.py som` o devolve à mão. Medido no celular do usuário: 16 → 0 → 16 (o primeiro comando tentado não fazia efeito no Android 16
da Xiaomi). `--com-som` desliga isso.

## A câmera

Uma área invisível da cena pode levar um link (o do VDO.Ninja): a própria página desenha a câmera naquele lugar, e por isso
ela acompanha cada tela (no draft e na análise vai para o canto livre). "Com som" começa desligado e "Tirar o fundo verde"
recorta o verde da imagem (`components/obs/Camera.jsx › GreenKey`): serve também para o verde que o próprio VDO.Ninja põe
atrás de quem está sem pano verde. O link é privado: fica só na cena deste computador, escondido como senha.
Com o link aqui, a fonte antiga da câmera no OBS deve ser desligada, senão ela aparece duas vezes. O app mostra só o lugar;
quem abre a câmera é a página do OBS.

## O scrcpy que volta sozinho

Desde 30/12 o app mostra o celular ele mesmo (`docs/ao-vivo-estudio.md`); isto ficou como reserva, nos detalhes daquele painel.

"Abrir o scrcpy", em "No ar" (`arena/draft/PhoneMirrorService`): o app abre o scrcpy do usuário e, quando ele cai porque o
cabo soltou, espera o celular voltar (`adb devices`) e o abre de novo. Fechar a janela é o usuário fechando: ela fica
fechada. Com um scrcpy já aberto por fora, o app pede para fechá-lo antes. Cinco quedas rápidas seguidas e ele desiste com
um aviso. O programa é procurado em `Downloads/scrcpy*`; `planner.scrcpy` e `planner.adb` dizem outro lugar.

## O que falta conferir com o celular e a live

Nada desta rodada rodou com o celular, porque ele estava em uso por outra conversa. A leitura foi medida nas gravações do
usuário; as telas, com uma partida real dele e um andamento inventado; o scrcpy, com um programa de mentira. Falta: uma
partida inteira ao vivo, a coleta pela análise, a câmera de verdade no OBS e o cabo soltando.

## Próximos passos, cada um só com o ok do usuário

1. **Coletar sozinho ao fim**: hoje é um clique. Sem ele, muda a regra "o coletor só roda pela mão do usuário".
2. **Jogar o draft pelo app**: é possível. Cada clique no app viraria um toque no celular, como o scrcpy já faz com o mouse:
   declarar, banir, confirmar, feitiços e runas. Muda a regra "nunca ampliar o que é tocado", e um erro ali custa uma
   partida: pede confirmação do que está na tela antes de cada toque e testes em treino personalizado.
3. ✅ **Replays dos momentos** e 4. ✅ **chat das duas plataformas** (30/12): `docs/ao-vivo-estudio.md`. O chat do YouTube pede só
   uma chave de API, e não uma autorização da conta, como estava escrito aqui.
5. **O app no lugar do OBS**: não por inteiro. Capturar a tela, comprimir o vídeo e enviá-lo sem falhar é o que o OBS faz bem, e
   uma página de navegador não faz sozinha. O que dá é ele virar o motor escondido: o app começa e encerra a live, troca telas
   e controla o áudio pelo WebSocket que já usa, e o OBS fica aberto atrás.

Testes: `npm test` (`matchAnalysis`, `obsScene`), `LiveProgressTest`, `PhoneMirrorTest`, `python -m unittest
tools/aovivo/test_seguir.py`.
