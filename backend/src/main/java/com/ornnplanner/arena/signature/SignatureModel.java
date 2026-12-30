package com.ornnplanner.arena.signature;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 40: reads the fights of {@link SignatureFights} into a champion's signature. Pure: no fight, no Spring. Every
 * group of shares adds up to 1. What each number means and how far it agrees with the real matches:
 * {@code docs/rodada-40.md}.
 */
public final class SignatureModel {

    public static final List<String> TYPES = List.of("fisico", "magico", "verdadeiro");
    /** The steady pattern that measures how much of each type a champion holds. */
    private static final Map<String, String> HOLD = Map.of("fisico", "resiste:fisico_continuo",
            "magico", "resiste:magico_continuo", "verdadeiro", "resiste:verdadeiro_continuo");

    private SignatureModel() {
    }

    /** The protocol's numbers the reading needs. */
    public static class Settings {
        public double health = 20000;
        public double doubled = 40000;
        public double seconds = 30;
        /** The health of who the champion usually hits: where "% of max health" becomes damage. */
        public double targetHealth = 2600;
        /** How much of its basic attacks counts (1 = as in the fight with a target that stands still). */
        public double attackWeight = 1;
    }

    /** A champion at a minute. */
    public static class Signature {
        /** Damage by type, by what it grows with (fixa | vida_max), and by where it comes from. */
        public Map<String, Double> type = new LinkedHashMap<>();
        public Map<String, Double> scale = new LinkedHashMap<>();
        public Map<String, Double> origin = new LinkedHashMap<>();
        /** Part of its damage in the first 3 seconds, over what an even pace would give (1 = even). */
        public double burst;
        /** Damage against a target at 30% health over the same at full health: above 1 it finishes, below 1 it fades. */
        public double finishing;
        /** Part of the damage that still lands when the target walks, dashes, flees. */
        public Map<String, Double> lands = new LinkedHashMap<>();
        /** Times longer each defense holds a fragile target alive (at the fight's end when nobody died). */
        public Map<String, Double> delays = new LinkedHashMap<>();
        /** Flat damage per second by type, and its part per point of the target's max health. */
        public Map<String, Double> flatRate = new LinkedHashMap<>();
        public Map<String, Double> healthRate = new LinkedHashMap<>();

        public double health;
        /** Raw damage it takes to bring it down, by type, everything landing. */
        public Map<String, Double> holds = new LinkedHashMap<>();
        /** What that is made of: vida | resistencias | cura | escudo. */
        public Map<String, Double> survival = new LinkedHashMap<>();
        /** Part of the hits of each pattern that does not reach it, fighting and running. */
        public Map<String, Double> avoidsFighting = new LinkedHashMap<>();
        public Map<String, Double> avoidsRunning = new LinkedHashMap<>();
        /** Part of the damage on an ally under attack it takes away (heals and shields included). */
        public double guards;
    }

    /** The mean of the cells of one champion and minute (a build drawn each). */
    public static Map<String, Map<String, Double>> mean(List<Map<String, Map<String, Double>>> cells) {
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        for (Map<String, Map<String, Double>> c : cells) {
            c.forEach((fight, numbers) -> numbers.forEach((k, v) ->
                    out.computeIfAbsent(fight, f -> new LinkedHashMap<>()).merge(k, v / cells.size(), Double::sum)));
        }
        return out;
    }

