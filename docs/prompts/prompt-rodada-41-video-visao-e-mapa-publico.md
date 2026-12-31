# Rodada 41 — O vídeo da partida, a visão no minimapa, o mapa público da live e a precisão das lutas simples

> Prompt para o Claude Code, no branch `main` (último commit revisado: e7c50a4). Leia o `CLAUDE.md`,
> `docs/ao-vivo-celular.md`, `docs/ao-vivo-estudio.md`, `docs/ao-vivo-analise.md`, `docs/ao-vivo-obs.md` e
> `docs/rodada-31.md` (o veredito da calibração).
>
> **Execute em sequência.** Um commit por parte (sem push), testes limpos; registre em `docs/rodada-41.md`. Onde uma
> parte depender de uma medida ou de uma escolha do usuário, escreva em `docs/prompts/pendencias-usuario.md` e siga
> para a próxima que não dependa dela.
>
> Este prompt só traz o que falta. Reaproveite a gravação por partida, o vínculo com a partida e o plano, o segundo do
> relógio no vídeo (`zero`), os replays e a leitura de ouro, abates, loja e placar: não refaça nada disso.

## O que o usuário quer

1. Analisar o vídeo da partida, e não prints soltos: onde cada campeão estava, que habilidades foram gastas, recargas,
   vida, mana, distância para o adversário de rota e estilo de jogo. A pergunta principal é **"o que eu fiz quando tomei
   tanto dano na rota, e o que fiz quando não tomei?"**.
2. Saber o que cada time enxerga, com o minimapa claro, escuro ou misturado, contando moitas e inimigos fora de vista.
3. Um **minimapa próprio para a live**, no lugar do mapa coberto, que deixe o público ver que há uma luta ou um gank sem
   entregar informação a quem joga contra ele.
4. Lutas simples simuladas com erro muito baixo, e uma Arena bonita de assistir.

## Regras que valem para todas as partes

- **Durante a partida, nenhum toque no jogo.** O leitor só olha.
- **Nada novo para o jogador durante a partida.** Recarga estimada do inimigo, última posição, área provável, quem vê
  quem: nada disso aparece no app, em aviso ou em som enquanto a partida corre. A análise é só depois do fim. A única
  leitura nova ao vivo é a do mapa público (Parte 5), e ela só aparece na página do OBS.
- **Medido, estimado e desconhecido são três coisas**, no dado guardado e na tela. Na dúvida, o leitor recusa.
- **Privacidade:** vídeos, quadros e nomes de jogadores nunca vão para o git, um log, o site ou o export. Uma tabela
  nova entra em `RealMatchScreenService.TABLES`, em `PublicExporter.DROPPED` e no apagar de um colega.
- **Leves por padrão:** a análise do vídeo é um trabalho em segundo plano que pausa, continua e nunca roda durante uma
  partida. Meça o tempo e escreva no doc; não prometa um tempo antes de medir.
- Cálculo puro separado do desenho e da captura, com testes. Textos em PT e EN.

## Parte 1 — Um vídeo limpo para analisar

**O problema:** o OBS grava a cena já montada, e nela o mapa coberto fica por cima do minimapa
(`obsScene.js`, a peça `mapa`: 19% × 40% do jogo). Pelo código, a gravação da partida não serve para ler o minimapa.
Confirme numa gravação do usuário antes de começar.

- **Guarde o vídeo do celular antes da cena.** O app já recebe a imagem comprimida (`live/PhoneScreenService`,
  `PhoneStream`): grave esse mesmo fluxo em arquivo, sem comprimir de novo e sem abrir um segundo fluxo no celular.
- Opção à parte, "Guardar o vídeo limpo para a análise", desligada de início. Começa e termina com a partida, com o
  `zero` do relógio e o vínculo com a partida que a gravação do OBS já tem.
- Uma queda do cabo não perde o que já foi gravado. O trecho que falta fica marcado como falta.
- A tela diz quanto espaço os vídeos ocupam. **Nada é apagado sozinho**; ofereça "apagar o vídeo e manter a análise".
- **O vídeo limpo nunca vai para a live.** Os replays continuam usando a gravação do OBS.
- Sem a tela do celular no app, não há vídeo limpo: a análise então usa o do OBS e deixa o minimapa como "coberto".

**Pronto quando:** uma partida inteira gravada abre, tem o minimapa visível e o relógio lido bate com o do vídeo em até 1 s.

## Parte 2 — O que o vídeo diz do usuário

