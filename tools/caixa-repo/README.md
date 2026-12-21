# Forja de Builds · Wild Rift

Um site estático sobre builds de **League of Legends: Wild Rift**: para cada campeão, a guia (que build fazer e quando
ela muda), a bancada da build (o que ela dá a cada minuto e contra cada tipo de inimigo), a comparação de duas builds e
uma Arena que roda lutas simuladas no próprio aparelho.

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

No site, abra a guia de um campeão, use **Copiar para editar**, mude o que quiser e exporte em **Minhas**. Depois abra
uma issue com o formulário **"Enviar uma guia"**. As guias enviadas são revisadas à mão.

## Como atualizar (para o autor)

No repositório do app, `python tools/publicar_caixa.py --repo <este repositório>` monta o site e troca o conteúdo
daqui (menos `.git/` e `.nojekyll`). Depois, um commit e um push no `main`: o GitHub Pages publica a raiz do `main`.
O passo a passo está em `docs/caixa-publicar.md` do app.
