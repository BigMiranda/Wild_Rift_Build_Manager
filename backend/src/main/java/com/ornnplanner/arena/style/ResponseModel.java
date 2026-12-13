package com.ornnplanner.arena.style;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Rodada 28, part 4: the measured responses to a threat profile, pure. A pair is one lane duel (my champion in its
 * style against an opponent) played with and without a response, same state and seeds; its delta is the response minus
 * the base. Pairs are gathered by the opponent's profile (each lane label and the damage type) and my group (class,
 * purpose and plan); a response enters the recipe when the mean delta passes the threshold, its interval does not cross
 * zero and it helps in enough of the pairs ({@code receita} of {@code respostas_candidatas_<patch>.yml}); the same
 * with the sign turned is a bad response, kept too.
 */
public final class ResponseModel {

    private ResponseModel() {
    }

    /** One pair's deltas (response minus base, means over the seeds). */
    public static class Pair {
        public String me;
        public String group;
        public String opponent;
        /** The opponent's profile: lane labels and damage type key. */
        public List<String> profile = new ArrayList<>();
        public String response;
        public String responseName;
        /** points (50 + 50 x margin), venceu, vida_final, primeiro_abate (s) */
        public Map<String, Double> delta = new LinkedHashMap<>();
    }

    /** A response to a profile for a group, with its evidence. */
    public static class Entry {
        public String profile;
        public String group;
        public String response;
        public String responseName;
        public int pairs;
        public double mean;
        public double low;
        public double high;
        /** Share of the pairs on the mean's side. */
        public double agree;
        /** entra | ruim | neutra | poucos */
        public String verdict;
        /** The other measures' mean deltas. */
        public Map<String, Double> others = new LinkedHashMap<>();
        /** The pairs on the other side ("me x opponent: delta"). */
        public List<String> disagree = new ArrayList<>();
    }

    public static final String POINTS = "pontos";

    /**
     * Part 5: the recipe as written in respostas_<patch>.yml (its `gerado` block): the lines that enter and the bad
     * ones, as entries (what the "Como jogar" card reads, without measuring the pairs again).
     */
    @SuppressWarnings("unchecked")
    public static List<Entry> read(String yaml) {
        List<Entry> out = new ArrayList<>();
        if (yaml == null) {
            return out;
        }
        Object doc = new org.yaml.snakeyaml.Yaml().load(yaml);
        Map<String, Object> gen = doc instanceof Map ? (Map<String, Object>) ((Map<String, Object>) doc).get("gerado") : null;
        if (gen == null) {
            return out;
        }
        for (String[] block : new String[][]{{"receitas", "entra"}, {"ruins", "ruim"}}) {
            Object list = gen.get(block[0]);
            if (!(list instanceof List)) {
                continue;
            }
            for (Object o : (List<Object>) list) {
                Map<String, Object> m = (Map<String, Object>) o;
                Entry e = new Entry();
                e.profile = String.valueOf(m.get("perfil"));
                e.group = String.valueOf(m.get("grupo"));
                e.response = String.valueOf(m.get("resposta"));
                e.responseName = String.valueOf(m.getOrDefault("nome", e.response));
                e.pairs = m.get("pares") instanceof Number ? ((Number) m.get("pares")).intValue() : 0;
                e.mean = m.get("delta") instanceof Number ? ((Number) m.get("delta")).doubleValue() : 0;
                List<Object> iv = m.get("intervalo") instanceof List ? (List<Object>) m.get("intervalo") : List.of();
                e.low = iv.size() > 0 && iv.get(0) instanceof Number ? ((Number) iv.get(0)).doubleValue() : e.mean;
                e.high = iv.size() > 1 && iv.get(1) instanceof Number ? ((Number) iv.get(1)).doubleValue() : e.mean;
                e.agree = m.get("vale_em") instanceof Number ? ((Number) m.get("vale_em")).doubleValue() : 0;
                e.verdict = block[1];
                out.add(e);
            }
        }
        return out;
    }

