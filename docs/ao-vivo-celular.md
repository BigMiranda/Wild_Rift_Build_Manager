# Ao vivo: o leitor do celular (29/12/2026)

Pedido do usuário: não dá tempo de informar os campeões à mão durante a live. O app lê o draft (banimentos e escolhas, um
a um), abre a página de runas dos dez jogadores na tela de carregamento e troca as telas do OBS pelo momento da partida.

**Decisão do usuário (29/12/2026):** esta é a segunda exceção à regra "o app nunca toca no jogo" (a primeira é o coletor do
histórico), e a única que roda durante as partidas dele, por adb. Na tela de carregamento ela **toca no jogo** (abre e fecha
as dez páginas); no resto só olha. É automação do cliente numa partida de verdade: o risco com a Riot é dele, e o botão diz
isso. Só no app local, e só enquanto o botão "Ler do celular" está ligado.

## Como usar

1. Celular no cabo, depuração USB autorizada, jogo aberto.
2. Partidas › Ao vivo › **Ler do celular**. A linha ao lado diz o que ele vê ("Esperando o próximo draft", "Lendo as runas:
   6 de 10") ou o que falta ("Celular desconectado").
3. **Automático** em "No ar": draft no draft, partida no carregamento e no jogo, fora de partida quando ela acaba. Qualquer
   outra tela escolhida à mão vale até o usuário voltar para o Automático.

Cada draft vira uma partida nova, que abre sozinha na tela. O que o usuário corrigir à mão fica: o leitor só escreve o que
mudou no jogo desde a última leitura.

## De onde vem a imagem (30/12/2026)

O usuário espelha o celular com o scrcpy durante a live. O leitor olha a **janela do scrcpy neste PC** (`tools/aovivo/janela.py`,
`PrintWindow` do Windows): funciona atrás de outras janelas, mas não minimizada nem com o celular em pé, e não pede nada ao
celular. Sem ela, volta ao cabo (adb), e a linha ao lado do botão diz qual dos dois está em uso (`fonte`: `janela` | `cabo`).
Desde 30/12 há uma fonte antes dela: a tela do celular dentro do app (`janela.py › App`, `docs/ao-vivo-estudio.md`), que serve no lugar
do scrcpy; a linha também a chama de janela. O cabo continua necessário para tocar nas runas; se ele falhar no carregamento, as cartas ainda são lidas pela janela.

Antes, tudo vinha pelo cabo, ao lado do scrcpy: no draft e no carregamento um segundo espelho da tela inteira, uns 8 quadros
por segundo comprimidos pelo processador do celular; na partida, um print a cada 12 s. Agora o programa do celular só roda
enquanto as runas são abertas. Trocar o scrcpy pelo app alivia só em parte, porque o programa no celular é o mesmo: o ganho é
um fluxo só para o app, o OBS e o leitor (as medidas estão em `docs/ao-vivo-estudio.md`). O aquecimento não foi medido.

## O que é lido, e o que nunca é

| Tela | Lido | Como |
|---|---|---|
| Draft | fase, quem escolhe primeiro (o lado azul), a linha do usuário (nome dourado), rotas dos aliados, banimentos e escolhas dos dois times | retratos contra `seed/campeoes-wr`; textos pelo OCR do Windows |
| Draft | **prévia só dos oponentes** ("ainda não confirmou") | retrato sem o nome do campeão na linha |
| Carregamento | rota, campeão, feitiços e fundamental das dez cartas | posição da coluna, texto (tira o nome da skin), ícones |
| Carregamento | a página inteira de runas de cada um | um toque na fundamental, a janela lida pelo OCR, um toque fora |
| Partida | o relógio, e que a partida acabou (o título do placar final, outro draft, ou 45 s sem relógio) | a janela do scrcpy a cada segundo, ou um print pequeno a cada 12 s |
| Partida | ouro na mão, abates, a loja e o placar quando o usuário os abre (abaixo) | só pela janela do scrcpy |

A prévia dos aliados não sai do leitor: nem o app a recebe. Os nomes dos jogadores nunca são lidos nem guardados. Nenhum
print é gravado, a não ser com `--gravar <pasta>`, que é para desenvolver (as imagens têm nomes de jogadores: nunca versionar).

## Durante a partida (30/12/2026)

Pedido do usuário: anotar a progressão de ouro, nível e itens. O leitor **só olha** a janela do scrcpy; pelo cabo, sem a
janela, nada disto é lido. No alto da tela, o ouro, os abates do usuário e os dos times. Na loja aberta, os seis itens dele. No
placar aberto, os dez: nível, abates, ouro e itens (`tela.py`, números por modelos próprios, `glifos-placar.json`; itens
pelos ícones da loja). Um número só vale lido igual duas vezes. `seguir.py › Progress` conta só o que mudou e `Purchases`
separa comprou, desfez e vendeu; `LiveProgress` (Java, puro) guarda em `Game.progress` e preenche as fichas dos dez. O que
fazer com isto está em `docs/ao-vivo-analise.md`.

Ligado no meio de uma partida, o leitor espera o placar para saber qual ela é (os dez campeões): a última do app ou uma nova.

## As partes

- `tools/aovivo/tela.py`: o que cada tela diz (posições em 2756 x 1268, puro sobre uma imagem). `texto.py` + `texto.ps1`: o
  OCR do Windows, aberto uma vez só. `seguir.py`: o acompanhamento; escreve um JSON por linha e termina quando o app fecha a
  entrada dele. Usa o programa do coletor no celular (`tools/coletor/motor.py`) e a mesma trava: os dois nunca rodam juntos.
- `arena/draft/LiveReaderService` liga e desliga o programa (`POST /api/draft/leitor?ligado=`) e escolhe a partida;
  `LiveReading` (puro) põe a leitura na partida. As duas pontas mudam a mesma partida: quando a tela salva a partir de uma
  versão antiga, `rebase` repõe o que o leitor escreveu depois dela.
- `GET /api/draft/obs` leva o estado do leitor (`leitor`, com as prévias, que nunca entram na partida) e o script da página
  em uso (`app`). `frontend/src/useReader.js` acompanha enquanto a leitura está ligada.

## Medido no celular (treino personalizado contra bots, Escolha Alternada)

Nove drafts em 29/12, com o usuário escolhendo primeiro e por último: banimentos, escolhas, rotas e feitiços conferidos com a tela.
Nos quatro últimos carregamentos, 39 das 40 páginas de runas (a que faltou é a de duas linhas, abaixo, já corrigida). Um draft que
cai (alguém recusa) começa limpo em cerca de 4 s, na mesma partida. Um editor aberto por cima do draft (runas, feitiços) esconde
as escolhas: elas se completam quando ele fecha ou no carregamento.
As janelas de runas abrem à direita da fundamental nas colunas 1 e 2 e à esquerda nas outras. Tocar em outra fundamental com
uma janela aberta só a fecha: por isso cada página são dois toques. O carregamento do treino dura 22 a 26 s; com prints da tela
inteira (380 ms) só davam cinco páginas, com recortes (20 a 60 ms) as dez saem em cerca de 12 s.

Uma página que faltou ensinou o resto: "Aperto dos Mortos-Vivos" não cabe na janela e vem em duas linhas, que agora são lidas
juntas. O ícone da fundamental confere de quem é a janela; se ele discordar do texto, valem duas leituras iguais.

Antes de cada toque, um recorte daquele instante confirma que a tela ainda é a de carregamento (as cinco bordas azuis das
cartas aliadas, acima de onde qualquer janela abre; ou as vermelhas dos inimigos, abaixo).

### Por que falhou nas ranqueadas de 30/12

O carregamento era reconhecido só pelas bordas azuis das cartas aliadas, vistas em treinos. Em ranqueada o enfeite do elo cobre
essas bordas: o carregamento nunca era visto, as runas não eram abertas e "partida" só vinha depois de 45 s e duas leituras do
relógio. Agora valem também as **bordas vermelhas das cartas inimigas** (`tela.red_framed`: dez linhas finas, bastam cinco), e o
relógio lido duas vezes já diz que a partida começou. Conferido em três carregamentos de ranqueada gravados pelo usuário no
OBS: reconhecidos em todos os quadros (dez bordas; sete com uma janela de runas aberta) e em nenhum quadro da partida; campeões,
feitiços e fundamentais certos, menos uma carta sem o nome quando o draft não foi lido. O caminho inteiro (carregamento, dez
toques, partida, fim) foi simulado com esses quadros, pela janela e pelo cabo. **Falta** uma partida de verdade com o celular
ligado e a janela real do scrcpy. A faixa grande VITÓRIA / DERROTA não é lida pelo OCR; o título do placar final é.

## Por que as telas do OBS não trocavam

- O OBS deixa a página aberta por dias: a que estava lá era de antes da versão com o "No ar". Agora a página se recarrega
  sozinha quando o app tem outra versão, e o navegador sempre confere o que guardou (`Cache-Control: no-cache`).
- A tela de draft quebrava, e a página ficava vazia, quando alguém escolhia com um lugar ainda vazio antes dele. Corrigido, e
  uma falha de desenho agora se refaz sozinha em 2 s.

## Fora

- "Na fila" continua à mão. Norra não tem retrato no projeto: a escolha dela só aparece no carregamento, pelo nome.
- Lido só em português. Se uma atualização do jogo mudar o desenho destas telas, as posições de `tela.py` mudam junto.

Testes: `python -m unittest tools/aovivo/test_seguir.py`, `LiveReadingTest`, `npm test`.
