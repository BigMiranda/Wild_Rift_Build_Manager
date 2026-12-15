package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partidas › Relatórios, the builds as played (pure): core, boots, next items, runes, spells and the glossary. */
class RealBuildReportModelTest {

    /** The lane duels' ten matches; the user (a1) also has a second item, a rune page and spells. */
    static List<RealMatchReportModel.Match> matches() {
        List<RealMatchReportModel.Match> out = RealLaneReportModelTest.matches();
        for (RealMatchReportModel.Match m : out) {
            for (RealMatchReportModel.Player p : m.players) {
                p.archetype = p.cls.equals("Mago") ? "Mago explosivo" : "Lutador";
                if (p.me) {
                    p.items.add(0, "Sapato");
                    p.position.put("Sapato", 2);
                    p.runes.addAll(java.util.Arrays.asList("Eletrocutar", "A", "B", "C", m.id <= 3 ? "D" : "E"));
                    p.runeTree = "Dominação";
                    p.secondaryTree = "Precisão";
                    p.spells.addAll(List.of("Flash", "Incendiar"));
                }
            }
        }
        return out;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theUsersBuildsAreGroupedByChampionAndCore() {
        Map<String, Object> r = RealBuildReportModel.report(matches(), 2, 200);
        List<Map<String, Object>> mine = (List<Map<String, Object>>) ((Map<String, Object>) r.get("voce")).get("campeao");
        // two builds of a1: the staff first (even matches) and the book first (odd ones)
        assertEquals(2, mine.size());
        Map<String, Object> staff = mine.stream().filter(x -> ((List<String>) x.get("nucleo")).get(0).equals("Cajado")).findFirst().orElse(null);
        assertNotNull(staff);
        assertEquals(List.of("Cajado", "Sapato"), staff.get("nucleo"));
        assertEquals("Botas", staff.get("bota"));
        assertEquals(5, staff.get("n"));
        assertEquals(1.0, ((double[]) staff.get("vitoria"))[0], 1e-9);
        // the lane trade: 400 of 500 in the staff matches
        assertEquals(0.8, ((double[]) ((Map<String, Object>) staff.get("rota")).get("troca"))[0], 1e-9);
        List<Map<String, Object>> pages = (List<Map<String, Object>>) staff.get("paginas");
        assertEquals("Eletrocutar", ((List<String>) pages.get(0).get("runas")).get(0));
        assertEquals(List.of("Flash", "Incendiar"), ((List<Map<String, Object>>) staff.get("feiticos")).get(0).get("feiticos"));
        List<Map<String, Object>> games = (List<Map<String, Object>>) staff.get("jogos");
        assertEquals(5, games.size());
        assertEquals(10L, games.get(0).get("partida"));
        // the order of the end screen: the non-boots by place, the boots last
        assertEquals(List.of("Cajado", "Sapato", "Botas"), games.get(0).get("itens"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyPlayersBuildsNeedTheMinimumAndTheGlossaryNamesTheClasses() {
        Map<String, Object> r = RealBuildReportModel.report(matches(), 6, 200);
        List<Map<String, Object>> byCore = (List<Map<String, Object>>) ((Map<String, Object>) r.get("todos")).get("nucleo");
        // the sword core is everyone's but a1's (90 players); a1's two cores have 5 each, below 6
        assertEquals(1, byCore.size());
        assertEquals(90, byCore.get(0).get("n"));
        Map<String, Object> g = (Map<String, Object>) r.get("glossario");
        Map<String, Object> mage = (Map<String, Object>) ((Map<String, Object>) g.get("classes")).get("Mago");
        assertEquals(10, mage.get("n"));
        assertEquals(List.of(List.of("a1", 10)), mage.get("campeoes"));
        Map<String, Object> fighter = (Map<String, Object>) ((Map<String, Object>) g.get("arquetipos")).get("Lutador");
        assertTrue(((List<List<Object>>) fighter.get("itens")).contains(List.of("Espada", 90)));
    }
}