`tools/video/` (Python; reaproveite `tela.py` e `texto.py`; OpenCV para ler o vídeo). Meça e escolha o ritmo: comece com
10 quadros por segundo para vida e habilidades.

- **Que tela é:** jogo, loja, placar, **mapa aberto**, morto, outra. Só mede vida e habilidades no jogo.
- **Vida, escudo, mana ou outro recurso** do usuário.
- **Cada habilidade, feitiço e ativo de item:** pronta, em recarga (o número escrito no botão), sem mana, bloqueada. Um
  uso é a passagem de pronta para recarga; habilidades com carga ou reconjuração têm regra própria.
- **Controle sofrido**, quando a tela mostrar.
- **Recarga da ultimate dos outros:** veja se o placar aberto ou os retratos dos aliados a mostram. Se mostrarem, leia;
  se não, escreva no doc que o jogo não mostra.

## Parte 3 — O minimapa: quem está onde

- **Calibragem:** a relação entre os pixels do minimapa e o mapa da Arena (`mapa_7_3d.yml`, 40 unidades por pixel no print
  base) para o tamanho do vídeo, conferida pelas torres e pelos Nexos. Refaça sozinha se o tamanho do minimapa mudar.
- **Os dez campeões** pelo retrato dentro do círculo da cor do time, só entre os dez da partida. Siga cada um no tempo:
  ninguém pula mais do que a velocidade permite, salvo teleporte, volta à base e ultimate global.
- **Ícones em cima uns dos outros:** prefira "não sei" a trocar dois campeões.
- **Também no minimapa:** torres de pé e caídas, tropas por rota, sentinelas aliadas e as inimigas reveladas, pings e o
  retângulo da câmera. Os dois últimos precisam sair da leitura de claro e escuro.

## Parte 4 — A visão: claro, escuro e os dois juntos

**Claro e escuro.** O minimapa pode estar todo claro, todo escuro ou misturado, e o leitor tem de acertar os três.

- **Não compare uma parte do mapa com a outra:** num mapa todo claro ou todo escuro isso inventa uma divisão. Compare
  cada ponto com **duas referências do mesmo ponto**, uma clara e uma escura, tiradas de muitos quadros. Chão claro na
  sombra e parede escura iluminada deixam de confundir.
- Saída por célula da grade do mapa: `claro`, `escuro` ou `incerto`, com a confiança. Tire antes os ícones, os pings, as
  tropas e o retângulo da câmera, e alise no tempo para não piscar.
- Uma referência para cada aparência do mapa: os dragões mudam o terreno. Sem referência para ela, `incerto`.
- **De onde vem a luz:** campeão, tropa, torre ou sentinela aliada. Uma área clara sem nada disso é visão de origem
  desconhecida. Os alcances de visão não estão no projeto: peça a medida em `pendencias-usuario.md`, e até lá marque EST.

**Os inimigos, em três estados:**

| Estado | O que se guarda |
|---|---|
| visto | a posição medida |
| sumido há pouco | a última posição e a área que ele alcança desde então, pela velocidade e pelas paredes |
| sumido há muito | só a probabilidade por região, pela média do minuto e da função |

- Um inimigo que some perto de uma moita pode estar nela: use as `moitas` do mapa.
- Uma área **clara** e sem o inimigo o exclui de lá, menos nas moitas, onde pode estar escondido, e nos campeões
  invisíveis.
- **O que nunca se sabe:** a sentinela inimiga que não foi revelada. A tela da análise diz isso.

**Na análise** (depois da partida): a porcentagem do mapa e do rio com visão por minuto, quanto tempo cada inimigo ficou
sumido, os ganks sofridos com e sem aviso no minimapa, e quanto o usuário avançou com o caçador inimigo sumido.

## Parte 5 — O mapa público da live

**O pedido:** no lugar do mapa coberto, um minimapa que mostre só **o que os dois times já sabem**, para o público perceber
uma luta em equipe ou um gank em outra rota. Quem estiver assistindo para jogar contra o usuário não pode ganhar nada.

**Desenho:** mais um valor em `cena.mapa.mostra` (`publico`), na mesma peça. O mapa é **redesenhado** (o chão do `RiftMap` e
os retratos): nenhum pixel do minimapa do jogo passa, nem numa transição.

**Quem aparece:**

| Quem | Aparece quando |
|---|---|
| aliado, e o próprio usuário | um campeão, tropa ou torre **inimiga** visível o tem no alcance de visão, sem parede nem moita no meio |
| inimigo | está visível para o nosso time **e** ele próprio vê algum aliado: os dois lados sabem do contato |
| morto, torre caída, objetivo feito | sempre: o jogo anuncia aos dois times |

