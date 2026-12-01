package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 23, part 2: "Qual a melhor forma de jogar agora?" in mounted situations (a fresh database, no meta). */
@SpringBootTest(properties = {"server.port=0", "planner.meta-path=./target/sem-meta/meta.json"})
class SituationServiceTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("situation").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    SituationService situations;
    @Autowired
    ArenaService arena;
    @Autowired
    PlannerService planner;

    private List<Long> items(String... names) {
        List<Long> out = new ArrayList<>();
        for (String n : names) {
            out.add(planner.itemViews().stream().filter(i -> n.equals(i.name)).findFirst().orElseThrow(() -> new AssertionError(n)).id);
        }
        return out;
    }

    private SituationService.Player p(String champion, int team, double x, double y, int level, List<Long> items) {
        SituationService.Player p = new SituationService.Player();
        p.champion = champion;
        p.team = team;
        p.x = x;
        p.y = y;
        p.level = level;
        p.items = items;
        return p;
    }

    /** The middle of the map (the river, far from the towers). */
    private double[] middle() {
        // the mid lane's duel spot (a free spot of the map, between the towers)
        return com.ornnplanner.arena.rift.RiftTemplates.laneDuel(arena.riftMap(), "meio", 0)[0];
    }

    private int at(SituationService.Answer a, String key) {
        for (int i = 0; i < a.options.size(); i++) {
            if (a.options.get(i).key.equals(key)) {
                return i;
            }
        }
        return 99;
    }

    @Test
    void oneAgainstThreeFarFromTheTowerWithBaronIn40Seconds() {
        double[] m = middle();
        SituationService.Request r = new SituationService.Request();
        List<Long> strong = items("Cutelo Negro", "Dança da Morte", "Sinal de Sterak", "Passos de Mercúrio");
        r.players.add(p("Ornn", 0, m[0], m[1], 9, items("Cinto do Gigante")));
        r.players.get(0).hp = 0.5;
        r.players.add(p("Darius", 1, m[0] + 250, m[1], 13, strong));
        r.players.add(p("Garen", 1, m[0] + 250, m[1] + 200, 13, strong));
        r.players.add(p("Jinx", 1, m[0] + 450, m[1] - 150, 13, items("Gume do Infinito", "Mata-Cráquens", "Grevas do Berserker")));
        r.ally = 0;
        r.second = 620;            // Baron at 11:00, in 40 s
        r.taken.put("dragao", 500.0);   // the dragon taken at 8:20 (back at 12:35) and the Herald at 7:30:
        r.taken.put("arauto", 450.0);   // Baron is the next objective
        r.seeds = 2;
        SituationService.Answer a = situations.evaluate(r);
        int best = Math.min(at(a, "morrer_rapido"), at(a, "enrolar"));
        assertTrue(best < at(a, "lutar"), a.options.stream().map(o -> o.key + " " + Math.round(o.value)).collect(java.util.stream.Collectors.toList()).toString());
        assertTrue(a.options.stream().filter(o -> o.key.equals("morrer_rapido")).findFirst().orElseThrow().why.contains("barao"));
    }

    @Test
    void oneOnOneWithAnItemLeadFights() {
        double[] m = middle();
        SituationService.Request r = new SituationService.Request();
        r.players.add(p("Darius", 0, m[0], m[1], 13, items("Cutelo Negro", "Dança da Morte", "Sinal de Sterak", "Passos de Mercúrio")));
        r.players.add(p("Garen", 1, m[0] + 300, m[1], 8, items("Botas da Velocidade")));
        r.ally = 0;
        r.second = 900;
        r.seeds = 2;
        SituationService.Answer a = situations.evaluate(r);
        assertTrue(at(a, "lutar") < at(a, "fugir"), a.options.stream().map(o -> o.key + " " + Math.round(o.value)).collect(java.util.stream.Collectors.toList()).toString());
    }

    @Test
    void anEnemyCarryAndAnAllyWithoutEscapeConsidersDyingToTheTower() {
        double[] m = middle();
        SituationService.Request r = new SituationService.Request();
        r.players.add(p("Ornn", 0, m[0], m[1], 8, items("Cinto do Gigante")));
        r.players.get(0).hp = 0.25;
        r.players.get(0).noFlash = true;
        SituationService.Player carry = p("Jinx", 1, m[0] + 350, m[1], 12, items("Gume do Infinito", "Mata-Cráquens", "Grevas do Berserker"));
        carry.kills = 0;
        r.players.add(carry);
        r.players.add(p("Darius", 1, m[0] + 200, m[1] + 150, 12, items("Cutelo Negro", "Dança da Morte", "Passos de Mercúrio")));
        r.ally = 0;
        r.second = 840;
        r.seeds = 2;
        SituationService.Answer a = situations.evaluate(r);
        SituationService.Option tower = a.options.stream().filter(o -> o.key.equals("morrer_torre")).findFirst().orElseThrow();
        assertTrue(tower.applies, tower.why + " | " + a.options.stream().map(o -> o.key + " " + o.measures).collect(java.util.stream.Collectors.toList()));
        assertTrue(tower.why.contains("abate"), tower.why);
    }
}
