package com.ornnplanner.learn;

import com.ornnplanner.engine.Model.UnitProfile;
import com.ornnplanner.repo.ReferenceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 25/12/2026: the database has one connection, and jobs of hours died waiting for it. What the fights ask for most is
 * kept in memory, and the samples are written in one transaction per batch.
 */
@SpringBootTest(properties = {"server.port=0", "planner.learn.max-rows=300"})
class DatabaseLineTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("fila").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ReferenceRepository reference;
    @Autowired
    SampleStore samples;

    @Test
    void whoeverWaitsForTheConnectionWaitsMinutes() {
        com.zaxxer.hikari.HikariDataSource pool = (com.zaxxer.hikari.HikariDataSource) jdbc.getDataSource();
        assertEquals(1, pool.getMaximumPoolSize());
        assertEquals(300_000, pool.getConnectionTimeout());
    }

    @Test
    void aUnitIsReadOnceAndEachCallerGetsItsOwn() {
        UnitProfile first = reference.findUnit("ORNN").orElseThrow();
        double health = first.stats.get("Max Health").base;
        // straight in the table, past the repository: only a second read would see it
        jdbc.update("UPDATE unit SET name = 'Outro' WHERE code = 'ORNN'");
        UnitProfile again = reference.findUnit("ORNN").orElseThrow();
        assertEquals(first.name, again.name, "the second one comes from memory");
        assertNotSame(first, again);
        // a caller that changes its copy (the ragdoll's stats are rewritten) changes no one else's
        again.stats.get("Max Health").base = 1;
        first.stats.clear();
        assertEquals(health, reference.findUnit("ORNN").orElseThrow().stats.get("Max Health").base, 0);
        // a unit saved by the app is read again
        UnitProfile edited = reference.findUnit("ORNN").orElseThrow();
        edited.stats.get("Max Health").base = health + 50;
        reference.upsertUnit(edited);
        assertEquals(health + 50, reference.findUnit("ORNN").orElseThrow().stats.get("Max Health").base, 0);
        assertTrue(reference.findUnit("NINGUEM").isEmpty());
        assertTrue(reference.findUnit(null).isEmpty());
    }

    @Test
    void aBatchOfSamplesIsOneTransactionAndTheOldestGo() {
        List<Object> batch = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            batch.add(fight("Lote" + i));
        }
        samples.write(batch);
        assertEquals(200, count("Lote%"));
        // one bad row (the champion is required): none of its batch stays
        List<Object> bad = new ArrayList<>(List.of(fight("Ruim1"), fight(null), fight("Ruim2")));
        assertThrows(RuntimeException.class, () -> samples.write(bad));
        assertEquals(0, count("Ruim%"));
        // past the look every TRIM_EVERY rows, the table is back at its size, without the oldest
        for (int k = 0; k < SampleStore.TRIM_EVERY / 200; k++) {
            samples.write(batch);
        }
        assertEquals(300, count("%"));
        assertEquals(300L, jdbc.queryForObject("SELECT MAX(id) - MIN(id) + 1 FROM amostra_luta", Long.class));
    }

    private int count(String like) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM amostra_luta WHERE champion LIKE ?", Integer.class, like);
        return n == null ? 0 : n;
    }

    private static Samples.Fight fight(String champion) {
        Samples.Fight f = new Samples.Fight();
        f.kind = "teste";
        f.champion = champion;
        return f;
    }
}
