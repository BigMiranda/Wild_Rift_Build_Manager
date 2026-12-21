package com.ornnplanner.repo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.ornnplanner.engine.BuildData.Build;
import com.ornnplanner.engine.BuildData.ChampionSetup;
import com.ornnplanner.engine.BuildData.ItemSetup;
import com.ornnplanner.engine.BuildData.RagdollStat;
import com.ornnplanner.engine.BuildData.RunePage;
import com.ornnplanner.engine.BuildData.Step;

/** Folders (single level) and saved builds. */
@Repository
public class BuildRepository {

    public static class Folder {
        public long id;
        public String name;
        public String createdAt;
        /** Its builds go to the public version's export (Rodada 11). */
        public boolean publico;
    }

    private final JdbcTemplate jdbc;

    public BuildRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------ folders

    public List<Folder> findFolders() {
        return jdbc.query("SELECT * FROM folder ORDER BY name COLLATE NOCASE", (rs, n) -> {
            Folder f = new Folder();
            f.id = rs.getLong("id");
            f.name = rs.getString("name");
            f.createdAt = rs.getString("created_at");
            f.publico = rs.getInt("publico") == 1;
            return f;
        });
    }

    public long insertFolder(String name) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("INSERT INTO folder (name, created_at) VALUES (?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, name);
            ps.setString(2, Instant.now().toString());
            return ps;
        }, kh);
        return kh.getKey().longValue();
    }

    public boolean renameFolder(long id, String name) {
        return jdbc.update("UPDATE folder SET name = ? WHERE id = ?", name, id) > 0;
    }

    public boolean markFolderPublic(long id, boolean publico) {
        return jdbc.update("UPDATE folder SET publico = ? WHERE id = ?", publico ? 1 : 0, id) > 0;
    }

    public int countBuildsInFolder(long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM build WHERE folder_id = ?", Integer.class, id);
        return n == null ? 0 : n;
    }

    public boolean deleteFolder(long id) {
        return jdbc.update("DELETE FROM folder WHERE id = ?", id) > 0;
    }

    public boolean folderExists(long id) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM folder WHERE id = ?", Integer.class, id);
        return n != null && n > 0;
    }

    // ------------------------------------------------------------ builds

    /** Build headers (no items / ragdoll stats) for the folder tree. */
    public List<Build> findBuildSummaries() {
        return jdbc.query("SELECT * FROM build ORDER BY name COLLATE NOCASE", (rs, n) -> mapBuild(rs));
    }

    public Optional<Build> findBuild(long id) {
        List<Build> list = jdbc.query("SELECT * FROM build WHERE id = ?", (rs, n) -> mapBuild(rs), id);
        if (list.isEmpty()) {
            return Optional.empty();
        }
        Build b = list.get(0);
        java.util.TreeMap<Integer, Step> bySeq = new java.util.TreeMap<>();
        jdbc.query("SELECT seq, item_id, include_conditional, sell, sell_when, assume FROM build_step WHERE build_id = ?", rs -> {
            Step s = new Step(rs.getLong("item_id"), rs.getInt("include_conditional") == 1);
            if (rs.getInt("sell") == 1) {
                s.kind = Step.SELL;
                s.sellWhen = rs.getString("sell_when");
            }
            s.assume = rs.getString("assume");
            bySeq.put(rs.getInt("seq"), s);
        }, id);
        jdbc.query("SELECT seq, at_minute, after_minutes FROM build_moment WHERE build_id = ?", rs -> {
            Step m = new Step();
            m.kind = Step.MOMENT;
            m.atMinute = CatalogRepository.nullableDouble(rs, "at_minute");
            m.afterMinutes = CatalogRepository.nullableDouble(rs, "after_minutes");
            bySeq.put(rs.getInt("seq"), m);
        }, id);
        b.steps = new ArrayList<>(bySeq.values());
        jdbc.query("SELECT * FROM build_ragdoll_stat WHERE build_id = ? ORDER BY rowid", rs -> {
            RagdollStat s = new RagdollStat();
            s.base = CatalogRepository.nullableDouble(rs, "base");
            s.growth = CatalogRepository.nullableDouble(rs, "growth");
            b.ragdollStats.put(rs.getString("stat"), s);
        }, id);
        return Optional.of(b);
    }

    public long insertBuild(Build b) {
        String now = Instant.now().toString();
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO build (folder_id, name, note, unit_code, gold_per_min, xp_per_min, created_at, updated_at, "
                            + "assume_half_items, assume_small_items, rune_page, spells, match_end, champion_setup, item_setup) "
                            + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, b.folderId);
            ps.setString(2, b.name);
            ps.setString(3, b.note);
            ps.setString(4, b.unitCode);
            ps.setDouble(5, b.goldPerMin);
            ps.setDouble(6, b.xpPerMin);
            ps.setString(7, now);
            ps.setString(8, now);
            ps.setInt(9, b.assumeHalfItems ? 1 : 0);
            ps.setInt(10, b.assumeSmallItems ? 1 : 0);
            ps.setString(11, json(b.runePage));
            ps.setString(12, json(b.spells));
            if (b.matchEnd == null) {
                ps.setNull(13, java.sql.Types.REAL);
            } else {
                ps.setDouble(13, b.matchEnd);
            }
            ps.setString(14, json(b.championSetup));
            ps.setString(15, json(b.itemSetup));
            return ps;
        }, kh);
        long id = kh.getKey().longValue();
        writeChildren(id, b);
        return id;
    }

    public boolean updateBuild(long id, Build b) {
        int n = jdbc.update("UPDATE build SET folder_id = ?, name = ?, note = ?, unit_code = ?, gold_per_min = ?, "
                        + "xp_per_min = ?, assume_half_items = ?, assume_small_items = ?, rune_page = ?, spells = ?, "
                        + "match_end = ?, champion_setup = ?, item_setup = ?, updated_at = ? WHERE id = ?",
                b.folderId, b.name, b.note, b.unitCode, b.goldPerMin, b.xpPerMin, b.assumeHalfItems ? 1 : 0,
                b.assumeSmallItems ? 1 : 0, json(b.runePage), json(b.spells), b.matchEnd, json(b.championSetup), json(b.itemSetup),
                Instant.now().toString(), id);
        if (n == 0) {
            return false;
        }
        writeChildren(id, b);
        return true;
    }

    /**
     * Replaces a build's rune page (with its settings) and / or its summoner spells, leaving the rest as it is; a null
     * one is kept.
     */
    public boolean updatePrep(long id, RunePage runePage, List<String> spells) {
        String now = Instant.now().toString();
        if (runePage != null && spells != null) {
            return jdbc.update("UPDATE build SET rune_page = ?, spells = ?, updated_at = ? WHERE id = ?",
                    json(runePage), json(spells), now, id) > 0;
        }
        if (runePage != null) {
            return jdbc.update("UPDATE build SET rune_page = ?, updated_at = ? WHERE id = ?", json(runePage), now, id) > 0;
        }
        if (spells != null) {
            return jdbc.update("UPDATE build SET spells = ?, updated_at = ? WHERE id = ?", json(spells), now, id) > 0;
        }
        return jdbc.queryForObject("SELECT COUNT(*) FROM build WHERE id = ?", Integer.class, id) > 0;
    }

    /**
     * Replaces a build's skill order and its point-by-point plan (null = generated from the order), keeping the other
     * champion choices (options, conditional effects, rates).
     */
    public boolean updateSkillPlan(long id, List<Integer> skillOrder, List<String> skillLevels) {
        List<String> found = jdbc.query("SELECT champion_setup FROM build WHERE id = ?", (rs, n) -> rs.getString(1), id);
        if (found.isEmpty()) {
            return false;
        }
        ChampionSetup setup;
        try {
            setup = found.get(0) == null ? new ChampionSetup() : JSON.readValue(found.get(0), ChampionSetup.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Escolhas do campeão inválidas na build " + id, e);
        }
        setup.skillOrder = new ArrayList<>(skillOrder);
        setup.skillLevels = skillLevels == null ? null : new ArrayList<>(skillLevels);
        return jdbc.update("UPDATE build SET champion_setup = ?, updated_at = ? WHERE id = ?",
                json(setup), Instant.now().toString(), id) > 0;
    }

    /**
     * Merges item effect choices ("item|effect" keys) into a build's: each key given replaces the build's (a null rate
     * removes it, back to no rate); the build's other keys stay.
     */
    public boolean mergeItemSetup(long id, ItemSetup patch) {
        List<String> found = jdbc.query("SELECT item_setup FROM build WHERE id = ?", (rs, n) -> rs.getString(1), id);
        if (found.isEmpty()) {
            return false;
        }
        ItemSetup setup;
        try {
            setup = found.get(0) == null ? new ItemSetup() : JSON.readValue(found.get(0), ItemSetup.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Escolhas dos itens inválidas na build " + id, e);
        }
        if (patch.options != null) {
            patch.options.forEach((k, v) -> { if (v == null) setup.options.remove(k); else setup.options.put(k, v); });
        }
        if (patch.conditional != null) {
            patch.conditional.forEach((k, v) -> { if (v == null) setup.conditional.remove(k); else setup.conditional.put(k, v); });
        }
        if (patch.rates != null) {
            patch.rates.forEach((k, v) -> { if (v == null) setup.rates.remove(k); else setup.rates.put(k, v); });
        }
        return jdbc.update("UPDATE build SET item_setup = ?, updated_at = ? WHERE id = ?",
                json(setup), Instant.now().toString(), id) > 0;
    }

    public boolean moveBuild(long id, long folderId) {
        return jdbc.update("UPDATE build SET folder_id = ?, updated_at = ? WHERE id = ?",
                folderId, Instant.now().toString(), id) > 0;
    }

    public boolean deleteBuild(long id) {
        return jdbc.update("DELETE FROM build WHERE id = ?", id) > 0;
    }

    private void writeChildren(long id, Build b) {
        jdbc.update("DELETE FROM build_step WHERE build_id = ?", id);
        jdbc.update("DELETE FROM build_moment WHERE build_id = ?", id);
        for (int i = 0; i < b.steps.size(); i++) {
            Step s = b.steps.get(i);
            if (s.moment()) {
                jdbc.update("INSERT INTO build_moment (build_id, seq, at_minute, after_minutes) VALUES (?,?,?,?)",
                        id, i, s.atMinute, s.afterMinutes);
            } else {
                jdbc.update("INSERT INTO build_step (build_id, seq, item_id, include_conditional, sell, sell_when, assume) "
                                + "VALUES (?,?,?,?,?,?,?)",
                        id, i, s.itemId, s.includeConditional ? 1 : 0, s.sell() ? 1 : 0, s.sell() ? s.sellWhen : null, s.assume);
            }
        }
        jdbc.update("DELETE FROM build_ragdoll_stat WHERE build_id = ?", id);
        if (b.ragdollStats != null) {
            b.ragdollStats.forEach((stat, s) -> jdbc.update(
                    "INSERT INTO build_ragdoll_stat (build_id, stat, base, growth) VALUES (?,?,?,?)",
                    id, stat, s == null ? null : s.base, s == null ? null : s.growth));
        }
    }

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private static String json(Object o) {
        try {
            return o == null ? null : JSON.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static Build mapBuild(ResultSet rs) throws SQLException {
        Build b = new Build();
        b.id = rs.getLong("id");
        b.folderId = rs.getLong("folder_id");
        b.name = rs.getString("name");
        b.note = rs.getString("note");
        b.unitCode = rs.getString("unit_code");
        b.goldPerMin = rs.getDouble("gold_per_min");
        b.xpPerMin = rs.getDouble("xp_per_min");
        b.assumeHalfItems = rs.getInt("assume_half_items") != 0;
        b.assumeSmallItems = rs.getInt("assume_small_items") != 0;
        b.matchEnd = CatalogRepository.nullableDouble(rs, "match_end");
        try {
            String page = rs.getString("rune_page");
            b.runePage = page == null ? null : JSON.readValue(page, RunePage.class);
            String setup = rs.getString("champion_setup");
            b.championSetup = setup == null ? null : JSON.readValue(setup, ChampionSetup.class);
            String items = rs.getString("item_setup");
            b.itemSetup = items == null ? null : JSON.readValue(items, ItemSetup.class);
            String spells = rs.getString("spells");
            b.spells = spells == null ? new ArrayList<>()
                    : JSON.readValue(spells, JSON.getTypeFactory().constructCollectionType(List.class, String.class));
        } catch (JsonProcessingException e) {
            throw new SQLException("Página de runas inválida na build " + b.id, e);
        }
        b.createdAt = rs.getString("created_at");
        b.updatedAt = rs.getString("updated_at");
        return b;
    }
}
