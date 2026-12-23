-- Schema is idempotent (CREATE ... IF NOT EXISTS) and runs on every start, after SchemaManager migrations.
-- Version (PRAGMA user_version) 2: catalog transcribed from the Wild Rift shop (pt-BR).
-- Version 3: conditional effects chosen per purchase (build_step.include_conditional).
-- Version 4: exclusive item groups (item.exclusive_groups).
-- Version 5: build options assume_half_items / assume_small_items; purchase moments (build_moment).
-- Version 6: rune page and summoner spells of a build (build.rune_page, build.spells).
-- Version 7: end of the match (build.match_end).
-- Version 8: champion setup of a build: skill order and effect choices (build.champion_setup).
-- Version 9: stats priced as a share of another (stat_def.factor); item effect choices of a build (build.item_setup).
-- Version 10: no table change; re-imports the stat prices (magic / physical shields).
-- Version 11: no table change; re-imports the catalog (Maldição Sanguinária in the % magic penetration group).
-- Version 12: a purchase step can be a sale of a held item (build_step.sell).
-- Version 21: when a sale happens (build_step.sell_when) and per-range purchase assumptions (build_step.assume).
-- Version 13: orchestrated matchup scenarios (arena_scenario).
-- Version 14: learned arena policies (arena_policy).
-- Version 15: chain training of arena policies (arena_policy.chain_id, chain_round, team_plan, parent_id).
-- Version 16: combo library of the arena (arena_combo): found by the search or typed by the user.
-- Version 17: ragdolls of the lab saved by the user (arena_dummy).
-- Version 18: help levels of arena policies (arena_policy.level, guidelines) and the user's guidelines (arena_guideline).
-- Version 19: arena_policy.wins_scenario (the version wins its training scenario's own fight).
-- Version 20: arena_policy.game_patch (the game data patch a version was trained on).
-- Version 22: arena_policy.arena_rules (the fight rules a version was trained with).
-- Version 23: effectiveness tests and report settings saved by the user (effect_test).
-- Version 24: what each AI did in each fight (ai_result), read by the automatic brain.
-- Version 25 (Rodada 9): meta builds kept by the user (meta_build), discovery results and the campaigns' queue
--   (build_discovery), and the guides of decisions (build_guide).
-- Version 26 (Rodada 11): what goes to the public version: folders and guides marked public (folder.publico,
--   build_guide.publico).
-- Version 27 (Rodada 11, part 4): community guides imported from the public server for review (community_guide).

CREATE TABLE IF NOT EXISTS stat_def (
    name        TEXT PRIMARY KEY,
    seq         INTEGER NOT NULL,
    category    TEXT,
    base_type   TEXT,          -- first | second | exclude | NULL
    base_item   TEXT,
    fixed_price REAL,
    alias       TEXT,
    factor      REAL,          -- with alias: share of the alias' price (NULL = 1)
    relevant    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    name         TEXT    NOT NULL UNIQUE,
    cost         INTEGER NOT NULL,
    category     TEXT    NOT NULL,           -- shop tabs joined by ", "
    image        TEXT,
    source_patch TEXT,
    edited       INTEGER NOT NULL DEFAULT 0, -- 1 = corrected by hand, re-import will not overwrite it
    section      TEXT,                       -- aprimorado | tier_medio | basico | preparacao | evolucao
    active       INTEGER NOT NULL DEFAULT 0,
    marker       TEXT,                       -- novo | reformulado | alterado
    summary      TEXT,
    item_group   TEXT,                       -- shop tile the item belongs to (base item for evolutions)
    capture      TEXT,                       -- screenshot the data came from
    exclusive_groups TEXT                    -- groups of which only one item can be held, joined by ", "
);

CREATE TABLE IF NOT EXISTS item_passive (
    item_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    seq     INTEGER NOT NULL,
    name    TEXT,
    text    TEXT    NOT NULL,
    PRIMARY KEY (item_id, seq)
);

CREATE TABLE IF NOT EXISTS item_stat (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id   INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    seq       INTEGER NOT NULL,
    stat_type TEXT    NOT NULL,
    value     REAL,
    passive   TEXT,
    ratio     REAL,
    ref       REAL,
    ref_type  TEXT,
    ref_scope TEXT    NOT NULL DEFAULT 'TOTAL',  -- TOTAL | BONUS | BASE
    value_max   REAL,                            -- value at level 15 for "X–Y (by level)" ranges
    conditional INTEGER NOT NULL DEFAULT 0       -- 1 = only counts when the build enables conditional effects
);
CREATE INDEX IF NOT EXISTS idx_item_stat_item ON item_stat (item_id);

CREATE TABLE IF NOT EXISTS item_component (
    item_id      INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    component_id INTEGER NOT NULL REFERENCES item (id) ON DELETE CASCADE,
    quantity     INTEGER NOT NULL DEFAULT 1,
    PRIMARY KEY (item_id, component_id)
);

CREATE TABLE IF NOT EXISTS unit (
    code         TEXT PRIMARY KEY,
    name         TEXT    NOT NULL,
    living_forge INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS unit_stat (
    unit_code TEXT NOT NULL REFERENCES unit (code) ON DELETE CASCADE,
    stat      TEXT NOT NULL,
    base      REAL NOT NULL,
    growth    REAL NOT NULL,
    PRIMARY KEY (unit_code, stat)
);

CREATE TABLE IF NOT EXISTS living_forge_tier (
    min_level INTEGER PRIMARY KEY,
    pct       REAL NOT NULL
);

CREATE TABLE IF NOT EXISTS xp_level (
    level         INTEGER PRIMARY KEY,
    cumulative_xp REAL NOT NULL
);

CREATE TABLE IF NOT EXISTS folder (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    name       TEXT NOT NULL UNIQUE,
    created_at TEXT NOT NULL,
    publico    INTEGER NOT NULL DEFAULT 0      -- 1 = its builds go to the public version's export (v26)
);

CREATE TABLE IF NOT EXISTS build (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    folder_id    INTEGER NOT NULL REFERENCES folder (id),
    name         TEXT    NOT NULL,
    note         TEXT,
    unit_code    TEXT    NOT NULL REFERENCES unit (code),
    gold_per_min REAL    NOT NULL,
    xp_per_min   REAL    NOT NULL,
    include_conditional INTEGER NOT NULL DEFAULT 1, -- unused since v3 (kept for old databases)
    assume_half_items  INTEGER NOT NULL DEFAULT 0,
    assume_small_items INTEGER NOT NULL DEFAULT 0,
    rune_page    TEXT,      -- JSON: primary/secondary tree, keystone, runes, options (v6)
    spells       TEXT,      -- JSON: two summoner spell names (v6)
    match_end    REAL,      -- game minute the match ended (v7)
    champion_setup TEXT,    -- JSON: skill order, champion effect options / conditional / stack rates (v8)
    item_setup   TEXT,      -- JSON: modeled item effects on / off, options and stack rates, by "item|effect" (v9)
    created_at   TEXT    NOT NULL,
    updated_at   TEXT    NOT NULL
);

CREATE TABLE IF NOT EXISTS build_step (
    build_id INTEGER NOT NULL REFERENCES build (id) ON DELETE CASCADE,
    seq      INTEGER NOT NULL,
    item_id  INTEGER NOT NULL REFERENCES item (id),
    include_conditional INTEGER NOT NULL DEFAULT 1, -- count this purchase's conditional effects
    sell     INTEGER NOT NULL DEFAULT 0,            -- 1 = sells one held copy of the item instead of buying it (v12)
    sell_when TEXT,                                 -- sale: NULL / 'after' = right after the previous purchase, 'afford' (v21)
    assume   TEXT,                                  -- purchase assumption over this item: NULL = build's, whole/half/small (v21)
    PRIMARY KEY (build_id, seq)
);

-- Purchase moments ("back to base"): markers in the purchase sequence. seq shares the numbering of build_step, so
-- the two tables merged by seq give the sequence. The items after a moment are bought from its minute on: either
-- at_minute (exact game time) or after_minutes after the previous purchase.
CREATE TABLE IF NOT EXISTS build_moment (
    build_id      INTEGER NOT NULL REFERENCES build (id) ON DELETE CASCADE,
    seq           INTEGER NOT NULL,
    at_minute     REAL,
    after_minutes REAL,
    PRIMARY KEY (build_id, seq)
);

-- "Boneco de pano": base stats are always user-defined, per build (NULL = left blank).
CREATE TABLE IF NOT EXISTS build_ragdoll_stat (
    build_id INTEGER NOT NULL REFERENCES build (id) ON DELETE CASCADE,
    stat     TEXT    NOT NULL,
    base     REAL,
    growth   REAL,
    PRIMARY KEY (build_id, stat)
);

-- Orchestrated matchups (arena): the whole scenario (champions, positions, timeline of orders) as JSON (v13).
CREATE TABLE IF NOT EXISTS arena_scenario (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    name       TEXT NOT NULL,
    data       TEXT NOT NULL,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);

-- Learned arena policies (v14): a network trained for one champion and objective, its validation against the scripted
-- and tactical autopilots, and its weights as JSON ({layers, weights, bonus}). obs_schema / actions guard against
-- loading weights made for another observation or action layout.
CREATE TABLE IF NOT EXISTS arena_policy (
    id                 INTEGER PRIMARY KEY AUTOINCREMENT,
    champion           TEXT NOT NULL,
    objective          TEXT NOT NULL,
    version            INTEGER NOT NULL,
    fitness            REAL,
    better_vs_script   REAL,
    winrate            REAL,
    winrate_script     REAL,
    better_vs_tactical REAL,
    better_vs_previous REAL,
    accepted           INTEGER NOT NULL DEFAULT 0,
    generations        INTEGER,
    population         INTEGER,
    seed               INTEGER,
    scenario           TEXT,
    weights_json       TEXT NOT NULL,
    obs_schema         INTEGER NOT NULL,
    actions            INTEGER NOT NULL,
    created_at         TEXT NOT NULL,
    chain_id           TEXT,          -- chain training that made it (NULL = trained alone)
    chain_round        INTEGER,
    team_plan          TEXT,          -- JSON: the side's plan used in its training fights
    parent_id          INTEGER,       -- version its training started from (NULL = zero weights)
    level              TEXT,          -- help level of its training (sozinha | descobertos | dicas)
    guidelines         TEXT,          -- the guidelines it was trained with (JSON)
    wins_scenario      INTEGER,       -- 1 = its side wins the training scenario's fight with it (NULL = not measured)
    game_patch         TEXT,          -- game data patch it was trained on (campeoes_<patch>.yml); '7.3' before v20
    arena_rules        INTEGER        -- Arena.RULES it was trained with (v22; NULL = before Ornn's elemental length)
);
CREATE INDEX IF NOT EXISTS idx_arena_policy_champion ON arena_policy (champion);

CREATE TABLE IF NOT EXISTS arena_combo (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    champion    TEXT NOT NULL,
    name        TEXT NOT NULL,
    origin      TEXT NOT NULL DEFAULT 'manual',   -- descoberto | manual
    active      INTEGER NOT NULL DEFAULT 1,
    score       REAL,
    build       TEXT,                             -- build and minute it was found for (search)
    build_id    INTEGER,
    minute      REAL,
    data        TEXT NOT NULL,                    -- steps, conditions, max time, metrics, as JSON
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS arena_combo_champion ON arena_combo (champion);

CREATE TABLE IF NOT EXISTS arena_dummy (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT NOT NULL,
    data        TEXT NOT NULL,                    -- stats, behavior, build worn, effects, as JSON
    updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS effect_test (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    kind        TEXT NOT NULL DEFAULT 'cenario',  -- cenario | relatorio_basico | relatorio_completo
    name        TEXT NOT NULL,
    data        TEXT NOT NULL,                    -- the test (attackers, allies, duration, measure) or the report, as JSON
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS ai_result (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    policy_id     INTEGER,                        -- the AI played; NULL = the tactical rules (the automatic fell back to them)
    champion      TEXT NOT NULL,
    scenario_key  TEXT NOT NULL,                  -- fingerprint of the fight from this champion's side
    enemies       TEXT NOT NULL,                  -- JSON: enemy champions, sorted
    enemy_classes TEXT NOT NULL,                  -- JSON: their classes, sorted
    map           TEXT NOT NULL,
    minute        REAL NOT NULL,
    impression    TEXT NOT NULL,                  -- champions, builds and minutes, objectives, positions in bands
    won           INTEGER NOT NULL,
    clean         INTEGER NOT NULL,               -- every enemy died
    died          INTEGER NOT NULL,
    duration      REAL NOT NULL,
    health        REAL NOT NULL,                  -- share of its health at the end
    game_patch    TEXT,
    source        TEXT NOT NULL,                  -- tela | treino
    created_at    TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_ai_result_champion ON ai_result (champion);

CREATE TABLE IF NOT EXISTS arena_guideline (
    champion    TEXT PRIMARY KEY COLLATE NOCASE,
    data        TEXT NOT NULL,                    -- guidelines and event reward weights, as JSON
    updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS meta_build (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    unit_code   TEXT NOT NULL,
    name        TEXT NOT NULL,
    items       TEXT NOT NULL,                    -- JSON list of item ids (finished items)
    boots       INTEGER,
    keystone    TEXT,
    source      TEXT,                             -- where it came from ("site X, outubro/2026")
    created_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS build_discovery (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    patch       TEXT NOT NULL,
    unit_code   TEXT NOT NULL,
    champion    TEXT,
    config_key  TEXT NOT NULL,                    -- hash of the configuration: the same champion and configuration resume
    config      TEXT NOT NULL,                    -- the discovery request, as JSON
    status      TEXT NOT NULL,                    -- pendente | rodando | pausado | feito | erro | cancelado | pulado
    priority    INTEGER NOT NULL DEFAULT 0,
    campaign    TEXT,
    step        TEXT,                             -- salvas | descoberta | matchups | fim
    result      TEXT,                             -- the discovery's result (and the saved builds and matchups), as JSON
    error       TEXT,
    seconds     REAL NOT NULL DEFAULT 0,
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS build_guide (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    unit_code   TEXT NOT NULL,
    name        TEXT NOT NULL,
    tree        TEXT NOT NULL,                    -- the tree of conditions and decisions, as JSON
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL,
    publico     INTEGER NOT NULL DEFAULT 0,       -- 1 = goes to the public version's export (v26)
    pre_partida TEXT,                             -- v47: the pre-match block (runes and spells per condition), JSON
    saidas      TEXT,                             -- v51 (Rodada 34): the guide's exits, JSON (null = none: derived from its paths)
    notas       TEXT                              -- v51: the guide's own stars and origin, JSON ({usuario, ia, origem})
);

-- Rodada 34, part 2: groups of champions with a written reason, shared by the guides (the condition `grupo`).
CREATE TABLE IF NOT EXISTS guia_grupo (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    chave       TEXT NOT NULL UNIQUE,             -- what a condition points to
    nome        TEXT NOT NULL,
    campeoes    TEXT NOT NULL,                    -- JSON list of champion names
    motivo      TEXT,                             -- why they are together (the user's words, or the measure behind it)
    origem      TEXT NOT NULL DEFAULT 'usuario',  -- usuario | ia
    medida      TEXT,                             -- JSON: what the AI measured (label, fights), null for the user's
    atualizado_em TEXT NOT NULL
);

-- Builds the public version's visitors shared and the server elected (Rodada 11, part 4), imported here for the
-- administrator's review; only the approved ones go to the next export. One row per build (its fingerprint).
CREATE TABLE IF NOT EXISTS community_guide (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    fingerprint  TEXT NOT NULL UNIQUE,
    unit_code    TEXT NOT NULL,
    patch        TEXT,
    build        TEXT NOT NULL,                   -- the build only (champion, purchases, runes, spells, pace), as JSON
    votes        INTEGER NOT NULL DEFAULT 0,      -- visitors who sent this build or one alike (its group)
    score        REAL,                            -- basic effectiveness index at its last purchase
    grade        TEXT,
    minute       REAL,
    status       TEXT NOT NULL DEFAULT 'candidata', -- candidata | aprovada | recusada
    imported_at  TEXT NOT NULL,
    reviewed_at  TEXT
);

-- The whole match's trained macros (proposta-macro-treinada.md, Parte 4): one row per training, apart from the
-- arena's AIs (arena_policy), so they never show up among the fight AIs nor in the automatic brain.
CREATE TABLE IF NOT EXISTS macro_policy (
    id                    INTEGER PRIMARY KEY AUTOINCREMENT,
    version               INTEGER NOT NULL,          -- 1, 2, ... in the order they were trained
    parent_id             INTEGER,                   -- the version its training started from (NULL = zero weights, the script)
    accepted              INTEGER NOT NULL DEFAULT 0, -- validation winrate against the script at or above treino_macro.aceite
    winrate               REAL,                      -- against the script on the validation seeds, both sides
    games                 INTEGER,
    fitness               REAL,
    gold_per_min          REAL,
    opponent_gold_per_min REAL,
    deviations            REAL,                      -- actions per match where it left the script
    generations           INTEGER,
    population            INTEGER,
    episodes              INTEGER,
    seed                  INTEGER,
    drafts                TEXT,                      -- JSON: the build ids of each training draft (one side, mirrored)
    weights_json          TEXT NOT NULL,
    obs_schema            INTEGER NOT NULL,
    actions               INTEGER NOT NULL,
    game_patch            TEXT,
    rules                 INTEGER,                   -- MacroTraining.RULES when it was trained
    created_at            TEXT NOT NULL
);

-- Rodada 16: the interaction atlas's runs (a closed fight between two champions, conditions alone, in pairs and triples)
CREATE TABLE IF NOT EXISTS atlas_run (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT NOT NULL,
    config      TEXT NOT NULL,                  -- JSON: AtlasModel.Config (the fixed context: champions, mode, minutes)
    status      TEXT NOT NULL,                  -- pendente | rodando | feito | erro | cancelado
    stage       TEXT,
    done        INTEGER NOT NULL DEFAULT 0,
    total       INTEGER NOT NULL DEFAULT 0,
    error       TEXT,
    result      TEXT,                           -- JSON: AtlasModel.Result (the races of every set measured)
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

-- Rodada 20: a partida acompanhada na sub aba Simulações › Draft e partida (uma partida, ou uma série no Fearless).
-- Tudo o que o usuário informou fica no JSON (LiveGameModel.Game): modo, série, times, os 10 campeões com rota,
-- feitiços, runas, nível, itens e componentes no tempo, ouro e KDA, o relógio e os eventos. Tudo é opcional.
CREATE TABLE IF NOT EXISTS live_game (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT NOT NULL,
    data        TEXT NOT NULL,
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

-- Rodada 20, Parte 2: os apelidos do leitor de voz editados no Admin, por cima do seed apelidos_7_3f.yml
-- (target vazio = o apelido do seed foi removido).
CREATE TABLE IF NOT EXISTS draft_apelido (
    alias   TEXT PRIMARY KEY,
    target  TEXT NOT NULL,
    kind    TEXT
);

-- Rodada 20, Parte 3: as tabelas pré-calculadas do draft (o matchup 1x1 de rota e a dupla do Dragão 2x2, por minuto),
-- calculadas por um botão do Admin. race = a corrida das barras do campeão a contra o b (0..100, 50 = empate).
CREATE TABLE IF NOT EXISTS draft_tabelas (
    lane        TEXT NOT NULL,
    a           TEXT NOT NULL,
    b           TEXT NOT NULL,
    minute      REAL NOT NULL,
    race        REAL NOT NULL,
    created_at  TEXT NOT NULL,
    PRIMARY KEY (lane, a, b, minute)
);

-- Version 33 (Rodada 21): each AI's matrix on the fixed validation bank (ia_validacao_<patch>.yml): success per
-- opponent class x fight type, its own and the tactical rules' in the same fights; the automatic brain reads it to
-- pick a champion's AI over its class's, and the mass training campaign to accept a new version.
CREATE TABLE IF NOT EXISTS ai_validation (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    policy_id     INTEGER,                        -- the AI measured; NULL = the tactical rules alone
    owner         TEXT NOT NULL,                  -- its champion, or class:<Classe>
    champion      TEXT NOT NULL,                  -- who played it: a champion, or * for a class AI's rotation
    bank          TEXT NOT NULL,                  -- fingerprint of the bank (seed + resolved champions)
    mean          REAL NOT NULL,                  -- success over every fight, 0..100
    tactical_mean REAL NOT NULL,                  -- the tactical rules' in the same fights
    matrix        TEXT NOT NULL,                  -- JSON: the cells and, when measured, the training scenario's numbers
    sheet_hash    TEXT,                           -- hash of the champion's kit sheet when measured (NULL for '*')
    game_patch    TEXT,
    seconds       REAL,
    created_at    TEXT NOT NULL,
    impressao     TEXT                            -- v40: the AI's imprint (JSON, arena/league/Imprint) on its own matrix
);
CREATE INDEX IF NOT EXISTS idx_ai_validation_policy ON ai_validation (policy_id);
CREATE INDEX IF NOT EXISTS idx_ai_validation_champion ON ai_validation (champion);

-- Version 33 (Rodada 21, part 4): the queue of the campaign "Treinar IAs de todos os campeões" (Admin › Campanhas):
-- the class AIs first, then the champions; one row per owner trained, its result as JSON.
CREATE TABLE IF NOT EXISTS ai_training_queue (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    patch       TEXT NOT NULL,
    owner       TEXT NOT NULL,                    -- a champion, or class:<Classe>
    kind        TEXT NOT NULL,                    -- classe | campeao
    position    INTEGER NOT NULL,                 -- the campaign's order
    budget      TEXT NOT NULL,                    -- rapido | completo (treino_liga_<patch>.yml)
    status      TEXT NOT NULL,                    -- pendente | rodando | aceita | recusada | erro | pausado | cancelado
    campaign    TEXT,
    reason      TEXT,                             -- why it was queued: sem IA, ficha mudou, patch mudou, pedido
    result      TEXT,                             -- JSON: version, matrices' means, acceptance, seconds, threads
    policy_id   INTEGER,
    sheet_hash  TEXT,
    seconds     REAL,
    error       TEXT,
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_ai_training_queue_status ON ai_training_queue (status);

-- Version 34 (Rodada 21.b): the single data set (a row per champion per simulated fight, a row per whole simulated
-- match; lists and measures as JSON, see tools/aprender/dicionario.md) and what the system learned from it.
CREATE TABLE IF NOT EXISTS amostra_luta (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at  TEXT NOT NULL,
    patch       TEXT,
    kind        TEXT,                             -- who made the fight: arena | liga | efetividade | atlas | partida ...
    champion    TEXT NOT NULL,
    team        INTEGER,
    lane        TEXT,
    style       TEXT,
    level       INTEGER,
    minute      REAL,
    items       TEXT,
    runes       TEXT,
    spells      TEXT,
    gold        REAL,
    xp          REAL,
    allies      TEXT,
    enemies     TEXT,
    measures    TEXT,
    clean_win   INTEGER,
    survived    INTEGER,
    advantage   REAL
);
CREATE INDEX IF NOT EXISTS idx_amostra_luta_champion ON amostra_luta (champion);
CREATE TABLE IF NOT EXISTS amostra_partida (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    created_at  TEXT NOT NULL,
    patch       TEXT,
    blue        TEXT,
    red         TEXT,
    roles       TEXT,
    builds      TEXT,
    styles      TEXT,
    winner      INTEGER,
    minutes     REAL,
    gold10      REAL,
    gold15      REAL,
    gold20      REAL,
    estados     TEXT                              -- Rodada 27: JSON, the match every 5 minutes (arena.rift.MatchState)
);
CREATE TABLE IF NOT EXISTS aprendizado (
    chave       TEXT PRIMARY KEY,                 -- calibracao | pesos | estilos | substituto
    valor       TEXT NOT NULL,                    -- JSON
    atualizado  TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS aprendizado_historico (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    data        TEXT NOT NULL,
    chave       TEXT NOT NULL,
    valor       TEXT NOT NULL                     -- JSON: the correlation by lane, the validation errors...
);

-- Version 35 (Rodada 22): the real cases' fights (a build x a case), kept by patch. The key holds the build (items,
-- runes, spells, pace), the case, the purpose's victory weights and the items set aside; the cache's rules version goes
-- up when the fights change (RealCaseService.CACHE_RULES).
CREATE TABLE IF NOT EXISTS caso_real_luta (
    patch       TEXT NOT NULL,
    chave       TEXT NOT NULL,
    score       REAL NOT NULL,
    parts       TEXT,
    measures    TEXT,
    advantage   REAL,
    survived    INTEGER,
    created_at  TEXT NOT NULL,
    PRIMARY KEY (patch, chave)
);

-- Version 36 (Rodada 23): the matches imported from the end-of-match screens (collected by tools/coletor or sent as
-- screenshots), read by tools/leitor and confirmed by the user (the champions, the result). The numbers of each player
-- (the Dados views) are a JSON; the charts are in the match's. Never exported (other players' data).
CREATE TABLE IF NOT EXISTS partida_importada (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    pasta       TEXT NOT NULL UNIQUE,
    origem      TEXT,                             -- coletor | prints
    coletado_em TEXT,
    data_hora   TEXT,                             -- the match's date and time (history row): one record per match
    tipo        TEXT,                             -- Ranqueadas | Ranqueadas Lendárias | ... (the row's label)
    lido_em     TEXT,
    resultado   TEXT,                             -- vitoria | derrota
    meu_lado    TEXT,                             -- a (allies) | i
    meu_indice  INTEGER,
    graficos    TEXT,                             -- JSON
    nota        TEXT,
    created_at  TEXT NOT NULL,
    estado      TEXT,                             -- Rodada 24: confirmada | a_conferir (all ten suggested) | a_confirmar
    sugestoes   TEXT,                             -- JSON: the reader's suggestion per player (tools/leitor/partida.py)
    patch       TEXT,                             -- by the date (calendario_patches.yml) or the user's
    patch_manual INTEGER,                         -- 1 = the user set the patch
    live_game_id INTEGER,                         -- the followed match (live_game) it is the same as
    conta       TEXT,                             -- the account it was collected from (null = the user's main one)
    colega      INTEGER                           -- 1 = a colleague's account (with their permission), never "the user"
);
CREATE INDEX IF NOT EXISTS partida_importada_data_hora ON partida_importada (data_hora);
CREATE TABLE IF NOT EXISTS partida_importada_jogador (
    partida_id  INTEGER NOT NULL,
    lado        TEXT NOT NULL,                    -- a | i
    n           INTEGER NOT NULL,                 -- 1..5, the order of the screens
    campeao     TEXT,
    medidas     TEXT,                             -- JSON: view -> column title -> {valor, pct}
    confirmado  INTEGER,                          -- v39: 1 = the user confirmed the champion
    PRIMARY KEY (partida_id, lado, n)
);

-- Version 38 (Rodada 24): the user's form of a real match (lane opponent, lane phase, team fight impact, key moments,
-- hidden or swapped builds), a JSON (ImportedMatchService.ANNOTATION). The user's own reading; never exported.
CREATE TABLE IF NOT EXISTS partida_anotacao (
    partida_id  INTEGER PRIMARY KEY,
    dados       TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

-- Rodada 24, Parte 2: each training of "what weighs on the win" (tools/analise/vitoria.py), to follow the accuracy as
-- the base of real matches grows. Never exported.
CREATE TABLE IF NOT EXISTS vitoria_modelo (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,
    criado_em        TEXT NOT NULL,
    filtro           TEXT NOT NULL,               -- tipo=...;patch=...
    partidas         INTEGER,
    vitorias         INTEGER,
    acerto_base      REAL,                        -- always the most common result
    acerto_logistica REAL,                        -- leaving one match out
    acerto_arvores   REAL,
    resultado        TEXT NOT NULL                -- JSON: the whole report
);

-- Rodada 24, part 3: the simulation against the real matches (RealCalibrationService), one row per calibration.
CREATE TABLE IF NOT EXISTS calibracao_real (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    criado_em TEXT NOT NULL,
    partidas  INTEGER,
    resultado TEXT NOT NULL                       -- JSON: the comparison and every match's fight
);

-- Version 42 (Rodada 29, part 2): the path of a real match's player as the user gave it (the order of the items, the
-- minutes, the components on the way, the ability order), a JSON (UserPathService). It must end in the build read (or
-- corrected): the server refuses one that does not. The user's own; never exported.
CREATE TABLE IF NOT EXISTS partida_detalhe_usuario (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    partida_id  INTEGER NOT NULL,
    jogador     TEXT NOT NULL,                    -- a1..i5
    caminho     TEXT NOT NULL,                    -- JSON: {itens: [{nome, minuto, componentes}], runas, feiticos, habilidades}
    autor       TEXT NOT NULL,                    -- usuario
    criado_em   TEXT NOT NULL,
    atualizado_em TEXT,
    patch       TEXT,
    UNIQUE (partida_id, jogador)
);

-- Rodada 29, part 4: the "e se" simulations of a real match (WhatIfService): the request (mode, seeds, variants per
-- player), the runs per scenario and seed as they finish (so a stopped job resumes), the result, and its name when the
-- user keeps it as a named simulation. The user's own; never exported.
CREATE TABLE IF NOT EXISTS partida_simulacao (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    partida_id  INTEGER NOT NULL,
    nome        TEXT,                             -- null = not kept by name
    pedido      TEXT NOT NULL,                    -- JSON: {modo, sementes, minutos, jogador, variantes: {a1: {...}}}
    estado      TEXT NOT NULL,                    -- rodando | pronta | cancelada | erro
    feitas      INTEGER NOT NULL DEFAULT 0,
    total       INTEGER NOT NULL DEFAULT 0,
    parcial     TEXT,                             -- JSON: scenario -> seed -> measures
    resultado   TEXT,                             -- JSON
    erro        TEXT,
    criado_em   TEXT NOT NULL,
    atualizado_em TEXT
);

-- Rodada 29, part 5: the proposals of build changes for one player of a real match (ProposalService): the request with
-- its candidates, the runs per candidate and seed as they finish, the ranked result. The user's own; never exported.
CREATE TABLE IF NOT EXISTS partida_proposta (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    partida_id  INTEGER NOT NULL,
    jogador     TEXT NOT NULL,
    pedido      TEXT NOT NULL,                    -- JSON: {jogador, modo, sementes, minutos, maximo, candidatas: [...]}
    estado      TEXT NOT NULL,                    -- rodando | pronta | cancelada | erro
    feitas      INTEGER NOT NULL DEFAULT 0,
    total       INTEGER NOT NULL DEFAULT 0,
    parcial     TEXT,                             -- JSON: candidate -> seed -> measures
    resultado   TEXT,                             -- JSON
    erro        TEXT,
    criado_em   TEXT NOT NULL,
    atualizado_em TEXT
);

-- Rodada 29, part 6: a saved build or a guide applied to the user's real matches (ApplicationService): the target, the
-- request (matches, mode, seeds), the runs per match / scenario / seed as they finish, the summary. Each match's reading
-- (the guide's branch, the Δ) in aplicacao_partida_jogo, which the match's screen shows. Never exported.
CREATE TABLE IF NOT EXISTS aplicacao_partida (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    alvo_tipo   TEXT NOT NULL,                    -- build | guia
    alvo_id     INTEGER NOT NULL,
    alvo_nome   TEXT,
    campeao     TEXT,
    pedido      TEXT NOT NULL,                    -- JSON: {build | guia, partidas, modo, sementes, minutos}
    estado      TEXT NOT NULL,                    -- rodando | pronta | cancelada | erro
    feitas      INTEGER NOT NULL DEFAULT 0,
    total       INTEGER NOT NULL DEFAULT 0,
    parcial     TEXT,                             -- JSON: match -> scenario -> seed -> measures
    resultado   TEXT,                             -- JSON: the summary and each match
    erro        TEXT,
    criado_em   TEXT NOT NULL,
    atualizado_em TEXT
);

CREATE TABLE IF NOT EXISTS aplicacao_partida_jogo (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    aplicacao_id INTEGER NOT NULL,
    partida_id   INTEGER NOT NULL,
    jogador      TEXT,
    resultado    TEXT NOT NULL,                   -- JSON: the target, its reading in this match, the Δ
    criado_em    TEXT NOT NULL
);

-- Impacto do patch (Admin › Patches › Impacto, PatchImpactService): one row per run, with its prediction and the meta of
-- that day (to check against the next meta). Never exported.
CREATE TABLE IF NOT EXISTS impacto_patch (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    de        TEXT NOT NULL,
    para      TEXT NOT NULL,
    orcamento TEXT NOT NULL,                      -- rapido | completo
    criado_em TEXT NOT NULL,
    segundos  REAL,
    resultado TEXT NOT NULL                       -- JSON: ranking, items, runes, campaigns to redo, prediction, times
);

-- Rodada 28: a game style made by hand (champion, lane, purpose, posture, keystone, plan) next to the candidates the
-- app derives (StyleService). Never exported: it is the user's.
CREATE TABLE IF NOT EXISTS estilo_jogo (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    campeao    TEXT NOT NULL,
    dados      TEXT NOT NULL,                     -- JSON: {rota, proposito, postura, essencial, secundaria, plano, nome}
    criado_em  TEXT NOT NULL
);

-- Rodada 28, part 2: one fight of a threat profile (a style of a champion, a phase, an opponent, a seed) and what it
-- measured (damage type, delivery, sustain, engage and escape). The profile is read from these rows; a batch that stops
-- resumes from the ones already here. Game data: the export keeps them.
CREATE TABLE IF NOT EXISTS perfil_luta (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    patch      TEXT NOT NULL,
    chave      TEXT NOT NULL,                     -- sha of what decides the fight
    campeao    TEXT NOT NULL,
    estilo     TEXT NOT NULL,
    fase       TEXT NOT NULL,
    tipo       TEXT NOT NULL,                     -- rota | dupla | equipe
    oponente   TEXT,
    semente    INTEGER NOT NULL,
    medidas    TEXT NOT NULL,                     -- JSON
    criado_em  TEXT NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS perfil_luta_chave ON perfil_luta (patch, chave);
CREATE INDEX IF NOT EXISTS perfil_luta_campeao ON perfil_luta (patch, campeao, estilo);

-- Rodada 28, part 4: one fight of a controlled experiment: the same lane duel, state and seed, with and without one
-- response (resposta = 'base' for the reference). Game data: the export keeps them.
CREATE TABLE IF NOT EXISTS resposta_luta (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    patch      TEXT NOT NULL,
    chave      TEXT NOT NULL,
    campeao    TEXT NOT NULL,
    estilo     TEXT NOT NULL,
    oponente   TEXT NOT NULL,
    resposta   TEXT NOT NULL,
    semente    INTEGER NOT NULL,
    medidas    TEXT NOT NULL,                     -- JSON
    criado_em  TEXT NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS resposta_luta_chave ON resposta_luta (patch, chave);

-- Rodada 29, after (Partidas › Relatórios, the items' impact by simulation, RealItemSimService): one real match fought
-- with its real builds and once without each item of each player; per item the paired difference of the player's damage
-- dealt and taken and of its side's advantage. regras says how it was fought (another value is fought again). The
-- user's own; never exported.
CREATE TABLE IF NOT EXISTS partida_item_simulado (
    partida_id  INTEGER PRIMARY KEY,
    regras      TEXT NOT NULL,
    resultado   TEXT NOT NULL,                    -- JSON: {itens: [{jogador, item, dano, sofrido, vantagem}], segundos} or {fora}
    criado_em   TEXT NOT NULL
);

-- v50 (Rodada 29, after: the elo): the user's elo per account, from the profile's season screen the collector captures
-- at the start of each collection (tools/coletor/elo.py): one row per account, capture and queue (ranqueada /
-- lendaria). elo is the tier's name ("elo-N" until the user names a label seen for the first time); pontos are the
-- marks (ranked) or the points (legendary). The user's own; never exported.
CREATE TABLE IF NOT EXISTS elo_conta (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    conta        TEXT NOT NULL,
    coletado_em  TEXT NOT NULL,
    fila         TEXT NOT NULL,
    temporada    TEXT,
    elo          TEXT,
    divisao      INTEGER,
    pontos       INTEGER,
    partidas     INTEGER,
    vitorias_pct INTEGER,
    arquivo      TEXT,
    UNIQUE (conta, coletado_em, fila)
);
