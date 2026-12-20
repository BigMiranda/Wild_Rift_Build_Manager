# Rodada 35 — Níveis das IAs por limitação, e a dificuldade de cada saída

> Prompt para o Claude Code, no branch `main`, **depois da Rodada 34** (as saídas das guias). Leia o `CLAUDE.md`, a
> `docs/proposta-site-enxuto.md` ("IAs com níveis"), os docs das rodadas 21 (a liga e a reavaliação), 27 e 34.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/rodada-35.md`.

## O que o usuário quer, e a dúvida dele
O usuário quer saber o quanto cada saída de uma guia exige do jogador, e duvida que dê para simular bem os níveis.
- **Por isso, os níveis não vêm de treinar IAs diferentes:** vêm de **uma IA só com limitações**, e cada nível tem de
  ser provado.
- **Só o topo pode ser ancorado no real:** as partidas reais são de Desafiante, Grão-Mestre e Lendária. Os outros
  níveis ficam como fácil e médio, **sem nome de elo**.

## Parte 1 — As limitações
No seed (`niveis_ia_*.yml`), cada nível é um conjunto de limitações aplicadas por cima de qualquer cérebro (Tático,
IA da liga, planos):
- **tempo de reação:** decidir a cada X ms, e não a cada passo;
- **erro de mira:** desvio e chance de errar as habilidades que miram;
- **visão:** ignorar ameaças fora de uma distância, ou que surgem fora da visão, por Y ms;
- **disciplina:** chance de largar o plano, de trocar sem vantagem ou de perseguir longe demais;
- **recursos:** chance de gastar a recarga principal fora da janela.

**Três níveis:** difícil (sem limitação, ou quase), médio e fácil. As limitações são determinísticas pela semente, como
o resto da Arena.

## Parte 2 — Provar a ordem
- **Luta espelhada** (o mesmo campeão e a mesma build dos dois lados), em vários campeões de classes diferentes: o
  difícil vence o médio, e o médio vence o fácil, por mais que o ruído (os erros-padrão da Rodada 21).
- **Se um par não respeitar a ordem,** ajuste as limitações daquele nível. O doc diz quais.

## Parte 3 — Ancorar o difícil no real
- **O nível difícil na partida simulada** comparado com as partidas reais (Rodadas 24 e 25):
  - mortes por minuto;
  - abates por minuto;
  - a distribuição da parcela de dano por classe;
  - a duração.
- **Ajuste só as limitações** do difícil (nunca as fichas) até ele ficar dentro do intervalo do real, nas partidas de
  ajuste da calibração. Confira uma vez nas de teste.
- **O médio e o fácil** ficam onde a Parte 2 os pôs.

## Parte 4 — A dificuldade de uma saída
- **A dificuldade** é o quanto a efetividade da saída cai do nível difícil para o fácil, nas mesmas lutas e sementes,
  normalizada pela queda média da classe. Sai em 0 a 5 estrelas, com uma casa, como as outras notas.
- **A conferência com o usuário, antes de publicar:** uma lista de casos que ele conhece. Ex.:
  - Lee Sin, Riven e Yasuo devem sair mais difíceis que Garen, Malphite e Annie;
  - para o mesmo campeão, a saída de "punir o recurso" deve sair mais difícil que a de "trocar e recuar".
  - Ponha a lista em `docs/prompts/pendencias-usuario.md` para ele aumentar ou corrigir.
- **Se a ordem medida não bater com a lista** em pelo menos 80% dos pares (seed), a dificuldade **não vai para o
  site**, e a saída mostra "dificuldade não medida". O doc diz o que discordou.

## Parte 5 — Onde os níveis aparecem
- **Na Arena e na partida simulada:** escolher o nível de cada lado.
- **Na guia:** a dificuldade de cada saída (quando passou na conferência) e a efetividade por nível. Ex.: "★4,3
  difícil · ★3,1 fácil".
- **Na caixa:** só o que passou na Parte 4.

## Parte 6 — Fechamento
🎯 **Testes:**
- as limitações são determinísticas;
- o nível difícil sem limitação dá exatamente a luta de hoje (as lutas de referência não mudam);
- a ordem difícil > médio > fácil num campeão de teste.

**Ao fechar:**
- o doc traz a tabela da ordem, a âncora no real e a conferência com o usuário;
- o `CLAUDE.md` atualizado;
- a linha desta rodada na `fila-domingo.md`.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão por nome no código. A lista de conferência é dado, num seed ou doc.
- Sem push.
