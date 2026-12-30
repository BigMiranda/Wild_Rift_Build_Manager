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

    /**
     * The browser reads the packed signatures with its own copy of the formulas (frontend/src/signature.js): the same
     * numbers, checked by {@code npm test} on this fixture. Written again with {@code -Dsignature.fixture.write=true}.
     */
    @Test
    @SuppressWarnings("unchecked")
    void theBrowserReadsTheSameNumbers() throws Exception {
        SignatureModel.Settings set = settings();
        set.attackWeight = 0.15;
        SignatureModel.Signature a = SignatureModel.read(cell(2000, 4000), set);
        SignatureModel.Signature b = SignatureModel.read(cell(3500, 9000), set);
        Map<String, Double> prices = Map.of("vida", 2.67, "armadura", 20.0, "rm", 18.0);
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("inimigos", List.of(SignatureItems.pack(a), SignatureItems.pack(b)));
        f.put("eu", SignatureItems.pack(b));
        f.put("precos", new java.util.TreeMap<>(prices));
        f.put("pressao", SignatureModel.pressure(List.of(a, b), b));
        f.put("fecha", SignatureModel.closes(List.of(a, b), b, prices, 1000));
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        java.nio.file.Path file = java.nio.file.Paths.get("../frontend/test/assinatura-paridade.json");
        if (Boolean.getBoolean("signature.fixture.write")) {
            java.nio.file.Files.write(file, json.writerWithDefaultPrettyPrinter().writeValueAsBytes(f));
        }
        assertEquals(json.readTree(java.nio.file.Files.readAllBytes(file)), json.readTree(json.writeValueAsBytes(f)));
    }

    @Test
    void anOrderIsConfirmedOnlyWhenTheFightsAgree() {
        java.util.List<SignatureItems.Gain> agree = new java.util.ArrayList<>();
        java.util.List<SignatureItems.Gain> against = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            for (int side = 0; side < 2; side++) {
                SignatureItems.Gain g = new SignatureItems.Gain();
                g.item = "item " + i;
                g.predicted = i;
                for (int o = 0; o < 12; o++) {
                    double x = (side == 0 ? i : 10 - i) + 0.3 * ((o * 7 + i * 5) % 3);
                    g.fought.add(x);
                    g.first.add(x);
                    g.second.add(x + 0.1);
                }
                (side == 0 ? agree : against).add(g);
            }
        }
        SignatureItems.Verdict yes = SignatureItems.judge(agree, 0.5, 2.5, 3);
        assertTrue(yes.confirmed && yes.best > 0 && yes.agreement > 0.9, yes.agreement + " " + yes.z);
        assertTrue(!SignatureItems.judge(against, 0.5, 2.5, 3).confirmed);
        assertTrue(!SignatureItems.judge(agree.subList(0, 3), 0.5, 2.5, 3).confirmed, "too few items say nothing");
    }

    @Test
    void aStackingItemByTheOwnersGold() {
        java.util.List<RealSignatureService.Read> reads = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            reads.add(new RealSignatureService.Read("Coração de Aço", 100 * (i / 10 + 1), 0.8 + i * 0.01, i == 29));
        }
        reads.add(new RealSignatureService.Read("Raro", 5, 1, false));
        Map<String, Object> out = RealSignatureService.summary(reads);
        assertEquals(java.util.Set.of("Coração de Aço"), out.keySet(), "an item with few matches is left out");
        Map<?, ?> m = (Map<?, ?>) out.get("Coração de Aço");
        assertEquals(List.of(30, "Vida ganha", 100L, 200L, 300L, Map.of("jogos", 1, "mediana", 300L)),
                List.of(m.get("jogos"), m.get("rotulo"), m.get("atras"), m.get("igual"), m.get("na_frente"), m.get("minhas")));
    }

    /** Two attackers on one victim, for five matches; the marksman's A Coletora adds 7,000 of true damage that never was. */
    @Test
    void theTypeOfTheDamageCountedInRealMatches() {
        Map<String, Object> victim = Map.of("dicas", Map.of(
                "dano_sofrido", Map.of("Dano pré-mitigação sofrido", Map.of("linhas", List.of(
                        Map.of("jogador", "i1", "valor", 10000, "dano", Map.of("fisico", 3000, "magico", 0, "verdadeiro", 7000)),
                        Map.of("jogador", "i2", "valor", 4000, "dano", Map.of("fisico", 1000, "magico", 3000, "verdadeiro", 0))))),
                "geral", Map.of("Total de dano sofrido", Map.of("linhas", List.of()))));
        List<RealSignatureService.Player> match = List.of(
                new RealSignatureService.Player("a1", "Ornn", victim, true),
                new RealSignatureService.Player("i1", "Jinx", Map.of("equipamento", Map.of("itens", List.of(Map.of("nome", "A Coletora")))), false),
                new RealSignatureService.Player("i2", "Amumu", Map.of(), false));
        Map<String, Object> out = RealSignatureService.types(java.util.Collections.nCopies(5, match));
        assertEquals(java.util.Set.of("Jinx", "Amumu"), out.keySet());
        assertEquals(Map.of("jogos", 5, "tipo", Map.of("fisico", 1.0, "magico", 0.0, "verdadeiro", 0.0)), out.get("Jinx"));
        assertEquals(Map.of("jogos", 5, "tipo", Map.of("fisico", 0.25, "magico", 0.75, "verdadeiro", 0.0)), out.get("Amumu"));
        assertTrue(RealSignatureService.types(java.util.Collections.nCopies(4, match)).isEmpty(), "few matches say nothing");
    }
}
