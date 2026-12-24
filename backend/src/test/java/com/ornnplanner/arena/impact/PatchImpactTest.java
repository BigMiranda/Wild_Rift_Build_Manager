package com.ornnplanner.arena.impact;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Impacto do patch (Parte 0 of the 7.3g prompt): a made-up change in an item marks its users as indirect, identical
 * seeds give a zero Δ (two real side contexts), the ranking is deterministic, and the 7.3g -> 7.3h graph reads the
 * notes' changes.
 */
@SpringBootTest(properties = {"server.port=0"})
class PatchImpactTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path dir = Files.createTempDirectory("impacto-teste");
        String db = dir.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    PatchImpactService impact;

    private static SeedDiff.Names names() {
        SeedDiff.Names n = new SeedDiff.Names();
        n.champions.add("Campeão A");
        n.items.add("Espada X");
        n.items.add("Escudo Y");
        n.runes.add("Runa Z");
        return n;
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    void aMadeUpItemChangeMarksItsUsersAsIndirect() {
        Map<String, Object> before = map("patch", "1.0", "itens", map(
                "Espada X", map("custo", 1000, "status", map("DdA", 40), "fonte_1_0", "nota"),
                "Escudo Y", map("custo", 900)));
        Map<String, Object> after = map("patch", "1.1", "itens", map(
                "Espada X", map("custo", 1000, "status", map("DdA", 45), "fonte_1_1", "nota de patch", "marcador", "alterado"),
                "Escudo Y", map("custo", 900)));
        List<SeedDiff.Change> changes = SeedDiff.diff("loja", before, after, names(), List.of("fonte", "marcador", "patch"));
        assertEquals(1, changes.size(), "only the stat counts (not the source, the badge or the patch)");
        SeedDiff.Change c = changes.get(0);
        assertEquals(SeedDiff.ITEM, c.kind);
        assertEquals("Espada X", c.name);
        assertEquals("itens: status.DdA", c.path);
        assertEquals("40", c.before);
        assertEquals("45", c.after);

        List<ImpactModel.Usage> usages = new ArrayList<>();
        usages.add(new ImpactModel.Usage("Usa Sempre", "salvas", Set.of("Espada X", "Runa Z")));
        usages.add(new ImpactModel.Usage("Usa Sempre", "progressao", Set.of("Espada X")));
        usages.add(new ImpactModel.Usage("Usa Às Vezes", "salvas", Set.of("Espada X")));
        usages.add(new ImpactModel.Usage("Usa Às Vezes", "descoberta", Set.of("Escudo Y")));
        usages.add(new ImpactModel.Usage("Usa Às Vezes", "progressao", Set.of("Escudo Y")));
        usages.add(new ImpactModel.Usage("Nunca Usa", "salvas", Set.of("Escudo Y")));
        ImpactModel.GraphOptions o = new ImpactModel.GraphOptions();
        o.minFrequency = 0.25;
        List<ImpactModel.Affected> g = ImpactModel.graph(changes, usages, Map.of(), List.of(), o);
        Map<String, ImpactModel.Affected> by = new LinkedHashMap<>();
        g.forEach(a -> by.put(a.champion, a));
        assertEquals(ImpactModel.INDIRECT, by.get("Usa Sempre").kind);
        assertEquals(1.0, by.get("Usa Sempre").weight, 1e-9);
        assertEquals(ImpactModel.INDIRECT, by.get("Usa Às Vezes").kind);
        assertEquals(1.0 / 3, by.get("Usa Às Vezes").weight, 1e-9);
        assertFalse(by.containsKey("Nunca Usa"));
        assertEquals("Usa Sempre", g.get(0).champion, "the most frequent user comes first");

        // a champion's own change makes it direct, and its lane opponents second order
        List<SeedDiff.Change> champ = SeedDiff.diff("campeoes",
                map("campeoes", map("Campeão A", map("status", map("VdM", 345)))),
                map("campeoes", map("Campeão A", map("status", map("VdM", 350)))), names(), List.of("fonte"));
        List<ImpactModel.Affected> g2 = ImpactModel.graph(champ, usages, Map.of("Campeão A", List.of("Rival 1", "Rival 2")), List.of(), o);
        assertEquals(ImpactModel.DIRECT, g2.get(0).kind);
        assertEquals(List.of("Campeão A", "Rival 1", "Rival 2"), g2.stream().map(a -> a.champion).collect(java.util.stream.Collectors.toList()));
        assertEquals(ImpactModel.SECOND, g2.get(1).kind);
    }

    @Test
    void theRankingIsDeterministic() {
        List<ImpactModel.Affected> affected = new ArrayList<>();
        String[] names = {"Bravo", "Alfa", "Charlie", "Delta"};
        ImpactModel.ProbeRequest req = new ImpactModel.ProbeRequest();
        ImpactModel.ProbeResult before = new ImpactModel.ProbeResult();
        ImpactModel.ProbeResult after = new ImpactModel.ProbeResult();
        double[] gain = {5, 5, -3, 0};
        for (int i = 0; i < names.length; i++) {
            ImpactModel.Affected a = new ImpactModel.Affected();
            a.champion = names[i];
            a.kind = ImpactModel.DIRECT;
            affected.add(a);
            ImpactModel.Measures b = new ImpactModel.Measures();
            b.offensiveTests.put("15", List.of(offense(10, 20)));
            ImpactModel.Measures x = new ImpactModel.Measures();
            x.offensiveTests.put("15", List.of(offense(10 / (1 + gain[i] / 100), 20)));
            before.champions.put(names[i], b);
            after.champions.put(names[i], x);
        }
        ImpactModel.RankOptions o = new ImpactModel.RankOptions();
        List<String> first = order(ImpactModel.rank(affected, req, before, after, Map.of(), o));
        Collections.reverse(affected);
        List<String> second = order(ImpactModel.rank(affected, req, before, after, Map.of(), o));
        assertEquals(List.of("Alfa", "Bravo", "Delta", "Charlie"), first, "by force, ties by name");
        assertEquals(first, second);
    }

    @Test
    void aDuelsDeltaCarriesItsLuck() {
        ImpactModel.Affected a = new ImpactModel.Affected();
        a.champion = "Alfa";
        a.kind = ImpactModel.DIRECT;
        ImpactModel.ProbeRequest req = new ImpactModel.ProbeRequest();
        req.duels.add(new ImpactModel.DuelJob("Alfa", "Rival", 8));
        ImpactModel.ProbeResult before = new ImpactModel.ProbeResult();
        ImpactModel.ProbeResult after = new ImpactModel.ProbeResult();
        before.duels.add(50.0);
        before.duelStarts.add(new double[] {50, 50, 50, 50});
        // one start of the four turned: a Δ of 15, all of it luck
        after.duels.add(65.0);
        after.duelStarts.add(new double[] {50, 50, 50, 110});
        ImpactModel.Row row = ImpactModel.rank(List.of(a), req, before, after, Map.of(), new ImpactModel.RankOptions()).get(0);
        assertEquals(15, row.duels.get(0).error, 1e-9, "sd 30 over 2");
        assertEquals(15, row.noise, 1e-9, "the duels are the only part");
        assertFalse(row.phrase.contains("corrida"), row.phrase);
        // the same Δ in every start is the patch's
        after.duelStarts.set(0, new double[] {65, 65, 65, 65});
        row = ImpactModel.rank(List.of(a), req, before, after, Map.of(), new ImpactModel.RankOptions()).get(0);
        assertEquals(0, row.noise, 1e-9);
        assertTrue(row.phrase.contains("+15 pts na corrida contra Rival"), row.phrase);
    }

    private static ImpactModel.OffensiveReading offense(double buildTime, double refTime) {
        ImpactModel.OffensiveReading r = new ImpactModel.OffensiveReading();
        r.build = new com.ornnplanner.arena.OffenseModel.Measures();
        r.build.killed = true;
        r.build.smoothTime = buildTime;
        r.reference = new com.ornnplanner.arena.OffenseModel.Measures();
        r.reference.killed = true;
        r.reference.smoothTime = refTime;
        return r;
    }

    private static ImpactModel.DefensiveReading defense(double buildRate, double refRate) {
        ImpactModel.DefensiveReading r = new ImpactModel.DefensiveReading();
        r.build = new com.ornnplanner.arena.EffectModel.Measures();
        r.build.healthRate = buildRate;
        r.reference = new com.ornnplanner.arena.EffectModel.Measures();
        r.reference.healthRate = refRate;
        return r;
    }

    /**
     * A buff to the champion itself moves the app's reference (the champion without items) too: the build kills faster
     * but its own index drops. Both sides read against the older side's reference, the buff is a gain.
     */
    @Test
    void aChampionBuffReadsAsAGainAgainstTheOlderReference() {
        // offense: before the build kills in 10 s, the reference in 20 (index 200); after, 8 s and 12 s (own index 150)
        List<ImpactModel.OffensiveReading> ob = List.of(offense(10, 20));
        List<ImpactModel.OffensiveReading> oa = List.of(offense(8, 12));
        assertEquals(150.0, ImpactModel.offensiveIndex(oa, null), 1e-9, "the app's own reading would show a loss");
        assertEquals(25.0, ImpactModel.offensiveDelta(ob, oa), 1e-9, "20/8 = 250 against 200: +25%");
        // defense: the build loses 4%/s of its health before and 3%/s after, the reference 10%/s and then 6%/s
        List<ImpactModel.DefensiveReading> db = List.of(defense(4, 10));
        List<ImpactModel.DefensiveReading> da = List.of(defense(3, 6));
        assertEquals(10.0, ImpactModel.defensiveDelta(db, da), 1e-9, "60 -> 70 points of the older reference's rate");
    }

    private static List<String> order(List<ImpactModel.Row> rows) {
        List<String> out = new ArrayList<>();
        rows.forEach(r -> out.add(r.champion));
        return out;
    }

    @Test
    void eachPatchReadsItsOwnFilesOrTheNewestOlderOne() {
        Map<String, List<String>> v = PatchSeeds.versions(List.of("macro_7_3d.yml", "macro_7_3h.yml", "loja_7_3g.yml",
                "loja_7_3h.yml", "loja_7_3.yml", "regras_loja.yml"));
        assertEquals("macro_7_3d.yml", PatchSeeds.fileFor("macro", "7.3g", v));
        assertEquals("macro_7_3h.yml", PatchSeeds.fileFor("macro", "7.3h", v));
        assertEquals("loja_7_3.yml", PatchSeeds.fileFor("loja", "7.3b", v));
        assertEquals(List.of("7.3", "7.3d", "7.3g", "7.3h"), PatchSeeds.patches(v, List.of("loja", "macro")));
        assertTrue(PatchSeeds.ORDER.compare("7.3h", "7.10") < 0);
    }

    @Test
    void theNotesOf73hReachTheirChampionsAndItems() {
        ImpactModel.Request r = new ImpactModel.Request();
        r.from = "7.3g";
        r.to = "7.3h";
        r.budget = "rapido";
        PatchImpactService.Graph g = impact.graph(r);
        assertEquals("macro_7_3d.yml", g.filesFrom.get("macro"));
        Set<String> direct = new LinkedHashSet<>();
        Set<String> things = new LinkedHashSet<>();
        for (SeedDiff.Change c : g.changes) {
            if (SeedDiff.CHAMPION.equals(c.kind)) {
                direct.add(c.name);
            } else {
                things.add(c.name);
            }
        }
        assertTrue(direct.containsAll(List.of("Rek'Sai", "Lulu", "Fizz", "Tryndamere", "Yunara", "Viego", "Nasus",
                "Vladimir", "Nocturne", "Hwei", "Tristana")), direct.toString());
        assertTrue(things.containsAll(List.of("Cinzas do Destino", "Espada do Rei Destruído", "Teleporte")), things.toString());
        assertTrue(g.changes.stream().anyMatch(c -> SeedDiff.SYSTEM.equals(c.kind) && "teleporte_recarga".equals(c.path)));
        assertTrue(g.changes.stream().noneMatch(c -> c.path.contains("marcador") || c.path.contains("fonte")));
    }

    @Test
    void identicalSeedsGiveAZeroDelta() throws IOException {
        ImpactModel.Request r = new ImpactModel.Request();
        r.from = "7.3h";
        r.to = "7.3h";
        r.budget = "rapido";
        r.extra = List.of("Ornn");
        PatchImpactService.Estimate e = impact.estimate(r);
        assertTrue(e.graph.changes.isEmpty());
        long id = impact.runNow(r, e);
        Map<String, Object> run = impact.run(id);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) run.get("ranking");
        assertEquals(1, rows.size());
        Map<String, Object> ornn = rows.get(0);
        assertEquals("Ornn", ornn.get("champion"));
        assertNotNull(ornn.get("force"), "the indices ran: " + run.get("erros"));
        assertEquals(0.0, ((Number) ornn.get("force")).doubleValue(), 1e-9);
        @SuppressWarnings("unchecked")
        Map<String, Object> parts = (Map<String, Object>) ornn.get("parts");
        parts.values().forEach(v -> assertEquals(0.0, ((Number) v).doubleValue(), 1e-9));
    }
}
