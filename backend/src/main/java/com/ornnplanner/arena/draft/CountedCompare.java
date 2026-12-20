package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 31, part 2: what the game's Item and Rune tabs counted for each item and rune ("O escudo absorveu", "Cura",
 * "Dano causado"...) against what the Arena counts for the same source in the calibration's fights. Two scales: per
 * minute (the match's minutes for the game, the fights' seconds for the Arena) and the share of the team's total of the
 * same measure (healing and shields, or damage). Pure: no Spring, no database.
 */
public final class CountedCompare {

    private CountedCompare() {
    }

    /** One player of one real match with the game's numbers and the Arena's by source. */
    public static class Case {
        public long match;
        public String player;
        public String champion;
        public String cls;
        /** The match's length (min) and the seconds the player fought in the calibration. */
        public double minutes;
        public double seconds;
        /** "itens|name" / "runas|name" -> the numbers the game wrote, in the seed's order (null = not read). */
        public Map<String, List<Double>> counted = new LinkedHashMap<>();
        /** Source -> cura / escudo_concedido / escudo_absorvido / dano. */
        public Map<String, Map<String, Double>> simulated = new LinkedHashMap<>();
        /** The team's totals: [healing and shields, damage], real (Dados) and simulated. */
        public double[] teamReal = new double[2];
        public double[] teamSim = new double[2];
        /** The "Total de cura e Escudo" tooltip's parts (Autocura, Cura em aliados, Escudo em si, Escudos em aliados). */
        public Map<String, Double> realCare = new LinkedHashMap<>();
    }

    /**
     * The Arena's measure a counted number compares with (null = none the Arena keeps): healing with "cura", a shield
     * given with "escudo_concedido", a shield's absorbed or blocked damage with "escudo_absorvido", damage with "dano".
     * Reductions and redirections ("Dano reduzido") are no shield: the Arena keeps them apart, so they are not compared.
     */
    static String simKey(CountedStats.Label l) {
        if (l == null || l.conta == null) {
            return null;
        }
        String label = l.rotulo == null ? "" : l.rotulo.toLowerCase();
        if (label.contains("tropas") || label.contains("torres") || label.contains("estruturas")) {
            return null;   // the calibration's fights have no minions or structures
        }
        if ("dano".equals(l.tipo)) {
            return "dano";
        }
        if ("cura".equals(l.tipo)) {
            return "cura";
        }
        if ("concedido".equals(l.conta)) {
            return "escudo_concedido";
        }
        if ("absorvido".equals(l.conta)) {
            String r = l.rotulo == null ? "" : l.rotulo.toLowerCase();
            return r.contains("absorvid") || r.contains("bloquead") ? "escudo_absorvido" : null;
        }
        return null;
    }

    /** The Arena's value of one item or rune: its own source and its parts ("name · Ativo"...). */
    static double simulated(Map<String, Map<String, Double>> bySource, String name, String key) {
        double v = 0;
        for (Map.Entry<String, Map<String, Double>> e : bySource.entrySet()) {
            String s = e.getKey();
            if (s.equals(name) || s.startsWith(name + " ")) {
                v += e.getValue().getOrDefault(key, 0.0);
            }
        }
        return v;
    }

