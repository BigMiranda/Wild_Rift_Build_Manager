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
        /** The part of its health the hurt targets start with, and the armor and magic resist of the resistant one. */
        public double hurt = 0.3;
        public double resistance = 100;
        public double seconds = 10;
        /** The health of who the champion usually hits: where "% of max health" becomes damage. */
        public double targetHealth = 2600;
        /** How much of its basic attacks counts (1 = as in the fight with a target that stands still). */
        public double attackWeight = 1;
    }

    /** The protocol of {@code assinatura_<patch>.yml} at a minute, for a champion of this main class. */
    public static Settings settings(Map<String, Object> seed, double minute, String mainClass) {
        Map<String, Object> d = SignatureFights.map(seed.get("dano"));
        Map<String, Object> l = SignatureFights.map(seed.get("leitura"));
        Settings s = new Settings();
        s.health = SignatureFights.num(d.get("vida"));
        s.doubled = SignatureFights.num(d.get("vida_dobro"));
        s.hurt = SignatureFights.num(d.get("ferido"));
        s.resistance = SignatureFights.num(d.get("resistencia"));
        s.seconds = SignatureFights.num(d.get("segundos"));
        s.targetHealth = SignatureFights.num(SignatureFights.map(l.get("vida_do_alvo")).get((int) minute));
        Map<String, Object> w = SignatureFights.map(l.get("peso_dos_ataques"));
        s.attackWeight = SignatureFights.num(w.getOrDefault(mainClass, w.get("outros")));
        return s;
    }

    /** A champion at a minute. */
    public static class Signature {
        /** Damage by type, by what it grows with (fixa | vida_max | vida_atual_ou_perdida), and by where it comes from. */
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
        /** What it deals a second, by type. */
        public Map<String, Rate> rates = new LinkedHashMap<>();

        public double health;
        /** Raw damage it takes to bring it down, by type, everything landing. */
        public Map<String, Double> holds = new LinkedHashMap<>();
        /** The resistance those numbers were measured with (0 for true damage): what a penetration takes away from them. */
        public Map<String, Double> resistance = new LinkedHashMap<>();
        /** What that is made of: vida | resistencias | cura | escudo. */
        public Map<String, Double> survival = new LinkedHashMap<>();
        /** Part of the hits of each pattern that does not reach it, fighting and running. */
        public Map<String, Double> avoidsFighting = new LinkedHashMap<>();
        public Map<String, Double> avoidsRunning = new LinkedHashMap<>();
        /** Part of the damage on an ally under attack it takes away (heals and shields included). */
        public double guards;
    }

    /** Damage per second of one type, by what it grows with. */
    public static class Rate {
        /** The same on anyone, already with half of what it gains on a wounded target (a kill goes from full to none). */
        public double flat;
        /** Per point of the target's max health. */
        public double maxHealth;
        /** Per point of its current or missing health: over a kill, half of the bar. */
        public double movingHealth;
        /** Part of the target's resistance it ignores (0..1), measured against 100. */
        public double ignores;

        /** Of the flat part, the basic attacks a real match does not see (a target that stands still lets them all land). */
        public double idle;

        double on(double health) {
            return flat + maxHealth * health + movingHealth * health / 2;
        }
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
        double attacksOut = (1 - set.attackWeight) * base.getOrDefault("ataques", 0.0) / set.seconds;
        s.health = cell.get("resiste:ataques").get("vida");
        double[] by = new double[3];
        for (String t : TYPES) {
            Rate r = rate(cell, t, set);
            s.rates.put(t, r);
            r.idle = "fisico".equals(t) ? Math.min(r.flat, attacksOut) : 0;
            double flat = r.flat - r.idle;
            by[0] += flat;
            by[1] += r.maxHealth * set.targetHealth;
            by[2] += r.movingHealth * set.targetHealth / 2;
            s.type.put(t, flat + r.on(set.targetHealth) - r.flat);
        }
        share(s.type);
        s.scale.put("fixa", by[0]);
        s.scale.put("vida_max", by[1]);
        s.scale.put("vida_atual_ou_perdida", by[2]);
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
        for (String t : TYPES) {
            Map<String, Double> n = cell.get(HOLD.get(t));
            s.holds.put(t, n.get("bruto"));
            double passes = (n.get("sofrido") + n.get("escudo")) / Math.max(1, n.get("bruto"));
            s.resistance.put(t, "verdadeiro".equals(t) ? 0 : Math.max(0, 100 / Math.max(0.05, passes) - 100));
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

    /**
     * Four targets that differ only in health (20,000 and 40,000, full and at 30%) tell apart what is flat, what grows
     * with the max health, with the current one and with the missing one.
     */
    private static Rate rate(Map<String, Map<String, Double>> cell, String type, Settings set) {
        double b = cell.get("dano:base").get(type);
        double hurt = cell.get("dano:ferido").get(type);
        double h = set.health;
        double lost = 1 - set.hurt;
        double full = Math.max(0, (cell.get("dano:dobro").get(type) - b) / (set.doubled - h));
        double low = Math.max(0, (cell.get("dano:dobro_ferido").get(type) - hurt) / (set.doubled - h));
        double current = Math.min(full, Math.max(0, (full - low) / lost));
        double missing = Math.max(0, (low - full) / lost);
        double max = full - current;
        // the target never dies, but the damage dealt lowers its current health on the way: on average, by half of it
        double flat = Math.max(0, b - max * h - current * (h - total(cell.get("dano:base")) / 2));
        double hurtFlat = Math.max(0, hurt - max * h - current * Math.max(0, set.hurt * h - total(cell.get("dano:ferido")) / 2)
                - missing * (lost * h + total(cell.get("dano:ferido")) / 2));
        double boost = flat > 1 ? Math.max(-0.5, Math.min(3, hurtFlat / flat - 1)) : 0;
        Rate r = new Rate();
        r.flat = flat * (1 + boost * 0.5 / lost) / set.seconds;
        r.maxHealth = max / set.seconds;
        r.movingHealth = (current + missing) / set.seconds;
        if (b > 1 && !"verdadeiro".equals(type)) {
            double passes = cell.get("dano:resistente").get(type) / b;
            r.ignores = clamp(1 - (1 / Math.max(0.05, passes) - 1) * 100 / set.resistance);
        }
        return r;
    }

    /** Part of the victim's bar the attacker takes in a second, by type; {@code match} = with a match's basic attacks. */
    private static double part(Signature attacker, Signature victim, String type, boolean match) {
        Rate r = attacker.rates.get(type);
        double armor = victim.resistance.get(type);
        double holds = victim.holds.get(type) * (100 + armor * (1 - r.ignores)) / (100 + armor);
        return (r.on(victim.health) - (match ? r.idle : 0)) / Math.max(1, holds);
    }

    /** Seconds the attackers together take to bring the victim down, everything landing: no fight, only signatures. */
    public static double seconds(List<Signature> attackers, Signature victim) {
        double part = 0;
        for (Signature a : attackers) {
            for (String t : TYPES) {
                part += part(a, victim, t, false);
            }
        }
        return 1 / Math.max(1e-6, part);
    }

    public static double seconds(Signature attacker, Signature victim) {
        return seconds(List.of(attacker), victim);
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
                sum += part(e, victim, t, true);
            }
            out.put(t, sum);
        }
        share(out);
        return out;
    }

    /**
     * Which defense to close next: how many times longer the victim stands against these enemies (with a match's basic
     * attacks) after {@code gold} spent only on health, only on armor, only on magic resist. {@code prices} = gold per
     * point. Its heals and shields are counted as growing with what it holds. Values near 1 for the three mean that no
     * stat answers this damage: what is left is shields, heals and not being hit.
     */
    public static Map<String, Double> closes(List<Signature> enemies, Signature victim, Map<String, Double> prices, double gold) {
        double now = standing(enemies, victim, 0, 0, 0);
        Map<String, Double> out = new LinkedHashMap<>();
        out.put("vida", standing(enemies, victim, gold / prices.get("vida"), 0, 0) / now);
        out.put("armadura", standing(enemies, victim, 0, gold / prices.get("armadura"), 0) / now);
        out.put("rm", standing(enemies, victim, 0, 0, gold / prices.get("rm")) / now);
        return out;
    }

    private static double standing(List<Signature> enemies, Signature victim, double health, double armor, double mr) {
        Signature v = new Signature();
        v.health = victim.health + health;
        for (String t : TYPES) {
            double more = "fisico".equals(t) ? armor : "magico".equals(t) ? mr : 0;
            double had = victim.resistance.get(t);
            v.resistance.put(t, had + more);
            v.holds.put(t, victim.holds.get(t) * v.health / victim.health * (100 + had + more) / (100 + had));
        }
        double part = 0;
        for (Signature e : enemies) {
            for (String t : TYPES) {
                part += part(e, v, t, true);
            }
        }
        return 1 / Math.max(1e-6, part);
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
