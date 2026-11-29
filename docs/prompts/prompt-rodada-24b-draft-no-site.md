# Rodada 24.b — Draft e partida no site público dinâmico

> Prompt para o Claude Code, para rodar **quando o Draft e partida estiver funcional** (Rodadas 20, 20.b e 23,
> com as pendências fechadas) **e o site dinâmico pronto** (Rodada 24). Leia o `CLAUDE.md` e os docs das rodadas 20,
> 20b, 23 e 24.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-24b.md`.

## Antes de começar: confira que está pronto
Pare e registre o que falta se algum destes não estiver feito:
- os três formatos da 20.b (Ranqueada, Campeonato e Fearless), com o início da 2ª fase confirmado pelo usuário;
- a meta importada (`tools/importar_meta.py`) e as tabelas do draft geradas no patch atual;
- a composição medida na partida inteira (Rodada 20.b, Parte 5);
- o leitor de prints da Rodada 23 com a taxa de acerto registrada.

## Parte 1 — O que roda onde (pela régua da Rodada 24)
Tempos medidos na Rodada 20:

| parte | tempo | onde roda |
|---|---|---|
| listas e árvore do draft | ~0,3 s, com as tabelas prontas | **servidor**: as tabelas vão na exportação |
| primeiro encontro | 5,7 a 15 s | **visitante**, ou pré-calculado (abaixo) |
| builds prováveis | 2,5 a 4,5 s | **visitante**, com cache |
| dicas | 0,7 a 4,7 s | **visitante**, com cache |
| conselho da situação (Rodada 23) | lutas de 10 a 20 s | **visitante** |

**A cadeia de progressão de builds (Rodada 19)** vai na exportação, porque é pequena: as builds prováveis só pela
probabilidade rodam no servidor ou até no navegador puro. A ordem "por importância", que precisa de lutas, fica no
visitante.

**Primeiro encontro pré-calculado:** gere no PC do usuário, pelas tabelas, para os pares de rota mais jogados (os 20
por rota da meta, com os inícios e os estilos), e exporte junto.
- Um par fora da tabela roda no visitante, ou aparece bloqueado com o aviso da Rodada 24.
- Meça o tamanho e mantenha a exportação dentro do limite do servidor (registre).

## Parte 2 — A partida do visitante
- As três etapas (Draft → Carregamento → Partida) iguais às do app.
- A partida acompanhada (`live_game`) fica **no navegador** (IndexedDB), com exportar e importar e o link
  compartilhável.
- **A voz** funciona igual: a API do navegador, só onde existe, com o mesmo aviso de privacidade.
- **Os prints** (Rodada 23):
  - o leitor em Python não roda no navegador: no público, ele roda **no ajudante** (que leva o leitor junto, se o
    tamanho couber; registre);
  - sem ajudante, o botão aparece bloqueado com o aviso;
  - nada de print vai ao servidor.

## Parte 3 — Limites e testes
- O servidor só responde às listas e à árvore do draft e às consultas leves da cadeia, com o limite por IP da Rodada
  11.
- **Testes:**
  - nenhuma rota pesada do draft no servidor público (404);
  - o draft completo funciona só com as tabelas exportadas;
  - uma partida do visitante sobrevive a recarregar a página;
  - o bloqueio aparece sem ajudante.
- As telas em 390 × 844, 844 × 390 e 1920 × 1080.

## Restrições
As da Rodada 24. Nada lê o jogo nem automatiza o cliente; a ferramenta continua voltada a quem assiste.
