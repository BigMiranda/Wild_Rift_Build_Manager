# Rodada 37 — A caixa no GitHub Pages, no lugar do site estático, com o visual da forja

> Prompt para o Claude Code, no branch `main`, **depois das Rodadas 33 e 34** (os troncos e as guias com saídas); a 35
> e a 36 entram se já tiverem passado. Leia o `CLAUDE.md`, a **`docs/proposta-site-enxuto.md`** (as telas, a trava da
> tampa e as etapas 4 e 5), o `docs/rodada-11b.md` (o site estático, a exportação e o filtro de privacidade) e os docs
> das rodadas 32 a 36.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-37.md`.
> **Não publique nada:** deixe pronto para o usuário ativar o Pages.

## Decisões do usuário (20/12/2026)
- **Onde:** a caixa vai para o **GitHub Pages deste repositório**, como nova versão do site público, **no lugar do
  site estático** (que hoje vive num repositório à parte).
- **Sem servidor:**
  - o frontend é React;
  - os dados são JSON tirados do banco do app (o mesmo filtro de privacidade da exportação de hoje);
  - os cálculos rodam no navegador;
  - **das IAs vai só a última versão aceita** de cada campeão (e de cada classe).
- **As notas:** 0 a 5 estrelas com uma casa. A da IA e a do autor ficam separadas (Rodada 34).
- **Aprovação automática:** pela trava do arquétipo (Rodada 33).
- **Visual novo para os dois sites (a caixa e o app local):** cores quentes, um tema minimalista da **forja**.

## Parte 1 — As telas da caixa
São as da proposta: **Campeões, Guia, Build, Comparar e Sobre**, e a **Arena** só se a Rodada 36 passou. As regras:
- **a trava da tampa:** uma tela ou recurso só entra se responde a uma das três perguntas da proposta e termina numa
  frase de conclusão;
- **Campeões:** a entrada, com retratos, busca e rota. Abrir um campeão mostra a guia publicada dele (Rodada 34), com
  a origem ("da IA", "vista em N partidas", "do autor");
- **Guia:** a mesma tela em árvore do app local, só leitura:
  - o visitante põe os retratos dos dois times e a árvore acende as saídas da vez, com as notas;
  - "copiar para editar" guarda a cópia no navegador dele, com exportar e importar em JSON;
- **Build:** a "bancada" da proposta (resumo, status, habilidades, itens, ordem) e os cinco cartões de inimigo. É a
  mesma tela no app local, que ganha a bancada como uma visão de Build;
- **Comparar:** duas builds ou duas saídas lado a lado, só com as diferenças em destaque;
- **Sobre:**
  - de onde vêm os dados: partidas de elo alto, das contas do autor e das contas autorizadas, sem nomes; o patch;
  - o que é simulado e o que é contado;
  - o aviso "não é afiliado à Riot Games".
- **Celular primeiro:** nenhuma caixa de seleção com mais de 7 opções; campeão, item e runa se escolhem por imagem.
- **O código:** `frontend/src/caixa/`, com build próprio (`VITE_CAIXA=1`), como o site estático fazia. Não é o app
  local com partes escondidas.

## Parte 2 — Os dados
- **Exportar** (`tools/exportar_caixa.py`, sobre a exportação de hoje, com o `PublicScrubber`) para
  `frontend/public-caixa/dados/`. Entram:
  - catálogo, fichas e textos com o selo Números;
  - guias publicadas e troncos;
  - grupos;
  - os agregados das partidas (Rodada 32, só contagens);
  - as IAs (a última aceita, uma por campeão e por classe);
  - o núcleo da Rodada 36, se passou.
- **Divididos por campeão,** carregados quando o visitante abre aquele campeão.
- **O orçamento, num teste:**
  - o site inteiro abaixo de 300 MB (o Pages aceita até 1 GB);
  - abrir a página inicial e um campeão abaixo de 5 MB;
  - nenhum arquivo acima de 50 MB.
- **O histórico do git:** a exportação só reescreve os arquivos que mudaram, com o conteúdo estável (ordem e números
  fixos), para que um dia sem mudança não gere diferença.
- **Privacidade:** o teste da exportação de hoje vale aqui. Nada de partidas, nomes, contas, anotações, builds privadas
  ou guias privadas. Um teste procura no que foi exportado qualquer nome do banco de jogadores.

## Parte 3 — Publicar pelo GitHub Actions
- **Um fluxo** (`.github/workflows/caixa.yml`): a cada push no `main` que mexa em `frontend/src/caixa/` ou nos dados,
  faz o build da caixa e publica no Pages.
- **A base do Vite** é relativa ou `/Wild_Rift_Build_Manager/`, e as rotas vão por hash (como o site estático).
- **O passo a passo para o usuário** (`docs/caixa-publicar.md`):
  - ativar o Pages com a origem "GitHub Actions";
  - o primeiro push;
  - como conferir;
  - como aposentar o repositório do site estático, quando ele decidir.
- **Não ative nada e não faça push.** O código do site estático (`frontend/src/site/`, `tools/site-repo/`) fica como
  está até o usuário confirmar a troca. O doc diz o que apagar depois.

## Parte 4 — O visual da forja, nos dois sites
Um único arquivo de cores e medidas (`frontend/src/tema/forja.css`), usado pela caixa e pelo app local.
- **Cores** (pontos de partida; confira o contraste AA):
  - fundo de carvão `#1A1412`;
  - superfícies de ferro `#2E2420`;
  - bordas `#4A3A32`;
  - texto de cinzas `#EDE4DA`, e o secundário `#B8A99A`;
  - **brasa** `#E8742A` para ações, o caminho aceso da guia e a seleção;
  - **metal fundido** `#F2B23E` para as estrelas e o que é bom;
  - alerta `#D9483B`.
- **As cores dos tipos de dano continuam distintas e legíveis:** o mágico em azul-violeta não pode se confundir com o
  físico. Confira todos os gráficos.
- **Detalhes discretos:**
  - um brilho de brasa nos realces e no foco;
  - textura leve de metal batido só no cabeçalho;
  - o ícone de bigorna para a marca.
- **Minimalismo:** poucos tons, nada piscando, movimento só em transições curtas, e respeito ao "reduzir movimento" do
  sistema.
- **Nada de arte da Riot:** sem arte, retrato ou logo do Ornn. O tema é a forja, não o personagem. Os retratos dos
  campeões e os ícones de itens continuam como hoje no app.
- **O app local** passa a usar as mesmas variáveis, tela por tela, sem mudar o layout. Mostre prints antes × depois de
  5 telas no doc.

## Parte 5 — Fechamento
🎯 **Testes:**
- o build da caixa não importa nada do app local fora do que foi permitido (uma lista no teste);
- a exportação é estável (rodar duas vezes sem mudança não muda nenhum arquivo);
- o orçamento de tamanho;
- a privacidade;
- o contraste das cores do tema (um teste que calcula a razão).

**Ao fechar:**
- o doc traz prints da caixa no desktop e no celular (375 px) e o tamanho do site;
- o `CLAUDE.md` atualizado;
- a linha desta rodada na `fila-domingo.md`;
- **pendência do usuário:** uma semana de uso da caixa local (`localhost`), e então "pode subir".

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas no app. O fluxo do Actions só usa as ações oficiais do GitHub.
- Sem push, sem ativar o Pages, sem mexer em configurações do repositório.
=== FIM ===
