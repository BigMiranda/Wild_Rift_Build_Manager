package com.ornnplanner.arena;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.repo.BuildRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 35: the players' levels. The limitations are deterministic (the same seed gives the same fight, another seed
 * another), the hard level without limitations is exactly the fight without a level, and in a mirror (the same champion
 * and build both sides, both sides swapped) the hard level beats the easy one. The order of every level in several
 * classes is {@code -Dlevels.report=true} ({@link #orderReport}).
 */
@SpringBootTest(properties = {"server.port=0"})
class SkillLevelTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("niveis-ia");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    @Autowired
    ArenaService arena;

    @Autowired
    BuildRepository builds;

    @Autowired
    SkillLevels levels;

    @Autowired
    com.ornnplanner.service.PlannerService planner;

    private static final Map<String, Long> made = new java.util.concurrent.ConcurrentHashMap<>();

    private long build(String unit, List<String> items) {
        return made.computeIfAbsent(unit + items, k -> {
            Map<String, Long> ids = new LinkedHashMap<>();
            planner.itemViews().forEach(i -> ids.put(i.name, i.id));
            BuildData.Build b = new BuildData.Build();
            b.folderId = builds.insertFolder("Níveis " + unit);
            b.name = unit + " de teste";
            b.unitCode = unit;
            b.goldPerMin = 450;
            b.xpPerMin = 550;
            b.steps = new ArrayList<>();
            for (String n : items) {
                b.steps.add(new BuildData.Step(ids.get(n), true));
            }
            return builds.insertBuild(b);
        });
    }

    private ArenaModel.Result mirror(long build, String blue, String red, long seed) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.duration = 20;
        for (int t = 0; t < 2; t++) {
            ArenaSetup.Slot s = new ArenaSetup.Slot();
            s.team = t;
            s.buildId = build;
            s.minute = 12.0;
            s.brain = "tactical";
            s.skill = t == 0 ? blue : red;
            s.skillSeed = seed;
            sc.fighters.add(s);
        }
        return arena.run(sc);
    }

    /** The blue side's result: 1 the red one died first (or ended lower), 0 the other way, 0.5 even. */
    static double blueWins(ArenaModel.Result r) {
        ArenaModel.FighterStats a = r.fighters.get(0);
        ArenaModel.FighterStats b = r.fighters.get(1);
        if (a.deathTime != null || b.deathTime != null) {
            double da = a.deathTime == null ? Double.MAX_VALUE : a.deathTime;
            double db = b.deathTime == null ? Double.MAX_VALUE : b.deathTime;
            return da > db ? 1 : da < db ? 0 : 0.5;
        }
        double fa = a.health / a.maxHealth;
        double fb = b.health / b.maxHealth;
        return Math.abs(fa - fb) < 1e-9 ? 0.5 : fa > fb ? 1 : 0;
    }

    private static String fingerprint(ArenaModel.Result r) {
        StringBuilder sb = new StringBuilder();
        for (ArenaModel.FighterStats f : r.fighters) {
            sb.append(String.format(Locale.ROOT, "%.6f|%.6f|%.6f|%s;", f.health, f.dealt, f.taken, f.deathTime));
        }
        return sb.toString();
    }

    @Test
    void theLimitationsAreDeterministicAndTheHardLevelIsTheFightOfToday() throws Exception {
        long ziggs = build("ZIGGS", List.of("Eco de Luden"));
        assertTrue(levels.get("dificil").none(), "the hard level of the seed limits nothing");
        ArenaModel.Result none = mirror(ziggs, null, null, 1);
        ArenaModel.Result hard = mirror(ziggs, "dificil", "dificil", 1);
        assertEquals(fingerprint(none), fingerprint(hard), "the hard level without limitations is the fight of today");
        assertEquals(JSON.writeValueAsString(none.fighters.get(0).dealt), JSON.writeValueAsString(mirror(ziggs, "dificil", null, 9).fighters.get(0).dealt));
        ArenaModel.Result easy1 = mirror(ziggs, "facil", "dificil", 3);
        ArenaModel.Result easy2 = mirror(ziggs, "facil", "dificil", 3);
        assertEquals(fingerprint(easy1), fingerprint(easy2), "the same seed gives the same fight");
        boolean differs = false;
        for (long s = 4; s < 8 && !differs; s++) {
            differs = !fingerprint(mirror(ziggs, "facil", "dificil", s)).equals(fingerprint(easy1));
        }
        assertTrue(differs, "another seed draws other limitations");
        boolean changes = false;
        for (long s = 1; s <= 8 && !changes; s++) {
            changes = !fingerprint(mirror(ziggs, "facil", "dificil", s)).equals(fingerprint(none));
        }
        assertTrue(changes, "the easy level changes the fight");
    }

    @Test
    void theHardLevelBeatsTheEasyOneInAMirror() {
        long ziggs = build("ZIGGS", List.of("Eco de Luden"));
        double hardSide = 0;
        int n = 0;
        for (long s = 1; s <= 6; s++) {
            hardSide += blueWins(mirror(ziggs, "dificil", "facil", s));
            hardSide += 1 - blueWins(mirror(ziggs, "facil", "dificil", s));
            n += 2;
        }
        assertTrue(hardSide / n > 0.5, "the hard level wins more than half of the mirrors: " + hardSide + " of " + n);
    }

    /** Rodada 35, part 2: the order of the levels in mirrors of several classes, with the standard error. */
    @Test
    void orderReport() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(Boolean.getBoolean("levels.report"), "-Dlevels.report=true");
        Map<String, List<String>> champs = new LinkedHashMap<>();
        champs.put("ZIGGS", List.of("Eco de Luden"));
        champs.put("LUX", List.of("Eco de Luden"));
        champs.put("DARIUS", List.of("Cutelo Negro"));
        champs.put("GAREN", List.of("Cutelo Negro"));
        champs.put("JINX", List.of("Gume do Infinito"));
        champs.put("ZED", List.of("Lâmina Fantasma de Youmuu"));
        champs.put("MALPHITE", List.of("Coração de Aço"));
        int seeds = Integer.getInteger("levels.seeds", 10);
        String[][] pairs = {{"dificil", "medio"}, {"medio", "facil"}, {"dificil", "facil"}};
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : champs.entrySet()) {
            long b = build(e.getKey(), e.getValue());
            for (String[] p : pairs) {
                List<Double> xs = new ArrayList<>();
                for (long s = 1; s <= seeds; s++) {
                    double x = blueWins(mirror(b, p[0], p[1], s));
                    double y = 1 - blueWins(mirror(b, p[1], p[0], s));
                    xs.add((x + y) / 2);
                }
                double mean = xs.stream().mapToDouble(d -> d).average().orElse(0);
                double var = xs.stream().mapToDouble(d -> (d - mean) * (d - mean)).sum() / Math.max(1, xs.size() - 1);
                double se = Math.sqrt(var / xs.size());
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("campeao", e.getKey());
                row.put("par", p[0] + " > " + p[1]);
                row.put("vitorias", Math.round(mean * 1000) / 1000.0);
                row.put("erro_padrao", Math.round(se * 1000) / 1000.0);
                row.put("passa", mean - 0.5 > 2 * se || mean == 1.0);
                rows.add(row);
                System.out.printf(Locale.ROOT, "%-9s %-16s %.3f ± %.3f %s%n", e.getKey(), p[0] + " > " + p[1], mean, se,
                        (mean - 0.5 > 2 * se || mean == 1.0) ? "ok" : "NÃO");
            }
        }
        Path out = Path.of("target", "niveis", "ordem.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(rows));
    }
}
