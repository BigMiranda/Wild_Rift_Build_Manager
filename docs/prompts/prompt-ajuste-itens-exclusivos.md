# Ajuste rápido: só um item de Imolar (os dois que saem da Brasa de Bami)

> Prompt curto para o Claude Code, no branch `main`. Pode rodar sozinho, antes ou depois do patch 7.3h; se o 7.3h já
> tiver criado `loja_7_3h.yml`, aplique nos dois. Commit único, sem push; registre no fim do doc do patch mais recente
> (`docs/patches/7.3h.md` ou `7.3f-7.3g.md`).

## O problema
O usuário notou que o app deixa montar os dois itens que saem da **Brasa de Bami**, e o jogo não deixa. Os dois têm
a passiva **Imolar**:
- Égide de Fogo Solar;
- Resplendor Vazio.

Na loja do app (`loja_7_3g.yml`) nenhum dos dois tem `exclusivo`. Hoje os grupos são: Lâmina Arcana, Lágrima da
Deusa, Penetração de Armadura %, Penetração Mágica %, Salva-Vidas e Item de suporte.

## O que fazer
1. **O grupo:** crie o grupo `Imolar` em `exclusivo` nos dois itens, com o comentário "regra do jogo, conferida pelo
   usuário em 10/12/2026".
2. **A Brasa de Bami:** o componente **não** entra no grupo por enquanto. O usuário só confirmou os dois itens
   finais. Ponha em `docs/prompts/pendencias-usuario.md`: "No jogo, com a Égide de Fogo Solar ou o Resplendor Vazio
   no inventário, dá para comprar a Brasa de Bami?". Se ele disser que não, a Brasa entra no grupo.
3. **Os outros casos:** procure na loja os itens finais que dividem o nome de uma passiva (como Imolar) e não estão no
   mesmo grupo `exclusivo`.
   - Liste-os no doc e na mesma pendência, para o usuário conferir no jogo.
   - Não aplique sem a confirmação dele: passivas de mesmo nome podem acumular.
4. **Quem respeita o grupo:** a regra já existe, então confira que todos os caminhos a respeitam com o grupo novo:
   - a loja e a montagem de builds;
   - a calculadora, a Descoberta e o Atlas (o gerador de candidatas);
   - as guias (os ramos e a montagem pelos casos);
   - a Arena, a partida simulada e o validador (`SheetValidator` ou o que validar a build);
   - o leitor de partidas reais, que não recusa o que leu: só marca "⚠ combinação que o jogo não deixa".
5. **Builds e guias salvas que já tenham os dois:**
   - continuam abrindo, com o aviso "⚠ o jogo não deixa ter os dois";
   - nenhuma é apagada nem alterada sozinha;
   - liste no doc quantas eram no banco do usuário.

🎯 **Testes:**
- montar a Égide de Fogo Solar e depois o Resplendor Vazio é recusado na loja do app, com o motivo;
- a Descoberta e o Atlas não geram as duas juntas;
- uma build salva com as duas abre com o aviso.

Java 11 / Spring Boot 2.7, sem dependências novas. Nenhuma regra cita item por nome no código: o grupo vive no seed.
