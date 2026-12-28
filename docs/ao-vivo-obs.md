# Ao vivo: sugestões das partidas reais, meu plano e a página do OBS (28/12/2026)

Pedido do usuário: um layout dinâmico no OBS com a build e as runas da partida, acompanhando o draft e o plano que ele
monta. Só no app local (nem o site nem a versão pública têm estas rotas), sem ler a tela do jogo: tudo é informado com
o mouse no PC.

## O que a tela sugeria antes, e agora

As telas do Ao vivo ainda usavam a progressão antiga (Descoberta, builds salvas, guias da IA). Dos 60 itens sugeridos
numa partida de exemplo, 26 eram comprados por menos de 10% dos jogadores reais daquele campeão.

`arena/progressao/RealProgression` monta a mesma cadeia "o que tem → próximo item" só com as builds das partidas
confirmadas (`TrackService.realBuilds`), com a bota no lugar em que se compra. Medido tirando a partida de fora
(`RealProgressionReportTest`, `-Dlive.report=<cópia do banco>`; 2.071 builds, 208 partidas, 8.336 compras):

| Acerto do próximo item | Antes | Agora |
|---|---|---|
| 1º palpite | 8,5% | 35,8% |
| entre os 3 primeiros | 17,2% | 61,7% |
| entre os 3 primeiros, do 3º item em diante | 19,4% | 52,1% |

O Atlas, os bancos das IAs e as tabelas do draft continuam com o modelo antigo: trocar mudaria o que eles já mediram.

## O que o usuário informa e o que vem preenchido

Obrigatório: só os campeões. O resto é o mais provável, apagado na ficha até ele confirmar ou trocar
(`arena/draft/LikelyService`, `POST /api/draft/provaveis`):

- **Rota**: a atribuição do time (Rodada 20.b), agora com as partidas reais: Golpear diz selva, item de suporte diz
  suporte, o resto se divide pelas outras rotas na proporção do meta. O meta vale 10 partidas (`partidas_do_meta`, EST).
  Só com o meta, o Ornn sozinho no draft saía Suporte 77%, contra 9 de 117 partidas reais.
- **Feitiços e runas**: a página e o par mais usados naquela rota (3 partidas ou mais; menos que isso, a regra antiga).
- **Itens**: a cadeia acima, com o que já foi comprado e o time inimigo.

## Meu plano

`frontend/src/livePlan.js` (puro) e `components/LivePlanPanel.jsx`. O plano é uma guia pequena guardada na partida
(`game.plan`): os mesmos nós da árvore das guias. Parte da build mais usada, de uma guia ou do plano que o usuário já
guardou contra aquele adversário, e segue o draft até ele mudar algo.

- **"E se…"** abre outro caminho, que nasce como cópia do padrão: na frente, atrás, um inimigo fez um item, passou do
  minuto, ou uma frase do usuário (condição `situacao`, que só ele marca; nas simulações vale sempre "não").
- **O ramo ativo**, nesta ordem: o clique do usuário; um item dele que só existe num ramo; o que ele informou da
  partida (o Mordekaiser fez Liandry); o padrão.
- **As runas** são as confirmadas na ficha; editar no plano muda a ficha também.
- **"Guardar no meu guia"** põe o plano em "Meus planos", guia privada do campeão, um caminho por adversário. Na próxima
  partida contra ele, o plano já aparece.

## A página do OBS

`#/obs` (`pages/Obs.jsx`), um link só: mostra a última partida salva e pergunta ao app a cada segundo
(`GET /api/draft/obs?desde=`, que responde só a versão quando nada mudou). O desenho sai do tamanho da fonte:

| Tamanho | Mostra |
|---|---|
| Tela inteira (1920 × 1080) | o plano todo, com o ramo ativo aceso |
| Quadrado (400 × 400) | o próximo item e a próxima decisão, opaco para cobrir o mapa |
| Faixa (1200 × 150) ou em pé (150 × 900) | runas, feitiços e a build a seguir |

No OBS o tamanho se define na Largura e na Altura das propriedades da fonte Navegador. Arrastar a borda só estica.
O botão "Aparecendo / Escondido" some com tudo sem mexer no OBS.

## Os planos na campanha de guias

`GuideCampaignService.ownBuilds`: os caminhos das guias escritas pelo usuário (nunca as da IA) entram como builds
candidatas ao lado das reais, até 4 por campeão (`planos_do_usuario` em `guias_7_3h.yml`). Um caminho curto é completado
pela build mais usada; com menos de três itens fechados não entra. Passam pela mesma régua: só ganham lugar na guia geral
se vencerem por mais que a sorte. Nenhuma campanha foi rodada com isto ainda.

## Fora, por escolha do usuário

O leitor de runas da tela de carregamento ("Sem leitor por enquanto").
