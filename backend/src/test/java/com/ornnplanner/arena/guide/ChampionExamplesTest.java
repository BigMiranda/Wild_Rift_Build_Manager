package com.ornnplanner.arena.guide;

import com.ornnplanner.engine.BuildData;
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
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 39: penetration, resistance reduction and damage types in "tem", the examples behind them, and moments in a guide. */
@SpringBootTest(properties = {"server.port=0"})
class ChampionExamplesTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("exemplos");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    ChampionExamples examples;

    @Autowired
    GuideService guides;

    @Autowired
    com.ornnplanner.service.PlannerService planner;

    private Map<String, Long> ids() {
        Map<String, Long> ids = new LinkedHashMap<>();
        planner.itemViews().forEach(i -> ids.put(i.name, i.id));
        return ids;
    }

    @Test
    void everyTraitSaysWhereItComesFrom() {
        List<ChampionExamples.Example> all = examples.all();
        assertTrue(all.size() > 100);
        for (ChampionExamples.Example x : all) {
            for (String k : x.tem) {
                if (!"linha_de_frente".equals(k) && !"split".equals(k)) {
                    assertFalse(x.motivos.getOrDefault(k, List.of()).isEmpty(), x.campeao + " tem " + k + " sem motivo");
                }
            }
        }
    }

    /** What the game's text gives (the kit alone, no item): read against the abilities' texts of the seed. */
    @Test
    void theKitsPenetrationAndReductionComeFromTheTexts() {
        Map<String, List<String>> byKit = new LinkedHashMap<>();
        for (String k : List.of("pen_pct", "red_pct", "red_fixa")) {
            byKit.put(k, examples.all().stream()
                    .filter(x -> x.motivos.getOrDefault(k, List.of()).stream().anyMatch(e -> "habilidade".equals(e.onde)))
                    .map(x -> x.campeao).sorted().collect(Collectors.toList()));
        }
        assertEquals(List.of("Ambessa", "Darius", "K'Sante", "Mordekaiser", "Nilah", "Pantheon", "Yasuo"), byKit.get("pen_pct"));
        assertEquals(List.of("Evelynn", "Garen", "Jarvan IV", "Jayce", "Kayle", "Kog'Maw", "Nasus", "Olaf", "Rell", "Renekton", "Rumble", "Sion", "Vi"),
                byKit.get("red_pct"));
        assertEquals(List.of("Corki", "Rell", "Rengar"), byKit.get("red_fixa"));
    }

    @Test
    void theTemConditionsReadTheAttributes() {
        Guide.Context ctx = new Guide.Context();
        ctx.laneOpponent = guides.enemyOfChampion("Darius");
        ctx.enemies.add(ctx.laneOpponent);
        Guide.Condition c = new Guide.Condition();
        c.type = "adversario_mecanica";
        c.value = "red_fixa,pen_pct";
        assertTrue(Guide.holds(c, ctx));
        c.value = "red_fixa";
        assertFalse(Guide.holds(c, ctx));
        c.type = "inimigos_mecanica";
        c.value = "dano_fisico";
        assertTrue(Guide.holds(c, ctx));
        assertEquals("inimigos com dano físico", Guide.describe(c));
        c.value = "dano_magico";
        assertFalse(Guide.holds(c, ctx));
    }

    /** Smite only for who is played mostly in the jungle: a laner's matches spread over several pairs. */
    @Test
    void smiteNeedsMoreThanHalfOfTheMatches() {
        List<String> smite = List.of("Flash", "Golpear");
        List<String> ignite = List.of("Flash", "Incendiar");
        List<String> exhaust = List.of("Exaustão", "Flash");
        List<String> ghostSmite = List.of("Fantasma", "Golpear");
        assertEquals(ignite, ChampionExamples.pair(Map.of(smite, 6, ignite, 6, exhaust, 4)));   // the most used pair, not a majority
        assertEquals(ignite, ChampionExamples.pair(Map.of(smite, 4, ignite, 3, exhaust, 1)));   // half is not enough
        assertEquals(smite, ChampionExamples.pair(Map.of(smite, 5, ignite, 3, exhaust, 1)));
        assertEquals(smite, ChampionExamples.pair(Map.of(smite, 4, ghostSmite, 3, ignite, 5)));   // two jungle pairs against one of lane
        assertEquals(null, ChampionExamples.pair(null));
        assertEquals(null, ChampionExamples.pair(Map.of()));
    }

    private static Guide.Node node(String decision) {
        Guide.Node n = new Guide.Node();
        n.decision = decision;
        return n;
    }

    private static Guide.Node buy(long id) {
        Guide.Node n = node("item");
        n.itemId = id;
        return n;
    }

    /** A moment and a sale go to the path's build in their places; the edited build's choices go with them. */
    @Test
    void aMomentHoldsThePurchaseAfterItAndTheMinuteConditionsSeeIt() {
        Map<String, Long> ids = ids();
        long first = ids.get("Coração de Aço");
        long second = ids.get("Força da Natureza");
        long late = ids.get("Égide de Fogo Solar");
        Guide.Node moment = node("momento");
        moment.atMinute = 16.0;
        Guide.Node sale = node("venda");
        sale.sells = first;
        Guide.Node setup = node("ajustes");
        setup.setup = Map.of("nome", "editada", "championSetup", Map.of("skillOrder", List.of(3, 1, 2)));
        Guide.Node cond = new Guide.Node();
        cond.kind = "condicao";
        cond.cond = new Guide.Condition();
        cond.cond.type = "minuto";
        cond.cond.number = 16.0;
        cond.then.add(buy(late));
        GuideService.View g = new GuideService.View();
        g.unitCode = "ORNN";
        g.nodes = new ArrayList<>(List.of(setup, buy(first), moment, buy(second), sale, cond));
        BuildData.Build base = new BuildData.Build();
        base.unitCode = "ORNN";
        base.goldPerMin = 700;
        base.xpPerMin = 700;
        base.steps = new ArrayList<>();

        BuildData.Build path = (BuildData.Build) guides.linear(g, base).stream()
                .filter(p -> ((List<?>) p.get("ordem")).contains(late)).findFirst().orElseThrow().get("build");
        assertEquals(List.of("null:" + first, "moment:null", "null:" + second, "sell:" + first, "null:" + late),
                path.steps.stream().map(s -> s.kind + ":" + s.itemId).collect(Collectors.toList()));
        assertEquals(List.of(3, 1, 2), path.championSetup.skillOrder);

        // the reading: the second purchase waits for minute 16, so "a partir dos 16 min" holds right after it
        GuideService.Match m = new GuideService.Match();
        m.build = base;
        assertEquals(List.of(first, second, late), guides.resolve(g, m).order);
        g.nodes.remove(moment);
        assertEquals(List.of(first, second), guides.resolve(g, m).order);
    }
}
