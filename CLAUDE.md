# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

A personal, 100% local tool for League of Legends: Wild Rift (originally focused on Ornn): plan item purchase order
over time, price stats in gold, simulate fights, and train small AI policies in a 2D "Arena". The app never touches the
game (no ADB, screen reading or automation), with two exceptions decided by the user. The first (2026-12-01) is the match-history
collector `tools/coletor/` (`tools/coletor/LEIA-ME.md`): a separate script, run only by hand, that drives a phone over adb
(a secondary account logged in) through the main account's finished matches and saves their end-of-match screens into
`capturas/coletadas/`. Keep it out of the app and never run it during the user's own games. Friends' accounts are collected only with their permission (`colegas` in the
collector's config, `docs/coletor-rapido.md`). The second (2026-12-29) is the live reader `tools/aovivo/` (`docs/ao-vivo-celular.md`), run by
the app only while the user keeps "Ler do celular" on, during their own matches: it reads the draft and the match and taps the ten
keystones of the loading screen, nothing else. Never widen what either taps. The phone's screen in the app (2026-12-30) is no
third one: it only carries the user's own clicks and fingers, as scrcpy does. The README (Portuguese, long) is the authoritative description of every
game rule that is modeled — read the relevant section before changing a formula.

Language conventions: code, identifiers and code comments are in **English**; README, `docs/`, seed YAML content, UI
text and commit messages are in **Portuguese (pt-BR)**. Item/champion names come from the pt-BR game shop and are
never translated (`frontend/src/i18n.js` translates only the UI).

## Commands

Requirements: Java 11+ and Node 18+ (Vite 5; on this machine Node lives under nvm, `nvm use 24`). Maven is not
needed — use the wrapper (`mvnw.cmd` on Windows).

```bash
cd backend && ./mvnw spring-boot:run          # API on :8080; creates backend/data/ornn-planner.db and seeds it
cd frontend && npm install && npm run dev     # :5173, proxies /api to :8080
cd frontend && npm run build                  # emits the SPA into backend/src/main/resources/static (gitignored)
cd backend && ./mvnw test                     # all tests
cd backend && ./mvnw test -Dtest=TimelineEngineTest              # one class
cd backend && ./mvnw test -Dtest=TimelineEngineTest#methodName   # one method
cd backend && ./mvnw -Pexport                 # exports the public version's read-only DB (data/publico/), Rodada 11
cd frontend && npm run build:publico          # the SPA in public mode (VITE_PUBLIC=1)
cd frontend && npm run build:estatico         # the static site's page (VITE_STATIC=1 -> frontend/dist-estatico), Rodada 11.b
python tools/publicar_site.py                 # the whole static site in site-publico/ (needs an export), Rodada 11.b
cd frontend && npm test                       # node --test: the static file-name rule and the generated site
python -m unittest tools/test_site_estatico.py
cd backend && ./mvnw -f ../nucleo/pom.xml process-classes -Pnavegador   # the fight core for the browser (nucleo.wasm), Rodada 36
cd frontend && npm run motor                  # copies it into frontend/public-caixa/motor/ (not versioned)
cd backend && ./mvnw test -Dtest=NucleoBrowserParityTest -Dnucleo.node=<node 18+> -Dnucleo.report=true   # Java x browser
python tools/exportar_caixa.py --banco <copy of the db>   # the box's data (the full app running on :8097 over that copy), Rodada 37
cd frontend && npm run build:caixa                        # the box (frontend/caixa/ -> frontend/dist-caixa), after npm run motor
python tools/publicar_caixa.py --repo <public repo clone> # swaps the public repository's content (no commit, no push)
```

The public version (Rodada 11, `docs/rodada-11.md`): Spring profile `publico` (`SPRING_PROFILES_ACTIVE=publico`) over the
exported DB, opened read-only; `.claude/launch.json` has `backend-publico` / `frontend-publico`. Any new endpoint is
**404 there unless added to `publico/PublicApi`** (`PublicProfileTest` scans every controller); a calculation it keeps
goes through `ComputeGuard.run`. Visitors' builds live in the browser (`frontend/src/localStore.js`). `Dockerfile` and
`tools/site_estatico.py` are hosting options; nothing is published.

The static site (Rodada 11.b, `docs/rodada-11b.md`) is the public target now: GitHub Pages in its own repository
(template in `tools/site-repo/`), only precomputed JSON. `tools/site_estatico.py` reads the full local app over a copy of
the export; `frontend/src/site/` is its own small app (`main.jsx` picks it when `VITE_STATIC=1`); every GET maps to a file
by `staticPath.js` = `arquivo_estatico` (same cases in `tools/caminhos_estaticos.json`). The export scrubs private builds
out of the discovery, guides and combos (`publico/PublicScrubber`).

`.claude/launch.json` defines `backend` and `frontend` preview servers. There is no linter; the only frontend tests are
the static site's (`npm test`);
"done" for a change has meant `./mvnw test` and `npm run build` both clean. Neither runs a page: open the screens too (the `backend-dev` and `frontend-dev` servers use their own database), because a React error passes both.

Opt-in tests, gated by system properties (skipped by default):
- `-Darena.bench=true` — `ArenaBenchmarkTest` (simulated seconds per second, 1 vs N threads).
- `-Darena.report=true` — report-style tests in `ArenaEscapeTest`, `ArenaLevelsTest`, `ArenaTrainerTest`.
- `-Darena.proof=true` — `OrnnProofTest` long proofs.
- `-Deffect.report=data/ornn-planner.db` (+ `-Deffect.builds="Big Carry v1,…"`) — `EffectReportTest`: the
  effectiveness reports (basic, complete, per item, candidates) of real builds on a copy, with times.
- `-Dplanner.builds.copy=data/ornn-planner.db` (+ `-Dplanner.builds.patch=7_3d`, `-Dplanner.builds.out=…`) —
  `SavedBuildsReportTest`: runs the planner on every build of a copy of the database and writes purchases and stats,
  to diff two patches or rule changes.
- `-Dauto.report=data/ornn-planner.db` (+ `-Dauto.scenario=2 -Dauto.fighter=0 -Dauto.classGenerations=15`) — `AutoTrainReportTest`: on a
  copy, the automatic brain's choice in a saved scenario, a "Treinar automaticamente" until the clean victory, and the class AIs.
- `-Dmatch.report=data/ornn-planner.db` (+ `-Dmatch.seeds=12 -Dmatch.limit=30`) — `MatchReportTest`: whole matches of the saved builds on a copy, with cost, gold and XP against the builds', and the pace (first tower, length, structures per side).
- `-Dmacro.report=data/ornn-planner.db` (+ `-Dmacro.generations=30 -Dmacro.population=24 -Dmacro.episodes=4`) —
  `MacroReportTest`: on a copy, trains the whole match's macro against the script and validates it on unseen seeds.
- `-Dcalc.report=data/ornn-planner.db` — `CalculatorReportTest`: the calculator's measured examples on a copy.
- `-Dclassai.db=data/ornn-planner.db` (+ `-Dclassai.generations=80 -Dclassai.classes=Mago,…`) — `ClassAiTrainTest`: on a copy
  (`target/classai/copy.db`), an AI per main class (3 champions each, 1 x 1 at minute 15); then
  `python tools/importar_ias_de_classe.py` copies the good ones into the real database, live (no restart needed).
- `-Dleague.report=data/ornn-planner.db` (+ `-Dleague.owners=Ornn,class:Tanque -Dleague.seeds=3`) — `LeagueReportTest`: on a copy, every
  AI in use on the fixed validation bank (Rodada 21), its matrix against the tactical rules and on its training scenario.
- `-Dtune.report=data/ornn-planner.db` (+ `-Dtune.classes=Lutador "-Dtune.variants=nova:g=20,p=16,e=24;outra:...,w=saida"`) —
  `LeagueTuneReportTest`: on a copy, league training recipes compared in short runs (class AI from zero weights, not saved),
  the whole bank measured every few generations as a diagnostic; the way to show a recipe change helps before a campaign.
- `-Daicamp.report=data/ornn-planner.db` (+ `-Daicamp.budget=rapido|completo -Daicamp.classes=Lutador -Daicamp.champions=3
  -Daicamp.share=0.5`) — `AiCampaignReportTest`: on a copy, the mass AI training campaign and its numbers.
- `-Dpower.report=<copy of the db> -Dpower.out=<jsonl>` (+ `-Dpower.minutes=26 -Dpower.threads=15`; then `-Dpower.write=<seed file>`) —
  `PowerCurveReportTest`: the power timing's fights (about 50 min for all; resumes) and the measured seed.
- `-Ddraftbrain.db=data/ornn-planner.db` — `DraftBrainCostTest`: the draft tables' cost with the automatic brain against tactical_stand.
- `-Darena.golden.write=true` — **re-records** the golden files in `src/test/resources/arena/`
  (`ArenaRegressionTest`: SHA-256 fingerprints of full fight results for ~35 scenarios; `ArenaPolicyMigrationTest`:
  `golden-ai-v2.txt`). Only re-record when a behavior change is intended, and say so; a golden mismatch otherwise
  means the Arena stopped being deterministic or changed behavior.

Catalog tooling (Python, needs `opencv-python-headless numpy pyyaml`): `python tools/capturas_receitas.py capturas/7.3`
verifies transcribed recipes against shop screenshots; `tools/capturas_icones.py` crops item icons into
`seed/icones/`. Screenshots in `capturas/` are not versioned. Map: `tools/mapa_minimapa.py` traces the wall grid from the
minimap; `tools/mapa_guia.py` (Pillow + numpy) rectifies the in-game "Guia do Rift" screenshot (`capturas/7.3d/guia-rift/`)
and reads the `moitas` from hand-picked seeds (`docs/rodada-12.md`, which also holds the guide's timers not yet applied).

## Architecture

Backend: Spring Boot 2.7 (web + jdbc), Java 11, package `com.ornnplanner`. **No JPA** — SQLite via plain
`JdbcTemplate`, Hikari pool of 1 connection (single writer): fights, jobs and screens share it, so never query per
fight what can be cached, never commit row by row (`docs/rodada-29.md`, "A fila do banco").

- `engine/` — pure calculation, no Spring: `TimelineEngine` (gold/XP over time → when each purchase happens, level,
  effective stats; its Javadoc documents the rules), `GoldPricing` (gold value per stat point, methodology from
  changchiyou/wildrift-gold-efficiency), `Model`, `Stats`.
- `arena/fight/` — what a fight is built from: `FighterBuilder` (a saved build at a minute → `Fighter` with its item
  and rune effects and its conditional effects as `Triggered`; `excludeItems` gives the per-item counterfactual),
  `Fighter`, `ItemEffect`, `Ledger`, `Delay`, `DamageRules.mitigation`, `AbilityParser` (damage formulas read from the
  game's ability text) and `CombatCatalog` (`combate_<patch>.yml`: item combat effects, rune effects, `gatilhos`).
- `arena/` — 2D orchestrated fight (Howling Abyss as a straight lane): `Arena` is the deterministic simulator (0.02s
  steps); `ArenaService` runs scenarios; `ArenaModel` holds scenario/result types. Champion kits come from
  `kits_<patch>.yml`; champions without a kit fall back to text-parsed damage on a targeted ability.
- `arena/ai/` — decision-making "brains": `Policy` interface with `ScriptedPolicy` (default "Roteiro"),
  `TacticalPolicy` (rules), `NeuralPolicy` (small MLP that is **residual over Tactical**: zero weights == Tactical),
  `Trainer` (OpenAI-ES, Java only, parallel and deterministic by seed), `Observation`/`ActionSpace`/`ActionMask`
  (versioned observation schema; saved weights store `obs_schema` and action count so incompatible ones are refused).
  `Gym`, `ArenaTraining*`, `ComboSearch`, `Reward`, `PolicyRepository` (table `arena_policy`) sit in `arena/`.
- `arena/EffectTestService` (+ `EffectModel`, `api/EffectController`) — effectiveness by test scenarios: the build
  (tactical brain) against test ragdolls (`ArenaModel.Dummy` with role, stats, shop items, ability `Pulse`s; attackers
  `immortal`), fights stop when the build dies (`Arena.stopWhenDead`), cached and run in parallel. Presets in
  `efetividade_<patch>.yml`; the user's scenarios and report settings in table `effect_test`. Item variants (only flat
  stats, same gold in pure stats) are synthetic items passed through `Slot.replaceItems` → `FighterBuilder`.
  Fights use `tactical_stand` (`ai/StandPolicy`: no running away). The score is how much of the reference's net damage rate the build cancels (`EffectTestService.score`: no cap, above 100 = it heals
  more than it takes), in % of max health per second, with grades from `indice.notas`; `durability` is what per-item readings compare. Reading modes (`EffectModel.READ_MODES`): the
  fixed behavior records the build's decisions (`Arena.recordOrders`, `holdAtOne`) and replays them in both fights.
- `arena/AutoBrain` (+ `AiResultRepository`, table `ai_result`) — the `auto` brain: picks a saved AI from the history, in the order and
  by the criteria of `ia_automatica_<patch>.yml`, at the end of `ArenaService.prepare`. `class:<Class>` in `arena_policy.champion` is an
  AI of a class (`ArenaTrainingService.startClass`); `startAuto` is "Treinar automaticamente".
- `arena/fight/HitShape` and `SheetValidator` — the hit areas of ability zones (`forma: zonas`; one test, the target's circle against the shape) and the check of any kit sheet. Synthetic sheets, one per mechanic: `src/test/resources/arena/fichas-sinteticas.yml`.
- `arena/rift/` — the full map: `RiftMap` (walls grid, A*), `RiftRules` (`objetivos_<patch>.yml`), `RiftTemplates`; `Arena.withRift` puts minions, towers, camps, plants and objectives on it as `npc` units. `Match` is a whole match at a coarse 0.25s step (waves in batches, `MacroPolicy`, `macro_<patch>.yml`), and its fights run on `Arena` at the fine step through `arena/MatchService` (`api/MatchController`). `Scenario.rift == null` is the single lane.
  The match's macro is a `MacroPolicy` per side (`SeatMacro`): `ScriptedMacro`, or `NeuralMacro` (residual over the
  script, zero weights == script; `MacroActions`, `MacroObservation` with its own `SCHEMA`) trained by `arena/MacroTraining`
  on `MatchService.Draft`s (a match's draft played many times, deterministic across threads) and saved in table
  `macro_policy` (`MacroTrainingService`); plan and log in `docs/proposta-macro-treinada.md`. `MacroTraining.RULES` goes
  up when a match rule change makes saved macros stale.
- Rodada 14 (`docs/rodada-14.md`): `ChampionProfiles.Profile.subclasses` (the wiki's, else the nearest subclass centre by
  the profile); effectiveness groups `ameaca` (threat ragdolls per subclass, pulses with `controle`) and `suporte`
  (attackers with `alvo_aliado` dive an allied carry; `BuildScore.support` for Controlador / Suporte lane / support
  archetype); lane styles per match seat (`estilos_rota` in macro_<patch>.yml, default identical to before); campaign
  steps `ameacas` and `estilos`; `GuideService.suggest` branches on the lane rival's subclass (style) and the enemy
  subclasses (build).
- Rodada 15 (`docs/rodada-15.md`): two kinds of effectiveness test. Without `mortais` (basico 1x1, 5 contra 1, user
  tests) the attackers never die and are untargetable (`Dummy.untargetable`): durability only. With `mortais: true`
  (team fight, threats, support, the `corrida` report) both sides die and grow with the minute. The lifebar race
  (`EffectTestService.race`): each side's time to zero, its death or its end health over its late pace from the
  per-second `FighterStats.healthTrail` (`Arena.Input.healthTrail`, off outside effectiveness); a side that holds never
  goes to zero; `race = 100 x mine / (mine + theirs)`. `BuildScore.RACE` ("corrida") is a fifth score part from the
  `corrida` report (`racePoints`: the gap from the no-item reference to 100 closed); utility is read in those fights.
  A Coletora (`executa`) and Orbe do Infinito (`amplifica.alvo_abaixo`) are modeled; ragdoll pulses have
  `vida_perdida_alvo` / `executa_abaixo`. Every scenario and offensive target has a `nota` (`Outcome.testNote`,
  `targetNote`, `Outcome.mortal`).
- Rodada 16 (`docs/rodada-16.md`): the interaction atlas, `arena/atlas/` (`AtlasService`, `AtlasCatalog`, `AtlasMath`,
  `api/AtlasController`, table `atlas_run`, seed `atlas_<patch>.yml`, screen Simulações › Atlas). A run's context
  (two champions, mode x1, minutes) comes from the seed or the request; conditions (stats at two levels, item
  passives, keystones, runes, spells) are fought alone, in pairs and in triples (`Combatant.holdItems` / `extraItems`
  hold exactly the condition's items instead of the purchases); the guide predicts any set by inclusion-exclusion up to
  order 3 (multilinear in the conditions' weights) and ranks items, runes and spell for each side from what is fixed.
  Part 2: whole builds (`builds_inteiras`, real items both sides, guided half with whole rune pages) are fought and a
  ridge model in log-odds (`BuildModel`: a coefficient per order, a correction per condition, penalty by 5-fold CV) is
  what the guide's "ajustada" uses; `POST /runs/{id}/builds` remeasures them, `POST /runs/{id}/report` is the report of
  favorable and unfavorable stats and passives (alone, in the measured builds, over what is fixed; partners from the
  measured pairs). Starts after the seventh shift the lateral offsets (the first seven never change). Part 3: the
  guide assembles both builds jointly (`joint`: each against the other's, then `improve` swaps by predicted race);
  refinement rounds (`refino_*`, `?refine=true`) fight the guide's own builds and refit, logging the model's error and
  bias on them before it saw them; `POST /runs/{id}/improve` improves one side's build by real fights (the model
  proposes 4 swaps per slot, 12 starts decide) and adds what it fought to the builds.
  Local only (the public mode never starts it).
- Rodada 17 (`docs/rodada-17.md`): kinds of cooldown cut as stats — Ultimate / Basic Ability Haste and the % cooldown
  reductions (`Stats.CDR_STATS`, multiplicative like Tenacity; `Stats.cooldownFactor` = `format.js › cooldownCut`),
  drawn as lines of the Ability Haste chart. The arena reads the % reductions from the fighter's sheet only; the cuts a
  fight plays itself (Ímpeto Gradual, Transcendência, Navori, Arcanista's takedown, Ornn's pillar) stay off that sheet
  (their triggers are fight-made or `modelado`). Part 2: % damage reductions (`Stats.DR_STATS`: all, physical, magic,
  attacks, critical strikes; `Stats.damageCut` = `format.js › damageCut`), lines of the Physical / Magic Reduction
  charts; the arena reads all / per-type from the sheet, attacks and crits stay the items' `reduz_dano`.
- Rodada 18 (`docs/rodada-18.md`): kit sheets for the other 34 Baron lane champions (56 sheets in `kits_7_3f.yml`, now `kits_7_3i.yml`;
  quality C, D for Sylas, Zed, Viego, Jayce, Gnar), same method as `docs/fichas/lote-1.md`, gaps in `lacunas`.
  New mechanic `nao_morre: s` (health stays at 1 or more; Tryndamere's R). `FichasBaraoTest` duels each new sheet.
  Part 2: sheets for the other 87 champions (every champion of `campeoes_7_3f.yml` now has one, 143), quality C (D for
  10), geometry mostly `EST` (PC values, to check in Practice); `FichasBaraoTest.PARTE_2`. Screen Admin › Fichas
  (`pages/KitsReview.jsx`, `GET /api/arena/kits/review` and `/api/arena/kits/duel`, local only) to review and fix them.
  The user's "revisar" flags and notes per champion / ability live in `backend/data/revisao-fichas.json`
  (`arena/KitReviewMarks`, `/api/arena/kits/marks`), read first by the next sheet review.
- Rodada 19 (`docs/rodada-19.md`): the natural progression of builds, `arena/progressao` (`ProgressionModel` pure,
  `ProgressionService`, `api/ProgressionController` `/api/progressao`, seed `progressao_7_3f.yml`): a chain "items held ->
  next item" from the Discovery's, saved, meta and guide builds, smoothed by subclass and archetype, components and enemy
  composition lean it, minutes by the planner's gold clock; leave-one-out top-3 50%. The Atlas: `cerebro` (auto by default:
  resolved once per side and minute, `MinuteResult.brainA/B`), the guide "contra a progressão natural" (`modo_guia`, the
  other side sampled at `minutos_progressao`, score = mean and robustness), `objetivo: papel` (`objetivo_por_classe`: a
  small team fight protecting an allied carry from `EffectTestService.allyOf`, `MinuteResult.teamA/teamB` with their own
  model) and `KitUse` ("aproveita o kit?", `aproveita_kit`: out-of-archetype items need a margin). Old runs read as before
  (fixado + tactical_stand, duel only). Attack speed follows patch 7.3: `base(level) + multiplier x bonus` (`velocidade_ataque` in
  `campeoes_7_3f.yml`, `Arena.Input.attackSpeed`; ragdolls and hand-built fighters keep `base x (1 + bonus)`).
- Rodada 20 (`docs/rodada-20.md`): Simulações › Draft e partida (`pages/LiveGame.jsx`, `arena/draft/`, `api/DraftController`
  `/api/draft/...`, local only) for whoever watches a match: table `live_game` (the whole match as JSON, `LiveGameModel`),
  seed `draft_7_3f.yml` (draft order EST = LoL PC, Fearless, note weights, tables, first encounter); voice input
  (`frontend/src/voiceParser.js`, pure, tested by `npm test`; nicknames `apelidos_7_3f.yml` + table `draft_apelido`); the
  draft (`DraftModel` pure: meta, lane, matchup, composition, counter; beam-5 tree; `DraftTablesService` fills
  `draft_tabelas` from the Admin; optional meta from `tools/importar_meta.py` into `data/meta/meta.json`); the first
  encounter (`FirstEncounterService`), likely builds (`LiveBuildsService`, the Rodada 19 progression) and tips
  (`TipsService`: templates with measured numbers and their source). `DraftReportTest` is opt-in (`-Ddraft.report=`).
- Rodada 21 (`docs/rodada-21.md`): `arena/league/`. A fixed validation bank (`ia_validacao_7_3f.yml`, 504 fights: 2
  champions per class by the meta, progression builds at 6/12/20, fight types rota (full-map lane with minions) / aberto
  / dupla / fuga, 3 seeds; `LeagueService`, `LeagueModel`) gives each AI a matrix (opponent class x fight type) against the
  tactical rules in the same fights, kept in table `ai_validation`. `LeagueTrainer` trains in a league (a pool drawn per
  generation, curriculum, opponents tactical / other AIs / the hall; `treino_liga_7_3f.yml`) and accepts a version only
  if it is better on the whole matrix. Observation **schema 4** appends the requested style (one of six, `Arena.Input.style`;
  `Network.skip` wires it straight to the outputs; `StyleReward` per style). League AIs decide every step
  (`Weights.interval = 0`: zero weights == tactical exactly); saved ones keep 0.1 s. `LeagueHierarchy`: class AIs first,
  champions as fine-tuning; `AutoBrain` uses a champion's AI only if it beats its class AI on its bank, and never an AI
  measured below the tactical rules. Admin › Campanhas "Treinar IAs de todos os campeões" (`AiCampaignService`, table
  `ai_training_queue`). Since the re-evaluation of 12/12/2026 (`docs/rodada-21.md`, "Reavaliação do treino") the league
  trains only the style links and output biases (`estrategia` in `treino_liga_7_3f.yml`: Adam step 0.05, ranks per fight,
  the bank's success as fitness, the tactical rules as opponents), picks a generation only by a margin on a bank-shaped
  selection set, stops on patience, and a run with no gain saves nothing ("sem melhora"); the bank asks the chaser
  `padrao` (`estilo_perseguidor`) and a cell refuses only past 3 standard errors (`aceite.z_celula`); the mean must pass 1 standard error of the paired bank difference (`aceite.z_media`); since round 9 of `docs/rodada-21/reavaliacao-treino.md` a run goes back to its chosen generation with half the step when it drifts below it (`selecao.volta`, `Trainer.Listener.rewind`), on a 432-fight selection, up to 100 generations, and a campaign does not send again an owner whose last attempt found nothing with the same imprint and recipe (`AiCampaignService.failedAgain`). A patch alone does not send an AI to training: its imprint (`Imprint`, `ImprintService`,
  `ai_validation.impressao`: sheet, champion combat numbers, the items / runes / spells of its league) does (`docs/rodada-21.md`,
  "Depois: só o que mudou"). `ia_padrao_7_3f.yml` (`BrainDefaults`): the brain of each process (auto for players,
  tactical_stand for the effectiveness ragdolls). Objectives in the planner: `engine/ObjectiveRules` (the fights' rule;
  `RiftRules.dragonDelta` delegates) adds the source "Objetivos" when the build carries `objectives`; the frontend mirror
  is `objectives.js` (parity fixture `frontend/test/objetivos-paridade.json`); one selector, `ObjectivesPicker`.
- Rodada 22 (`docs/rodada-22.md`): `arena/purpose/`. A build's purpose (`propositos_7_3f.yml`, `PurposeModel` pure,
  `PurposeService`): who has which purpose by the profile, the coherence of an order (0-100, the first two items and the
  boots weigh more); the Discovery marks builds out of purpose (ahead only by a margin) and splits natural / science lists.
  Real cases (`casos_reais_7_3f.yml`, `RealCaseModel`, `RealCaseService`): the lane opponents and compositions by the
  meta's presence, the league's AIs, lane duel / 2x2 / team fight / escape, behind / standard / ahead, read by the
  purpose's victory measures (`Arena.measured` gives each fight's rows; measures `segura`, `estruturas`); fights cached by
  patch in table `caso_real_luta` (`CACHE_RULES`). `nota_builds` duels are on against the lane by presence. Guides as
  branched builds: `GuideGraph` (core and branches from the same tree JSON; `Guide.normalize` hoists common starts and
  ends of an assembled guide; a save keeps the tree as drawn), conditions `inimigos_mecanica` / `adversario_mecanica` / `estilo` / `rota`, the "build" step (a called
  build), the simulated match re-reads a guide at each purchase (`Match.World.beforeShop`), `Guide.reduce` to a draft;
  `GuideAssembly` + `GuideAssemblyService` (Discovery / calculator -> a guide from real cases), `GuideMeasureService`
  (a guide's note, report and comparison), `UserCaseService` (the user's case of the screenshot). Frontend mirror
  `guideShape.js` (fixture `frontend/test/guia-forma.json`). The Inabalável reads the FINAL total (`StatLine.refFinal`,
  `escopo: final`).
- Rodada 23 (`docs/rodada-23.md`): Draft e partida's match stage: the Rift map (`LiveMapPanel`, `liveMap.js`,
  `GET /api/arena/rift-map`), "the best way to play now" (`arena/draft/SituationService`, `situacoes_7_3f.yml`: the Arena
  on the map with the ally's AI in each style, plus the dying counts), and "Fim da partida" (`ImportedMatchService`,
  tables `partida_importada*`, schema v36): screenshots sent or collected by `tools/coletor` (after the risk warning),
  read by `tools/leitor/ler_print.py` (digit models `glifos.json` trained from the screenshots; `python -m unittest
  tools/leitor/test_ler_print.py`), champions confirmed by the user. A match is identified by the date and time of its
  history row (`tools/coletor/linha.py`, models `glifos-data.json`), and its type (Ranqueadas / Ranqueadas Lendárias...)
  comes from the row label (catalog `tipos.json`). The index, the manifest and `partida_importada.data_hora/tipo`
  (schema v37: one record per match) carry both; `python -m unittest tools/coletor/test_coletor.py`. The tooltips
  (part 4.c): `tools/leitor/dicas.py` (yellow digits `glifos-dicas.json`; bars split into physical / magic / true damage
  by their colored lengths; portraits matched to players from the Dados view; rows checked against the Dados cell) into
  `dados.json › dicas`, kept in the player's `medidas.dicas`; `python -m unittest tools/leitor/test_dicas.py`.
- Rodada 24 (`docs/rodada-24.md`): real matches. Part 1: `tools/leitor/partida.py` reads the scoreboard (result by the
  title's color, the user by the yellow bar) and crops the ten Dados portraits, suggesting champions from the user's
  confirmed portraits (`capturas/retratos/`, taught on each confirmation) or the seed's default icons; the batch import
  (`ImportedMatchService.importPending`, also at the end of a collection) saves every read folder
  with the champions the reader recognized already confirmed (`recognized`): ten make it "confirmada", only an unknown portrait
  or a repeated champion waits for the user ("a confirmar" / "a conferir"; `components/ReadingReview.jsx`) (schema v38: `estado`, `sugestoes`, `patch` from `seed/calendario_patches.yml` (`PatchCalendar`) or the
  user's, `live_game_id`); saving again updates in place. The user's form is table `partida_anotacao` (JSON, never
  exported); `LiveGameModel.Game.real` marks a followed match real. Screen: `components/RealMatchEditor.jsx` inside
  `LiveEndPanel` (now `MatchIntake`, "Adicionar partidas" in Partidas › Lista). `python -m unittest tools/leitor/test_partida.py`.
  Part 2: `tools/analise/vitoria.py` (L2 logistic in numpy + depth-2 boosted trees by XGBoost's native API, numpy trees when
  it is missing; leave-one-out accuracy, TreeSHAP,
  sign stability by bootstrap; result metrics are context, never features) run by `WinFactorsService` after each batch
  import, kept in table `vitoria_modelo`; screen `components/WinFactorsPanel.jsx`. `python -m unittest tools/analise/test_vitoria.py`.
  Part 3: `partida.py` also reads each player's items / runes / spells (`medidas.equipamento`); `RealCalibrationService`
  (+ pure `RealCalibrationModel`) fights every confirmed match as a 5 x 5 team fight with them (in-memory builds,
  `holdItems`, level by the player's share of the match's XP) and compares each player's team share of damage dealt /
  taken / healing with the Dados screen (Spearman, error, bias by class) and the winner; table `calibracao_real`,
  `/api/partidas-importadas/calibracao` (+ `/impacto`: one player's items left out one by one); screen
  `components/CalibrationPanel.jsx`.
  Review: champions confirmed per player (schema v39 `partida_importada_jogador.confirmado`; a match is "confirmada" when
  all ten are), in portrait groups across matches (`partida.py grupos`, `components/ChampionGroups.jsx`); the match shown
  as the game's end screen (`RealMatchEditor.jsx`: click a champion / icon to fix it, "build mudou?" per player); loadout
  fixes in the form's `correcoes` (the calibration reads them); the form saves by parts (`PUT /anotacao` merges keys).
  JSON for the reader goes through `@file` arguments (Windows drops a JSON's quotes on the command line).
  The damage bars split by type from the tooltips (`medidas.dicas`); boots always in the 6th item slot (their place says
  nothing about when they were bought).
  The daily routine (`tools/rotina_diaria.ps1`, scheduled by `tools/agendar_rotina_diaria.ps1` at logon, 06:00 and 20:00;
  `-Remover` deletes it) works from 6h to 20h with the PC on and stops everything at 20h: it starts the :8080 backend from
  the checkout if it is not up and drives the app's own jobs over HTTP, in order: stale AIs, threat profiles, responses,
  draft tables, the real calibration (adjustment set only), then simulated matches with a refit every 3,000; the items'
  impact runs at the side. Each step is marked with a hash of the game-data seeds and only runs again when it changes
  (`backend/data/rotina/estado.json`, log `backend/data/logs/rotina-diaria.log`). It never runs the collector. A pause (tray
  or app) lasts until resumed or the next logon. Details in `docs/rodada-29.md`, "A rotina diária".
  AIs trained on another computer come back by `tools/importar_ias_treinadas.py` (policies, validations, finished queue
  rows, history; ids remapped; `docs/treino-em-outro-computador.md`; `python -m unittest tools/test_importar_ias_treinadas.py`).
- Rodada 25 (`docs/rodada-25.md`): the calibration, directed. Seed `calibracao_real_7_3h.yml`: `divisao` (the newest third
  of the confirmed matches is the **test set**, fixed by id, fought once at the end; diagnosis uses only the adjustment
  set), `regua` (`CalibrationRuler`: baselines with no simulator (class mean, gold, XP, their regression), bootstrap
  intervals, the seeds' noise), `acompanha.novo` (applied: "follows" = Spearman, enough matches and above the best
  baseline by the whole interval), `medidas.cura: dada` (healing / shields credited to who gave them, as the game),
  `variantes` (A one 5 x 5 at the end; **B** three at 1/3, 2/3 and the end, items by the progression order up to the
  minute's gold, EST; C adds the minute-5 lanes; `usar: B`). The result carries `onde_erra` and `latest().veredito` is
  the last test-set run (the screen's verdict). Arena: `ao_atacar` (on-attack damage, instant or poison), ally effects
  (`cura_aliados`, `anexar`, `estase_aliados`, `renasce`...), `FighterStats.care` / `dealtTo` / damage by type
  (descriptive, out of the golden fingerprint), a form's status by the rank of the ability that entered it (Rek'Sai).
  Report: `-Dcalib.report=data/ornn-planner.db` (+ `-Dcalib.set=ajuste|teste|todas -Dcalib.variant=A|B|C -Dcalib.noise=true`)
  — `RealCalibrationReportTest`, on a copy.
- Rodada 27 (`docs/rodada-27.md`): win probability and the value of a decision, `arena/winprob/`, seed `vitoria_7_3h.yml`,
  screen Relatórios › Probabilidade de vitória (`pages/WinProbability.jsx`, `api/WinProbabilityController` `/api/vitoria`,
  local only). A simulated match keeps a `rift/MatchState` every 5 min (`amostra_partida.estados`, schema v48);
  `WinFeatures` (18, blue minus red, plus the clock) and `WinModel` (L2 logistic / small boosting, read symmetrically:
  w(x) + w(flip x) = 1) fitted on simulated matches generated by `WinProbabilityService`, evaluated by `WinEval` (held-out
  half, ECE 20 bins, reliability with bins joined by matches, bootstrap over matches, leave-one-match-out, Platt);
  the real calibration is the reduced w (gold diff, minute) on the real matches' gold curve. Saved in `aprendizado`
  (`vitoria`, `vitoria_tese_<champion>`, `vitoria_guia_<id>`). Forks: `MatchService.Fork` (the same match up to a seat's
  N-th purchase, then another order / style and `Match.reseed`), `ForkService` (WPA at k min and the real victory per
  option, successive elimination, the thesis case by the lane opponent's damage type (split with `separar_vida` into type x
  damage scaling with the target's health, read 2 x 2 by `ForkService.separate`), a guide's branches against its
  core); the situation advice (`SituationService`) ranks options by predicted WPA. `tools/analise/vitoria.py` reads the
  win factors with W at 10 min beside them and the choices' selection bias. Report: `-Dwinprob.report=<db>|reuse`
  (+ `-Dwinprob.matches=600 -Dwinprob.fork=tese -Dwinprob.champion=Shen -Dwinprob.guide=Ornn -Dwinprob.drafts=4`) — `WinProbReportTest`.
- Rodada 28 (`docs/rodada-28.md`): styles, game plans, threat profiles and responses, `arena/style/`. A champion's game
  styles (`StyleService`: purpose x plan x rune page, `planos_7_3h.yml`, `GamePlan` windows above the brain,
  `ArenaModel.Slot.plan`); each style's threat profile by phase (`ThreatProfileService` / `ThreatProfileModel`, labels and
  thresholds EST in `perfis_ameaca_7_3h.yml`, fights kept in table `perfil_luta`), rated viable / likely
  (`StyleRatingModel`); measured responses to each profile (`ResponseService` / `ResponseModel`, table `resposta_luta`,
  the recipe written to `respostas_7_3h.yml`); the "Como jogar" card (`HowToPlayService`, `como_jogar_7_3h.yml`,
  `components/HowToPlayCard.jsx`). Guides: conditions `adversario_perfil` / `inimigos_perfil` and the optional
  `pre_partida` block (schema v47, runes and spells per condition, mirrored in `guideShape.js`, fixture
  `frontend/test/guia-pre-partida.json`); a guide in an Arena slot (`Slot.guideId`, `ArenaService.GuideReader`, the reading
  in `FighterStats.guide`). Everywhere: `components/ProfileTags.jsx` beside the portraits (`GET /api/etiquetas-perfil`,
  `ThreatProfileService.tags`, warmed in the background at start; the draft reads them only once ready), filters by
  profile / style / plan, the team summary by phase (`profileSummary.js`, tested by `npm test`), the draft's counter-pick
  profile input (`contra.perfis` in `draft_7_3f.yml`, EST) and live tips (`dica` per label). The export writes table
  `public_profile` (tags and recipe, never the real-match counts) and drops `perfil_luta` / `resposta_luta`.
- Rodada 29 (`docs/rodada-29.md`): the real match on screens of its own, Partidas › Lista / Partida (`pages/RealMatches.jsx`,
  `pages/RealMatch.jsx`, `api/RealMatchController` `/api/partidas-reais`, local only). `RealMatchScreenService.TABLES` is the
  inventory of every table that keeps something of a match (each must be in `PublicExporter.DROPPED`; `RealMatchScreenTest`
  fails when a stored field does not reach the screen's API). Part 2: the user's path per player (`UserPathService`, table
  `partida_detalhe_usuario`: it must end in the build read, corrections of the reading are apart, marked "corrigido");
  the calibration uses it. Part 3: "abrir em…" (`RealMatchOpenService`: Arena duel / 5 x 5, simulated match with inline
  builds `MatchModel.Slot.build`, planner draft); the Arena's "Build de…" per fighter (`arena/BuildSourceService`,
  `/api/arena/fontes-build`, `components/BuildSourcePicker.jsx`) gives any champion an unsaved build from a real match,
  the newest Discovery's kits or the natural progression. Part 4: "e se" (`WhatIfService`, table `partida_simulacao`): variants for
  up to 10 players, modes time / duelo / partida, paired Δ by seed against the real builds' simulation (shared cache
  `WhatIfService.base`), a job that resumes. Part 5: proposals (`ProposalService`, table `partida_proposta`): one item,
  boots, the last two, their order, keystone and secondary rune from the progression / Discovery kits, read by the purpose
  (out of it only as science). Part 6: a build or guide applied to the user's real matches (`ApplicationService`, tables
  `aplicacao_partida` / `aplicacao_partida_jogo`, `components/ApplyToRealMatches.jsx` in Builds, Build and Guias). Part 7:
  `navigateFrom` + `components/BackBar.jsx` ("← voltar" after a cross-screen link; match links are `components/RouteLink.jsx`, real `<a>`s, and each path keeps its scroll, `router.js › followScroll`); the regrouping proposal waits for the
  user (`docs/proposta-simplificar.md`).
  After the round (`docs/rodada-29.md`, "Depois: relatórios..."): Partidas › Relatórios (`pages/RealMatchReports.jsx`,
  `GET /api/partidas-reais/relatorios`, `RealMatchReportService` + pure `RealMatchReportModel`, seed
  `relatorio_partidas.yml`, nothing stored): who weighed against whom (each attacker's part of each victim's damage taken
  from champions against 1/5, the standard error floored at one match's spread / sqrt(n)) and the builds against the
  enemy composition (by its damage type: how much got through vs the class, the armor part following the enemy's
  physical part). The Dano tab's potential damage = the victims' "Dano pré-mitigação sofrido" tooltips. "Abrir no
  planejador" keeps the match's slot order (`RealCalibrationService.matchOrder`: boots where the progression buys them);
  the calibration still uses the progression's order.
  The items' impact (same screen, `components/ItemImpactReport.jsx`): from the history (`RealItemImpactModel.history`:
  each item against the same class without it, overall and per situation: enemy damage type, enemy resistance gold and
  kind, length, place in the order) and from simulations (`RealItemSimService`, table `partida_item_simulado`, schema v49:
  each confirmed match fought without each item of each player, a resumable job). The header's `TrainingBadge` shows the
  AI training queue running (pause / stop after the current one); `tools/bandeja_treino.ps1` does it for the whole
  daily routine in the Windows tray (and stops the backend). The collector takes the user's other accounts (`contas` in its config,
  `coletar --conta smurf`; `partida_importada.conta`, null = the main one). The elo: at the start of each collection
  the collector captures the profile's season screen (`coletor.py elo`, read by `tools/coletor/elo.py`: digit models
  `glifos-elo.json`, a catalog of the queues' emblems `rotulos-elo.json` named by the user, the division from the glyphs) into
  `capturas/coletadas/elo/elo.json`; `AccountRankService` keeps it in table `elo_conta` (schema v50, dropped by the
  export) and a match's elo is its account's in its queue at the first capture after it (Partidas › Lista).
  `coletar --da-mais-antiga` collects from the bottom of the history up (the app's "Da mais antiga").
  The fast collector and the friends' accounts (`docs/coletor-rapido.md`): `tools/coletor/agente/Agent.java` runs on the phone
  through `app_process` (versioned `agente.jar`; rebuild with `agente/compilar.py`, a test compares the source's hash),
  `motor.py` talks to it, `rapido.py` does the match's steps with it, and `coletor.py` falls back to plain adb. Accounts:
  `contas` (the user's) and `colegas` (friends who gave permission) in the config; a run takes several (`--todas`, `--colegas`,
  `--conta` repeated), recovers from a lost screen, and refuses to go on with the main account logged in. Only the two ranked queues are
  collected (`linha.RANKED`; `--todos-os-tipos` takes everything). A match is identified by its
  account and minute; two accounts' records of one minute are the same match only when their golds agree
  (`ImportedMatchService.sameGolds`). `partida_importada.colega = 1` marks a friend's match: it feeds what is about the game
  (tracks, calibration, items' impact, `RealMatchReportService.EVERYONE`) and never what is about the user (default reports,
  win factors, applications, `mine` in the tracks). `forgetFriend` / `coletor.py esquecer` erases everything of a friend: a new
  table or file that keeps something of a match must be erased there too.
  The reports in words (`docs/rodada-29.md`, "Depois: os relatórios por escrito"): every cell opens its explanation in
  the drawer (`frontend/src/reportText.js`, pure, `npm test`; texts `i18n-r29.js`), account tabs (the focus measures per
  account in `relatorio_partidas.yml › contas` order the conclusions), and the lane duels (`RealLaneReportModel`: each
  player against its lane opponent, estimated by `RealMatchScreenService.lanes` or the user's form; champion / class /
  archetype / item against champion / class / archetype). Then ("a sorte por extenso..."): every "how sure" is worked out
  (`reportText.js › luck`: chance of luck alone, 95% range, cases still needed), every explanation lists its matches and
  explains each class / archetype it names (`RealBuildReportModel.glossary`), items show by picture and open their sheet
  (`GET .../relatorios/item`, `RealItemValueService.across`; the drawer has a stack with "← voltar"), and the builds as
  played (`RealBuildReportModel`, `components/BuildsReport.jsx`: core = first two non-boots items, boots, 3rd/4th, runes,
  spells, with each match's whole build).
  The game's own numbers of the Item and Rune tabs ("Causou 2.719 de Dano Físico"): `tools/leitor/estatisticas.py` (own
  glyph models `glifos-estatisticas.json`, an item named by its own panel icon; `python -m unittest
  tools/leitor/test_estatisticas.py`), kept in `medidas.estatisticas`, labelled by seed `estatisticas_partida.yml`
  (`CountedStats`), shown on the match's Itens and Runas tabs (`GameRunes`, the game's rune page) and the item sheet ("o que o jogo contou"). Misreadings are corrected
  and reported from the match screen (`ReadingReports`, `components/ReadingFix.jsx`, the form's `denuncias`, applied
  over the read numbers with the read value kept); their screenshots are copied to `capturas/casos-leitor/denuncias/`
  (kept past the 60-day retention) for the reader's next round.
  The number the game draws over an item's icon in the Item tab's side columns (Coração de Aço's health gained, a
  Mejai's stacks...): `tools/leitor/acumulos.py` (cells of fixed pitch read from the right, models `glifos-acumulos.json`
  from `casos/gabarito-acumulos.json`, screens in `capturas/casos-leitor/acumulos/`; `python -m unittest
  tools/leitor/test_acumulos.py`), kept as each item's `acumulos` in `medidas.equipamento` and as `icone` in
  `medidas.estatisticas`; seed `estatisticas_partida.yml › icones` says what it is and, with `status` / `efeito`, the
  stat the real-match fights hold on top (`RealCalibrationService.stackedItems`, the share of the match up to the fight;
  the modeled effect off; the match's item detail, `RealItemValueService`, adds it too) and the rate "abrir no planejador" gives the build (`RealMatchOpenService.stackRates`; the
  planner's hint `/api/partidas-reais/acumulos/taxas`).
  The simulated match plays every champion with a sheet (`MatchService.hasSheet`); sheets C or D play with a warning
  (`MatchModel.Result.estimated`, `/api/match/meta` › `estimated`), while the Discovery's matches keep only A or B
  (`MatchService.playable`).
  Speed (27/12, `docs/rodada-29.md`, "Depois: a mesma simulação com muito menos processador"): what repeats is made once and the
  results stay identical (compare fingerprints before and after). A `Fighter` is shared by fights running at the same time
  (`MatchService.Pool` for a batch of matches, `ArenaPrep.Shelf` for a real match's fights): a fight must never write on it. A
  fight reads one instant by `TimelineEngine.pointAt`. `spring-boot:run` needs `optimizedLaunch=false` (else C1 only, 2.6x
  slower). `CalibrationRuler`'s `combinada` / `soma_ic`: what the simulator adds to class, gold and XP (no part of the verdict).
- Rodada 30 (`docs/rodada-30.md`): team-fight AIs, objective `liga_time` (`AutoBrain.TEAM_OBJECTIVE`), beside the lane ones
  that do not change. Their own bank (`ia_validacao_time_7_3h.yml`: `time5` / `time3`, 112 fights, cells = the enemy
  team's dominant class x type; `LeagueModel.teamBank`, `LeagueService.teamBank` / `teamScenario`, success = the team
  wins) and recipe (`treino_liga_time_7_3h.yml`, `LeagueTrainer.teamSettings()`, `Request.objective`, `TeamReward` by
  role). `AutoBrain.choose`: 3+ champions per side within `luta_em_equipe.raio` = a team fight, the `liga_time` AIs first
  (`Choice.fight`, `teamFallback`). The proof (`TeamProofReportTest`, `-Dteam.report=`) passed 1 of 4: no campaign.
- Rodada 31 (`docs/rodada-31.md`): the calibration's sets in `calibracao_real_7_3h.yml › divisao` (named `teste*` sets, the
  `guardados` still out of the adjustment, the `novas` after `novas_depois_de`; `RealCalibrationService.sets()` / `inSet`,
  the verdict per set and of the main account alone, `so_conta_principal`). What the game counted per item and rune
  against the Arena's same source (`CountedCompare`; `conta: absorvido | concedido | causado` per number in
  `estatisticas_partida.yml`; the Arena's healing, shield given and absorbed per source in `FighterStats.care.bySource`).
  The protect brain before any damage (`uso_em_aliados.precaucao / peel / velocidade` in the kits' map; `Arena.careWanted`,
  `danger`, `careFocus`, `Scenario.precaution` / `Arena.withPrecaution(false)` turns it off; the reasons in
  `care.byReason`); an ability's heal or shield on an ally fires the "ao_curar_aliado" items, and `aliado_tambem: true`
  gives the ally their stats (Turíbulo). Calibration variants `B_fora` / `B_fora_sem` (lane trades at minutes 3, 6, 9;
  `sem_precaucao`).
- Rodada 33 (`docs/rodada-33.md`): the archetype's track, `arena/track/`. `TrackModel` (pure) + `TrackService`: each champion's
  1-3 archetypes from its real builds (`partida_importada_jogador.medidas.equipamento`, 8+), else its subclass's with the
  same main damage, else its class's; the user's correction (`aprendizado › trilho_correcoes`, Admin › Trilhos,
  `pages/Tracks.jsx`) wins; items by frequency (own builds weigh 3), the core = the 2 most frequent finished items, the
  lock (`TrackModel.check`: the archetype on the track and 70% of the items, `TrackModelTest`); seed `trilho_7_3h.yml`,
  `/api/trilho` (local only). "Troncos pelo trilho" (`TrunkService`, `components/TrunksPanel.jsx` in Admin › Campanhas):
  one trunk per archetype and the simulator's suggestion beside it (one swap inside the archetype by the note), kept in
  `aprendizado › trilho_troncos` (never saved builds: they feed the progression and the AIs' imprints), redone by the
  daily routine's `troncos` step when the tracks' hash changes. The tank pull measured (`TrackBiasReportTest`,
  `-Dtrack.report=`): the race, the defensive floor and the p20; the note's `equipe` part (`BuildScore.TEAM`) is in the
  code at weight 0 (measured, not applied).
- Rodada 34 (`docs/rodada-34.md`): the guide at the centre. A guide's leaves point to its exits (`Guide.Exit`: build,
  style, `regras` = plans by minute, measured `qualidades`, `nota_ia` / `nota_usuario` in stars 0.0-5.0 by `GuideStars`,
  confidence beside it; schema v51 `build_guide.saidas` / `notas`; an old guide's paths read as derived exits); seed
  `guias_7_3h.yml`. Conditions by champion and by group (`adversario_campeao`, `grupo`..., library table `guia_grupo`,
  `GuideGroupService`, `/api/guides/grupos`). Plan `punir_recurso` (`so_em_regras`: only in exits' rules); the Arena
  (`Slot.guideExit`), the simulated match (`MatchModel.Slot.guideExit`) and the what-if (`Change.saida`) play an exit.
  `ExitQualities` (pure) + `ExitMeasureService`: each exit on the real cases (its plan through `RealCaseService.withPlan`,
  cache key unchanged without one), `POST /api/guias/saidas/medir`. `GuideCampaignService` (Admin › Campanhas, "Campanha de
  guias", `/api/guias/campanha`): the track's trunk with the real players' most used page and
  spells (`ChampionExamples.loadouts`; always an exit, "A mais usada"; the trunks alone have no runes) against their other
  keystones, second items, boots and archetypes, all played by the same plan and read by one purpose, the best ones fought again on new matches; the main exit and each branch (lane opponent or enemy team) only past luck (paired
  z); saved private. The proof (`GuideProofReportTest`, `-Dguide.proof=<db>`; `aprendizado › guias_prova`), against the trunk
  on opponents the guide did not see, gates the campaign for the others. Real match tab "Guias" (`GET /api/partidas-reais/{id}/guias`); applications report
  `por_saida`.
- Rodada 35 (`docs/rodada-35.md`, partial): players' levels as limitations over any brain (`arena/SkillLevel`,
  `SkillLevels`, seed `niveis_ia_7_3h.yml`: reaction to a threat, distraction, aim, vision, discipline, resources), drawn by
  `Arena.unit` from the fighter's seed (`ArenaModel.Slot.skill` / `skillSeed`, `MatchModel.Slot.skill`); `dificil` limits
  nothing (the fight of today). The order holds for aimed kits only; `SkillLevelTest` (`-Dlevels.report=true` for the order).
- The guide screen (Build › Guias, `pages/Guides.jsx`, `guides.css`): a guide is a document with its tree edited in place
  (`components/guide/`: `GuideCanvas`, `GuideMenus`, `MatchReader`, `useGuideDoc` = autosave and undo). `guideTree.js` is pure
  (edits, the path followed, the layout; `npm test`): a decision of several ways is a chain of conditions of one subject linked by
  `otherwise` (`SUBJECTS`, mirrored by `Guide.subject`). Conditions on the own team (`aliados_*`) and on the own purpose
  (`proposito`); `POST /api/guides/respostas` answers each condition with a match's champions. Texts: `i18n-guia.js`, `guideWords.js`.
- Values by champion level (`docs/fichas/revisao.md`, 19/12): the game's text only writes the level-1 number, so the seed
  says how each grows: `por_nivel` beside a `texto` of `campeoes_<patch>.yml` (`trecho`, `nv15`, `degraus`, `nv1`, `fonte`,
  `conferir`) and `key_nv15` / `key_degraus` beside any value of the champion effects and the kit sheets. One rule,
  `engine/LevelCurve`; the text at a level is `arena/fight/LevelText` = `abilityMath.js › levelText` (parity fixture
  `frontend/test/texto-por-nivel.json`, written by `-Dlevel.text.write=true`). `LevelTextTest` fails on a `{nível}` without a
  range or a `conferir`, and on a passive summed on top of the stat the panel already shows (`ChampionCatalog.passiveStats`).
  Without `nv15` the screen marks the number as "(nível 1)"; what is left to read in the game is
  `docs/fichas/conferir-no-celular.md`. A number of a formula that the rank table does not have goes by `por_posto` (`valores` per
  rank, `fixo`, `mais_nv15`, `posto_de` = the rank of the R counts, `conferir`): `AbilityParser.seedRanks` = `abilityMath.js › seedRank`, fixture `texto-por-posto.json`, and
  `RankTextTest` fails on one that says nothing. `campo_por_acumulos` in a sheet is Mordekaiser's field.
- Rodada 36 (`docs/rodada-36.md`): the fight core, `nucleo/` (its own `pom.xml`, Java 11, **no dependency**; the
  backend compiles its sources through build-helper, same packages `com.ornnplanner.*`): the stats engine, the fight
  and `arena/fight`, the brains, plans and levels, `RiftMap` / `RiftRules`. No Spring, Jackson, YAML or JDBC there
  (`NucleoBoundaryTest`): the core's `@Omit` / `@Hidden` become Jackson's through `seed/NucleoJson` (use
  `NucleoJson.mapper()`, never `new ObjectMapper()`), YAML is read by `seed/SeedYaml` and given as maps
  (`new CombatCatalog(map)`, `new RiftMap(map)`; `seed/NucleoBeans`); `ArenaSetup.Slot` / `Scenario` (they carry a
  saved build) stay in the backend. In the core the fight must give the same bits in the browser: math through
  `nucleo/DetMath` (sin, cos, atan2, hypot, exp, tanh, integer pow, toRadians; never `Math.sin` & co.), numbers in texts
  through `nucleo/Fmt` (never `String.format`), sums of doubles in order (no `DoubleStream.sum()`), `LinkedHashMap` /
  `LinkedHashSet` only, `nucleo/SeedRandom` instead of `SplittableRandom`. The JSON of a fight: `nucleo/Pedido` (seeds,
  inputs, actions, options), `nucleo/Json` (keeps number types), `nucleo/FightCodec` **generated** by
  `tools/gerar_codec_nucleo.py` from the compiled core (run it after a field changes; `FightCodecTest` fails on a field
  it lacks), `nucleo/Impressao` (64-bit fingerprints). The browser: TeaVM 0.14.1 (build only, profile `navegador`, the
  user's exception) to **WebAssembly GC** (`nucleo.wasm`; its JavaScript target drops parentheses in `x += a - b`, so
  it is not used), entry `nucleo/src/navegador/.../Motor.java`; `frontend/src/caixa/motor.js` (`lutar`, `lerGuia`,
  `medirSaida` = `nucleo/MedidaSaida`; Web Worker `motorWorker.js`, progress, cancel by `AbortSignal`). Parity:
  `NucleoBrowserParityTest` (the goldens and brain fights in Node), `GuideReadParityTest` (fixture
  `frontend/test/guia-leitura.json`), `npm test`.
- Rodada 37 (`docs/rodada-37.md`): **the box** (a caixa), the public site now: GitHub Pages of the separate repository
  `BigMiranda/Wild_Rift_Build_Manager_Public` (`docs/caixa-publicar.md`; the Rodada 11.b static site stays in the code
  until the user confirms). Its own app, `frontend/caixa/index.html` + `frontend/src/caixa/` (Vite `--mode caixa`, base
  `./`, hash routes `rotas.js`); since Rodada 38 step 6 only its front door (Campeões, Sobre) is its own, the rest are
  the app's screens (`app.html`); Rodada 36's `motor.js` runs in a Worker. What the front door may import from the app is
  a list in `frontend/test/caixa.test.mjs` (`guideTree`, `guideShape`, the theme). Data: `tools/exportar_caixa.py` (the full app over a copy of the db, `api/CaixaController`
  `/api/caixa/sementes` and `/entradas`, local only) writes `frontend/public-caixa/dados/` (index, catalog, seeds, one
  file per champion: sheet, track, the trunks as exits with runes / spells counted from real matches, timeline, Arena
  input) and `img/`, stable (only changed files), counts only; `tools/test_exportar_caixa.py` searches the export for every
  private name of the db. The forge theme `frontend/src/tema/forja.css` (charcoal, iron, ember, molten metal; AA pairs
  marked `par:` and checked by the test) is read by the box and by the local app (`styles.css` maps its variables to it).
- Rodada 38 (`docs/rodada-38.md`): the guide decides before the first purchase. Runes and spells are steps of the tree
  (`decision: 'runas'` with `runePage`, `'feiticos'` with `spells`; `Guide.pageOn` / `spellsOn` = `guideTree.loadoutOn`:
  the last of each on the path wins), any fork can come before any item, and a way can open another fork at its start. The
  old pre-match block (`pre_partida`) is read as the top of the tree (`Guide.absorbPre` in `GuideService.view` =
  `guideTree.absorbPre` on open; ids `pre1`, `pre1r`, `pre1f`); `Guide.preMatch` / `reducePre` stay for views posted
  with a block. Part 2 (the box running the app's own screens) is planned in the same doc.
  Part 2, step 2a: the planner's timeline is in the core. `engine/BuildData` holds a build's data (moved out of
  `BuildRepository`); `seed/RuneBook`, `ItemEffectBook`, `ChampionBook`, `ShopRulesBook`, `EffectSpec` and
  `service/SlowBook` are the rules built from seed maps (the app's `RuneCatalog`, `ItemEffectCatalog`, `ChampionCatalog`,
  `ShopRules` and `SlowEstimator` read the files and extend them); `engine/BuildTimeline` is the assembly
  `PlannerService.calculate` calls; accents come off by `nucleo/Plain` (no `Normalizer` in the browser). In the browser:
  `nucleo/Planejador` + `Motor`'s `nucleoPlanejador` / `nucleoLinhaDoTempo`, JSON by the generated `nucleo/PlannerCodec`
  (`python tools/gerar_codec_nucleo.py planejador`; ids as numbers). `PlannerParityTest`: the app, the core and the
  `nucleo.wasm` in Node (`tools/planejador_paridade.mjs`) give the same timelines.
  Step 2b: the box's `app.html` runs the app's own `App.jsx` in box mode (`publicMode.js › CAIXA`, set by `--mode caixa`;
  PUBLIC is on too; routes `CAIXA_ROUTES`). `api.js` sends what the visitor's data (`localStore.js`, `localGuides.js`)
  does not answer to `caixaApi.js`: a GET reads `dados/` + `staticPath.staticFile(url)`, `POST /api/calculate` runs in
  the motor, `POST /api/guides/respostas` is `guideShape.draftAnswers` (fixture `guia-respostas.json` from
  `GuideAnswersParityTest`), anything else throws `SO_LOCAL`. The files come from `tools/caixa_api.py` (called by
  `exportar_caixa.py`): catalogs unrounded, public folders/builds plus "Builds do site" (trunks), public guides plus a
  "Guia do trilho" per archetype, groups, `GET /api/caixa/inimigos`, icons at the API's addresses. `npm run dev:caixa`
  with `API_TARGET` asks a missing file from that backend and lists it in `globalThis.__caixaFaltando`.
  Step 3: the fight's preparation is in the core: `arena/fight/FighterForge` (the app's `FighterBuilder` extends it,
  reading builds from the db), `arena/ArenaPrep` (`ArenaService.prepare` with hooks: build by id, guide, combos, policy,
  auto choice), `ArenaSetup` / `ComboBench` moved, `engine/BuildPlanner` (the `PlannerService` and the core's
  `Planejador`). `nucleo/ArenaCaixa` is `POST /api/arena/run` in the browser over `dados/cerebros.json`
  (`GET /api/caixa/cerebros`: the AIs the box plays, "auto" = `AutoBrain.general` per champion, combos);
  `ArenaCaixaParityTest`. The visitor's scenarios: `localScenarios.js`. In the box "auto" never reads the AI history of a
  similar scenario (a known difference). Step 4: Admin › Fichas read-only, the duel in the core (`ArenaPrep.kitDuel`,
  `nucleoDuelo`), the marks in the browser, "relatar falha" = an issue in the public repository. Step 5: the draft in the
  core: `DraftModel`, `LaneAssignment`, `LiveGameModel` moved; `arena/draft/DraftBook` (the app's `DraftCatalog` reads the
  file and extends it), `arena/draft/DraftPrep` (board, model, suggestions; `DraftService` gives it profiles, meta,
  tables, mechanics); `nucleo/DraftCaixa` over `dados/draft.json` (`GET /api/caixa/draft`), games in `localDraft.js`;
  `DraftCaixaParityTest`. Core JSON marks: `@ReadOnly`, `@IgnoreUnknown` (read by `seed/NucleoJson`).
  Step 6: the box's own screens are gone but the front door (`src/caixa/`: Campeões opens a champion's guides in
  `app.html` with its first site build, `indice.json › campeoes[].builds`; Sobre); old links go to the app's screens
  (`rotas.js › destinoAntigo`). A guide's export / import as a file in box mode is `guideFile.js`.
- Rodada 39 (`docs/rodada-39.md`): the guide explains itself and trades builds with the app. "Tem" also reads penetration,
  resistance reduction and damage type (`contra_mecanicas_7_3f.yml › atributos`, `CounterMechanics.attributesWith`,
  `Guide.Enemy.attributes`, with the `Evidence` of each). Steps `momento` (`atMinute` / `afterMinutes`), `venda` (`sells`,
  `sellWhen`) and `ajustes` (`setup`: pace, skill order, item / champion setup); `guideTree.buildOfPath` / `stepsOfBuild` /
  `branchWithBuild` turn a path into the open build and the open (even unsaved) build into steps; the server reads them in
  `GuideService.resolve` (the simulated match does not wait for moments). `GET /api/guides/exemplos` (`ChampionExamples`:
  common build, page and spells per champion; the threat profiles only once `tagsIfReady`) feeds the explanations
  (`conditionHelp.js`, `components/guide/ConditionHelp.jsx`), exported to the box by `caixa_api.copiar_exemplos`. Part 5,
  the power timing: conditions `*_poder`, `meu_poder`, `se_demorar`, `meu_pico`; measured by `arena/style/PowerCurveService`
  (fights, opt-in) and read by the pure `PowerCurveModel` (cuts in `poder_7_3h.yml`) into the generated
  `poder_medido_7_3h.yml`, which `PowerCurveCatalog` serves; its agreement with real data is weak (the doc says how much). Part 6,
  the site's inbox: the box sends guides and reports to the user's Google script (`inbox.js`, `SendInbox.jsx`); Admin ›
  Recebidos (`inbox/InboxService`, `/api/recebidos`, local only) reads it with the key in `backend/data/chave-recebidos.txt`
  (never in git, a log, an answer or the export); a stranger's guide passes `ReceivedGuide` and is saved private. Part 7: a fight after the end
  of the build's timeline has the level of its own minute (`FighterForge.resolve`; it stayed at 5 for a build without
  purchases). A change in how fights are fought raises `LeagueModel.FIGHT_RULES` and `regras_luta.yml` together (plus the
  `RULES` of the kept fights): the daily routine redoes what it keeps, and `LeagueRevalidation` (`/api/ai-campaign/remedir`,
  the `remedir` step) measures the AIs in use again, without training. Part 8: a team fight (3+ per side) with no team-fight
  AI is played by the tactical rules (`AutoBrain.general`; the lane AIs stop casting there), and a fragile melee champion
  waits for its front line (`Arena.holdsEntry`, `mapa › entrada_em_equipe` in the kits; a game plan wins over it).
- Rodada 40 (`docs/rodada-40.md`): how each champion deals damage and stays alive, `arena/signature/`. `SourceCatalog` (seed
  `formas_dano_vida_7_3i.yml`: every passive, ability, item, rune, spell and map effect in a closed vocabulary, each line with
  the literal excerpt that proves it; `SourceCatalogTest` points at the texts a patch changed). `SignatureFights` (one
  champion against ragdolls, protocol `assinatura_7_3i.yml`, `regras` goes up when its fights change) and the pure
  `SignatureModel` (shares, `seconds` / `edge` between two signatures with no fight, `pressure`, `closes`). Cost is linear in
  champions. Proven and not proven are in the doc: item order for standing against whole teams and for marksmen's damage
  passed; choosing the item by the enemy did not (no screen says it). The campaign (`-Dcampaign.db=<copy of the db>
  -Dcampaign.out=<jsonl> -Dcampaign.write=<seed file>`, + `.champions`, `.threads`, `.minutes`; pauses with a file `<out>.pausa`, resumes
  by the imprint of each fight's numbers — `SignatureCampaignTest`) writes the generated `assinatura_medida_7_3i.yml`:
  every champion's signature at 6 / 12 / 20 and its items' order for standing (`defesa`) and dueling (`duelo`), shown only
  when `confirmada` (`SignatureItems.judge`: the formula's order against real teams' fights). `SignatureCatalog` serves it,
  `RealSignatureService` counts the damage type in the real matches (5+ matches win over the simulated one) and what the stacking
  items gave; `/api/assinaturas/{code}` and `/acumulos` (local, exported to the site by `caixa_api.copiar_assinaturas` without
  the user's own numbers). Screens: `components/Signature.jsx` on the champion's page and in Build › Números; formulas in
  `frontend/src/signature.js` (fixture `test/assinatura-paridade.json`, written by `-Dsignature.fixture.write=true`). Report:
  `-Dsignature.report=<copy of the db> -Dsignature.out=<jsonl>` (+ `-Dsignature.champions=`, `.duels`, `.items`, `.teams`) —
  `SignatureReportTest`. The game counts A Coletora's execute as about 7,000 true damage per kill in "Dano pré-mitigação
  sofrido": every reader of that column goes through `arena/draft/PreMitigation`.
- `arena/impact/` — Impacto do patch (Admin › Patches › Impacto, `api/PatchImpactController` `/api/impacto-patch`, seed
  `impacto_patch_7_3h.yml`, table `impacto_patch`, local only): `PatchSeeds` (a patch's file of each versioned seed, else
  the newest older one), `SeedDiff` (changed leaves by champion / item / rune / spell / system, `fonte*` and `marcador`
  ignored), `ImpactModel` (pure: the graph of direct / indirect by the known builds' frequency / second-order lane
  opponents, the ranking with the phrase of why, campaigns to redo, prediction through the 21.b calibration's
  `inclinacao`, Pearson for predicted x real), `ImpactProbe` (the measures, in every context) and `PatchImpactService`:
  each patch's side is the whole app started again in the same JVM (`SpringApplicationBuilder`, no web) with that
  patch's seeds over a `VACUUM INTO` copy of the database, `planner.impact.side=true` (the Atlas queue never starts
  there, `SampleStore` keeps its hands off the global sink) and `planner.impact.ai-patch` = the app's patch (the
  automatic brain picks the same AI on both sides). The builds are chosen once on the older side (the newest campaign
  of any patch, else the progression's) and given to both. `PatchImpactTest` checks a zero Δ with identical seeds.
  Laboratório › Patches (the site's Mais › Patches, `pages/Patches.jsx`, `patchNotes.js` pure) opens with each patch in
  words (seed `notas_patches.yml`, pt / en, one entry per patch; `PatchNotesTest` holds it to the seeds' changes) and what
  the newest complete run measured for whom the notes name, each duel Δ with its error over the 16 starts (`PatchNotes`, `GET /api/impacto-patch/notas`, exported to the
  site); the tool is folded below, local only. A champion's page says when the newest patch touched it or its build.
- `arena/calc/` — the build calculator: `BuildSearch` (beam over purchase orders, apart from how an order is measured), `GameTree` (maximin, fictitious play), `CalculatorService` (`api/CalculatorController`).
- `arena/fight/ChampionProfiles` and `BuildArchetypes` (`api/ArchetypeController`) — the profile computed from a champion's sheet, and a
  build's archetype by the gold of its items' stats; rules in `classificacao_<patch>.yml`, never by name.
- `arena/QuickCompareService` (`api/QuickCompareController`) — the planner's quick item comparison: no fight, one
  timeline per candidate plus the cached zero-second `SeenBy` run. `PlannerService.withItem` is the one swap of an
  item in a slot, shared with the effectiveness candidates.
  Comparisons are in the core: `arena/QuickCompare` / `BuildDelta` / `SeenBy` (the app's `...Service` classes only give them
  saved builds, fights and threads); the site answers `/api/quick/*` and `/api/lab/effect-values` through
  `nucleo/ComparacaoCaixa` (`ComparacaoCaixaParityTest`). A field added there needs `gerar_codec_nucleo.py planejador`.
- `arena/PassiveValueService` (+ `GoldSearch`, `api/PassiveValueController`) — what passives are worth in gold: estimated
  from the arena's effect values through `equivalencias_passivas_<patch>.yml`, or measured with one passive off
  (`Model.ItemEdit`; `passiva` in `combate_<patch>.yml` says which passive an effect belongs to).
- `engine/ShopRuleCheck` — the single check of when the shop sells an item (upgraded boots from 10:00,
  `regras_loja.yml`); the planner's timeline applies it, `/api/meta` sends it to the shop screen.
- `publico/` — the public version (Rodada 11): `PublicApi` (allow-list), `PublicApiFilter` (404 / origin / per-IP
  limits), `ComputeGuard` (fixed workers, time limit), `PublicRequests` (what a visitor may ask), `PublicExporter`
  (`VACUUM INTO` copy with only the folders and guides marked `publico`), `CommunityService` (visitors' shared builds,
  with consent, in a writable SQLite of their own; votes by fingerprint; light background election) and
  `CommunityGuides` (table `community_guide`: candidates reviewed in the local Admin, approved ones exported).
- `seed/` — `SchemaManager` (migrations), `CatalogImporter` (YAML → SQLite), catalogs for champions, runes, item
  effects, shop rules, `ReferenceSeeder`.
- `repo/` — JdbcTemplate data access. `service/PlannerService` assembles reference data and runs the engine.
- `api/` — REST controllers under `/api/...` (planner, admin, champions, runes, arena, planner lab, item icons).

**Data lives in YAML seeds, not code** (`backend/src/main/resources/seed/`, patch-suffixed; current patch **7.3i**,
suffix `_7_3i` for the seven files the notes touch, `_7_3h` / `_7_3f` / `_7_3d` for the rest, by the round or patch that made them): `loja_7_3i.yml` (171 shop items; header documents each field), `precos_status.yml`,
`efeitos_itens_7_3i.yml`, `campeoes_7_3i.yml`, `runas_7_3i.yml` (+ `runas/` icons), `feiticos_7_3i.yml`,
`combate_7_3i.yml`, `kits_7_3i.yml`, `lentidao_7_3f.yml` (the chart's slow estimate, `service/SlowEstimator`), `mapa_7_3d.yml`, `objetivos_7_3d.yml`, `macro_7_3h.yml`, `efetividade_7_3d.yml`, `classificacao_7_3d.yml`, `ia_automatica_7_3d.yml`, `regras_loja.yml`, and Rodada 21's `ia_validacao_7_3f.yml`, `treino_liga_7_3f.yml`, `ia_padrao_7_3f.yml`. `application.properties` and the `@Value` defaults point at
the current patch; older `_7_3`, `_7_3b` and (for those seven) `_7_3d`, `_7_3f`, `_7_3g` and `_7_3h` files stay as history. New game data or modeled effects usually mean editing these
files plus a test, not Java. `LojaCatalogTest` enforces catalog consistency (components exist and cost less, every
stat has a price).

**Patch updates**: 7.3 was transcribed from screenshots; 7.3b is 7.3 plus the official 7.3a/7.3b patch notes; 7.3d adds the 7.3c/7.3d notes; 7.3f adds the 7.3e/7.3f notes; 7.3g adds the 7.3g notes; 7.3h adds the 7.3h notes; 7.3i adds the 7.3i notes (`docs/patches/7.3i.md`). Each
update from patch notes is logged in `docs/patches/` (one table per category: before → after, base key, status
aplicar | já estava | divergente | fora do modelo, source link), and `/atualizar-patch <from> <to>`
(`.claude/commands/atualizar-patch.md`) is the procedure. Lines changed from notes carry `fonte_<patch>: nota de patch`;
screenshots of a patch, when taken, prevail over the notes and replace those marks. The shop catalog re-imports by
itself at startup when the seed's patch differs from the items' `source_patch`; saved arena policies record
`game_patch` and the screen warns when it is not the current one.

**Schema changes**: bump `SchemaManager.VERSION` and add an idempotent `if (version < N && …)` migration step (version
is `PRAGMA user_version`); `schema.sql` runs afterwards and must stay idempotent. Spring's own SQL init is disabled.
Catalog re-import (Admin screen) upserts by name and preserves hand-edited items.

**Determinism is a hard invariant of the Arena**: same scenario/seed ⇒ identical result, also across threads (no
`identityHashCode`, unordered-hash iteration, or wall-clock in simulation logic). The golden tests and the trainer's
validation depend on it.

Frontend: React 18 + Vite 5 + Recharts, plain JS (no TypeScript). Since Rodada 8 (`docs/rodada-8.md`): a hand-written
hash router (`router.js`: `#/<super>/<sub>?build=&min=`, `LEGACY` maps the old tab names), super tabs (Builds, Build,
Relatórios, Simulações, Admin) with sub tabs, and every visited screen stays mounted (hidden) in `App.jsx`. The open build
lives in `buildContext.jsx` (`useBuild()`: draft, minute, comparisons, header conditionals; draft kept in localStorage);
`pages/Planner.jsx` is a set of sections reading it. The side drawer (`components/Drawer.jsx`), the job bell (`tasks.js`)
and the interface scale (CSS `zoom`; `zoom.js` converts screen coordinates) are global. Item / rune / order comparisons
all go through `arena/BuildDeltaService` ("swap and recalculate the whole build"). `api.js` wraps all backend calls. Client-side game math
mirrors the backend in `abilityMath.js`, `effective.js`, `passives.js`, `runes.js`, `shopModel.js`, `skills.js` —
keep these in sync with the Java side when a rule changes.

- **The reconstruction** (`docs/reconstrucao.md`, read it before touching a screen): the app answers one question, "which build,
  and when does it change?". Five places (`routes.js`, pure: `PLACES` per version, `LAB_GROUPS`, `MOVED` = every old address):
  Campeões, Build (the bench, `pages/Bench.jsx`), Arena, Partidas, Laboratório (`pages/Lab.jsx`: what has no use yet or did not
  pass its proof; nothing is deleted). It replaces the super tabs above. The champion's page (`pages/Champion.jsx`,
  `championPage.js`; backend `arena/page/`: `SituationModel` pure, `ChampionPageService`, `/api/campeoes`, not in the old public
  profile) shows the track's build, the rules of `quando_muda_7_3h.yml` that hold in the real builds (measured again at each
  read; one that fails the cut is not shown) and the numbers against the chosen enemies. The box is this same app
  (`frontend/caixa/main.jsx` imports `src/main.jsx`; `CAIXA` places); `app.html` only redirects. `TrackModel`: a champion with
  enough builds of its own picks its trunk's items by them alone, and `so_na_rota` bars an item outside its lane. Frequency picks the items; their
  order is the order bought in the real matches (end-screen slots, the user's path when written; `TrackModel.order`, a stacking item never past
  `ordem.acumulo_ate`; `TrackOrderReportTest`, `-Dorder.report=`). Styles of the shell and
  of the new screens in `casca.css` (after `styles.css`); details fold in `components/Fold.jsx`. Every text in PT and EN
  (`test/i18n.test.mjs`).
  What the app takes a champion for (class, kind, damage, "tem") is on its page (`components/ChampionTraits.jsx`), reported
  from the site and corrected in the local app: `arena/guide/ClassificationService` (`aprendizado › classificacao_correcoes`,
  `/api/classificacoes`, local only), a layer over `CounterMechanics` and `GuideService` only: the fights, the AIs and the
  tracks keep `ChampionProfiles`' official class. A node's explanation is about its whole branch (`guideTree.branchAt`).
- **Ao vivo and the OBS page** (`docs/ao-vivo-obs.md`, local only: never in `PublicApi`, never on the site): the followed match
  suggests from the real matches alone (`arena/progressao/RealProgression`, `LikelyService`, `POST /api/draft/provaveis`; leave-one-out top-3 62%
  against 17% before, `RealProgressionReportTest`, `-Dlive.report=`; the Atlas, the AIs' banks and the draft tables keep the old model); the likely
  lane also reads the real matches (`DraftPrep.withReal`). The user's plan is `game.plan`, a small guide (`frontend/src/livePlan.js`,
  pure; `LivePlanPanel.jsx`; condition `situacao` = the user's own words, always "no" in a reading), kept in the private guide "Meus planos" by
  opponent, and tried by the guide campaign (`GuideCampaignService.ownBuilds`). `#/obs` (`pages/Obs.jsx`) is one link that draws itself by
  the source's size (`shapeOf`), polling `GET /api/draft/obs?desde=`. `#/obs/cena` is the one source over everything, with see-through
  areas for the game and the camera: `obsScene.js` (pure: the choices and the layout from the game's proportion), `components/obs/`
  (the drawing shared by the page and the editor), `ObsSceneStore` (`/api/draft/cena`), `obsSocket.js` (OBS's own WebSocket, only on
  the user's click; the password is never kept). Bars give way to the see-through areas (`giveWay`); Ctrl+Z goes through
  `undoKeys.js` (`useUndoKeys`: of the places on the screen, the one changed last). What is on air (`scene.ar`: automatic, match, draft, out of a
  match with the account's ranks, pause; `Broadcast.jsx`, `obsScene.onAir` / `screenOf`) belongs to the stream, not to a match, and is no undo step. The favorite items beside the ranks and the ticker's sentences come from the user's own real matches (`MyMatchesService`,
  `/api/draft/minhas`; `myMatches.js`, pure: counts only, a comparison only past luck; items, champions and runes drawn as pictures, `LineParts.jsx`). The draft has two drawings (`scene.draft.estilo`): `DraftView` and
  the championship's (`ChampionshipDraft.jsx`, `obsDraft.js` pure; each champion's facts from `arena/draft/DraftFacts`, read in the background). `obsFit.js` (pure) builds the scene around what OBS
  already shows (its sources, or a picture). `obsBurn.js` (pure) paints and sounds the fire between two screens; `components/obs/Burn.jsx › useBurn` changes the screen only once it is covered. `frontend/test/nomes.test.mjs` fails on a name no file declares, which the build lets pass. A hypothesis is a way with condition `hipotese` (never read as true) or a loose build
  (`hipoteses` of the plan and of a guide, inside `notas`; never exported). A purchase's place is `guideTree.slotsOf`; drags are
  `dragSteps.js` + `guideTree.moveTo`. The phone's reader (`docs/ao-vivo-celular.md`): `tools/aovivo/seguir.py` (`tela.py` pure over a screenshot, `texto.py` = Windows' OCR), run by
  `arena/draft/LiveReaderService`; it looks at scrcpy's window on this PC when
  there is one (`janela.py`), adb only for the taps or without it; `LiveReading` (pure) writes only what changed, `rebase` joins it with what the screen saves; the
  opponents' unconfirmed picks travel beside the match (`leitor.previas`), an ally's leaves the reader only in
  their own turn to pick, when the enemies see it too (`seguir.py › picking`; never before it); players' names are
  never read. The OBS page loads itself again when the app has a newer build (`app` of `/api/draft/obs`). Champion portraits are Wild Rift's own art (`tools/retratos_wild_rift.py` -> `seed/campeoes-wr/`);
  `seed/campeoes/` stays for the match reader.
  From the match to its analysis (`docs/ao-vivo-analise.md`): during a match the reader only looks at the scrcpy window (gold, kills, the shop and
  the scoreboard when the user opens them; `glifos-placar.json`) and `LiveProgress` (pure) keeps it in `Game.progress`; a purchase is hammered on the
  anvil (`components/obs/Purchase.jsx`). At the end the screen is `analise` (`matchAnalysis.js` pure, `components/obs/Analysis.jsx` drawn alike in the app
  and OBS, `AfterMatchService` for the collected screens, `api/StageCast` = the user's clicks and mouse sent to the page), the next draft under it until
  the user leaves; "Coletar esta partida" is the user's click, never automatic. An area of the scene may carry a camera's link (private: never logged,
  versioned or exported). `PhoneMirrorService` keeps the user's scrcpy open (`planner.scrcpy`, `planner.adb`); its test uses a stand-in program.
  The analysis' timeline: `tools/leitor/eventos.py` reads the marks under the end chart (`graficos.eventos`: first tower, Herald, dragons, Baron, Elder,
  fights; a mark is a fight, not a kill) and `curva` gives each dot its second (a match under 15 min has a dot every 30 s); `matchTimeline.js` (pure),
  `components/obs/Timeline.jsx`, also in the match screen's Gráficos. Stored matches get them by `ler_print.py graficos` ("reler importadas").
  Coração de Aço's number is read all match long from the user's row of effects (`tela.py › stacks`, `glifos-acumulos.json`) and may lack its
  thousand: `Stacks` (pure) works it out by its growth live and by the item's own damage at the end (`docs/ao-vivo-celular.md`).
  The app as the stream's studio (`docs/ao-vivo-estudio.md`, package `live/`, `api/LiveStageController` `/api/aovivo`, local only; the user starts and
  ends the stream in OBS, the app never does): the phone's screen and sound in the app and in the scene (`PhoneScreenService` runs scrcpy's own
  server; `PhoneStream` pure, `phoneStream.js`; `#/celular`), one stream for the app, OBS and the reader (`janela.py › App`). Its touch passes on only the user's own
  clicks (`e.isTrusted`), by the user's decision of 2026-12-30: nothing may ever tap through it by itself. `#/obs/controle` (`ObsControl.jsx`) is
  the only page with OBS's permission to record, never one that opens a camera's site; `RecordingService` records and names each match (opt-in,
  never touches the user's own recording, deletes nothing) and `replays.js` finds the moments in the video by the match's clock.
  `obsStudio.js` splits the stream's sound on the user's click and puts it back. `ChatService` reads Twitch (anonymous) and YouTube (the user's key in
  `backend/data/chave-youtube.txt`: never in git, a log or an answer). `LiveSettings` = `aprendizado › aovivo_ajustes`. The pause's cards: `pauseCards.js` and `StageReportModel` (pure).
  Since 2026-12-31 recording, the live's state and the change to the scene without a microphone go by that control page, put in OBS once by hand, with no
  password (`ObsFiles` reads the videos' folder from OBS's own settings, never its password). `LiveDock.jsx` is the column that stays in the whole Ao vivo (OBS,
  chat, "fechar câmera e microfone", who took each objective); the objectives' clocks take the lane opponent's place in the bar (`Objectives.jsx`,
  `liveMap.objectivesAhead`); the plan and the guide buy in the planner's own shop (`ShopWindow.jsx`); a collection leaves the phone mute (`coletor.py › Quiet`).
  The next part, to be agreed with the user before any of it is made: `docs/plano-ao-vivo.md`.
  Sounds (`docs/ao-vivo-obs.md`): the OBS page makes them for the stream and `StageSound` (`stageSound.js`, pure) makes the same ones in the app at once,
  for the user's ears; a new sound of the scene goes in both. The hammer pointer is the whole app's and the site's (`SiteHammer`, Aa › Mouse): a clickable
  thing uses `var(--cursor-mao, pointer)`, never a bare `cursor: pointer`. A variation of the plan (`planVariations.js`, pure) is a loose proposal of "Meus
  planos" with `nota` and `contra`, written in the analysis and shown again when a draft answers its signs.

## Branch work and design docs

`docs/proposta-ia-arena.md` is the running plan/log for the Arena AI work on branch `arena-ia`: phases and
"Rodadas" (rounds) split into parts, each part one commit with a progress note (✅, decisions that changed, benchmark
numbers) appended to the doc. Read its latest round before continuing Arena/AI work, and keep that log updated in the
same style.
