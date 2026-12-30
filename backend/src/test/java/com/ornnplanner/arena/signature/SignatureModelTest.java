package com.ornnplanner.arena.signature;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 40: the reading of a signature's fights, on numbers written by hand. */
class SignatureModelTest {

    private static Map<String, Double> n(Object... kv) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        }
        return m;
    }

    private static SignatureModel.Settings settings() {
        SignatureModel.Settings s = new SignatureModel.Settings();
        s.seconds = 10;
        s.targetHealth = 2000;
        return s;
    }

    /** 1000 flat physical (half from attacks) and 5% of the target's max health as magic damage over the ten seconds. */
    private static Map<String, Map<String, Double>> cell(double health, double physicalHold) {
        Map<String, Map<String, Double>> c = new LinkedHashMap<>();
        c.put("dano:base", n("fisico", 1000, "magico", 1000, "verdadeiro", 0, "ataques", 500, "habilidades", 1500, "itens", 0, "periodico", 0, "explosao_3s", 1200));
        c.put("dano:dobro", n("fisico", 1000, "magico", 2000, "verdadeiro", 0));
        c.put("dano:ferido", n("fisico", 1000, "magico", 1000, "verdadeiro", 0));
        c.put("dano:dobro_ferido", n("fisico", 1000, "magico", 2000, "verdadeiro", 0));
        c.put("dano:resistente", n("fisico", 500, "magico", 500, "verdadeiro", 0));
        c.put("dano:anda", n("fisico", 500, "magico", 1000, "verdadeiro", 0));
        c.put("dano:avancos", n("fisico", 1000, "magico", 1000, "verdadeiro", 0));
        c.put("dano:foge", n("fisico", 0, "magico", 500, "verdadeiro", 0));
        c.put("abate:nada", n("tempo", 5, "morreu", 1));
        c.put("abate:escudo", n("tempo", 7.5, "morreu", 1));
        c.put("resiste:ataques", n("vida", health));
        for (String t : List.of("fisico", "magico", "verdadeiro")) {
            double raw = "fisico".equals(t) ? physicalHold : 4000;
            c.put("resiste:" + t + "_continuo", n("tempo", 10, "vida", health, "bruto", raw, "sofrido", raw / 2 - 200, "escudo", 200, "cura", 400));
        }
        for (String p : SignatureFights.PATTERNS) {
            c.put("evita:" + p, n("total", 10, "lutando", 8, "fugindo", 3));
        }
        c.put("aliado", n("sozinho", 1000, "sofrido", 700, "escudo", 0, "cura", 100));
        return c;
    }

    @Test
    void theDamageSplitsByTypeAndByWhatItGrowsWith() {
        SignatureModel.Signature s = SignatureModel.read(cell(2000, 4000), settings());
        // 5% of 2000 = 100 magic beside the 1000 physical
        assertEquals(1000 / 1100.0, s.type.get("fisico"), 1e-9);
        assertEquals(100 / 1100.0, s.type.get("magico"), 1e-9);
        assertEquals(100 / 1100.0, s.scale.get("vida_max"), 1e-9);
        assertEquals(2.0, s.burst, 1e-9);        // 60% of it in 3 of 10 seconds
        assertEquals(1.0, s.finishing, 1e-9);
        assertEquals(0.75, s.lands.get("anda"), 1e-9);
        assertEquals(1.5, s.delays.get("escudo"), 1e-9);
    }

    @Test
    void theAttackWeightTakesOnlyBasicAttacksOff() {
        SignatureModel.Settings set = settings();
        set.attackWeight = 0;
        SignatureModel.Signature s = SignatureModel.read(cell(2000, 4000), set);
        assertEquals(500 / 600.0, s.type.get("fisico"), 1e-9);
        assertEquals(0, s.origin.get("ataques"), 1e-9);
    }

    @Test
    void everyGroupOfSharesAddsUpToOne() {
        SignatureModel.Signature s = SignatureModel.read(cell(2000, 4000), settings());
        for (Map<String, Double> m : List.of(s.type, s.scale, s.origin, s.survival)) {
            assertEquals(1, m.values().stream().mapToDouble(v -> v).sum(), 1e-9);
        }
        // of 4000 raw: half cut by the resistances, 400 healed, 200 shielded
        assertEquals(0.5, s.survival.get("resistencias"), 1e-9);
        assertEquals(0.1, s.survival.get("cura"), 1e-9);
        assertEquals(0.05, s.survival.get("escudo"), 1e-9);
        assertEquals(0.2, s.avoidsFighting.get("corpo"), 1e-9);
        assertEquals(0.4, s.guards, 1e-9);
    }

    @Test
    void twoSignaturesMeetWithoutAFight() {
        SignatureModel.Signature soft = SignatureModel.read(cell(2000, 4000), settings());
        SignatureModel.Signature hard = SignatureModel.read(cell(2000, 8000), settings());
        assertTrue(SignatureModel.edge(hard, soft) > 0);
        assertEquals(-SignatureModel.edge(hard, soft), SignatureModel.edge(soft, hard), 1e-9);
        // 100 physical and 10 magic a second against 4000 of each
        assertEquals(4000 / 110.0, SignatureModel.seconds(soft, soft), 1e-9);
        assertEquals(100 / 110.0, SignatureModel.pressure(List.of(soft), soft).get("fisico"), 1e-9);
        assertTrue(SignatureModel.pressure(List.of(soft), hard).get("magico") > 1 / 11.0);
    }

    @Test
    void healthAgainstHealthDamageBuysLessTime() {
        SignatureModel.Signature hitter = SignatureModel.read(cell(2000, 4000), settings());
hitter.rates.values().forEach(r -> r.flat = 0);
        SignatureModel.Signature small = SignatureModel.read(cell(2000, 4000), settings());
        SignatureModel.Signature big = SignatureModel.read(cell(4000, 8000), settings());
        big.holds.replaceAll((k, v) -> 8000.0);
        // twice the health and twice the raw damage held: against % of max health, the same seconds
        assertEquals(SignatureModel.seconds(hitter, small), SignatureModel.seconds(hitter, big), 1e-9);
    }

    @Test
    void thePhraseSaysWhatThePartsSay() {
        SignatureModel.Signature s = SignatureModel.read(cell(2000, 4000), settings());
        assertEquals("91% do dano é físico; quase tudo sai de uma vez.", SignatureModel.phrase(s, false));
        assertEquals("91% of the damage is physical; most of it comes at once.", SignatureModel.phrase(s, true));
    }

    @Test
    void currentAndMissingHealthAreToldApartFromMaxHealth() {
        Map<String, Map<String, Double>> c = cell(2000, 4000);
        // 5% of the current health: full 20,000 and 40,000, then 6,000 and 12,000
        c.put("dano:ferido", n("fisico", 1000, "magico", 300, "verdadeiro", 0));
        c.put("dano:dobro_ferido", n("fisico", 1000, "magico", 600, "verdadeiro", 0));
        SignatureModel.Rate r = SignatureModel.read(c, settings()).rates.get("magico");
        assertEquals(0, r.maxHealth, 1e-9);
        assertEquals(0.005, r.movingHealth, 1e-9);
        // the missing health: nothing on full targets
        c.put("dano:base", n("fisico", 1000, "magico", 0, "verdadeiro", 0));
        c.put("dano:dobro", n("fisico", 1000, "magico", 0, "verdadeiro", 0));
        c.put("dano:ferido", n("fisico", 1000, "magico", 700, "verdadeiro", 0));
        c.put("dano:dobro_ferido", n("fisico", 1000, "magico", 1400, "verdadeiro", 0));
        r = SignatureModel.read(c, settings()).rates.get("magico");
        assertEquals(0, r.maxHealth, 1e-9);
        assertEquals(0.005, r.movingHealth, 1e-9);
    }

    @Test
    void penetrationTakesTheArmorAwayFromWhatTheVictimHolds() {
        Map<String, Map<String, Double>> c = cell(2000, 4000);
        SignatureModel.Signature plain = SignatureModel.read(c, settings());
        assertEquals(0, plain.rates.get("fisico").ignores, 1e-9);     // 100 of armor cut half of it
        c.put("dano:resistente", n("fisico", 1000 / 1.5, "magico", 500, "verdadeiro", 0));
        SignatureModel.Signature pierces = SignatureModel.read(c, settings());
        assertEquals(0.5, pierces.rates.get("fisico").ignores, 1e-9);
        assertTrue(SignatureModel.seconds(pierces, plain) < SignatureModel.seconds(plain, plain));
        assertEquals(100, plain.resistance.get("fisico"), 1e-9);
    }

    @Test
    void aTeamAddsUp() {
        SignatureModel.Signature s = SignatureModel.read(cell(2000, 4000), settings());
        assertEquals(SignatureModel.seconds(s, s) / 5, SignatureModel.seconds(List.of(s, s, s, s, s), s), 1e-9);
    }

    @Test
    void theNextDefenseFollowsTheDamage() {
        Map<String, Double> prices = Map.of("vida", 2.5, "armadura", 20.0, "rm", 20.0);
        SignatureModel.Signature victim = SignatureModel.read(cell(2000, 4000), settings());   // 100 of each resistance
        SignatureModel.Signature hitter = SignatureModel.read(cell(2000, 4000), settings());
        hitter.rates.get("magico").maxHealth = 0;
        Map<String, Double> physical = SignatureModel.closes(List.of(hitter), victim, prices, 1000);
        assertEquals(1.2, physical.get("vida"), 1e-9);          // +400 on 2000
        assertEquals(1.25, physical.get("armadura"), 1e-9);     // +50 on 100 + 100
        assertEquals(1.0, physical.get("rm"), 1e-9);
        // true damage by max health: no stat answers it
        hitter.rates.get("fisico").flat = 0;
        hitter.rates.get("verdadeiro").maxHealth = 0.02;
        SignatureModel.closes(List.of(hitter), victim, prices, 1000).forEach((k, x) -> assertEquals(1.0, x, 1e-9, k));
    }
}
