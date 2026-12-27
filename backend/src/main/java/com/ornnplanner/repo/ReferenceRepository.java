package com.ornnplanner.repo;

import com.ornnplanner.engine.Model.ForgeTier;
import com.ornnplanner.engine.Model.StatGrowth;
import com.ornnplanner.engine.Model.UnitProfile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.TreeMap;

/** Units (champions / ragdoll, last), Living Forge tiers and the XP-per-level table. */
@Repository
public class ReferenceRepository {

    private final JdbcTemplate jdbc;

    /** Bumped when the Forge tiers or the XP table change: what was read before is stale. */
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();

    public long generation() {
        return generation.get();
    }

    /** Bumped when a unit is written: a unit read before that is not used any more. */
    private final java.util.concurrent.atomic.AtomicLong unitGeneration = new java.util.concurrent.atomic.AtomicLong();
    /** The units already read. Every fighter of every fight asks for one, and the database has a single connection. */
    private final java.util.Map<String, CachedUnit> unitCache = new java.util.concurrent.ConcurrentHashMap<>();

    private static final class CachedUnit {
        final long generation;
        final UnitProfile unit;

        CachedUnit(long generation, UnitProfile unit) {
            this.generation = generation;
            this.unit = unit;
        }
    }

    public ReferenceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UnitProfile> findUnits() {
        List<UnitProfile> units = jdbc.query("SELECT * FROM unit ORDER BY code = 'RAGDOLL', name", (rs, n) -> {
            UnitProfile u = new UnitProfile();
            u.code = rs.getString("code");
            u.name = rs.getString("name");
            u.livingForge = rs.getInt("living_forge") == 1;
            return u;
        });
        for (UnitProfile u : units) {
            jdbc.query("SELECT * FROM unit_stat WHERE unit_code = ? ORDER BY rowid", rs -> {
                u.stats.put(rs.getString("stat"), new StatGrowth(rs.getDouble("base"), rs.getDouble("growth")));
            }, u.code);
        }
        return units;
    }

    /** A unit by its code: always a copy of its own (a ragdoll's stats are rewritten by who asks). */
    public Optional<UnitProfile> findUnit(String code) {
        if (code == null) {
            return Optional.empty();
        }
        long at = unitGeneration.get();   // before the read: a write in between makes this entry stale
        CachedUnit c = unitCache.get(code);
        if (c == null || c.generation != at) {
            Optional<UnitProfile> read = readUnit(code);
            if (read.isEmpty()) {
                return read;
            }
            c = new CachedUnit(at, read.get());
            unitCache.put(code, c);
        }
        return Optional.of(copy(c.unit));
    }

    private static UnitProfile copy(UnitProfile from) {
        UnitProfile u = new UnitProfile();
        u.code = from.code;
        u.name = from.name;
        u.livingForge = from.livingForge;
        from.stats.forEach((stat, g) -> u.stats.put(stat, new StatGrowth(g.base, g.growth)));
        return u;
    }

    private Optional<UnitProfile> readUnit(String code) {
        List<UnitProfile> units = jdbc.query("SELECT * FROM unit WHERE code = ?", (rs, n) -> {
            UnitProfile u = new UnitProfile();
            u.code = rs.getString("code");
            u.name = rs.getString("name");
            u.livingForge = rs.getInt("living_forge") == 1;
            return u;
        }, code);
        for (UnitProfile u : units) {
            jdbc.query("SELECT * FROM unit_stat WHERE unit_code = ? ORDER BY rowid", rs -> {
                u.stats.put(rs.getString("stat"), new StatGrowth(rs.getDouble("base"), rs.getDouble("growth")));
            }, u.code);
        }
        return units.stream().findFirst();
    }

    public void upsertUnit(UnitProfile u) {
        jdbc.update("INSERT INTO unit (code, name, living_forge) VALUES (?,?,?) ON CONFLICT(code) DO UPDATE SET "
                + "name = excluded.name, living_forge = excluded.living_forge", u.code, u.name, u.livingForge ? 1 : 0);
        jdbc.update("DELETE FROM unit_stat WHERE unit_code = ?", u.code);
        u.stats.forEach((stat, g) -> jdbc.update(
                "INSERT INTO unit_stat (unit_code, stat, base, growth) VALUES (?,?,?,?)", u.code, stat, g.base, g.growth));
        unitGeneration.incrementAndGet();
    }

    public List<ForgeTier> findForgeTiers() {
        return jdbc.query("SELECT * FROM living_forge_tier ORDER BY min_level",
                (rs, n) -> new ForgeTier(rs.getInt("min_level"), rs.getDouble("pct")));
    }

    public void replaceForgeTiers(List<ForgeTier> tiers) {
        generation.incrementAndGet();
        jdbc.update("DELETE FROM living_forge_tier");
        for (ForgeTier t : tiers) {
            jdbc.update("INSERT INTO living_forge_tier (min_level, pct) VALUES (?,?)", t.minLevel, t.pct);
        }
    }

    public NavigableMap<Integer, Double> findXpTable() {
        NavigableMap<Integer, Double> m = new TreeMap<>();
        jdbc.query("SELECT * FROM xp_level ORDER BY level", rs -> {
            m.put(rs.getInt("level"), rs.getDouble("cumulative_xp"));
        });
        return m;
    }

    public void replaceXpTable(NavigableMap<Integer, Double> table) {
        generation.incrementAndGet();
        jdbc.update("DELETE FROM xp_level");
        table.forEach((level, xp) -> jdbc.update("INSERT INTO xp_level (level, cumulative_xp) VALUES (?,?)", level, xp));
    }
}
