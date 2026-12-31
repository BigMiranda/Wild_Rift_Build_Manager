# Plano para discutir: a análise refeita e o app no controle do jogo (31/12/2026)

**Nada deste documento foi feito.** É a parte das anotações da live que o usuário quis combinar antes. As decisões dele estão no fim.

## 1. O que os prints guardados já têm e o app não lê

O gráfico de ouro de cada partida coletada (`40-grafico-ouro.webp`, 267 guardados em 31/12) traz embaixo uma faixa com **cada torre,
dragão, Arauto e Barão, o minuto e o time**, e outra com **cada abate, o minuto e o time**. Hoje só a linha do ouro é lida.
Dá para ler isso sem tocar em nada, também nas partidas antigas que ainda têm o print.

| O que falta | De onde vem | Preço |
|---|---|---|
| Objetivos: qual, quando, de quem | a faixa do gráfico já coletado | só leitura |
| Abates: quando, de qual time | a mesma faixa | só leitura |
| **Quem matou quem** | segurar o dedo em cada marca do gráfico | uns 0,5 s por marca, 15 a 30 s por partida; o coletor precisa aprender o gesto |
| A aba Progresso | nunca coletada | ver o que ela mostra e decidir |
| Dragões de cada time durante a partida | o placar aberto | só leitura |
| Nível, ouro, itens e abates dos dez no tempo | os placares que o usuário abre (já anotado) | falta usar na análise |

## 2. A análise nova

Uma ideia só: **a partida numa linha do tempo**, e tudo o mais ligado a ela.

- **A linha**: a curva do ouro grande, com os símbolos do jogo nas marcas: retratos em cada abate (quem matou e quem morreu),
  torres, dragões, Arauto e Barão na cor do time, e as compras do usuário embaixo. Passar o mouse abre o minuto: placar, ouro e itens
  dos dez ali, e o replay daquele momento, se houver gravação.
- **O confronto de rota**: o usuário e o rival lado a lado, com ouro, nível e itens aos 5, 10 e 15 minutos.
- **Dano**: quem bateu em quem, por tipo, com quanto a defesa de cada um segurou. Já existe; ganha o visual do jogo.
- **Texto**: frase só quando explica um gráfico. Atributos sempre com a cor e o símbolo do jogo, e campeões e itens por imagem. A aba
  Destaques sai.

**O que faria diferença**, no lugar dos destaques, na vitória e na derrota. Três cartões no máximo, cada um com o número e de onde ele vem:

1. **A virada**: o trecho em que o ouro ou a chance de vitória mais caiu (ou subiu), e o que aconteceu nele.
2. **A build**: um item trocado contra este time, com o que as partidas reais e a simulação dizem da troca (`ProposalService`, "e se").
3. **O tempo**: o item que saiu tarde contra o ritmo comum do usuário, ou o objetivo perdido com ouro parado na mão.

Quando nada passa da sorte, o cartão não aparece. É a mesma regra dos relatórios: conselho sem prova não vai para o ar.

## 3. Mais rápido ao fim da partida

A coleta leva hoje de 52 a 119 s (metade das últimas 40, até 59 s), e a análise espera tudo. Proposta: **mostrar por partes**.

| Quando | O que aparece |
|---|---|
| na hora (escudo VITÓRIA / DERROTA) | resultado, linha do tempo e builds, pelo que foi lido durante a partida |
| ~20 s | placar, gráfico com objetivos, itens e runas |
| ~60 s | dano por campeão e as dicas |
| depois | quem matou quem e o elo |

Os tempos são estimados pelas etapas medidas; falta cronometrar na nova ordem.

## 4. O app no controle, menos durante a partida

**Uma permissão só**, ligada e desligada num botão, como o usuário pediu: "Deixar o app controlar o jogo entre as partidas".

1. **Fim**: coleta pela própria tela de fim de jogo, sem passar pelo histórico.
2. **Fila**: o botão "Buscar partida" fica na análise, que continua no ar. O app volta ao saguão e aperta encontrar partida.
3. **Aceitar**: a janela de aceitar é apertada quando aparece.
4. **Draft**: declarar, banir, escolher, runas e feitiços pelo app, a cada clique do usuário.
5. **Carregamento**: como hoje. **Durante a partida, nenhum toque**, sem exceção.

Travas: antes de cada toque o app confere que a tela é a esperada, e depois confere que mudou; em dúvida, para e avisa. Mexer no
celular ou clicar em "Parar" interrompe na hora. Cada passo é provado em treino contra bots antes de valer em ranqueada.

**O risco**: automatizar toques pode render punição da Riot à conta que estiver aberta. A fila e o aceitar são os mais visíveis, porque
acontecem em toda partida. O coletor hoje se recusa a rodar com a conta principal por isso.

Faltam duas imagens que o app nunca viu: a janela de aceitar partida e o saguão com o botão. A tela de fim aparece nas gravações.

## 5. Temas, para um campeonato um dia

Cores, fontes e desenhos da cena já vêm de um lugar só (`tema/forja.css`), mas os desenhos da forja (bigorna, martelo, fogo) estão no
código. Por agora: fazer as telas novas sem escrever "forja" dentro delas, para um tema virar um arquivo depois. Uso oficial depende
de autorização da Riot.

## Ordem proposta

1. ✅ (31/12, `docs/ao-vivo-analise.md`, "A linha do tempo"; falta a crítica do usuário) Ler os objetivos e abates do gráfico, inclusive das partidas antigas, e montar a linha do tempo com a última partida real, para o
   usuário criticar olhando.
2. A análise por partes ao fim, e os três cartões.
3. A permissão única: primeiro a coleta pela tela de fim, depois fila e aceitar, por último o draft.
4. Quem matou quem.

## O que o usuário decide

1. **Em quais contas** o app pode controlar o jogo: só na smurf (recomendado) ou também na principal.
2. **Aceitar partida**: sozinho, ou com 3 segundos para cancelar no app (recomendado).
3. **Para quem é a análise** primeiro: o público da live (poucas coisas, grandes, passando sozinhas) ou o usuário (tudo, com o mouse).
   Recomendado: a mesma linha do tempo, com os detalhes só no mouse.
4. **Começar pela linha do tempo** ou pela fila automática.
