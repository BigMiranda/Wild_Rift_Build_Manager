package com.ornnplanner.arena.style;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Rodada 28, part 2: a threat profile read from measured fights, pure. The fights' raw measures (one map per fight, the
 * keys of {@code FighterStats.delivery} plus taken, care and control) become the derived measures of a phase (shares
 * of sums, counts per fight), and the seed's labels ({@code perfis_ameaca_<patch>.yml › rotulos}) are read from them:
 * every condition holds, strength = the smallest value / threshold, at most {@code max_rotulos}, strongest first. The
 * numbers behind each label are kept; a sheet gap that touches a label marks it.
 */
public final class ThreatProfileModel {

    private ThreatProfileModel() {
    }

    /** One label of a profile. */
    public static class Label {
        public String key;
        public String name;
        public String nameEn;
        /** min(value / threshold) over its conditions (>= 1). */
        public double strength;
        /** The measures and thresholds behind it. */
        public Map<String, double[]> because = new LinkedHashMap<>();
        /** A gap of the sheet touches it ("⚠ ficha incompleta"). */
        public boolean incomplete;
        public List<String> gaps = new ArrayList<>();
    }

    /** A phase's profile. */
    public static class Phase {
        public String phase;
        public String name;
        public String nameEn;
        public int fights;
        public List<Label> labels = new ArrayList<>();
        public String damageType;
        public String damageTypeEn;
        public Map<String, Double> measures = new LinkedHashMap<>();
        /** The labels in words: "contato repetitivo · sustento (escudo) · físico + mágico". */
        public String text;
        public String textEn;
    }

    /** The derived measures of a set of fights (sums of shares' parts; counts per fight). */
    public static Map<String, Double> derive(List<Map<String, Double>> fights) {
        Map<String, Double> sum = new LinkedHashMap<>();
        for (Map<String, Double> f : fights) {
            f.forEach((k, v) -> sum.merge(k, v == null ? 0 : v, Double::sum));
        }
        int n = Math.max(1, fights.size());
        double dmg = g(sum, "dano");
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("ataques", share(g(sum, "ataques"), dmg));
        m.put("habilidades", share(g(sum, "habilidades"), dmg));
        m.put("periodico", share(g(sum, "periodico"), dmg));
        m.put("cutucada", share(g(sum, "cutucada"), dmg));
        m.put("explosao", share(g(sum, "explosao_3s"), g(sum, "melhor_10s")));
        m.put("sustentado", share(g(sum, "apos_5s"), dmg));
        double alive = g(sum, "tempo_vivo");
        m.put("trocas_por_min", round(alive <= 0 ? 0 : g(sum, "trocas") * 60 / alive));
        m.put("troca_media", round(g(sum, "trocas") <= 0 ? 0 : g(sum, "tempo_trocando") / g(sum, "trocas")));
        m.put("corpo", share(g(sum, "tempo_corpo"), alive));
        double self = Math.max(0, g(sum, "cura_propria") - g(sum, "regeneracao")) + g(sum, "escudo_proprio");
        m.put("sustento", share(self, g(sum, "recebido")));
        m.put("sustento_escudo", share(g(sum, "escudo_proprio"), self));
        double allies = g(sum, "cura_aliados") + g(sum, "escudo_aliados");
        m.put("sustento_aliados", share(allies, allies + dmg));
        m.put("avanco_entra", round(g(sum, "avanco_entra") / n));
        m.put("avanco_sai", round(g(sum, "avanco_sai") / n));
        m.put("controle", round(g(sum, "controle") / n));
        double typed = g(sum, "fisico") + g(sum, "magico") + g(sum, "verdadeiro");
        m.put("fisico", share(g(sum, "fisico"), typed));
        m.put("magico", share(g(sum, "magico"), typed));
        m.put("verdadeiro", share(g(sum, "verdadeiro"), typed));
        m.put("dano_por_luta", round(dmg / n));
        m.put("sobreviveu", round(g(sum, "sobreviveu") / n));
        m.put("venceu", round(g(sum, "venceu") / n));
        return m;
    }