**Quem nunca aparece:**
- inimigo visto só por uma sentinela, por uma habilidade ou de dentro de uma moita: entregaria a nossa visão;
- aliado que não se sabe se foi visto;
- sentinelas, pings, tropas e o **claro e escuro** da Parte 4, porque o contorno da luz mostra onde estão as sentinelas.

O jogo não diz quando um aliado foi visto: isto é dedução. **Na dúvida, esconde.** Um campeão a menos é um erro aceitável;
um a mais é um vazamento.

**Avisos para o público**, contando só quem já está no mapa público: "Luta no Dragão, 3 contra 2", "Gank no Meio". Um
aviso dura o bastante para ser lido e não pisca.

**Segurança:**
- leitura com mais de 1,5 s, minimapa não reconhecido, confiança baixa ou leitor parado: volta na hora a tampa opaca;
- um atraso opcional, em segundos, só para este mapa;
- não aparece no app nem na prévia da cena durante a partida, porque "o inimigo está vendo este aliado" é informação que o
  jogo não dá ao jogador. Na prévia, use uma partida antiga;
- desligado de início. Só pode ser escolhido depois de passar na prova abaixo.

**Prova:** situações montadas (moita, parede, sentinela, inimigo invisível, ícones sobrepostos, mapa todo claro, todo escuro,
misto, leitor parado) e trechos de 5 partidas conferidos pelo usuário. **Nenhum vazamento.** Escreva também quantas vezes
escondeu alguém que podia mostrar. Meça o peso no PC e no celular com a live montada.

## Parte 6 — A fase de rotas: o adversário e as trocas

- **O adversário na tela principal:** vida, escudo e distância. O minimapa é pequeno demais para dizer se ele está no alcance.
  Converta pixels em unidades pela perspectiva da câmera, conferida com alcances conhecidos de habilidades.
- **As habilidades dele:** comece por um confronto que o usuário grave bastante. Só conta o que foi visto. A recarga é uma
  faixa, pelo posto possível e pelos itens lidos no placar. Um modelo treinado só entra se formas e cores não bastarem.
- **Uma troca** começa quando um dos dois perde vida para o outro e termina depois de alguns segundos sem dano (o limite no
  seed, EST). Guarde: quem começou, a distância, habilidades gastas, vida e mana perdidas de cada lado, tropas em volta e
  quem mais estava visível.
- **Dano sem dono:** o que não der para atribuir ao adversário, a tropa, torre ou caçador fica "sem origem". Confira o total
  com o dano sofrido da partida coletada.
- **Na análise:** as 3 trocas que mais custaram e as 3 melhores, cada uma com o trecho do vídeo e uma frase do que aconteceu.
  Uma causa só é dita quando a medida a mostra, como "sua 3 estava em recarga havia 4 s".

## Parte 7 — O estilo de jogo, pelas médias

- **Medidas por partida:** distância mediana do adversário, tempo no alcance dele, trocas por minuto, quem começa, saldo de
  vida, dano sofrido com habilidades em recarga, mana gasta por minuto, tempo sem mana para o combo, quanto avança na
  rota, saídas da rota, volta à base e objetivos em que estava.
- **Por campeão, confronto e minuto**, com quantas partidas e a faixa de incerteza. Sem partidas bastantes, não aparece.
- **O viés da visão:** as posições médias dos inimigos vêm só de quando foram vistos, e quem está escondido costuma estar
  onde é perigoso. Mostre "visto em X% do tempo" ao lado. Nunca trate "não visto" como "não estava".
- **O uso:** comparar vitórias e derrotas, e o começo e o fim da temporada, pela mesma regra de sorte dos relatórios.

## Parte 8 — A mana passa a custar

Hoje a Arena sabe cobrar recurso (`canPay`, `POOL_RESOURCES`), mas nenhuma ficha de `kits_7_3i.yml` traz custo de mana. As
IAs conjuram de graça, e as builds com muita redução de recarga saem melhores do que são.

- **Custo por posto** e recurso de cada ficha, com a fonte e `EST` onde faltar. Mana máxima e regeneração vêm da ficha do
  campeão, com itens e runas; confira a unidade da regeneração antes de usar.
