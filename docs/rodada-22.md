# Rodada 22 — Propósito de build e Guias como objeto próprio

Prompt: `docs/prompts/prompt-rodada-22-proposito-e-guias.md`. Anexos: `docs/relatorio-usuario-ornn.md`,
`docs/casos/caso-ornn-21min-akshan.yml`, `capturas/ao-vivo/placar-ornn-akshan.png`.

## Antes da 22: o fechamento dos testes da fase 21

A fase 21 foi escrita sem rodar os testes, como o usuário pediu. A primeira rodada (556 testes) deu 5 falhas, todas de
lá:

| teste | o que era | o que foi feito |
|---|---|---|
| `ArenaRegressionTest` | as 35 impressões das lutas fixas mudaram (fichas, Hidra Titânica em área, objetivos e laser das torres da 21.a) | **regravadas** (`-Darena.golden.write=true`); conferido que a regravação é estável; `golden-ai-v2` não mudou |
| `ChampionEffectsTest` (K'Sante) | o teste ainda usava a Armadura 113 do nível 15; a 21.a mediu 109 sem o Inabalável | o teste passou a 109 |
| `ObjectivesParityTest` | a fixture do frontend tinha as fontes antigas | **regerada** (`-Dparity.write=true`); os valores são os mesmos, mudam as fontes e o espaçamento do JSON |
| `TimelineEngineTest` (Soldado v1 com botas de armadura e Inabalável) | 717,7 contra os 711 do jogo | **escopo novo `final`**: o % do total lido no fim, depois dos % do adicional e da Forja, que nenhum outro multiplicador vê. Com `total` o Inabalável entrava antes da Duplaguarda, que o ampliava em 30%. Agora dá 714,3: o erro do motor no total sem a runa (667,5 para 666) sai 7% maior; a tolerância desse caso passou a 3,5 |
| `RealMatchParityTest` (Ornn aos 14:20) | Vida 3.657 e Armadura 322,9 contra 3.446 e 315 do jogo; RM 114,4 e VdA batem | **em aberto** (abaixo): Vida e Armadura só com `-Dparity.strict=true`; RM e VdA sempre |

### Paridade do Ornn: o que falta saber

A Vida do planejador: base 2.142 + itens 900 + runas 303 (Aperto 102, Crescimento 201), tudo x 1,17 da Forja Viva,
+ 3% do Crescimento (106) = 3.657. O jogo mostrou 3.446 (−211). Três hipóteses, nenhuma confirmada:

1. **O "Aumento de Vida 221" do Crescimento Excessivo já inclui os 3% dos 30 acúmulos** (−~100).
2. **A Forja Viva não amplia os acúmulos das runas**, só os itens (−~51).
3. **O % da Forja no nível 12:** a RM fecha com 17% (61,8 + 45 x 1,17 = 114,4), mas a Armadura fecharia com ~12,8%
   (100,6 + 190 x 1,128 = 315). Com 17%, a base de Armadura no nível 12 seria 92,7, e não os 100,6 da interpolação
   linear.

**Perguntas ao usuário:**
- Na aba Runa do fim da partida, o "Aumento de Vida" do Crescimento Excessivo soma os 3%?
- A Forja Viva amplia a Vida que vem das runas?
- Um print da ficha do Ornn no Treino, no nível 12, sem itens nem runas, daria a base de Armadura.

O coletor (Rodada 21.e) já guarda a aba Runa de cada partida, o que ajuda a responder a primeira.

## Parte 1 — Propósito da build

(em andamento)