    public static Signature read(Map<String, Map<String, Double>> cell, Settings set) {
        Signature s = new Signature();
        Map<String, Double> base = cell.get("dano:base");
        Map<String, Double> twice = cell.get("dano:dobro");
        double attacksOut = (1 - set.attackWeight) * base.getOrDefault("ataques", 0.0);
        double flatAll = 0;
        double healthAll = 0;
        for (String t : TYPES) {
            // two targets that differ only in health: the slope is what grows with it, the rest is flat
            double slope = Math.max(0, (twice.get(t) - base.get(t)) / (set.doubled - set.health));
            double flat = Math.max(0, base.get(t) - slope * set.health);
            if ("fisico".equals(t)) {
                flat = Math.max(0, flat - attacksOut);
            }
            s.flatRate.put(t, flat / set.seconds);
            s.healthRate.put(t, slope / set.seconds);
            s.type.put(t, flat + slope * set.targetHealth);
            flatAll += flat;
            healthAll += slope * set.targetHealth;
        }
        share(s.type);
        s.scale.put("fixa", flatAll);
        s.scale.put("vida_max", healthAll);
        share(s.scale);
        for (String k : List.of("ataques", "habilidades", "itens", "periodico")) {
            s.origin.put(k, base.getOrDefault(k, 0.0) * ("ataques".equals(k) ? set.attackWeight : 1));
        }
        share(s.origin);
        double all = total(base);
        s.burst = all <= 0 ? 0 : base.getOrDefault("explosao_3s", 0.0) / all * set.seconds / 3;
        s.finishing = all <= 0 ? 1 : total(cell.get("dano:ferido")) / all;
        for (String k : List.of("anda", "avancos", "foge")) {
            s.lands.put(k, all <= 0 ? 0 : total(cell.get("dano:" + k)) / all);
        }
        double plain = cell.get("abate:nada").get("tempo");
        cell.forEach((fight, n) -> {
            if (fight.startsWith("abate:") && !"abate:nada".equals(fight)) {
                s.delays.put(fight.substring(6), n.get("tempo") / Math.max(0.1, plain));
            }
        });
        s.health = cell.get("resiste:ataques").get("vida");
        for (String t : TYPES) {
            s.holds.put(t, cell.get(HOLD.get(t)).get("bruto"));
        }
        // of the raw damage of the two common types: its own health, heals and shields; the rest is what the resistances cut
        for (String t : List.of("fisico", "magico")) {
            Map<String, Double> n = cell.get(HOLD.get(t));
            double raw = Math.max(1, n.get("bruto"));
            double heal = n.get("cura") / raw;
            double shield = n.get("escudo") / raw;
            double cut = Math.max(0, 1 - (n.get("sofrido") + n.get("escudo")) / raw);
            s.survival.merge("vida", Math.max(0, 1 - cut - heal - shield) / 2, Double::sum);
            s.survival.merge("resistencias", cut / 2, Double::sum);
            s.survival.merge("cura", heal / 2, Double::sum);
            s.survival.merge("escudo", shield / 2, Double::sum);
        }
        share(s.survival);
        for (String p : SignatureFights.PATTERNS) {
            Map<String, Double> n = cell.get("evita:" + p);
            double hits = Math.max(1, n.get("total"));
            s.avoidsFighting.put(p, clamp(1 - n.get("lutando") / hits));
            s.avoidsRunning.put(p, clamp(1 - n.get("fugindo") / hits));
        }
        Map<String, Double> ally = cell.get("aliado");
        s.guards = clamp((ally.get("sozinho") - ally.get("sofrido") + ally.get("cura")) / Math.max(1, ally.get("sozinho")));
        return s;
    }

    /** Seconds the attacker takes to bring the other down, everything landing: no fight, the two signatures only. */
    public static double seconds(Signature attacker, Signature victim) {
        double part = 0;
        for (String t : TYPES) {
            part += (attacker.flatRate.get(t) + attacker.healthRate.get(t) * victim.health) / Math.max(1, victim.holds.get(t));
        }
        return 1 / Math.max(1e-6, part);
    }

    /** Above 0 the first one wins a stand-up duel; the size is the log of how many times faster it kills. */
    public static double edge(Signature a, Signature b) {
        return Math.log(seconds(b, a) / seconds(a, b));
    }

    /** What each type weighs in bringing the victim down (adds up to 1): the defense that is missing the most. */
    public static Map<String, Double> pressure(List<Signature> enemies, Signature victim) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String t : TYPES) {
            double sum = 0;
            for (Signature e : enemies) {
                sum += (e.flatRate.get(t) + e.healthRate.get(t) * victim.health) / Math.max(1, victim.holds.get(t));
            }
            out.put(t, sum);
        }
        share(out);
        return out;
    }

    /** The parts in plain words, for the phrase beside the shares. {@code en} = English. */
    public static String phrase(Signature s, boolean en) {
        List<String> parts = new ArrayList<>();
        String t = top(s.type);
        parts.add((en ? pct(s.type.get(t)) + " of the damage is " + Map.of("fisico", "physical", "magico", "magic", "verdadeiro", "true").get(t)
                : pct(s.type.get(t)) + " do dano é " + Map.of("fisico", "físico", "magico", "mágico", "verdadeiro", "verdadeiro").get(t)));
        if (s.scale.get("vida_max") >= 0.15) {
            parts.add(en ? pct(s.scale.get("vida_max")) + " grows with the target's max health: stacking health helps less"
                    : pct(s.scale.get("vida_max")) + " cresce com a Vida máxima do alvo: só acumular Vida ajuda menos");
        }
        if (s.burst >= 2) {
            parts.add(en ? "most of it comes at once" : "quase tudo sai de uma vez");
        } else if (s.burst > 0 && s.burst < 1.3) {
            parts.add(en ? "it needs a long fight" : "precisa de luta longa");
        }
        return String.join("; ", parts) + ".";
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private static String top(Map<String, Double> m) {
        String best = null;
        for (Map.Entry<String, Double> e : m.entrySet()) {
            if (best == null || e.getValue() > m.get(best)) {
                best = e.getKey();
            }
        }
        return best;
    }

    private static double total(Map<String, Double> n) {
        return TYPES.stream().mapToDouble(n::get).sum();
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }

    private static void share(Map<String, Double> m) {
        double sum = 0;
        for (double v : m.values()) {
            sum += v;
        }
        double all = sum;
        m.replaceAll((k, v) -> all <= 0 ? 0 : v / all);
    }
}
