package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The pause's readings on made-up matches: what is there is found, and nothing is said of chance. */
class StageReportModelTest {

    private static final String[] LANES = {"Barao", "Selva", "Meio"};
    private static final double[] PARTS = {0.5, 0.2, 0.3};

    /** Three against three; `hunter` is the enemy mid when the match is one of its own, and hits the user harder. */
    private static List<RealMatchReportModel.Match> matches(int n, boolean hunts) {
        List<RealMatchReportModel.Match> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            RealMatchReportModel.Match m = new RealMatchReportModel.Match();
            m.id = i;
            boolean hunted = i % 4 == 0;
            for (int team = 0; team < 2; team++) {
                for (int l = 0; l < 3; l++) {
                    RealMatchReportModel.Player p = new RealMatchReportModel.Player();
                    p.key = team + "." + l;
                    p.team = team;
                    p.lane = LANES[l];
                    p.laneOpponent = 1 - team + "." + l;
                    p.cls = l == 2 ? "Mago" : "Lutador";
                    p.champion = team == 1 && l == 2 && hunted ? "Caçador" : "C" + team + l;
                    p.me = team == 0 && l == 0;
                    p.won = (i + team) % 2 == 0;
                    p.healthGold = i * 10;
                    p.items.add(team == 1 && l == 2 && hunted ? "Item forte" : "Item comum");
                    for (int e = 0; e < 3; e++) {
                        double noise = 1 + 0.1 * Math.sin(i * 7 + e * 3 + l);
                        double more = hunts && team == 0 && hunted && e == 2 ? 2 : 1;
                        p.preFrom.put(1 - team + "." + e, 1000 * PARTS[(e - l + 3) % 3] * noise * more);
                    }
                    m.players.add(p);
                }
            }
            out.add(m);
        }
        return out;
    }

    private static Map<String, Object> report(boolean hunts) {
        return StageReportModel.report(matches(100, hunts), Map.of(), (c, l) -> false, i -> true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theRivalAndTheOneWhoHuntsAreFound() {
        Map<String, Object> r = report(true);
        Map<String, Object> lanes = (Map<String, Object>) r.get("rotas");
        assertEquals("Barao", lanes.get("rota"));
        assertEquals(100, lanes.get("n"));
        Map<String, Object> first = ((List<Map<String, Object>>) lanes.get("de")).get(0);
        assertEquals("Barao", first.get("rota"));
        assertEquals(true, first.get("rival"));
        List<Map<String, Object>> out = (List<Map<String, Object>>) r.get("fora");
        assertEquals(1, out.size());
        assertEquals("Caçador", out.get(0).get("campeao"));
        assertEquals(25, out.get(0).get("n"));
        assertTrue((Double) out.get(0).get("parte") > (Double) out.get(0).get("usual"));
        assertEquals("Item forte", ((List<Map<String, Object>>) r.get("itensDano")).get(0).get("item"));
    }

    @Test
    void withNothingToFindNothingIsSaid() {
        Map<String, Object> r = report(false);
        assertEquals(List.of(), r.get("fora"));
        assertEquals(List.of(), r.get("itensDano"));
        assertEquals(List.of(), r.get("itensVitoria"));
        assertEquals(Map.of(), StageReportModel.report(List.of(), Map.of(), (c, l) -> false, i -> true).get("rotas"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void whoAlsoPlaysTheUsersLaneIsNotCalledAnOutsider() {
        assertEquals(List.of(), ((List<Object>) StageReportModel.report(matches(100, true), Map.of(), (c, l) -> "Caçador".equals(c), i -> true).get("fora")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void anItemThatWinsSaysWhetherItMayBeLuck() {
        Map<String, Object> sure = Map.of("item", "A", "metricas", Map.of("vitoria", Map.of("posicao", Map.of("1-2", Map.of("n", 90, "portadores", 0.7, "efeito", new double[]{0.2, 0.05})))));
        Map<String, Object> luck = Map.of("item", "B", "metricas", Map.of("vitoria", Map.of("posicao", Map.of("1-2", Map.of("n", 60, "portadores", 0.6, "efeito", new double[]{0.1, 0.06})))));
        Map<String, Object> part = Map.of("item", "Componente", "metricas", sure.get("metricas"));
        List<Map<String, Object>> out = (List<Map<String, Object>>) StageReportModel.report(List.of(), Map.of("itens", List.of(luck, part, sure)), (c, l) -> false, i -> !"Componente".equals(i)).get("itensVitoria");
        assertEquals(List.of("A", "B"), List.of(out.get(0).get("item"), out.get(1).get("item")));
        assertEquals(List.of(true, false), List.of(out.get(0).get("certo"), out.get(1).get("certo")));
    }
}
