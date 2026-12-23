package com.ornnplanner.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.util.List;

/**
 * Applies migrations, then the idempotent schema.sql, before anything reads the database.
 * The schema version lives in SQLite's {@code PRAGMA user_version}.
 */
@Component
public class SchemaManager {

    private static final Logger log = LoggerFactory.getLogger(SchemaManager.class);
    static final int VERSION = 51;

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    private final com.ornnplanner.publico.PublicMode publicMode;
    /** Set when a migration added catalog data that only a re-import can fill. */
    private boolean catalogReimportNeeded;

    /** The local app's (tests that migrate a copy of a database). */
    public SchemaManager(JdbcTemplate jdbc, DataSource dataSource) {
        this(jdbc, dataSource, new com.ornnplanner.publico.PublicMode(false));
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SchemaManager(JdbcTemplate jdbc, DataSource dataSource, com.ornnplanner.publico.PublicMode publicMode) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.publicMode = publicMode;
    }

    @PostConstruct
    public void migrate() {
        Integer current = jdbc.queryForObject("PRAGMA user_version", Integer.class);
        int version = current == null ? 0 : current;
        if (publicMode.on()) {
            // the public version opens an exported database read-only: it is never migrated, only checked
            if (version != VERSION) {
                throw new IllegalStateException("The public database has schema v" + version + ", this app reads v" + VERSION
                        + ": export it again (./mvnw -Pexport).");
            }
            return;
        }
        if (version < 2 && tableExists("item")) {
            // v2 replaces the changchiyou catalog (English names) with the one transcribed from the shop (pt-BR).
            // Item ids change, so purchase sequences pointing at old items cannot be kept.
            Integer steps = jdbc.queryForObject("SELECT COUNT(*) FROM build_step", Integer.class);
            log.warn("Migrating to schema v2: replacing the item catalog; {} purchase step(s) of saved builds are removed", steps);
            jdbc.execute("PRAGMA foreign_keys = OFF");
            jdbc.execute("DELETE FROM build_step");
            for (String t : List.of("item_component", "item_stat", "item_passive", "item", "stat_def")) {
                jdbc.execute("DROP TABLE IF EXISTS " + t);
            }
            jdbc.execute("PRAGMA foreign_keys = ON");
            if (tableExists("build") && !columnExists("build", "include_conditional")) {
                jdbc.execute("ALTER TABLE build ADD COLUMN include_conditional INTEGER NOT NULL DEFAULT 1");
            }
        }
        if (version < 3 && tableExists("build_step") && !columnExists("build_step", "include_conditional")) {
            // v3: conditional effects are chosen per purchase; existing steps inherit their build's old choice.
            jdbc.execute("ALTER TABLE build_step ADD COLUMN include_conditional INTEGER NOT NULL DEFAULT 1");
            if (columnExists("build", "include_conditional")) {
                jdbc.execute("UPDATE build_step SET include_conditional = "
                        + "(SELECT b.include_conditional FROM build b WHERE b.id = build_step.build_id)");
            }
        }
        if (version < 4 && tableExists("item") && !columnExists("item", "exclusive_groups")) {
            // v4: exclusive groups come from the catalog file; ReferenceSeeder re-imports it (edited items are kept).
            jdbc.execute("ALTER TABLE item ADD COLUMN exclusive_groups TEXT");
            catalogReimportNeeded = true;
        }
        if (version < 5 && tableExists("build") && !columnExists("build", "assume_half_items")) {
            // v5: per-build options to assume the purchase of missing half / smaller items.
            jdbc.execute("ALTER TABLE build ADD COLUMN assume_half_items INTEGER NOT NULL DEFAULT 0");
            jdbc.execute("ALTER TABLE build ADD COLUMN assume_small_items INTEGER NOT NULL DEFAULT 0");
        }
        if (version < 6 && tableExists("build") && !columnExists("build", "rune_page")) {
            // v6: rune page and summoner spells, stored as JSON.
            jdbc.execute("ALTER TABLE build ADD COLUMN rune_page TEXT");
            jdbc.execute("ALTER TABLE build ADD COLUMN spells TEXT");
        }
        if (version < 7 && tableExists("build") && !columnExists("build", "match_end")) {
            jdbc.execute("ALTER TABLE build ADD COLUMN match_end REAL"); // v7: end of the match
        }
        if (version < 8 && tableExists("build") && !columnExists("build", "champion_setup")) {
            // v8: skill order and champion effect choices (options, conditional, stack rates), as JSON.
            jdbc.execute("ALTER TABLE build ADD COLUMN champion_setup TEXT");
        }
        if (version < 9 && tableExists("stat_def") && !columnExists("stat_def", "factor")) {
            // v9: stats priced as a share of another one (Ultimate Haste, shields and heals as temporary health...),
            // and the item effect choices of a build (on / off, options, stack rates), as JSON.
            jdbc.execute("ALTER TABLE stat_def ADD COLUMN factor REAL");
            catalogReimportNeeded = true;
        }
        if (version < 9 && tableExists("build") && !columnExists("build", "item_setup")) {
            jdbc.execute("ALTER TABLE build ADD COLUMN item_setup TEXT");
        }
        if (version < 11 && tableExists("item")) {
            catalogReimportNeeded = true;   // v11: Maldição Sanguinária joins the % magic penetration group
        }
        if (version < 10 && tableExists("stat_def")) {
            catalogReimportNeeded = true;   // v10: shields only against magic / physical damage (new stat prices)
        }
        if (version < 12 && tableExists("build_step") && !columnExists("build_step", "sell")) {
            jdbc.execute("ALTER TABLE build_step ADD COLUMN sell INTEGER NOT NULL DEFAULT 0");   // v12: sales
        }
        if (version < 15 && tableExists("arena_policy") && !columnExists("arena_policy", "chain_id")) {
            // v15: chain training (which chain and round made a policy, the team plan, the version it started from).
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN chain_id TEXT");
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN chain_round INTEGER");
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN team_plan TEXT");
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN parent_id INTEGER");
        }
        if (version < 18 && tableExists("arena_policy") && !columnExists("arena_policy", "level")) {
            // v18: the help level a policy was trained at and the guidelines it saw
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN level TEXT");
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN guidelines TEXT");
        }
        if (version < 19 && tableExists("arena_policy") && !columnExists("arena_policy", "wins_scenario")) {
            // v19: whether a version wins its training scenario's own fight (a fact next to its acceptance)
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN wins_scenario INTEGER");
        }
        if (version < 20 && tableExists("arena_policy") && !columnExists("arena_policy", "game_patch")) {
            // v20: the game data patch a version was trained on; every version before it was trained on 7.3
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN game_patch TEXT");
            jdbc.execute("UPDATE arena_policy SET game_patch = '7.3'");
        }
        if (version < 21 && tableExists("build_step") && !columnExists("build_step", "sell_when")) {
            // v21: when a sale happens (null = right after the previous purchase, as before) and the purchase
            // assumption of a range of the sequence (null = the build's)
            jdbc.execute("ALTER TABLE build_step ADD COLUMN sell_when TEXT");
            jdbc.execute("ALTER TABLE build_step ADD COLUMN assume TEXT");
        }
        if (version < 22 && tableExists("arena_policy") && !columnExists("arena_policy", "arena_rules")) {
            // v22: the arena rules a version was trained with (null = before Ornn's elemental got its real length)
            jdbc.execute("ALTER TABLE arena_policy ADD COLUMN arena_rules INTEGER");
        }
        if (version < 23 && !tableExists("effect_test")) {
            // v23: the user's effectiveness tests and report settings (schema.sql creates it on a new database)
            jdbc.execute("CREATE TABLE IF NOT EXISTS effect_test (id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "kind TEXT NOT NULL DEFAULT 'cenario', name TEXT NOT NULL, data TEXT NOT NULL, "
                    + "created_at TEXT NOT NULL, updated_at TEXT NOT NULL)");
        }
        if (version < 25 && !tableExists("build_guide")) {
            // v25 (Rodada 9): the guides; meta_build and build_discovery come with them from schema.sql below
            jdbc.execute("CREATE TABLE IF NOT EXISTS build_guide (id INTEGER PRIMARY KEY AUTOINCREMENT, unit_code TEXT NOT NULL, "
                    + "name TEXT NOT NULL, tree TEXT NOT NULL, created_at TEXT NOT NULL, updated_at TEXT NOT NULL)");
        }
        if (version < 26 && tableExists("folder") && !columnExists("folder", "publico")) {
            // v26 (Rodada 11): the folders and guides marked for the public version's export (nothing goes unmarked)
            jdbc.execute("ALTER TABLE folder ADD COLUMN publico INTEGER NOT NULL DEFAULT 0");
        }
        if (version < 26 && tableExists("build_guide") && !columnExists("build_guide", "publico")) {
            jdbc.execute("ALTER TABLE build_guide ADD COLUMN publico INTEGER NOT NULL DEFAULT 0");
        }
        if (version < 30 && tableExists("stat_def")) {
            catalogReimportNeeded = true;   // v30 (Rodada 17): cooldown reduction in % (new stat prices)
        }
        if (version < 31 && tableExists("stat_def")) {
            catalogReimportNeeded = true;   // v31 (Rodada 17, part 2): damage reduction in % (new stat prices)
        }
        // v27 (Rodada 11, part 4): community_guide is a new table, created by schema.sql
        // v28 (proposta-macro-treinada.md, Parte 4): macro_policy is a new table, created by schema.sql
        // v29 (Rodada 16): atlas_run is a new table, created by schema.sql
        // v32 (Rodada 20): live_game, draft_apelido and draft_tabelas are new tables, created by schema.sql
        // v33 (Rodada 21): ai_validation (the AIs' generalization matrices) and ai_training_queue (the mass training
        // campaign's queue) are new tables, created by schema.sql
        // v34 (Rodada 21.b): amostra_luta, amostra_partida (the single data set), aprendizado and aprendizado_historico
        // (what the system learned, and its calibration over time) are new tables, created by schema.sql
        // v35 (Rodada 22): caso_real_luta (the real cases' fights, kept by patch: changing a guide's branch redoes only
        // the cases that branch is chosen in) is a new table, created by schema.sql
        // v36 (Rodada 23): partida_importada and partida_importada_jogador (the end-of-match screens read and confirmed)
        // are new tables, created by schema.sql
        if (version < 37 && tableExists("partida_importada") && !columnExists("partida_importada", "data_hora")) {
            // v37 (Rodada 23): the match's date and time (its identity, read from the history row) and its type
            // (Ranqueadas, Ranqueadas Lendárias...: each queue has its own levels)
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN data_hora TEXT");
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN tipo TEXT");
        }
        if (version < 38 && tableExists("partida_importada") && !columnExists("partida_importada", "estado")) {
            // v38 (Rodada 24): the batch import (state, the reader's suggestions), the patch by the calendar (or the
            // user's), the followed match it is the same as; the user's form is the new table partida_anotacao
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN estado TEXT");
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN sugestoes TEXT");
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN patch TEXT");
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN patch_manual INTEGER");
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN live_game_id INTEGER");
            jdbc.execute("UPDATE partida_importada SET estado = 'confirmada'");
        }
        // v16 / v17 / v18 / v24 / v25: arena_combo, arena_dummy, arena_guideline, ai_result, meta_build and build_discovery are new tables, created by schema.sql
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(dataSource);
        if (version < 39 && tableExists("partida_importada_jogador") && !columnExists("partida_importada_jogador", "confirmado")) {
            // v39 (Rodada 24, review screen): the champion confirmed per player (the confirmation of a portrait group
            // reaches every match it is in); the players of the matches confirmed before are confirmed
            jdbc.execute("ALTER TABLE partida_importada_jogador ADD COLUMN confirmado INTEGER");
            jdbc.execute("UPDATE partida_importada_jogador SET confirmado = 1 WHERE campeao IS NOT NULL AND partida_id IN "
                    + "(SELECT id FROM partida_importada WHERE estado IS NULL OR estado = 'confirmada')");
        }
        if (version < 40 && tableExists("ai_validation") && !columnExists("ai_validation", "impressao")) {
            // v40 ("Depois: só o que mudou", docs/rodada-21.md): the imprint of an AI, saved on its own matrix; a new
            // patch only sends to training the AIs whose imprint changed
            jdbc.execute("ALTER TABLE ai_validation ADD COLUMN impressao TEXT");
        }
        if (version < 41 && tableExists("item")) {
            catalogReimportNeeded = true;   // v41: the two items with Imolar join one exclusive group (the game's rule)
        }
        // v42 (Rodada 29, part 2): partida_detalhe_usuario (the user's path of a real match's player) is a new table,
        // created by schema.sql
        // v43 (Rodada 29, part 4): partida_simulacao (the "e se" simulations of a real match: request, per-seed runs,
        // result, state to resume) is a new table, created by schema.sql: nothing to migrate.
        // v44 (Rodada 29, part 5): partida_proposta (the proposals of build changes for a real match's player) is a new
        // table, created by schema.sql.
        // v45 (Rodada 29, part 6): aplicacao_partida and aplicacao_partida_jogo (a build or guide applied to the user's
        // real matches, and each match's reading) are new tables, created by schema.sql.
        // v46 (Rodada 28): estilo_jogo (the user's hand-made game styles), perfil_luta (the fights behind the threat
        // profiles) and resposta_luta (the controlled experiments of the responses) are new tables, created by schema.sql.
        if (version < 47 && tableExists("build_guide") && !columnExists("build_guide", "pre_partida")) {
            // v47 (Rodada 28, part 6): a guide's optional pre-match block (runes and spells per condition), as JSON; the
            // guides saved before have none and read as before
            jdbc.execute("ALTER TABLE build_guide ADD COLUMN pre_partida TEXT");
        }
        if (version < 48 && tableExists("amostra_partida") && !columnExists("amostra_partida", "estados")) {
            // v48 (Rodada 27, part 1): a simulated match's states every 5 minutes (the win probability's data set)
            jdbc.execute("ALTER TABLE amostra_partida ADD COLUMN estados TEXT");
        }
        // v49 (Rodada 29, after: the items' impact by simulation): partida_item_simulado (each real match fought without
        // each item of each player) is a new table, created by schema.sql; partida_importada.conta is the user's account
        // the match was collected from (null = the main one).
        // (by the column alone, not the version: a database opened by a build of v49 without it still gets it)
        if (tableExists("partida_importada") && !columnExists("partida_importada", "conta")) {
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN conta TEXT");
        }
        // (22/12/2026) a colleague's match, collected with their permission: `conta` is their name in the collector's
        // configuration; also by the column alone
        if (tableExists("partida_importada") && !columnExists("partida_importada", "colega")) {
            jdbc.execute("ALTER TABLE partida_importada ADD COLUMN colega INTEGER");
        }
        // v50 (Rodada 29, after: the elo): elo_conta (the user's elo per account and capture) is a new table, created
        // by schema.sql.
        if (tableExists("build_guide") && !columnExists("build_guide", "saidas")) {
            // v51 (Rodada 34): a guide's exits and its own stars; the guides saved before have none (their paths are read
            // as exits). guia_grupo (groups of champions with a reason) is a new table, created by schema.sql.
            jdbc.execute("ALTER TABLE build_guide ADD COLUMN saidas TEXT");
        }
        if (tableExists("build_guide") && !columnExists("build_guide", "notas")) {
            jdbc.execute("ALTER TABLE build_guide ADD COLUMN notas TEXT");
        }
        if (version < VERSION) {
            jdbc.execute("PRAGMA user_version = " + VERSION);
        }
    }

    public boolean isCatalogReimportNeeded() {
        return catalogReimportNeeded;
    }

    private boolean tableExists(String table) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?",
                Integer.class, table);
        return n != null && n > 0;
    }

    private boolean columnExists(String table, String column) {
        return jdbc.queryForList("PRAGMA table_info(" + table + ")").stream()
                .anyMatch(r -> column.equalsIgnoreCase(String.valueOf(r.get("name"))));
    }
}
