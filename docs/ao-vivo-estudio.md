# Ao vivo: o app como estúdio (30/12/2026)

Pedido do usuário: o OBS continua controlando a live, e o resto passa para o app: o som só da live, a tela e o toque do celular
no lugar do scrcpy, a gravação e o nome de cada partida, os replays, uma pausa com análises e o chat da Twitch e do YouTube
juntos. Tudo só no app local; nada disto vai para o site nem para o export.

**O que continua no OBS, com o usuário:** começar e encerrar a live. O app nunca faz isso.

## A tela do celular no app

"Mostrar a tela do celular", em "No ar" (`live/PhoneScreenService`, `components/PhonePanel.jsx`), ou numa janela só dela
(`#/celular`). O app usa o **programa que o scrcpy já traz** (`scrcpy-server` da versão 4, na pasta do usuário): copia para o
celular, abre por `adb`, recebe a imagem (H.264, que o próprio aparelho comprime) e o som, e os repassa às páginas, que
decodificam pelo navegador (`phoneStream.js`, WebCodecs). Os formatos estão em `live/PhoneStream` (puro).

- **Um fluxo para todos**: a janela do app, a página do OBS e o leitor usam a mesma imagem. O leitor pede um quadro
  (`GET /api/aovivo/tela/quadro`), que uma página aberta tira do que já está desenhando; sem página aberta, ele volta à janela do
  scrcpy ou ao cabo.
- **Alivia o celular?** Só em parte: é o mesmo programa do scrcpy. O ganho vem de haver um fluxo só, da qualidade "leve" e de
  poder apagar o visor do aparelho. Medido no celular do usuário, com o jogo parado no modo de economia: o programa usou uns 10%
  de um núcleo, mais uns 10% do codificador; o jogo, uns 76%. Durante uma partida não foi medido.
- **Medidas** (30/12): abre em 2 s; 1920 x 882 a até 60 quadros por segundo; um quadro para o leitor em 50 a 80 ms; o som em tempo real.
- **Reconexão**: quando o cabo solta, a última imagem fica na tela e o app procura o celular a cada segundo e meio, sem perder o
  ritmo enquanto a live está no ar (o OBS conta isso, abaixo). Com "Ligar junto com a live", ele a abre sozinho quando a live
  começa. Uma queda rápida pode deixar o adb cego para um celular que o Windows ainda vê; aos 6 e aos 25 s sem ninguém na lista, o
  app reinicia o adb (nunca com algum celular listado, que pode estar em uso). Medido: 13 s para voltar nesse caso.
- **Toque**: decisão do usuário de 30/12: é o mouse ou o dedo dele, como no scrcpy. Só passa o que ele faz de verdade sobre a
  imagem (`e.isTrusted`); **nada no app toca sozinho por aqui**. As duas automações continuam as mesmas (`CLAUDE.md`).
- Ligar a tela do app desliga o "scrcpy que volta sozinho": os dois juntos seriam dois fluxos.

## O som só da live

É possível, e o OBS não precisa mais do som do PC inteiro. "Separar o som", em Cena do OBS › Configurar no OBS
(`obsStudio.js › splitSound`), depois de conectar com a senha do OBS:

1. a página da Forja passa a tocar **dentro do OBS** ("Controlar áudio via OBS"): o jogo, que chega do celular quando "A página do
   OBS desenha a tela do celular" está ligado, os efeitos e os replays;
2. os programas que o usuário marcar (Discord, por exemplo) ganham uma captura só deles;
3. por último, o áudio do desktop fica mudo no OBS. A música do usuário continua no fone e não vai para a live nem para a gravação.

O microfone não é tocado. "Voltar o som como estava" desfaz exatamente o que foi mudado (guardado no navegador). Se nada entra no
lugar do som do PC, o app avisa que a live está muda.

## O app sabe da live, e grava cada partida

**Sem senha desde 31/12.** Antes, gravar dependia do WebSocket, e a senha vivia só no painel "Configurar no OBS": fechar o painel
derrubava a conexão, e por isso o OBS a pedia toda hora. Agora o usuário põe **uma vez**, à mão, uma página invisível no OBS,
`#/obs/controle` (`pages/ObsControl.jsx`), com a permissão de acesso total ao OBS; os quatro passos estão em "Preparar o OBS", em "No
ar". É uma página à parte porque a da cena abre a câmera, que é um site de fora: ele nunca fica numa página com essa permissão. Ela
conta ao app se a live está no ar, se há gravação, a cena e a lista de cenas (`live/ObsLinkService`), e obedece a gravar, parar e
trocar de cena. A pasta dos vídeos é lida da configuração do próprio OBS (`live/ObsFiles`, que não lê a senha).

O WebSocket ficou só para o que muda a montagem do OBS (separar o som, pôr a cena), no clique do usuário, e a conexão dura enquanto o
app está aberto. A senha não é guardada.