    /** The phase's profile from its derived measures. {@code gaps}: the sheet's gaps; {@code quality}: its grade. */
    @SuppressWarnings("unchecked")
    public static Phase read(Map<String, Object> seed, String phase, Map<String, Double> m, int fights, List<String> gaps, String quality) {
        Phase p = new Phase();
        p.phase = phase;
        p.fights = fights;
        p.measures = m;
        Map<String, Object> ph = map(map(seed.get("fases")).get(phase));
        p.name = ph == null ? phase : String.valueOf(ph.getOrDefault("nome", phase));
        p.nameEn = ph == null ? phase : String.valueOf(ph.getOrDefault("nome_en", p.name));
        Map<String, Object> labels = map(seed.get("rotulos"));
        Map<String, Object> incomplete = map(seed.get("ficha_incompleta"));
        boolean all = incomplete != null && quality != null && incomplete.get("qualidades") instanceof List
                && ((List<Object>) incomplete.get("qualidades")).contains(quality);
        Map<String, Object> words = incomplete == null ? null : map(incomplete.get("palavras"));
        List<Label> found = new ArrayList<>();
        for (Map.Entry<String, Object> e : labels.entrySet()) {
            Map<String, Object> spec = map(e.getValue());
            Map<String, Object> cond = map(spec.get("condicoes"));
            if (cond == null || cond.isEmpty()) {
                continue;
            }
            Label l = new Label();
            l.key = e.getKey();
            l.strength = Double.MAX_VALUE;
            boolean ok = true;
            for (Map.Entry<String, Object> c : cond.entrySet()) {
                double limit = num(c.getValue(), 1);
                double v = m.getOrDefault(c.getKey(), 0.0);
                l.because.put(c.getKey(), new double[] {round(v), limit});
                if (v < limit - 1e-12) {
                    ok = false;
                }
                l.strength = Math.min(l.strength, limit <= 0 ? 10 : v / limit);
            }
            if (!ok) {
                continue;
            }
            l.strength = round(l.strength);
            l.name = String.valueOf(spec.getOrDefault("nome", l.key));
            l.nameEn = String.valueOf(spec.getOrDefault("nome_en", l.name));
            Map<String, Object> detail = map(spec.get("detalhe"));
            if (!detail.isEmpty()) {
                boolean yes = m.getOrDefault(String.valueOf(detail.get("medida")), 0.0) >= num(detail.get("acima"), 0.5);
                l.name += " (" + detail.get(yes ? "sim" : "nao") + ")";
                l.nameEn += " (" + detail.getOrDefault(yes ? "sim_en" : "nao_en", detail.get(yes ? "sim" : "nao")) + ")";
            }
            List<Object> ws = words == null || !(words.get(l.key) instanceof List) ? List.of() : (List<Object>) words.get(l.key);
            for (String gap : gaps) {
                for (Object w : ws) {
                    if (gap.toLowerCase(Locale.ROOT).contains(String.valueOf(w).toLowerCase(Locale.ROOT)) && !l.gaps.contains(gap)) {
                        l.gaps.add(gap);
                    }
                }
            }
            l.incomplete = all || !l.gaps.isEmpty();
            found.add(l);
        }
        found.sort(Comparator.comparingDouble((Label l) -> -l.strength).thenComparing(l -> l.key));
        int max = (int) num(seed.get("max_rotulos"), 3);
        p.labels = new ArrayList<>(found.subList(0, Math.min(max, found.size())));
        String[] type = damageType(seed, m);
        p.damageType = type[0];
        p.damageTypeEn = type[1];
        List<String> pt = new ArrayList<>();
        List<String> en = new ArrayList<>();
        for (Label l : p.labels) {
            pt.add(l.name + (l.incomplete ? " ⚠" : ""));
            en.add(l.nameEn + (l.incomplete ? " ⚠" : ""));
        }
        if (p.damageType != null) {
            pt.add(p.damageType);
            en.add(p.damageTypeEn);
        }
        p.text = String.join(" · ", pt);
        p.textEn = String.join(" · ", en);
        return p;
    }

    /** The damage type in words (pt, en) from the shares, by the seed's rule; null with no damage. */
    @SuppressWarnings("unchecked")
    public static String[] damageType(Map<String, Object> seed, Map<String, Double> m) {
        Map<String, Object> rule = map(seed.get("tipo_dano"));
        double dominant = num(rule == null ? null : rule.get("dominante"), 0.7);
        double present = num(rule == null ? null : rule.get("presente"), 0.2);
        Map<String, Object> pt = rule == null ? Map.of() : map(rule.get("nomes"));
        Map<String, Object> en = rule == null ? Map.of() : map(rule.get("nomes_en"));
        List<String> types = List.of("fisico", "magico", "verdadeiro");
        double total = 0;
        for (String t : types) {
            total += m.getOrDefault(t, 0.0);
        }
        if (total <= 0) {
            return new String[] {null, null};
        }
        List<String> in = new ArrayList<>();
        for (String t : types) {
            double v = m.getOrDefault(t, 0.0);
            if (v >= dominant) {
                return new String[] {name(pt, t), name(en, t)};
            }
            if (v >= present) {
                in.add(t);
            }
        }
        if (in.size() >= 3) {
            return new String[] {name(pt, "misto"), name(en, "misto")};
        }
        List<String> a = new ArrayList<>();
        List<String> b = new ArrayList<>();
        for (String t : in) {
            a.add(name(pt, t));
            b.add(name(en, t));
        }
        return new String[] {String.join(" + ", a), String.join(" + ", b)};
    }

    /** The damage type of a share map in the seed's words; the real matches' tooltips read through the same rule. */
    public static String typeKey(Map<String, Object> seed, Map<String, Double> shares) {
        return damageType(seed, shares)[0];
    }

    private static String name(Map<String, Object> names, String k) {
        return names == null ? k : String.valueOf(names.getOrDefault(k, k));
    }

    private static double g(Map<String, Double> m, String k) {
        Double v = m.get(k);
        return v == null ? 0 : v;
    }

    private static double share(double a, double b) {
        return b <= 0 ? 0 : round(a / b);
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    static double num(Object o, double def) {
        if (o instanceof Number) {
            return ((Number) o).doubleValue();
        }
        if (o != null) {
            try {
                return Double.parseDouble(String.valueOf(o).trim());
            } catch (NumberFormatException e) {
                return def;
            }
        }
        return def;
    }
}