    /** The entries of every (profile, group, response) with pairs, verdict by the seed's criteria. */
    public static List<Entry> aggregate(Map<String, Object> criteria, List<Pair> pairs) {
        double limit = ThreatProfileModel.num(criteria.get("limiar"), 3);
        double z = ThreatProfileModel.num(criteria.get("z"), 1.96);
        double cover = ThreatProfileModel.num(criteria.get("cobertura"), 0.6);
        int min = (int) ThreatProfileModel.num(criteria.get("minimo_pares"), 3);
        Map<String, List<Pair>> by = new TreeMap<>();
        for (Pair p : pairs) {
            for (String label : p.profile) {
                by.computeIfAbsent(label + "\u0000" + p.group + "\u0000" + p.response, k -> new ArrayList<>()).add(p);
            }
        }
        List<Entry> out = new ArrayList<>();
        for (Map.Entry<String, List<Pair>> e : by.entrySet()) {
            String[] k = e.getKey().split("\u0000", -1);
            List<Pair> ps = e.getValue();
            Entry en = new Entry();
            en.profile = k[0];
            en.group = k[1];
            en.response = k[2];
            en.responseName = ps.get(0).responseName;
            en.pairs = ps.size();
            List<Double> d = new ArrayList<>();
            ps.forEach(p -> d.add(p.delta.getOrDefault(POINTS, 0.0)));
            StyleRatingModel.Part part = StyleRatingModel.part(d, z);
            en.mean = part.mean;
            en.low = part.low;
            en.high = part.high;
            int up = 0;
            int down = 0;
            for (double x : d) {
                up += x > 0 ? 1 : 0;
                down += x < 0 ? 1 : 0;
            }
            en.agree = ThreatProfileModel.round((en.mean >= 0 ? up : down) / (double) d.size());
            for (Pair p : ps) {
                double x = p.delta.getOrDefault(POINTS, 0.0);
                if (en.mean >= 0 ? x < 0 : x > 0) {
                    en.disagree.add(p.me + " x " + p.opponent + ": " + StyleRatingModel.fmt(x));
                }
                p.delta.forEach((m, v) -> {
                    if (!POINTS.equals(m)) {
                        en.others.merge(m, v / ps.size(), Double::sum);
                    }
                });
            }
            en.others.replaceAll((m, v) -> ThreatProfileModel.round(v));
            if (ps.size() < min) {
                en.verdict = "poucos";
            } else if (en.mean >= limit && en.low > 0 && en.agree >= cover) {
                en.verdict = "entra";
            } else if (en.mean <= -limit && en.high < 0 && en.agree >= cover) {
                en.verdict = "ruim";
            } else {
                en.verdict = "neutra";
            }
            out.add(en);
        }
        return out;
    }

    /**
     * The generated file: a header, {@code gerado} (rewritten each time: date, patch, criteria, the entries that enter
     * and the bad ones, with their evidence) and the hand-written {@code a_mao} part kept as it was in {@code previous}.
     */
    public static String write(String patch, String date, Map<String, Object> criteria, List<Entry> entries, String previous) {
        StringBuilder sb = new StringBuilder();
        sb.append("# GERADO pela Rodada 28, parte 4 (ResponseService): as respostas medidas a cada perfil de ameaça.\n");
        sb.append("# Não edite `gerado`: ele é reescrito a cada medida. O que for escrito à mão vai em `a_mao`, que nunca é\n");
        sb.append("# sobrescrito. Critérios em respostas_candidatas_<patch>.yml › receita. pontos = 50 + 50 x a margem de vida.\n");
        sb.append("patch: \"").append(patch).append("\"\n");
        sb.append("gerado:\n");
        sb.append("  data: \"").append(date).append("\"\n");
        sb.append("  criterios: {limiar: ").append(criteria.get("limiar")).append(", z: ").append(criteria.get("z"))
                .append(", cobertura: ").append(criteria.get("cobertura")).append(", minimo_pares: ").append(criteria.get("minimo_pares")).append("}\n");
        for (String verdict : List.of("entra", "ruim")) {
            sb.append("entra".equals(verdict) ? "  receitas:" : "  ruins:");
            List<Entry> sel = new ArrayList<>();
            entries.forEach(en -> {
                if (verdict.equals(en.verdict)) {
                    sel.add(en);
                }
            });
            if (sel.isEmpty()) {
                sb.append(" []\n");
                continue;
            }
            sb.append('\n');
            for (Entry en : sel) {
                sb.append("    - {perfil: ").append(q(en.profile)).append(", grupo: ").append(q(en.group))
                        .append(", resposta: ").append(q(en.response)).append(", nome: ").append(q(en.responseName))
                        .append(", pares: ").append(en.pairs).append(", delta: ").append(en.mean)
                        .append(", intervalo: [").append(en.low).append(", ").append(en.high).append("]")
                        .append(", vale_em: ").append(en.agree);
                if (!en.others.isEmpty()) {
                    sb.append(", outras: {");
                    List<String> o = new ArrayList<>();
                    en.others.forEach((k, v) -> o.add(k + ": " + v));
                    sb.append(String.join(", ", o)).append('}');
                }
                if (!en.disagree.isEmpty()) {
                    sb.append(", discordam: [");
                    List<String> o = new ArrayList<>();
                    en.disagree.forEach(x -> o.add(q(x)));
                    sb.append(String.join(", ", o)).append(']');
                }
                sb.append("}\n");
            }
        }
        sb.append("\n# Respostas escritas à mão (o usuário): ficam aqui e nunca são sobrescritas.\n").append(handPart(previous));
        return sb.toString();
    }

    /** The hand-written part of a previous file (from its {@code a_mao:} line to the end), or an empty one. */
    public static String handPart(String previous) {
        if (previous != null) {
            int i = previous.startsWith("a_mao:") ? 0 : previous.indexOf("\na_mao:");
            if (i >= 0) {
                String part = previous.substring(i == 0 ? 0 : i + 1);
                return part.endsWith("\n") ? part : part + "\n";
            }
        }
        return "a_mao: []\n";
    }

    private static String q(String s) {
        return s == null ? "null" : "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