"Gravar cada partida", em "No ar" (`live/RecordingService`), com a leitura do celular ligada:

- começa no carregamento e para 8 s depois do fim; o vídeo recebe o nome `2026-12-30 14h05 Ornn x Shen (vitória).mp4`, só com
  campeões. O resultado pode entrar depois, quando a partida é coletada;
- uma gravação que o usuário começou não é tocada; uma do app que ele parou não recomeça;
- nada é apagado. A 6 Mbps são uns 2,7 GB por hora: a faxina é do usuário;
- o formato precisa abrir no navegador para haver replay: **MP4 híbrido** (o app avisa se for outro).

**Replays** (`replays.js`, puro; `components/Replays.jsx`): o leitor vê o relógio do jogo, então o app sabe em que segundo do vídeo
fica o 0:00 (a mediana das últimas 15 leituras). Embaixo da análise aparecem até 8 botões (lutas, abates, mortes, a virada); cada
um toca 20 s, a partir de 14 s antes, no app e na página do OBS. É a gravação local, não a live publicada.

## A pausa com análises

`pauseCards.js` (puro) e `components/obs/PauseDeck.jsx`, 14 s cada; "Passar análises" em "No ar" liga, e dá para escolher o campeão.
São os itens mais usados contra dano físico, mágico e misto, e no geral, com uso e vitórias; de onde vem o dano no usuário, por
rota; quem, de outra rota, bate nele mais que o comum; os itens inimigos que mais acompanham dano; os que mais acompanham vitória;
e os adversários mais encontrados. Os números novos vêm de `StageReportModel` (puro) e `StageReportService`, refeitos quando entra
uma partida.

O que os dados disseram das hipóteses do usuário (228 partidas, 30/12):

- **O rival de rota é quem mais bate**: sim. No Barão, 34% do dano nele vem do rival; Dragão 22%, Selva 20%, Meio 16%, Suporte 9%.
- **Ainda mais com muita vida**: não apareceu. O rival faz 26,7% do dano em quem comprou muita vida e 27,9% em quem comprou pouca
  (740 casos de cada lado): uma diferença que pode ser sorte. A pausa não diz isso.
- **De outra rota, muito dano = presença ou foco**: os que passam do comum além da sorte são Sivir, Yunara, Zyra e Senna. O motivo
  (passou na rota ou focou na luta) os dados não separam, e a tela diz os dois.
- **Itens que vencem**: nenhum passa da sorte depois de comparar tantos. A lista aparece com esse aviso.

São associações, não provas de causa.

## O chat das duas plataformas

A aba "Chat" do Ao vivo (`live/ChatService`, `live/ChatModel` puro, `components/ChatPanel.jsx`), e um bloco opcional na cena,
desligado de fábrica. Só lê: não escreve nem modera. As últimas 200 mensagens ficam na memória e somem ao fechar o app; as que a
plataforma apaga somem na hora. Comandos (!) e robôs conhecidos ficam escondidos.

- **Twitch**: basta o nome do canal, sem entrar na conta (leitura anônima do IRC deles; funciona há anos, mas a documentação não a
  promete).
- **YouTube**: pede uma chave de API gratuita do Google, que o usuário cria e cola em `backend/data/chave-youtube.txt` (fora do git;
  vai só para o YouTube, no cabeçalho). Uma chave basta, sem entrar na conta: a rodada anterior dizia outra coisa, e estava errada. A
  cota diária dá para umas 5 horas; a tela mostra quanto já foi.

Fontes: [streamList](https://developers.google.com/youtube/data/reference/rest/v3/liveChatMessages/streamList),
[custos da cota](https://developers.google.com/youtube/v3/determine_quota_cost), [IRC da Twitch](https://dev.twitch.tv/docs/chat/irc/),
[obs-browser](https://github.com/obsproject/obs-browser), [scrcpy](https://github.com/Genymobile/scrcpy/blob/master/doc/develop.md).

## Conferido e não conferido

Conferido de verdade: a imagem, o som e a volta depois da queda no celular do usuário; a imagem dentro da cena; o leitor pegando
quadros do app; o chat da Twitch num canal movimentado; um replay sobre a análise, com um vídeo de teste.

**Falta conferir com o usuário:** o toque (a ferramenta de desenvolvimento não deixa tocar no celular dele); tudo o que muda o OBS
(som, página de controle, gravação, troca de cena), testado contra um OBS de mentira; o chat do YouTube, que pede a chave,
testado contra um servidor de mentira; e uma partida inteira com tudo ligado.

Testes: `npm test` (`studio`, `pauseCards`), `ChatModelTest`, `ChatServiceTest`, `RecordingServiceTest`, `PhoneStreamTest`,
`PhoneToolsTest`, `StageReportModelTest`, `python -m unittest tools/aovivo/test_seguir.py`.
