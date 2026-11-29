# Patch 7.3g pelas notas de patch, com a ferramenta "Impacto do patch"

> Prompt para o Claude Code, no branch `main`. Leia o `CLAUDE.md` e o `docs/patches/7.3e-7.3f.md`, e **siga o mesmo
> método e formato**:
> - fonte só nas notas oficiais (pt-BR primeiro, depois en-us; o riftpatchnotes só como apoio), sem prints nem jogo;
> - nomes como já estão nos YAMLs;
> - situação aplicar | já estava | divergente | fora do modelo, pelos números e não pelo rótulo.
>
> **Execute em sequência, sem parar.** Commit por parte (sem push), testes limpos; registre em `docs/patches/7.3g.md`.
> Pode rodar antes ou depois da 21.a: as duas mexem em seeds diferentes. Se a 21.a já tiver rodado, aplique por cima
> dos arquivos mais novos.

## Parte 0 — Ferramenta "Impacto do patch" (reaproveitável em todo patch)
Uma tela em **Admin › Patches › Impacto** e um serviço que respondem **"o que este patch muda, e para quem"**, antes de
rodar campanhas.
- **Grafo de dependências:** para cada mudança (campeão, habilidade, item, runa, sistema), quem ela atinge.
  - **diretos:** o campeão mudado e os itens e runas mudados;
  - **indiretos:** os campeões que usam o item ou a runa mudada nas builds salvas, nas da Descoberta, na progressão
    (Rodada 19) e na meta, pesados pela frequência;
  - **de segunda ordem:** os adversários de rota mais comuns dos diretos.
- **Medida antes e depois no mesmo motor:**
  - carregue as **duas versões dos seeds** (a anterior e a nova) no mesmo processo e meça as mesmas coisas, sem misturar
    com mudanças de código;
  - para cada atingido:
    - o Índice Básico (defensivo e ofensivo) da build padrão nos minutos-chave;
    - o dano de cada habilidade no rank máximo contra os bonecos;
    - os duelos de rota contra os adversários mais comuns (as tabelas do draft, só nos pares atingidos);
    - a nota da build (nota_builds) da melhor build conhecida;
  - **Orçamento:** rápido (só diretos, só índices) e completo (indiretos e duelos). Mostre o tempo estimado.
- **Saída:**
  - um ranking "quem ganhou / quem perdeu", com o Δ de cada medida e a frase do porquê. Ex.: "Garen: E +18% de dano aos
    15 min com a build padrão; −1 s no duelo contra o Darius";
  - os itens e runas com o Δ do ouro efetivo;
  - **a lista de campanhas a refazer:** os campeões cuja melhor build ou nota mudou mais que um limiar (seed);
  - uma **previsão de vitória** por campeão: o Δ da força simulada convertido pela calibração com a meta da Rodada 21.b,
    se existir. Sem ela, só o Δ bruto.
- **Conferência com a realidade:**
  - guarde a previsão com a data;
  - depois que a meta chinesa do patch novo for importada (`importar_meta.py`), a tela mostra **previsto × real** (Δ de
    vitória por campeão) e a correlação;
  - é o número que diz se a ferramenta acerta. Alimenta a calibração da 21.b.
- 🎯 **Testes:**
  - uma mudança fictícia num item marca como indiretos os campeões que o usam;
  - antes e depois com seeds idênticos dá Δ zero;
  - o ranking é determinístico.

## Parte 1 — Coletar as notas do 7.3g
A base é o **7.3f** (11/11/2026). Saiu o **7.3g** em **25/11/2026**. Confira na lista oficial se saiu outro desde então.
- Fonte oficial (en-us): https://wildrift.leagueoflegends.com/en-us/news/game-updates/wild-rift-patch-notes-7-3g/
- pt-BR: troque `en-us` por `pt-br` (leia os nomes em pt-BR por ela).

**Ponto de partida** (levantado da nota em inglês; confira cada linha na oficial antes de aplicar):

