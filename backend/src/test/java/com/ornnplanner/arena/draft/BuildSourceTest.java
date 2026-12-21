package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.BuildSourceService;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.service.PlannerService;
import com.ornnplanner.arena.ArenaSetup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Arena's "Build de…": a champion's builds from the real matches, the Discovery and the natural progression, never
 * saved, and a fight runs with one of them in a slot.
 */
@SpringBootTest(properties = {"server.port=0"})
class BuildSourceTest {

    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("fontes-build");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    BuildSourceService sources;

    @Autowired
    DiscoveryRepository discovery;

    @Autowired
    PlannerService planner;

    @Autowired
    ArenaService arena;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    BuildRepository builds;

    long item(String name) {
        return planner.itemViews().stream().filter(i -> name.equals(i.name)).findFirst().orElseThrow().id;
    }

    @Test
    @SuppressWarnings("unchecked")
    void aRealMatchsPlayerIsListedWithItsOwnResultAndOpensUnsaved() throws Exception {
        long id = UserPathTest.insert(jdbc, "capturas/coletadas/fontes-1");
        int saved = builds.findBuildSummaries().size();
        List<Map<String, Object>> ornn = (List<Map<String, Object>>) sources.options("Ornn").get("partidas");
        Map<String, Object> mine = ornn.stream().filter(m -> ((Number) m.get("partida")).longValue() == id).findFirst().orElseThrow();
        assertEquals("a1", mine.get("jogador"));
        assertEquals(true, mine.get("voce"));
        assertEquals("vitoria", mine.get("resultado"));
        Map<String, Object> enemy = ((List<Map<String, Object>>) sources.options("Darius").get("partidas")).stream()
                .filter(m -> ((Number) m.get("partida")).longValue() == id).findFirst().orElseThrow();
        assertEquals("derrota", enemy.get("resultado"), "the enemy side lost");
        assertEquals(false, enemy.get("voce"));

        BuildData.Build b = sources.build("Ornn", "partida", id, "a1", null);
        assertNull(b.id);
        assertTrue(b.note.contains("Da partida " + id), b.note);
        assertEquals(saved, builds.findBuildSummaries().size(), "nothing saved");
        assertThrows(IllegalArgumentException.class, () -> sources.build("Ornn", "partida", null, null, null));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theDiscoverysKitsBecomeBuildsWithTheirOrderRunesAndGold() throws Exception {
        long boots = item("Botas Galvanizadas de Aço");
        long heart = item("Coração de Aço");
        long solar = item("Égide de Fogo Solar");
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("primary", "Determinação");
        page.put("keystone", "Aperto dos Mortos-Vivos");
        Map<String, Object> standard = new LinkedHashMap<>();
        standard.put("items", List.of(heart, solar));
        standard.put("boots", boots);
        standard.put("order", List.of(heart, boots, solar));
        standard.put("runePage", page);
        standard.put("goldPerMin", 640.0);
        standard.put("xpPerMin", 610.0);
        standard.put("finalScore", 71.6);
        standard.put("keystone", "Aperto dos Mortos-Vivos");
        Map<String, Object> niche = new LinkedHashMap<>(standard);
        niche.put("order", List.of(solar, heart, boots));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("standard", standard);
        d.put("ranked", List.of(standard));
        d.put("niches", Map.of("tanque · mágico", niche));
        DiscoveryRepository.DiscoveryRow row = new DiscoveryRepository.DiscoveryRow();
        row.patch = "7.3h";
        row.unitCode = "ORNN";
        row.champion = "Ornn";
        row.configKey = "fontes-teste";
        row.config = "{}";
        row.status = "feito";
        row.result = JSON.writeValueAsString(Map.of("discovery", d));
        discovery.insertDiscovery(row);

        List<Map<String, Object>> kits = (List<Map<String, Object>>) sources.options("Ornn").get("descoberta");
        assertEquals(List.of("padrao", "ranqueada:0", "nicho:tanque · mágico"), kits.stream().map(k -> k.get("id")).collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of("Coração de Aço", "Botas Galvanizadas de Aço", "Égide de Fogo Solar"), kits.get(0).get("itens"));
        assertEquals(72L, kits.get(0).get("nota"));

        BuildData.Build b = sources.build("Ornn", "descoberta", null, null, "padrao");
        assertNull(b.id);
        List<Long> order = new ArrayList<>();
        b.steps.forEach(s -> order.add(s.itemId));
        assertEquals(List.of(heart, boots, solar), order);
        assertEquals("Aperto dos Mortos-Vivos", b.runePage.keystone);
        assertEquals(640.0, b.goldPerMin);
        assertEquals(610.0, b.xpPerMin);
        assertEquals(solar, sources.build("Ornn", "descoberta", null, null, "nicho:tanque · mágico").steps.get(0).itemId);
        assertThrows(IllegalArgumentException.class, () -> sources.build("Ornn", "descoberta", null, null, "ranqueada:7"));

        // a fight runs with it in a slot, unsaved
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.name = "fontes";
        sc.duration = 5;
        for (int team = 0; team < 2; team++) {
            ArenaSetup.Slot s = new ArenaSetup.Slot();
            s.team = team;
            s.build = sources.build("Ornn", "descoberta", null, null, "padrao");
            s.minute = 15.0;
            sc.fighters.add(s);
        }
        assertFalse(arena.run(sc).fighters.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void theNaturalProgressionsBuildsAreOffered() {
        List<Map<String, Object>> prog = (List<Map<String, Object>>) sources.options("Ornn").get("progressao");
        for (int i = 0; i < prog.size(); i++) {
            BuildData.Build b = sources.build("Ornn", "progressao", null, null, String.valueOf(i));
            assertNull(b.id);
            assertEquals(((List<Object>) prog.get(i).get("itens")).size(), b.steps.size());
            assertTrue(b.name.contains("progressão natural " + (i + 1)), b.name);
        }
        assertThrows(IllegalArgumentException.class, () -> sources.build("Ornn", "progressao", null, null, "9"));
    }
}
