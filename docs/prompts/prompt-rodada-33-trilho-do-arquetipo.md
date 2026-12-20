# Rodada 33 — Builds pelo trilho do arquétipo, e por que a busca puxa para tanque

> Prompt para o Claude Code, no branch `main`. Leia o `CLAUDE.md`, a **`docs/proposta-site-enxuto.md`** (seções
> "Builds de verdade: inverter a busca" e "O que fazer com a limitação das partidas"), os docs das rodadas 14
> (Descoberta e arquétipos), 22 (propósito) e 25, e o commit `3ffff6e` (arquétipos revistos e o ADCaster).
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-33.md`.

## Decisões do usuário (20/12/2026)
- **A caixa** (o site novo) vai para o **GitHub Pages, neste repositório**, e substitui o site estático. É a etapa 2 da
  proposta: o trilho dá o **tronco** das guias.
- **Aprovação automática:** o que passa na trava do arquétipo vai a público; o usuário não revisa build por build.
- **Só os dados que já temos:** sem WrTrueMeta nem Wild Legends. Valem as partidas reais (as do usuário e, a partir da
  Rodada 32, as das contas autorizadas) e o LoL de PC só para sugerir arquétipos de quem tem pouco dado.
- **As builds do site estático** (exportadas em 17/11) estão exóticas e **puxam para tanque**, até em quem devia
  carregar.

## Parte 1 — Medir o viés antes de mexer
- **Três conjuntos de builds,** nos 54 campeões com 8 ou mais builds reais (ou quantos houver hoje):
  - o 1º lugar da última campanha completa;
  - o 1º lugar da Descoberta **de hoje** (o código atual, com o filtro de propósito e os arquétipos revistos), rodada
    para eles no orçamento rápido;
  - as builds reais.
- **Medidas, por classe:**
  - itens defensivos por build (vida, armadura, RM, escudo; pelo seed de status);
  - a parcela de builds de arquétipo "tanque" em campeões cujos jogadores reais quase nunca fazem tanque;
  - o exotismo da proposta (itens usados por pelo menos 10% de quem joga o campeão; itens nunca vistos nele).
- **A causa, pela nota:** dê a nota (`nota_builds`) às builds **reais** mais comuns dos carregadores e às builds tanque
  que a Descoberta dá a eles, no mesmo caso.
  - Se a tanque ganhar na nota, separe que parte da nota faz isso: defensiva, robustez (o pior caso, `p20`), corrida
    (quem morre perde), duelos.
  - Mostre a conta.
- **O doc responde:** as mudanças desde 17/11 corrigiram o viés? Quanto sobrou, e de onde vem?

## Parte 2 — O trilho
Como na proposta, passo a passo:
1. **Os arquétipos que o campeão joga:** das builds reais dele. Com menos de 8 builds, dos campeões da mesma
   subclasse. O LoL de PC só sugere quando nem isso basta, marcado como "sugerido pelo LoL de PC".
   - São 1 a 3 por campeão.
   - O usuário pode corrigir a lista no app (Admin ou na tela do campeão).
2. **Os itens:** os que aparecem no mesmo arquétipo em todos os campeões, com o peso maior para os do próprio campeão.
3. **O núcleo:** os 2 primeiros itens mais **frequentes**. Conta a frequência, não a vitória: com poucas partidas, a
   vitória de um item é quase só sorte.
4. **O ajuste do simulador:** uma troca por vez, dentro do mesmo arquétipo, mostrada como "sugestão" e separada. Ela
   nunca toma o lugar da build base.
5. **A trava, automática:** não é publicada a build fora dos arquétipos do campeão, nem a com menos de 70% dos itens no
   trilho (seed). Vira teste fixo.

**A origem de cada build fica escrita:**
- "vista em N partidas", com as do autor separadas (a conta principal e a smurf do usuário);
- "build do arquétipo", quando o campeão tem poucas builds;
- "sugestão do simulador".

## Parte 3 — A nota sem puxar para tanque
- **Só mexer se a Parte 1 mostrar a causa.** Se mostrar, corrija a nota para os carregadores (Atirador, Mago,
  Assassino e os Lutadores de dano) com o que falta nela:
  - a parcela de dano no time nas lutas de equipe (as três lutas da variante B da calibração);
  - quanto a build mexe na vitória (o w da Rodada 27).

  Isso entra no lugar de parte do peso de "não morrer". Os pesos ficam no seed, com a conta no doc.
- **Conferência:** com a nota nova, as builds reais mais comuns dos carregadores têm de ficar à frente das tanque que a
  Descoberta dava. Se não ficarem, registre e não aplique.

## Parte 4 — A campanha de troncos
- **"Troncos pelo trilho"** em Admin › Campanhas: para cada campeão, os troncos de cada arquétipo e propósito (1 a 3),
  com a sugestão do simulador ao lado, salvos como builds recomendadas **marcadas "do trilho"**.
- **A Descoberta continua no app local** como laboratório. O que vai para a caixa são os troncos.
- **A rotina diária** refaz os troncos quando as partidas reais mudam a frequência de algum item, por um hash dos
  agregados.

## Parte 5 — Fechamento
- **O doc traz:**
  - a tabela da Parte 1 (antes × hoje × real);
  - os troncos de 10 campeões, 5 deles com poucas partidas;
  - o teste da trava;
  - o tempo da campanha.
- **Pendência do usuário:** conferir os 10 troncos, e se reconhece cada um ("sim / não e por quê").
- O `CLAUDE.md` atualizado; a linha desta rodada na `fila-domingo.md`.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas. Python só em `tools/`, com o que já está instalado.
- Nenhuma regra cita campeão ou item por nome no código.
- **Fora da exportação pública:** as partidas reais. Só as contagens agregadas, sem nome, conta ou partida.
- Sem push.