- O que devolve ou gasta mana (itens, runas, passivas) entra com teste próprio.
- **Muda as lutas de propósito:** mostre a diferença nos golden, regrave com a justificativa, suba `FIGHT_RULES` e
  `regras_luta.yml` juntos e deixe a rotina medir as IAs de novo.
- **Confira o caso do usuário:** Ornn com muita redução de recarga cedo tem de ficar sem mana numa troca longa. Compare com o
  que a Parte 2 leu nas partidas dele.
- Atualize o README, que diz que a mana não é cobrada.

## Parte 9 — Lutas simples com erro baixo

Nenhum teste compara uma luta simples inteira com o jogo. As partidas reais misturam número errado com decisão errada.

- **O roteiro do Treino**, em `docs/fichas/roteiro-treino.md`, para o usuário gravar. Comece por Ornn × Darius (fichas A e sem
  depender de crítico): nível, itens, runas, distância e as ações de cada gravação.
- **O comparador:** lê o vídeo (Partes 2 e 6), repete as mesmas ações na Arena nos mesmos segundos e põe os dois lado a lado,
  com o primeiro instante em que se separam.
- **Os degraus.** Só se passa ao próximo quando o anterior fecha:

| Degrau | Erro aceito (EST) |
|---|---|
| um golpe ou uma habilidade | 1 ponto de dano |
| combo em alvo parado | 1% do dano e 0,1 s |
| troca de 10 s com itens e runas | 3% |
| 1 contra 1 com as ações copiadas do vídeo | 5% da Vida final |
| 1 contra 1 com a IA decidindo | a chance de vitória, nunca o resultado exato |

- **Crítico:** a luta usa a média. Para repetir uma gravação, aceite os críticos vistos nela; o padrão não muda.
- Corrija a ficha ou a regra que a medida apontar, com a fonte. **Nunca ajuste um número só para o total fechar.**
- Acertar as simples não garante as gerais, que dependem das decisões. O veredito da calibração continua sendo o das
  partidas reais.

## Parte 10 — O comportamento da IA, pelas médias

Só depois das Partes 7 a 9. Use as médias do usuário (distância, quando troca, quando recua, reserva de mana) como mais um
estilo, sem mexer nas fichas. Separe partidas de ajuste e de teste, e só aplique se as de teste melhorarem além da sorte.

## Parte 11 — A Arena bonita de assistir

O motor não muda de linguagem. Só o mapa da tela muda; o resto segue em React, no app e no site.

- **O golpe como evento:** instante, quem, em quem, fonte, valor, tipo, crítico e escudo. Só com quadros, fora da impressão das
  lutas; rode de novo `gerar_codec_nucleo.py` e a paridade com o navegador.
- **O mapa em PixiJS**, carregado só ao abrir a Arena, com o SVG de hoje de reserva: movimento suave entre os quadros de
  0,1 s, retratos, rastros, impactos, áreas, barras de vida e escudo e números de dano. Clique, passar o mouse, cartão de
  recarga e destaque continuam iguais.
- **Comece por Ornn × Darius** e mostre ao usuário antes de levar para todos.
- **Os momentos que decidiram a luta** marcados na linha do tempo: o combo, a recarga errada, o item que ativou.
- Um aviso discreto de que é simulação, com a qualidade da ficha.

## Metas do leitor (EST)

Conferidas à mão em trechos de partidas que o leitor nunca viu. Uma parte que não chega à meta fica no Laboratório.

| Leitura | Meta |
|---|---|
| vida e mana do usuário | erro de até 2% |
| usos das habilidades do usuário | 95% achados, no máximo 2% inventados |
| campeão visto no minimapa | 95% com o nome certo, erro de até 3 pixels |
| claro e escuro | 95% das células, medido à parte no mapa claro, no escuro e no misto |
| trocas com o adversário | 90% achadas |
| mapa público | nenhum vazamento |

## Para o usuário decidir

Siga com o recomendado; anote a resposta quando vier.

1. **Mapa público:** o próprio usuário segue a mesma regra dos aliados (recomendado) ou aparece sempre, já que a tela do jogo
   mostra mais ou menos onde ele está?
2. **Atraso do mapa público:** nenhum (recomendado, pois só mostra o que os dois sabem) ou alguns segundos?
3. **Primeiro confronto** para ler as habilidades do adversário: o que ele mais tiver em vídeo (recomendado) ou outro.

## Fora desta rodada

O app controlar o jogo entre as partidas, a análise por partes ao fim, os três cartões e "quem matou quem": estão em
`docs/plano-ao-vivo.md`, à espera do usuário.
