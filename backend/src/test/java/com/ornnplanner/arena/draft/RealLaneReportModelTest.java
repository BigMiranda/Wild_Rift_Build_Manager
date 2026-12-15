package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partidas › Relatórios, the lane duels (pure): each player against its lane opponent, by what each side brought. */
class RealLaneReportModelTest {

    /** The item impact's ten matches, each ally facing the enemy of the same number; a1 is the user. */
    static List<RealMatchReportModel.Match> matches() {
        List<RealMatchReportModel.Match> out = RealItemImpactModelTest.matches();
        for (RealMatchReportModel.Match m : out) {
            for (RealMatchReportModel.Player p : m.players) {
                p.laneOpponent = (p.team == 0 ? "i" : "a") + p.key.substring(1);
                p.me = p.key.equals("a1");
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> row(Map<String, Object> report, String who, String kind, String mine, String theirs) {
        for (Map<String, Object> r : (List<Map<String, Object>>) ((Map<String, Object>) report.get(who)).get(kind)) {
            if (mine.equals(r.get("meu")) && theirs.equals(r.get("deles"))) {
                return r;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> measure(Map<String, Object> row, String m) {
        return (Map<String, Object>) ((Map<String, Object>) row.get("medidas")).get(m);
    }

    @Test
    void aChampionIsReadAgainstTheEvenDuel() {
        Map<String, Object> r = RealLaneReportModel.report(matches(), 2, 300);
        assertEquals(100, r.get("duelos"));
        assertEquals(10, r.get("seus_duelos"));
        Map<String, Object> a1 = row(r, "todos", "campeao|campeao", "a1", "i1");
        assertNotNull(a1);
        assertEquals(10, a1.get("n"));
        // 400 of 500 traded in the five matches with "Cajado", 100 of 200 in the others
        double[] trade = (double[]) measure(a1, "troca").get("valor");
        assertEquals(0.65, trade[0], 1e-9);
        assertEquals(0.15, ((double[]) measure(a1, "troca").get("efeito"))[0], 1e-9);
        assertEquals(1.0, ((double[]) measure(a1, "vitoria").get("valor"))[0], 1e-9);
        // the duel seen from the other side is its mirror
        Map<String, Object> i1 = row(r, "todos", "campeao|campeao", "i1", "a1");
        assertEquals(0.35, ((double[]) measure(i1, "troca").get("valor"))[0], 1e-9);
        assertEquals(0.0, ((double[]) measure(i1, "vitoria").get("valor"))[0], 1e-9);
    }

    @Test
    void anItemIsReadAgainstTheSameClassWithoutIt() {
        Map<String, Object> r = RealLaneReportModel.report(matches(), 2, 300);
        Map<String, Object> staff = row(r, "todos", "item|campeao", "Cajado", "i1");
        assertNotNull(staff);
        assertEquals(5, staff.get("n"));
        Map<String, Object> trade = measure(staff, "troca");
        assertEquals(0.8, ((double[]) trade.get("valor"))[0], 1e-9);
        // the other Mago duels against i1 are the "Livro" matches: 50% of the trade
        assertEquals(0.5, ((double[]) trade.get("sem"))[0], 1e-9);
        assertEquals(0.3, ((double[]) trade.get("efeito"))[0], 1e-9);
        // an item nobody of its class went without has no comparison
        Map<String, Object> sword = row(r, "todos", "item|classe", "Espada", "Lutador");
        assertNotNull(sword);
        assertNull(measure(sword, "troca").get("efeito"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theUsersOwnDuelsAndTheMinimum() {
        List<RealMatchReportModel.Match> ms = matches();
        // a lane opponent on the same team, or none, is no duel
        ms.get(0).players.get(1).laneOpponent = "a3";
        ms.get(0).players.get(2).laneOpponent = null;
        Map<String, Object> r = RealLaneReportModel.report(ms, 2, 300);
        assertEquals(98, r.get("duelos"));
        Map<String, Object> mine = row(r, "voce", "campeao|campeao", "a1", "i1");
        assertEquals(10, mine.get("n"));
        assertNull(row(r, "voce", "campeao|campeao", "a2", "i2"));
        // a kills tooltip not read leaves the kill balance out of that duel only
        ms.get(1).players.get(0).killsRead = false;
        Map<String, Object> partial = RealLaneReportModel.report(ms, 2, 300);
        assertEquals(9, measure(row(partial, "voce", "campeao|campeao", "a1", "i1"), "abates").get("n"));
        assertEquals(10, measure(row(partial, "voce", "campeao|campeao", "a1", "i1"), "troca").get("n"));
        // with a minimum of 11 duels, no matchup between all players shows; the user's own keep a minimum of 1
        Map<String, Object> strict = RealLaneReportModel.report(ms, 11, 300);
        assertTrue(((List<?>) ((Map<String, Object>) strict.get("todos")).get("campeao|campeao")).isEmpty());
        assertNotNull(row(strict, "voce", "campeao|campeao", "a1", "i1"));
    }
}