    /**
     * Each (item or rune, number) the game counted with a measure the Arena keeps: the cases, the means per minute and
     * of the team's share, real and simulated, and the ratios simulated / real; the farthest from 1 first (by the share,
     * the scale that does not depend on the fights' length).
     */
    public static List<Map<String, Object>> compare(List<Case> cases, CountedStats stats) {
        Map<String, double[]> acc = new LinkedHashMap<>();
        Map<String, Object[]> meta = new LinkedHashMap<>();
        for (Case c : cases) {
            for (Map.Entry<String, List<Double>> e : c.counted.entrySet()) {
                String[] tn = e.getKey().split("\\|", 2);
                List<CountedStats.Label> labels = stats.of(tn[0], tn[1]);
                for (int i = 0; i < e.getValue().size() && i < labels.size(); i++) {
                    Double real = e.getValue().get(i);
                    CountedStats.Label l = labels.get(i);
                    String key = simKey(l);
                    if (real == null || key == null || c.minutes <= 0 || c.seconds <= 0) {
                        continue;
                    }
                    double sim = simulated(c.simulated, tn[1], key);
                    int team = "dano".equals(key) ? 1 : 0;
                    String id = e.getKey() + "|" + i;
                    double[] a = acc.computeIfAbsent(id, k -> new double[7]);
                    a[0]++;
                    a[1] += real / c.minutes;
                    a[2] += sim / c.seconds * 60;
                    a[3] += c.teamReal[team] > 0 ? real / c.teamReal[team] : 0;
                    a[4] += c.teamSim[team] > 0 ? sim / c.teamSim[team] : 0;
                    a[5] += sim > 0 ? 1 : 0;
                    a[6] += real > 0 ? 1 : 0;
                    meta.putIfAbsent(id, new Object[] {tn[0], tn[1], l.rotulo, l.conta, key});
                }
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, double[]> e : acc.entrySet()) {
            double[] a = e.getValue();
            Object[] m = meta.get(e.getKey());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("aba", m[0]);
            row.put("nome", m[1]);
            row.put("rotulo", m[2]);
            row.put("conta", m[3]);
            row.put("medida_arena", m[4]);
            row.put("casos", (int) a[0]);
            row.put("real_por_min", RealCalibrationModel.round(a[1] / a[0], 1));
            row.put("simulado_por_min", RealCalibrationModel.round(a[2] / a[0], 1));
            row.put("razao_por_min", a[1] > 0 ? RealCalibrationModel.round(a[2] / a[1], 2) : null);
            row.put("real_parcela", RealCalibrationModel.round(100 * a[3] / a[0], 1));
            row.put("simulado_parcela", RealCalibrationModel.round(100 * a[4] / a[0], 1));
            row.put("razao_parcela", a[3] > 0 ? RealCalibrationModel.round(a[4] / a[3], 2) : null);
            row.put("arena_zero", (int) (a[0] - a[5]));
            row.put("jogo_zero", (int) (a[0] - a[6]));
            out.add(row);
        }
        out.sort(Comparator.comparingDouble(CountedCompare::farness).reversed()
                .thenComparing(r -> -((Number) r.get("casos")).intValue()));
        return out;
    }

    /** How far a row's share ratio is from 1 (|log|; nothing in the Arena or nothing in the game counts as the farthest). */
    static double farness(Map<String, Object> row) {
        Object r = row.get("razao_parcela");
        if (r == null) {
            return Double.POSITIVE_INFINITY;
        }
        double v = ((Number) r).doubleValue();
        return v <= 0 ? Double.POSITIVE_INFINITY : Math.abs(Math.log(v));
    }

    /** The Arena's sources by how many cases have them (the names the comparison matches against), the most common first. */
    public static List<Map<String, Object>> sources(List<Case> cases, int top) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (Case c : cases) {
            c.simulated.keySet().forEach(k -> n.merge(k, 1, Integer::sum));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        n.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(top).forEach(e -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("fonte", e.getKey());
            row.put("casos", e.getValue());
            out.add(row);
        });
        return out;
    }

    /**
     * Whether the Dados screen's "Total de cura e Escudo" counts the shields given or the damage they absorbed: per
     * player with the tooltip read, its shields (on itself and on allies) against the sum of its items' and runes'
     * "concedido" shields and of their "absorvido" ones. A tooltip below what was given says it counts the absorbed.
     */
    public static Map<String, Object> careCheck(List<Case> cases, CountedStats stats) {
        int read = 0;
        int withGiven = 0;
        int coversGiven = 0;
        int withAbsorbed = 0;
        int coversAbsorbed = 0;
        List<Map<String, Object>> examples = new ArrayList<>();
        for (Case c : cases) {
            if (c.realCare.isEmpty()) {
                continue;
            }
            read++;
            double shields = c.realCare.getOrDefault("Escudo em si", 0.0) + c.realCare.getOrDefault("Escudos em aliados", 0.0);
            double given = 0;
            double absorbed = 0;
            for (Map.Entry<String, List<Double>> e : c.counted.entrySet()) {
                String[] tn = e.getKey().split("\\|", 2);
                List<CountedStats.Label> labels = stats.of(tn[0], tn[1]);
                for (int i = 0; i < e.getValue().size() && i < labels.size(); i++) {
                    Double v = e.getValue().get(i);
                    String key = simKey(labels.get(i));
                    if (v == null) {
                        continue;
                    }
                    if ("escudo_concedido".equals(key)) {
                        given += v;
                    } else if ("escudo_absorvido".equals(key) && "escudo".equals(labels.get(i).tipo)) {
                        absorbed += v;
                    }
                }
            }
            if (given > 0) {
                withGiven++;
                if (shields >= 0.98 * given) {
                    coversGiven++;
                }
            }
            if (absorbed > 0) {
                withAbsorbed++;
                if (shields >= 0.98 * absorbed) {
                    coversAbsorbed++;
                }
            }
            if ((given > 0 || absorbed > 0) && examples.size() < 12) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("partida", c.match);
                x.put("jogador", c.player);
                x.put("campeao", c.champion);
                x.put("escudos_dados", Math.round(shields));
                x.put("concedido_itens_runas", Math.round(given));
                x.put("absorvido_itens_runas", Math.round(absorbed));
                examples.add(x);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogadores_com_dica", read);
        out.put("com_concedido", withGiven);
        out.put("dica_cobre_concedido", coversGiven);
        out.put("com_absorvido", withAbsorbed);
        out.put("dica_cobre_absorvido", coversAbsorbed);
        out.put("exemplos", examples);
        return out;
    }
}