| tipo | nome (inglês) | o que muda | antes → depois |
|---|---|---|---|
| campeão | Vayne | Passiva (Silver Bolts), dano | 6/7/8/9% → 5,5/7/8,5/10% |
| campeão | Vayne | Ultimate (Final Hour), DdA adicional | 30/40/50 → 40/50/60 |
| campeão | Irelia | DdA base | 58 → 62 |
| campeão | Irelia | Q (Bladesurge), recarga | 9/8/7/6 → 8/7/6/5 s |
| campeão | Irelia | Q, cura | 9/11/13/15% → 11/13/15/17% |
| campeão | Garen | E (Judgement), dano por giro | 13/17/21/25 + 25/30/35/40% DdA → 10/13/16/19 + 30/36/42/48% DdA |
| campeão | Garen | E, redução de Armadura | 10% → 15% |
| campeão | Aurora | Q (Twofold Hex), largura do projétil | menor na ida, maior na volta (sem números: **fora do modelo** até haver número) |
| campeão | Smolder | Achooo!, recarga | 12/11/10/9 → 13/12/11/10 s |
| campeão | Smolder | Flap, Flap, Flap, recarga | 18/16/14/12 → 22/19/16/13 s |
| campeão | Sylas | Chain Lash, dano da explosão em tropas | 30% → 35% |
| campeão | Sylas | Kingslayer, cura pela Vida adicional | 5% → 6,5% |
| item | Immortal Shieldbow | Life Line, escudo | 350–650 (corpo a corpo) / 300–550 (à distância) → 380–700 / 320–550 |
| item | Berserker's Greaves | velocidade de ataque | 35% → 30% |
| item | Berserker's Greaves | Blessed Blade, cura ao acertar | 10 → 5 |
| item | Gunmetal Greaves | velocidade de ataque | 50% → 45% |
| item | Gunmetal Greaves | Blessed Blade, cura ao acertar | 12 → 5 |
| item | Ardent Censer | velocidade de ataque concedida | 30% → 25% |
| item | Harmonic Echo | Poder de Habilidade | 40 → 25 |
| item | Guinsoo's Rageblade | velocidade de ataque | 30% → 25% |
| runa | Absolute Focus | limiar de Vida | 65% → 70% |
| runa | Absolute Focus | DdA (por nível) | 2–20 → 2–18 |
| runa | Absolute Focus | PdH (por nível) | 4–40 → 3,3–30 |

- **AAA ARAM** (bônus de temporada para Bard e Irelia, ajustes de dano causado/sofrido por campeão, itens do modo
  como Warmog, Coração de Aço Original e Arma Etérea): **fora do modelo**. O app não simula ARAM. Registre numa seção
  à parte para o futuro, sem aplicar.
- **Nomes:** os nomes pt-BR saem da nota pt-BR e casam com a loja e as runas da base. Ex.: Arco-escudo Imortal,
  Turíbulo Ardente, Eco Harmônico, Lâmina da Fúria de Guinsoo e Foco Absoluto. As duas grevas precisam ser conferidas
  na loja pelo número. Se não casar, é pendência; não invente.

## Parte 2 — Aplicar
- Crie os `*_7_3g.yml` como cópia dos `*_7_3f.yml` mudados, como o 7.3f fez, com `fonte_7_3g: nota de patch` nas
  linhas mudadas e o cabeçalho explicando.
- Ajuste o patch atual do app para 7.3g.
- **As fichas da Arena** (`kits_7_3g.yml`) acompanham os textos:
  - os números de dano, recarga e razão vêm do texto do jogo, que a nota muda;
  - a largura do Q da Aurora fica pendente até haver número.
- **Builds, campanhas, IAs e guias salvos continuam abrindo.** O que foi medido no 7.3f fica marcado "do 7.3f", como
  das outras vezes.
- 🎯 **Testes:**
  - o dano da E do Garen por giro no rank máximo com 200 de DdA: 19 + 96 = 115 por giro;
  - o Arco-escudo Imortal com o escudo novo;
  - as grevas com a velocidade de ataque nova.

## Parte 3 — Rodar o Impacto
- Rode a ferramenta da Parte 0 do 7.3f para o 7.3g, no orçamento completo.
- **No `docs/patches/7.3g.md`:**
  - o ranking;
  - os itens e runas;
  - a lista de campanhas a refazer;
  - a previsão, para conferir depois com a meta;
  - o tempo gasto.
- **Leitura esperada, para conferir se a ferramenta faz sentido:** atiradores de velocidade de ataque e ataques ao
  acertar perdem (grevas, Guinsoo, Turíbulo), e o Smolder perde. Vayne, Irelia e Garen ganham. Se a ferramenta disser o
  contrário, investigue antes de confiar.

## Restrições
- Java 11 / Spring Boot 2.7, sem dependências novas.
- Nenhuma regra cita campeão ou item por nome no código: o grafo de dependências lê as builds e os seeds.
- Só notas de patch; nada de jogo nem celular.
- Textos em pt e en.
