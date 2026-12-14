package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Partidas › Relatórios, pure: the pairs' parts of the victims' damage taken, the compositions and the builds' tables. */
class RealMatchReportModelTest {

    /** A match: a1..a5 against i1..i5; i1 does 60% of what each ally takes, the others 10%; the allies deal physical damage. */
    static RealMatchReportModel.Match match(long id, boolean allyWins, double physicalShare) {
        RealMatchReportModel.Match m = new RealMatchReportModel.Match();
        m.id = id;
        for (int team = 0; team < 2; team++) {
            for (int n = 1; n <= 5; n++) {
                RealMatchReportModel.Player p = new RealMatchReportModel.Player();
                p.key = (team == 0 ? "a" : "i") + n;
                p.team = team;
                p.champion = (team == 0 ? "Aliado" : "Inimigo") + n;
                p.cls = "Tanque";
                p.won = (team == 0) == allyWins;
                p.me = p.key.equals("a1");
                p.archetype = n == 1 ? "Tanque" : "Lutador";
                p.items.add(n == 1 ? "Armadura" : "Espada");
                m.players.add(p);
            }
        }
        for (RealMatchReportModel.Player p : m.players) {
            for (RealMatchReportModel.Player e : m.players) {
                if (e.team == p.team) {
                    continue;
                }
                double part = e.key.equals("i1") ? 600 : p.team == 1 ? 250 : 100;
                p.takenFrom.put(e.key, part);
                p.preFrom.put(e.key, part * 2);
                e.dealtTo.put(p.key, part);
            }
            p.dealtTypes.put("fisico", 1000 * physicalShare);
            p.dealtTypes.put("magico", 1000 * (1 - physicalShare));
        }
        m.players.get(5).killsOf.put("a1", 2.0);
        return m;
    }

    @Test
    void theAttackerWhoDoesMostOfAVictimsDamageTakenComesFirst() {
        RealMatchReportModel.Settings s = new RealMatchReportModel.Settings();
        List<Map<String, Object>> pairs = RealMatchReportModel.pairs(List.of(match(1, true, 0.8), match(2, false, 0.8)), s);
        Map<String, Object> top = pairs.get(0);
        assertEquals("Inimigo1", top.get("atacante"));
        assertEquals(2, top.get("n"));
        double[] part = (double[]) top.get("parte_real");
        assertEquals(0.6, part[0], 1e-9, "600 of 1000");
        assertEquals(0.2, (double) top.get("esperado"), 1e-9);
        assertEquals(0.4, ((double[]) top.get("impacto"))[0], 1e-9);
        assertEquals(0.5, ((double[]) top.get("vitoria"))[0], 1e-9, "one match each way");
        List<Map<String, Object>> me = RealMatchReportModel.againstMe(List.of(match(1, true, 0.8)), s);
        Map<String, Object> worst = me.get(0);
        assertEquals("Inimigo1", worst.get("atacante"));
        assertEquals(RealMatchReportModel.ME, worst.get("alvo"));
        assertEquals(2.0, ((double[]) worst.get("abates"))[0], 1e-9);
    }

    @Test
    void theCompositionIsTheEnemysDamageByType() {
        RealMatchReportModel.Settings s = new RealMatchReportModel.Settings();
        RealMatchReportModel.Match phys = match(1, true, 0.8);
        assertEquals("fisica", RealMatchReportModel.comp(phys, phys.players.get(0), s));
        RealMatchReportModel.Match magic = match(2, true, 0.3);
        assertEquals("magica", RealMatchReportModel.comp(magic, magic.players.get(0), s));
        RealMatchReportModel.Match mixed = match(3, true, 0.58);
        assertEquals("mista", RealMatchReportModel.comp(mixed, mixed.players.get(0), s));
        RealMatchReportModel.Match none = match(4, true, 0.5);
        none.players.forEach(p -> p.dealtTypes.clear());
        assertNull(RealMatchReportModel.comp(none, none.players.get(0), s));
    }

    @Test
    @SuppressWarnings("unchecked")
    void theArchetypesAreReadPerComposition() {
        RealMatchReportModel.Settings s = new RealMatchReportModel.Settings();
        s.minArchetype = 2;
        List<RealMatchReportModel.Match> ms = List.of(match(1, true, 0.8), match(2, true, 0.8), match(3, false, 0.3));
        List<Map<String, Object>> rows = RealMatchReportModel.archetypes(ms, s);
        Map<String, Object> fighter = rows.get(0);
        assertEquals("Lutador", fighter.get("arquetipo"), "eight players a match");
        Map<String, Object> all = (Map<String, Object>) fighter.get("todas");
        assertEquals(24, all.get("n"));
        assertEquals(0.5, ((double[]) all.get("passa"))[0], 1e-9, "half of the damage gets through");
        Map<String, Object> comps = (Map<String, Object>) fighter.get("composicoes");
        assertTrue(comps.containsKey("fisica") && comps.containsKey("magica"));
    }
}
