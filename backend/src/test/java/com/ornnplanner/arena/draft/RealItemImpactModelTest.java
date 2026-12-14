package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partidas › Relatórios, the items' impact (pure): holders against the same class, the situations, the simulations. */
class RealItemImpactModelTest {

    /**
     * Ten matches. Ally a1 (class Mago) holds "Cajado" as its first item in the even matches and "Livro" otherwise; with
     * "Cajado" it deals 300 more to each enemy. The enemies buy armor in the first five matches and magic resistance in
     * the rest. Everyone else deals 100 to each enemy.
     */
    static List<RealMatchReportModel.Match> matches() {
        List<RealMatchReportModel.Match> out = new ArrayList<>();
        for (int id = 1; id <= 10; id++) {
            RealMatchReportModel.Match m = new RealMatchReportModel.Match();
            m.id = id;
            m.minutes = 10 + id;
            for (int team = 0; team < 2; team++) {
                for (int n = 1; n <= 5; n++) {
                    RealMatchReportModel.Player p = new RealMatchReportModel.Player();
                    p.key = (team == 0 ? "a" : "i") + n;
                    p.team = team;
                    p.champion = p.key;
                    p.cls = p.key.equals("a1") ? "Mago" : "Lutador";
                    p.won = team == 0;
                    p.gold = 10000.0;
                    String item = p.key.equals("a1") ? (id % 2 == 0 ? "Cajado" : "Livro") : "Espada";
                    p.items.add(item);
                    p.items.add("Botas");
                    p.position.put(item, 1);
                    p.position.put("Botas", 0);
                    p.kind.put(item, p.key.equals("a1") ? "dano_magico" : "dano_fisico");
                    if (team == 1) {
                        p.armorGold = id <= 5 ? 800 : 0;
                        p.mrGold = id <= 5 ? 0 : 800;
                    }
                    m.players.add(p);
                }
            }
            for (RealMatchReportModel.Player p : m.players) {
                for (RealMatchReportModel.Player e : m.players) {
                    if (e.team != p.team) {
                        double d = p.key.equals("a1") && p.items.contains("Cajado") ? 400 : 100;
                        p.dealtTo.put(e.key, d);
                        e.takenFrom.put(p.key, d);
                        e.preFrom.put(p.key, d * 2);
                    }
                }
                p.dealtTypes.put("fisico", 600.0);
                p.dealtTypes.put("magico", 400.0);
            }
            out.add(m);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> item(Map<String, Object> report, String name) {
        for (Map<String, Object> r : (List<Map<String, Object>>) report.get("itens")) {
            if (name.equals(r.get("item"))) {
                return r;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> metric(Map<String, Object> item, String metric) {
        return (Map<String, Object>) ((Map<String, Object>) item.get("metricas")).get(metric);
    }

    @Test
    @SuppressWarnings("unchecked")
    void anItemIsReadAgainstTheSameClassWithoutIt() {
        RealMatchReportModel.Settings s = new RealMatchReportModel.Settings();
        s.minImpact = 3;
        s.minImpactCell = 2;
        Map<String, Object> report = RealItemImpactModel.history(matches(), s, new RealItemImpactModel.Cuts());
        Map<String, Object> staff = item(report, "Cajado");
        assertNotNull(staff);
        assertEquals(5, staff.get("n"));
        assertEquals("dano_magico", staff.get("tipo"));
        Map<String, Object> all = (Map<String, Object>) metric(staff, "dano").get("geral");
        double[] effect = (double[]) all.get("efeito");
        // with the staff a1 deals 2000 of the team's 4000 (0.5); with the book 500 of 2500 (0.2)
        assertEquals(0.3, effect[0], 1e-3);
        assertTrue(effect[1] > 0);
        // the book is the mirror: the staff's holders are its comparison
        double[] book = (double[]) ((Map<String, Object>) metric(item(report, "Livro"), "dano").get("geral")).get("efeito");
        assertEquals(-effect[0], book[0], 1e-3);
        // the first five matches the enemy bought armor, the rest magic resistance: two situations of the staff
        Map<String, Object> resist = (Map<String, Object>) metric(staff, "dano").get("resistencia_inimiga");
        assertTrue(resist.containsKey("armadura"));
        assertTrue(resist.containsKey("magica"));
        assertFalse(resist.containsKey("equilibrada"));
        // the item's place in the order: first for every holder; the boots never have one
        Map<String, Object> place = (Map<String, Object>) metric(staff, "dano").get("posicao");
        assertEquals(5, ((Map<String, Object>) place.get("1-2")).get("n"));
        // an item every player of its class holds has no one to be compared with: no reading
        assertNull(item(report, "Espada"));
        assertNull(item(report, "Botas"));
    }

    @Test
    void theTercilesSplitInThirds() {
        double[] cut = RealItemImpactModel.terciles(List.of(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, Double.NaN));
        assertEquals(3.0, cut[0]);
        assertEquals(5.0, cut[1]);
        assertEquals("curta", RealItemImpactModel.third(2.5, cut, List.of("curta", "media", "longa")));
        assertEquals("longa", RealItemImpactModel.third(5.0, cut, List.of("curta", "media", "longa")));
        assertNull(RealItemImpactModel.third(Double.NaN, cut, List.of("curta", "media", "longa")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theSimulationsAreReadInTheSameSituations() {
        RealMatchReportModel.Settings s = new RealMatchReportModel.Settings();
        s.minImpactCell = 2;
        List<RealItemImpactModel.SimItem> sims = new ArrayList<>();
        for (int id = 2; id <= 10; id += 2) {
            RealItemImpactModel.SimItem x = new RealItemImpactModel.SimItem();
            x.match = id;
            x.player = "a1";
            x.item = "Cajado";
            x.damage = id <= 5 ? 10 : 30;
            x.taken = 0;
            x.advantage = 0.02;
            sims.add(x);
        }
        Map<String, Object> report = RealItemImpactModel.simulated(matches(), sims, s, new RealItemImpactModel.Cuts());
        Map<String, Object> staff = item(report, "Cajado");
        assertEquals(5, staff.get("n"));
        double[] all = (double[]) ((Map<String, Object>) metric(staff, "dano").get("geral")).get("efeito");
        assertEquals(22.0, all[0], 1e-9);
        Map<String, Object> resist = (Map<String, Object>) metric(staff, "dano").get("resistencia_inimiga");
        assertEquals(10.0, ((double[]) ((Map<String, Object>) resist.get("armadura")).get("efeito"))[0], 1e-9);
        assertEquals(30.0, ((double[]) ((Map<String, Object>) resist.get("magica")).get("efeito"))[0], 1e-9);
    }

    @Test
    void theRelativeDifferenceIsInPercentOfTheValueWithTheItem() {
        assertEquals(25.0, RealItemSimService.relative(1000.0, 750.0));
        assertNull(RealItemSimService.relative(0.0, 10.0));
        assertNull(RealItemSimService.relative(null, 10.0));
    }
}
