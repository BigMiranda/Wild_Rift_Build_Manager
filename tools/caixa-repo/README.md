# Forja de Builds · Wild Rift

Um site estático sobre builds de **League of Legends: Wild Rift**, com as mesmas telas do app do autor: as guias de
cada campeão (runas, feitiços e itens numa árvore de decisões, que você pode copiar e editar), a aba Build inteira (loja,
sequência, gráfico, status, comparações, runas, habilidades), a Arena (lutas simuladas no próprio aparelho), o Draft
(sugestões de escolha e o caminho da guia na partida) e as Fichas da Arena (onde você pode relatar uma falha).

Site: https://bigmiranda.github.io/Wild_Rift_Build_Manager_Public/

**Não é afiliado à Riot Games.** League of Legends: Wild Rift e os nomes dos campeões e itens são da Riot Games.

## De onde vêm os números

Tudo vem de um app local (o *Wild Rift Build Manager*), no PC do autor, e é publicado aqui já pronto:

- **contado**: as builds de cada campeão saem das partidas de alto elo que o autor jogou ou acompanhou (contas dele e
  contas autorizadas). Aqui só aparecem contagens: nenhuma partida, nome de jogador ou conta;
- **calculado**: a linha do tempo de compras e os status a cada minuto, pelo ritmo padrão de ouro e experiência;
- **simulado**: a Arena. As lutas rodam no seu navegador, com o mesmo motor do app (compilado para WebAssembly) e as
  IAs que o app treinou.

Um modelo é um modelo: os números servem para comparar builds entre si, não para prever uma partida.

## Enviar uma guia

No site, abra as guias de um campeão, crie a sua ou mude uma publicada (a mudança vira uma cópia sua) e, no menu ⋯ da
guia, use **Exportar (.json)**. Depois abra uma issue com o formulário **"Enviar uma guia"**. As guias enviadas são
revisadas à mão.

## Relatar uma falha numa ficha

Em **Fichas**, abra um campeão e use **Relatar falha**: abre uma issue já com o campeão e as suas marcações.

## Como atualizar (para o autor)

No repositório do app, `python tools/publicar_caixa.py --repo <este repositório>` monta o site e troca o conteúdo
daqui (menos `.git/` e `.nojekyll`). Depois, um commit e um push no `main`: o GitHub Pages publica a raiz do `main`.
O passo a passo está em `docs/caixa-publicar.md` do app.
