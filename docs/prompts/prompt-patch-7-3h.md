# Patch 7.3h pelas notas de patch, com o Impacto do patch

> Prompt para o Claude Code, no branch `main`. Leia o `CLAUDE.md` e o `docs/patches/7.3f-7.3g.md` e **siga o mesmo
> método e formato**:
> - a fonte são só as notas oficiais (pt-BR primeiro, depois en-us), sem prints nem jogo;
> - os nomes são os que já estão nos YAMLs;
> - a situação de cada linha é aplicar, já estava, divergente ou fora do modelo, decidida pelos números e não pelo
>   rótulo.
>
> **Antes deste prompt:** o `adendo-reksai-2026-12-08.md` aplicado. Se ainda não estiver, aplique-o primeiro: ele
> registra a VdM de 345 medida no 7.3g, que é o "antes" da nota.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/patches/7.3h.md`.
> **Rode antes da Rodada 25:** a ficha da Rek'Sai da Rodada 25 já sai com os números do 7.3h.

## Parte 1 — Coletar as notas do 7.3h
A base é o **7.3g** (25/11/2026). O **7.3h** saiu em **09/12/2026** (10:00 UTC). Confira na lista oficial se saiu
outro depois dele.
- Fonte oficial (en-us): https://wildrift.leagueoflegends.com/en-us/news/game-updates/wild-rift-patch-notes-7-3h/
- pt-BR: troque `en-us` por `pt-br` e leia os nomes por ela.

**Ponto de partida** (levantado da nota em inglês e conferido com uma segunda fonte; confira cada linha na oficial
antes de aplicar):

| tipo | nome (inglês) | o que muda | antes → depois |
|---|---|---|---|
| campeão | Tryndamere | Bloodlust (Q), recarga | 12 → 10,5 s |
| campeão | Tryndamere | Spinning Slash (E), Fúria por inimigo atingido | 2 → 4 |
| campeão | Fizz | Armadura base | 30 → 34 |
| campeão | Fizz | Rending Wave, recarga | 10/9,5/9/8,5 → 8/7/6/5 s |
| campeão | Fizz | Chum the Waters (R), dano base (pela distância) | 150/250/350 ~ 300/400/500 → 175/275/375 ~ 350/450/550 |
| campeão | Viego | DdA base | 60 → 64 |
| campeão | Lulu | Glitterlance (Q), dano | 50/85/120/155 + 30% PdH → 60/105/150/195 + 50% PdH |
| campeão | Lulu | Whimsy (W), velocidade do projétil | 12 → 16 |
| campeão | Lulu | Help, Pix! (E), recarga | 10/10/10/10 → 10/9,5/9/8,5 s |
| campeão | Tristana | Alcance de ataque base | 5,45 → 5,75 (nas unidades da base: confira a escala, ex. 545 → 575) |
| campeão | Tristana | DdA por nível | 5 → 4,5 |
| campeão | Yunara | Vow of the First Lands, dano adicional no Acerto Crítico | 8% → 10% |
| campeão | Yunara | Cultivation of Spirit, velocidade de ataque | 25/35/45/55% → 30/40/50/60% |
| campeão | Nasus | Siphoning Strike (Q), acúmulos | 5 → 6 (leia na nota e no texto da base o que é o "acúmulo") |
| campeão | Hwei | Vida base | 630 → 600 |
| campeão | Hwei | Regeneração de Mana base | 12 → 10 |
| campeão | Vladimir | Armadura base | 37 → 34 |
| campeão | Vladimir | Tides of Blood (E), razão de Vida máxima | 3% → 2% |
| campeão | Nocturne | DdA base | 54 → 56 |
| campeão | Nocturne | DdA por nível | 5 → 4 |
| campeão | Nocturne | Shroud of Darkness (W), lentidão | 20/25/30/35% → 20% em todos os níveis |
| campeão | Nocturne | Paranoia (R), razão de DdA adicional | 120% → 110% |
| campeão | Rek'Sai | Velocidade de Movimento | 3,45 → 3,5 (345 → 350) |
| campeão | Rek'Sai | VdA por nível | 0,1 → 0,2 |
| campeão | Rek'Sai | Fúria dos Xer'Sai, cura | 9%–18% → 10%–21% |
| campeão | Rek'Sai | Fúria dos Xer'Sai, Fúria perdida fora de combate | depois de 5 s → depois de 10 s |
| campeão | Rek'Sai | Ira da Rainha (Emergida), recarga | 4/3,5/3/2,5 → 3,5/3/2,5/2 s |
| campeão | Rek'Sai | Ira da Rainha (Emergida), velocidade de ataque | 35% → 40% |
| campeão | Rek'Sai | Sondar Presas (Escavada), dano | 55/90/125/160 + 25% DdA adicional → 55/95/135/175 + 30% DdA adicional |
| campeão | Rek'Sai | Investida do Vazio (R), dano | 150/250/350 + 100% DdA adicional + 15/17,5/20% da Vida máx. → 175/275/375 + 110% DdA adicional + 15/20/25% da Vida máx. |
| item | Blade of the Ruined King (Espada do Rei Destruído) | Golpes Destrutivos, corpo a corpo | 8% → 9% |
| item | Fated Ashes (Cinzas do Destino) | custo | 900 → 800 |
| item | Fated Ashes (Cinzas do Destino) | Poder de Habilidade | 40 → 30 |
| feitiço | Teleport (Teleporte) | recarga | 150 → 180 s |
| sistema | Recompensa (positiva/neutra) | ouro de tropas, monstros, itens de suporte, Golpear etc. para +1 de recompensa | 25 → 30 |
| sistema | Recompensa (positiva/neutra) | ouro de abates e assistências para +1 de recompensa | 3,5 → 4 |
| sistema | Recompensa | limiares de cada faixa | aumentados, **sem números na nota** |

- **Fora do modelo, numa seção à parte, sem aplicar:**
  - **AAA ARAM.** O Bardo: alcance adicional 100 → 75 e recarga do Meep por ataque 2 → 1 s. Dano sofrido ou causado do
    Aatrox (75 → 85%), do Lee Sin (70 → 80%), do Kha'Zix (70 → 80%; recarga das habilidades 100 → 90%) e da
    Evelynn (causado 105 → 110%; sofrido 70 → 80%);
  - os visuais da E do Warwick e dos ataques da Vayne;
  - o easter egg dos modos de aventura.
- **Os números da base que já devem bater** com o "antes":
  - a Cinzas do Destino (`loja_7_3g.yml`): custo 900, PdH 40;
  - a Espada do Rei Destruído: 8% corpo a corpo;
  - o Teleporte (`feiticos_7_3g.yml`): recarga 150;
  - a Rek'Sai (`campeoes_7_3g.yml`, depois do adendo): VdM 345, os níveis das habilidades e a cura de 9%–18% no texto.

  Se algum não bater, a linha é divergente: não altere e registre.

## Parte 2 — Aplicar
- **Os arquivos:** crie os `*_7_3h.yml` como cópia dos `*_7_3g.yml` mudados, como o 7.3g fez, com
  `fonte_7_3h: nota de patch` nas linhas mudadas e o cabeçalho explicando. Ajuste o patch atual do app para 7.3h.
- **"Por nível" pelas relações da base,** registradas em `docs/patches/7.3c-7.3d.md`:
  - **DdA por nível (Tristana, Nocturne):** recalcule o nv15 pela mesma relação que a base já segue. Mostre a conta no
    doc.
  - **VdA por nível (Rek'Sai, 0,1 → 0,2):** pela curva de nível do LoL, com o fator 13,265 no nível 15, a razão de VdA
    dela e o desconto da Lenda: Espontaneidade, como a Caitlyn e a Senna nas notas antigas.
    - O nv15 novo fica marcado `EST` até o usuário medir no Treino.
    - Ponha o pedido em `docs/prompts/pendencias-usuario.md`: Rek'Sai nível 15, sem itens, a VdA e a VdM nas duas
      formas. A medida de 08/12 era 0,91 com a Lenda.
- **Rek'Sai:**
  - a VdM sobe de 345 para 350. A forma Escavada soma o bônus de Escavar (25/30/35/40): fica 375 com a W no nível 1 e
    390 com ela no nível 4;
  - atualize os textos e os `niveis` da passiva, da Ira da Rainha, de Sondar Presas e da Investida do Vazio;
  - a ficha de Arena dela ainda não existe; quem a cria é a Rodada 25, já com estes números.
- **Nasus:** confira na nota pt-BR e no texto da Q o que é o "acúmulo" que passou de 5 para 6. Por exemplo, os
  acúmulos extras ao abater Campeões ou monstros grandes. Se a base não guardar esse número, a linha fica fora do
  modelo.
- **Tristana:** confira a escala do alcance na base (`alcance_ataque`) antes de aplicar 5,45 → 5,75.
- **Recompensa:**
  - procure se a partida simulada (Rodada 10) ou o `macro_7_3d.yml` calculam ouro de abate com recompensa;
  - se calcularem, aplique 25 → 30 e 3,5 → 4;
  - os limiares não têm número: pendência.
  - Se não calcularem, as três linhas ficam fora do modelo.
- **As fichas da Arena** (`kits_7_3h.yml`) acompanham os textos. Estão nelas os números de dano, recarga, razão e
  lentidão de Tryndamere, Fizz, Lulu, Yunara, Nasus, Vladimir e Nocturne.
- **Builds, campanhas, IAs e guias salvos continuam abrindo.** O que foi medido no 7.3g fica marcado "do 7.3g", como
  das outras vezes.
- **As partidas reais (Rodada 24) foram jogadas no 7.3g ou antes:**
  - a calibração deve lutar cada partida com os seeds do patch em que ela foi jogada, pela data;
  - se a calibração já faz isso, só confira;
  - se não faz, faça: com o 7.3h, ao menos as partidas de até 09/12 ficam no 7.3g;
  - registre no doc.
- 🎯 **Testes:**
  - a Q da Lulu no nível 4 com 100 de PdH: 195 + 50 = 245;
  - a Investida do Vazio no nível 3 contra um alvo de 3000 de Vida, com 50 de DdA adicional: 375 + 55 + 750 = 1180
    antes das resistências;
  - a Cinzas do Destino custa 800 com 30 de PdH;
  - o Teleporte com recarga de 180 s;
  - a Rek'Sai com 350 de VdM na forma Emergida e 375 na Escavada com a W no nível 1.

## Parte 3 — Rodar o Impacto
- Rode a ferramenta "Impacto do patch" (a do 7.3g) do 7.3g para o 7.3h, no orçamento completo.
- **No `docs/patches/7.3h.md`:**
  - o ranking;
  - os itens;
  - a lista de campanhas a refazer;
  - a previsão, para conferir depois com a meta;
  - o tempo gasto.
- **Leitura esperada, para conferir se a ferramenta faz sentido:**
  - ganham a Rek'Sai, a Lulu, o Fizz, o Tryndamere, a Yunara, o Viego e o Nasus;
  - perdem o Vladimir, o Nocturne e o Hwei;
  - a Tristana muda pouco: mais alcance e menos DdA no fim;
  - os usuários corpo a corpo da Espada do Rei Destruído ganham um pouco;
  - os magos que compram a Cinzas do Destino cedo perdem um pouco de PdH, mas pagam menos.

  Se a ferramenta disser o contrário, investigue antes de confiar.
- **Sem conferência com a realidade no 7.3g:** a tela de "previsto × real" do 7.3g diz quantos campeões já têm a
  meta do 7.3g importada. Se ainda não houver, diga isso no doc; não é para inventar.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão ou item por nome no código.
- Só notas de patch; nada de jogo nem celular.
- Textos em pt e en.
- Sem push.
