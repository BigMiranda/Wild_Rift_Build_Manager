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

## O que é lido, e o que nunca é

| Tela | Lido | Como |
|---|---|---|
| Draft | fase, quem escolhe primeiro (o lado azul), a linha do usuário (nome dourado), rotas dos aliados, banimentos e escolhas dos dois times | retratos contra `seed/campeoes-wr`; textos pelo OCR do Windows |
| Draft | **prévia só dos oponentes** ("ainda não confirmou") | retrato sem o nome do campeão na linha |
| Carregamento | rota, campeão, feitiços e fundamental das dez cartas | posição da coluna, texto (tira o nome da skin), ícones |
| Carregamento | a página inteira de runas de cada um | um toque na fundamental, a janela lida pelo OCR, um toque fora |
| Partida | o relógio, e que a partida acabou (45 s sem relógio) | um print pequeno a cada 12 s |

A prévia dos aliados não sai do leitor: nem o app a recebe. Os nomes dos jogadores nunca são lidos nem guardados. Nenhum
print é gravado, a não ser com `--gravar <pasta>`, que é para desenvolver (as imagens têm nomes de jogadores: nunca versionar).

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
cartas aliadas, acima de onde qualquer janela abre).

## Por que as telas do OBS não trocavam

- O OBS deixa a página aberta por dias: a que estava lá era de antes da versão com o "No ar". Agora a página se recarrega
  sozinha quando o app tem outra versão, e o navegador sempre confere o que guardou (`Cache-Control: no-cache`).
- A tela de draft quebrava, e a página ficava vazia, quando alguém escolhia com um lugar ainda vazio antes dele. Corrigido, e
  uma falha de desenho agora se refaz sozinha em 2 s.

## Fora

- "Na fila" continua à mão. Norra não tem retrato no projeto: a escolha dela só aparece no carregamento, pelo nome.
- Lido só em português. Se uma atualização do jogo mudar o desenho destas telas, as posições de `tela.py` mudam junto.

Testes: `python -m unittest tools/aovivo/test_seguir.py`, `LiveReadingTest`, `npm test`.
