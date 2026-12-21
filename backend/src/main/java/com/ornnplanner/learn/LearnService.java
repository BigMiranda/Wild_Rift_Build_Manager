package com.ornnplanner.learn;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.MetaStats;
import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 21.b, parts 2 to 5: what the system learns from its own data set ({@link SampleStore}).
 * <ul>
 *   <li><b>Calibration</b> with reality: each champion's simulated strength in a lane (its win rate in the whole
 *   simulated matches, else its clean wins in the lane fights) against the Chinese meta's real win rate; the correlation
 *   per lane (kept over time) and the champions that disagree most, each a suspicion with its probable cause.</li>
 *   <li><b>Learned criteria</b>: per role, how much each short-fight measure predicts winning the whole match (ridge,
 *   cross-validated), samples of a champion the simulation gets wrong weighing less; it replaces the seed's weights
 *   ({@code aprendizado_<patch>.yml}) only if it predicts better.</li>
 *   <li><b>Styles</b>: k-means on the behavior of the fights (k by the silhouette on held-out rows), named by their most
 *   marked measures, the matrix requested style x group, a nearest-center classifier and a "context -> best style" model.</li>
 *   <li><b>Surrogate</b> of the build search: the fight's advantage by the items and runes held (ridge), and the purposes
 *   found by grouping the winning builds.</li>
 * </ul>
 * Everything is kept in the table {@code aprendizado} (one JSON per key) by {@link #relearn()}; nothing names a champion
 * or an item in the code.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class LearnService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    /** The match roles and the lanes of the meta. */
    static final Map<String, String> LANE_OF = Map.of("barao", "Barão", "selva", "Selva", "meio", "Meio", "dupla", "Dragão",
            "suporte", "Suporte");
    static final Map<String, String> ROLE_OF_RIFT_LANE = Map.of("barao", "barao", "meio", "meio", "dragao", "dupla");

    private final JdbcTemplate jdbc;
    private final MetaStats meta;
    private final ArenaService arena;
    private final Map<String, Object> seed;

    @SuppressWarnings("unchecked")
    public LearnService(JdbcTemplate jdbc, MetaStats meta, ArenaService arena,
                        @Value("${planner.seed.learn:classpath:seed/aprendizado_7_3f.yml}") Resource seedFile) {
        this.jdbc = jdbc;
        this.meta = meta;
        this.arena = arena;
        try (InputStream in = seedFile.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + seedFile, e);
        }
    }

    // ------------------------------------------------------------------ the data

    /** A fight row as the learning reads it. */
    static class FightRow {
        String champion;
        String lane;
        String kind;
        String style;
        double minute;
        int level;
        double gold;
        List<String> items;
        List<String> runes;
        List<String> enemies;
        Map<String, Double> m;
        boolean cleanWin;
        double advantage;
    }

    static class MatchRow {
        List<String> blue;
        List<String> red;
        List<String> roles;
        int winner;
    }

    List<FightRow> fights() {
        return jdbc.query("SELECT champion, lane, kind, style, minute, level, gold, items, runes, enemies, measures, clean_win, advantage "
                + "FROM amostra_luta", (rs, n) -> {
                    FightRow f = new FightRow();
                    f.champion = rs.getString(1);
                    f.lane = rs.getString(2);
                    f.kind = rs.getString(3);
                    f.style = rs.getString(4);
                    f.minute = rs.getDouble(5);
                    f.level = rs.getInt(6);
                    f.gold = rs.getDouble(7);
                    f.items = list(rs.getString(8));
                    f.runes = list(rs.getString(9));
                    f.enemies = list(rs.getString(10));
                    f.m = measures(rs.getString(11));
                    f.cleanWin = rs.getInt(12) == 1;
                    f.advantage = rs.getDouble(13);
                    return f;
                });
    }

    List<MatchRow> matches() {
        return jdbc.query("SELECT blue, red, roles, winner FROM amostra_partida", (rs, n) -> {
            MatchRow m = new MatchRow();
            m.blue = list(rs.getString(1));
            m.red = list(rs.getString(2));
            m.roles = list(rs.getString(3));
            m.winner = rs.getInt(4);
            return m;
        });
    }

    // ------------------------------------------------------------------ part 2: calibration

    /** Champion|role -> {wins, games} in the whole simulated matches (seats: the blue ones first, then the red). */
    static Map<String, double[]> matchWins(List<MatchRow> matches) {
        Map<String, double[]> out = new LinkedHashMap<>();
        for (MatchRow m : matches) {
            if (m.winner < 0) {
                continue;
            }
            List<String> seats = new ArrayList<>(m.blue);
            seats.addAll(m.red);
            for (int i = 0; i < seats.size() && i < m.roles.size(); i++) {
                int team = i < m.blue.size() ? 0 : 1;
                double[] w = out.computeIfAbsent(seats.get(i) + "|" + m.roles.get(i), k -> new double[2]);
                w[0] += team == m.winner ? 1 : 0;
                w[1]++;
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> calibrate(List<FightRow> fights, List<MatchRow> matches) {
        int minMatches = (int) num(seed.get("minimo_partidas"), 3);
        int minFights = (int) num(seed.get("minimo_lutas"), 5);
        Map<String, double[]> sim = new LinkedHashMap<>();   // champion|role -> {strength, n, source 0 match / 1 fights}
        matchWins(matches).forEach((k, w) -> {
            if (w[1] >= minMatches) {
                sim.put(k, new double[] {w[0] / w[1], w[1], 0});
            }
        });
        Map<String, double[]> lanes = new LinkedHashMap<>();
        for (FightRow f : fights) {
            String role = f.lane == null ? null : ROLE_OF_RIFT_LANE.get(f.lane);
            if (role != null) {
                double[] w = lanes.computeIfAbsent(f.champion + "|" + role, k -> new double[2]);
                w[0] += f.cleanWin ? 1 : 0;
                w[1]++;
            }
        }
        lanes.forEach((k, w) -> {
            if (!sim.containsKey(k) && w[1] >= minFights) {
                sim.put(k, new double[] {w[0] / w[1], w[1], 1});
            }
        });
        Map<String, Map<String, DraftModel.Meta>> real = meta.of(null);
        Map<String, Object> byLane = new LinkedHashMap<>();
        List<Map<String, Object>> disagree = new ArrayList<>();
        Map<String, Double> weight = new LinkedHashMap<>();
        for (String role : LANE_OF.keySet()) {
            List<String> names = new ArrayList<>();
            List<Double> s = new ArrayList<>();
            List<Double> r = new ArrayList<>();
            sim.forEach((k, v) -> {
                String[] cr = k.split("\\|", 2);
                DraftModel.Meta m = real.getOrDefault(cr[0], Map.of()).get(LANE_OF.get(role));
                if (cr[1].equals(role) && m != null) {
                    names.add(cr[0]);
                    s.add(v[0]);
                    r.add(m.win);
                }
            });
            double[] sa = s.stream().mapToDouble(Double::doubleValue).toArray();
            double[] ra = r.stream().mapToDouble(Double::doubleValue).toArray();
            double corr = Ml.pearson(sa, ra);
            Map<String, Object> lane = new LinkedHashMap<>();
            lane.put("campeoes", names.size());
            lane.put("correlacao", Double.isNaN(corr) ? null : corr);
            Double slope = slope(sa, ra);
            if (names.size() >= 3 && slope != null) {
                lane.put("inclinacao", slope);   // real win per simulated win: the patch impact's prediction reads it
            }
            byLane.put(role, lane);
            if (names.size() < 3) {
                continue;
            }
            double[][] zs = Ml.standardize(column(sa), Ml.scale(column(sa)));
            double[][] zr = Ml.standardize(column(ra), Ml.scale(column(ra)));
            for (int i = 0; i < names.size(); i++) {
                double gap = zs[i][0] - zr[i][0];
                weight.put(names.get(i) + "|" + role, 1 / (1 + Math.abs(gap)));
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("campeao", names.get(i));
                d.put("funcao", role);
                d.put("simulado", sa[i]);
                d.put("real", ra[i]);
                d.put("discordancia", gap);
                d.put("causas", causes(names.get(i)));
                disagree.add(d);
            }
        }
        disagree.sort(Comparator.comparingDouble((Map<String, Object> d) -> -Math.abs((Double) d.get("discordancia"))));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("porFuncao", byLane);
        out.put("suspeitas", disagree.subList(0, Math.min(30, disagree.size())));
        out.put("pesosAmostra", weight);
        out.put("meta", meta.info());
        out.put("buildsDaFonte", "A fonte da meta (hero_rank_list_v2 e hero_list.js) só traz presença, banimento e vitória: "
                + "nenhum endpoint de builds por campeão é usado pelo importar_meta.py. Verificar no app de estatísticas "
                + "se há um endpoint público de itens recomendados (não verificado nesta rodada).");
        return out;
    }

    /** The least-squares slope of y on x (null without spread). */
    static Double slope(double[] x, double[] y) {
        int n = Math.min(x.length, y.length);
        if (n < 2) {
            return null;
        }
        double mx = 0;
        double my = 0;
        for (int i = 0; i < n; i++) {
            mx += x[i];
            my += y[i];
        }
        mx /= n;
        my /= n;
        double sxy = 0;
        double sxx = 0;
        for (int i = 0; i < n; i++) {
            sxy += (x[i] - mx) * (y[i] - my);
            sxx += (x[i] - mx) * (x[i] - mx);
        }
        return sxx <= 0 ? null : sxy / sxx;
    }

    /** The probable causes of a champion's disagreement: its sheet's quality and estimates, gaps, and whether it has an AI. */
    @SuppressWarnings("unchecked")
    List<String> causes(String champion) {
        List<String> out = new ArrayList<>();
        for (Map<String, Object> row : arena.kitReview()) {
            if (!champion.equals(row.get("champion"))) {
                continue;
            }
            Object q = row.get("quality");
            if ("C".equals(q) || "D".equals(q)) {
                out.add("ficha " + q);
            }
            if (((Number) row.getOrDefault("estimated", 0)).intValue() > 0) {
                out.add(row.get("estimated") + " habilidade(s) EST");
            }
            if (!((List<Object>) row.getOrDefault("gaps", List.of())).isEmpty()) {
                out.add("mecânica aproximada (lacunas)");
            }
        }
        Integer ais = jdbc.queryForObject("SELECT COUNT(*) FROM arena_policy WHERE champion = ?", Integer.class, champion);
        if (ais == null || ais == 0) {
            out.add("IA sem treino");
        }
        return out;
    }

    // ------------------------------------------------------------------ part 3: learned criteria

    /** The seed's weights of a role, in the order of the seed's measures. */
    @SuppressWarnings("unchecked")
    double[] seedWeights(String role) {
        List<String> names = (List<String>) seed.get("medidas");
        Map<String, Object> w = (Map<String, Object>) ((Map<String, Object>) seed.get("pesos")).getOrDefault(role, Map.of());
        double[] out = new double[names.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = num(w.get(names.get(i)), 0);
        }
        return out;
    }

    /** A champion's short-fight profile: the seed's measures, averaged over its fights (null with too few). */
    static double[] profile(List<FightRow> rows) {
        if (rows.isEmpty()) {
            return null;
        }
        double[] p = new double[7];
        for (FightRow f : rows) {
            double t = Math.max(1, f.m.getOrDefault("duracao", 1.0));
            p[0] += f.m.getOrDefault("dano_causado", 0.0) / t;
            p[1] += f.m.getOrDefault("dano_recebido", 0.0) / t;
            p[2] += f.m.getOrDefault("tempo_vivo", t) / t;
            p[3] += f.m.getOrDefault("controle", 0.0) / t;
            p[4] += (f.m.getOrDefault("curas", 0.0) + f.m.getOrDefault("escudos", 0.0)) / t;
            p[5] += f.m.getOrDefault("trocas_por_min", 0.0);
            p[6] += f.m.getOrDefault("iniciou", 0.0);
        }
        for (int i = 0; i < p.length; i++) {
            p[i] /= rows.size();
        }
        return p;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> criteria(List<FightRow> fights, List<MatchRow> matches, Map<String, Double> sampleWeight) {
        int minChampions = (int) num(seed.get("minimo_campeoes"), 8);
        int minMatches = (int) num(seed.get("minimo_partidas"), 3);
        int minFights = (int) num(seed.get("minimo_lutas"), 5);
        int folds = (int) num(seed.get("dobras"), 5);
        Map<String, List<FightRow>> byChampion = new HashMap<>();
        for (FightRow f : fights) {
            byChampion.computeIfAbsent(f.champion, k -> new ArrayList<>()).add(f);
        }
        Map<String, double[]> wins = matchWins(matches);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("medidas", seed.get("medidas"));
        for (String role : LANE_OF.keySet()) {
            List<double[]> xs = new ArrayList<>();
            List<Double> ys = new ArrayList<>();
            List<Double> ws = new ArrayList<>();
            List<String> who = new ArrayList<>();
            wins.forEach((k, w) -> {
                String[] cr = k.split("\\|", 2);
                List<FightRow> rows = byChampion.getOrDefault(cr[0], List.of());
                if (cr[1].equals(role) && w[1] >= minMatches && rows.size() >= minFights) {
                    xs.add(profile(rows));
                    ys.add(w[0] / w[1]);
                    ws.add(w[1] * sampleWeight.getOrDefault(k, 1.0));
                    who.add(cr[0]);
                }
            });
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("campeoes", who.size());
            r.put("seed", seedWeights(role));
            if (who.size() < minChampions) {
                r.put("usa", "seed");
                r.put("motivo", "poucos campeões com partidas e lutas (" + who.size() + " de " + minChampions + ")");
                out.put(role, r);
                continue;
            }
            double[][] x = xs.toArray(new double[0][]);
            double[] y = ys.stream().mapToDouble(Double::doubleValue).toArray();
            double[] w = ws.stream().mapToDouble(Double::doubleValue).toArray();
            Ml.Linear learned = Ml.ridgeCv(x, y, w, folds);
            double[] sw = seedWeights(role);
            // the seed as a predictor: its weighted sum of standardized measures, scaled by a cross-validated line
            double seedError = Ml.cv(x, y, w, folds, (tx, ty, tw) -> {
                double[][] sc = Ml.scale(tx);
                double[][] one = new double[tx.length][1];
                for (int i = 0; i < tx.length; i++) {
                    one[i][0] = dot(sw, Ml.standardize(new double[][] {tx[i]}, sc)[0]);
                }
                Ml.Linear line = Ml.ridge(one, ty, tw, 0.001);
                return v -> line.predict(new double[] {dot(sw, Ml.standardize(new double[][] {v}, sc)[0])});
            });
            r.put("aprendido", learned.weights);
            r.put("lambda", learned.lambda);
            r.put("erroAprendido", learned.cvError);
            r.put("erroSeed", seedError);
            r.put("erroMedia", learned.baselineError);
            r.put("usa", learned.cvError < seedError - 1e-9 ? "aprendido" : "seed");
            out.put(role, r);
        }
        return out;
    }

    /** The weights in use for a role (learned when it validated better, else the seed's), by measure. */
    @SuppressWarnings("unchecked")
    public Map<String, Double> weights(String role) {
        Map<String, Object> c = stored("criterios");
        Map<String, Object> r = c == null ? null : (Map<String, Object>) c.get(role);
        List<String> names = (List<String>) seed.get("medidas");
        double[] w = seedWeights(role);
        if (r != null && "aprendido".equals(r.get("usa")) && r.get("aprendido") instanceof List) {
            List<Number> l = (List<Number>) r.get("aprendido");
            for (int i = 0; i < w.length && i < l.size(); i++) {
                w[i] = l.get(i).doubleValue();
            }
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (int i = 0; i < names.size(); i++) {
            out.put(names.get(i), w[i]);
        }
        return out;
    }

    // ------------------------------------------------------------------ part 4: styles

    static final Map<String, String[]> WORDS = Map.of("distancia", new String[] {"de longe", "colado"},
            "no_alcance", new String[] {"no alcance", "fora do alcance"}, "recuos", new String[] {"recua", "não recua"},
            "trocas_por_min", new String[] {"troca curta", "luta longa"}, "iniciou", new String[] {"inicia", "espera"},
            "ultimate", new String[] {"usa a ult", "guarda a ult"});

    @SuppressWarnings("unchecked")
    public Map<String, Object> styles(List<FightRow> fights) {
        Map<String, Object> cfg = (Map<String, Object>) seed.get("estilos");
        List<String> names = (List<String>) cfg.get("medidas");
        List<FightRow> rows = new ArrayList<>();
        for (FightRow f : fights) {
            if (f.m.containsKey("distancia") && f.m.getOrDefault("duracao", 0.0) >= 3) {
                rows.add(f);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lutas", rows.size());
        if (rows.size() < num(cfg.get("minimo_lutas"), 60)) {
            out.put("motivo", "poucas lutas com comportamento (" + rows.size() + ")");
            return out;
        }
        double[][] x = new double[rows.size()][names.size()];
        for (int i = 0; i < rows.size(); i++) {
            for (int j = 0; j < names.size(); j++) {
                x[i][j] = rows.get(i).m.getOrDefault(names.get(j), 0.0);
            }
        }
        double[][] sc = Ml.scale(x);
        double[][] z = Ml.standardize(x, sc);
        // k by the silhouette of the odd rows assigned to the centers found on the even ones
        List<Integer> even = new ArrayList<>();
        List<Integer> odd = new ArrayList<>();
        for (int i = 0; i < z.length; i++) {
            (i % 2 == 0 ? even : odd).add(i);
        }
        int bestK = 2;
        double bestS = -2;
        Map<Integer, Double> tried = new LinkedHashMap<>();
        for (int k = (int) num(cfg.get("k_min"), 2); k <= (int) num(cfg.get("k_max"), 6); k++) {
            Ml.Clusters c = Ml.kmeans(Ml.rows(z, even), k, 21);
            double[][] test = Ml.rows(z, odd);
            int[] of = new int[test.length];
            for (int i = 0; i < test.length; i++) {
                of[i] = Ml.nearest(c.centers, test[i]);
            }
            double s = Ml.silhouette(test, of, k);
            tried.put(k, s);
            if (s > bestS + 1e-9) {
                bestS = s;
                bestK = k;
            }
        }
        Ml.Clusters c = Ml.kmeans(z, bestK, 21);
        Map<String, Object> custom = stored("estilos_nomes");
        List<Map<String, Object>> groups = new ArrayList<>();
        for (int q = 0; q < bestK; q++) {
            Integer[] order = new Integer[names.size()];
            for (int j = 0; j < order.length; j++) {
                order[j] = j;
            }
            double[] center = c.centers[q];
            java.util.Arrays.sort(order, Comparator.comparingDouble(j -> -Math.abs(center[j])));
            List<String> parts = new ArrayList<>();
            for (int j = 0; j < Math.min(2, order.length); j++) {
                String[] w = WORDS.getOrDefault(names.get(order[j]), new String[] {names.get(order[j]) + "+", names.get(order[j]) + "−"});
                parts.add(center[order[j]] >= 0 ? w[0] : w[1]);
            }
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("grupo", q);
            g.put("sugerido", String.join(" e ", parts));
            g.put("nome", custom != null && custom.get(String.valueOf(q)) != null ? custom.get(String.valueOf(q)) : String.join(" e ", parts));
            g.put("centro", center);
            int n = 0;
            for (int i : c.of) {
                n += i == q ? 1 : 0;
            }
            g.put("lutas", n);
            groups.add(g);
        }
        // requested style x group
        Map<String, int[]> matrix = new LinkedHashMap<>();
        int groupsK = bestK;
        for (int i = 0; i < rows.size(); i++) {
            String st = rows.get(i).style == null ? "(padrão)" : rows.get(i).style;
            matrix.computeIfAbsent(st, k -> new int[groupsK])[c.of[i]]++;
        }
        List<String> notLearned = new ArrayList<>();
        int[] base = matrix.get("(padrão)");
        if (base != null) {
            matrix.forEach((st, counts) -> {
                if (!"(padrão)".equals(st) && variation(counts, base) < 0.15) {
                    notLearned.add(st);
                }
            });
        }
        out.put("k", bestK);
        out.put("silhuetaPorK", tried);
        out.put("grupos", groups);
        out.put("medidas", names);
        out.put("escala", sc);
        out.put("matriz", matrix);
        out.put("naoAprendidos", notLearned);
        out.put("decidir", decide(rows));
        return out;
    }

    /** Total variation distance between two count vectors' shares. */
    static double variation(int[] a, int[] b) {
        double sa = java.util.Arrays.stream(a).sum();
        double sb = java.util.Arrays.stream(b).sum();
        if (sa == 0 || sb == 0) {
            return 1;
        }
        double d = 0;
        for (int i = 0; i < a.length; i++) {
            d += Math.abs(a[i] / sa - b[i] / sb);
        }
        return d / 2;
    }

    /** "Context -> best style": per requested style, the clean win by minute, level and gold (ridge); kept as weights. */
    static Map<String, Object> decide(List<FightRow> rows) {
        Map<String, List<FightRow>> byStyle = new LinkedHashMap<>();
        for (FightRow f : rows) {
            if (f.style != null) {
                byStyle.computeIfAbsent(f.style, k -> new ArrayList<>()).add(f);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        byStyle.forEach((style, list) -> {
            if (list.size() < 20) {
                return;
            }
            double[][] x = new double[list.size()][3];
            double[] y = new double[list.size()];
            double[] w = new double[list.size()];
            for (int i = 0; i < list.size(); i++) {
                x[i] = new double[] {list.get(i).minute, list.get(i).level, list.get(i).gold};
                y[i] = list.get(i).cleanWin ? 1 : 0;
                w[i] = 1;
            }
            Ml.Linear m = Ml.ridgeCv(x, y, w, 5);
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("intercepto", m.intercept);
            s.put("pesos", m.weights);
            s.put("escala", m.scale);
            s.put("erro", m.cvError);
            s.put("lutas", list.size());
            out.put(style, s);
        });
        return out;
    }

    /** The group of a fight's behavior (the nearest center), or null before styles were learned. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> classify(Map<String, Double> behavior) {
        Map<String, Object> s = stored("estilos");
        if (s == null || s.get("grupos") == null) {
            return null;
        }
        List<String> names = (List<String>) s.get("medidas");
        List<List<Number>> scale = (List<List<Number>>) s.get("escala");
        List<Map<String, Object>> groups = (List<Map<String, Object>>) s.get("grupos");
        double[] z = new double[names.size()];
        for (int j = 0; j < z.length; j++) {
            z[j] = (behavior.getOrDefault(names.get(j), 0.0) - scale.get(0).get(j).doubleValue()) / scale.get(1).get(j).doubleValue();
        }
        double[][] centers = new double[groups.size()][];
        for (int q = 0; q < centers.length; q++) {
            centers[q] = ((List<Number>) groups.get(q).get("centro")).stream().mapToDouble(Number::doubleValue).toArray();
        }
        return groups.get(Ml.nearest(centers, z));
    }

    /** The best requested style for a context (minute, level, gold): the highest predicted clean win (null = none learned). */
    @SuppressWarnings("unchecked")
    public String bestStyle(double minute, int level, double gold) {
        Map<String, Object> s = stored("estilos");
        Map<String, Object> d = s == null ? null : (Map<String, Object>) s.get("decidir");
        if (d == null || d.isEmpty()) {
            return null;
        }
        String best = null;
        double top = -1e9;
        for (Map.Entry<String, Object> e : d.entrySet()) {
            Map<String, Object> m = (Map<String, Object>) e.getValue();
            Ml.Linear l = new Ml.Linear();
            l.intercept = num(m.get("intercepto"), 0);
            l.weights = ((List<Number>) m.get("pesos")).stream().mapToDouble(Number::doubleValue).toArray();
            List<List<Number>> sc = (List<List<Number>>) m.get("escala");
            l.scale = new double[][] {sc.get(0).stream().mapToDouble(Number::doubleValue).toArray(),
                sc.get(1).stream().mapToDouble(Number::doubleValue).toArray()};
            double v = l.predict(new double[] {minute, level, gold});
            if (v > top) {
                top = v;
                best = e.getKey();
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ part 5: surrogate and purposes

    @SuppressWarnings("unchecked")
    public Map<String, Object> surrogate(List<FightRow> fights) {
        Map<String, Object> cfg = (Map<String, Object>) seed.get("substituto");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lutas", fights.size());
        if (fights.size() < num(cfg.get("minimo_lutas"), 80)) {
            out.put("motivo", "poucas lutas (" + fights.size() + ")");
            return out;
        }
        List<String> items = top(fights, f -> f.items, (int) num(cfg.get("itens_max"), 80));
        List<String> runes = top(fights, f -> f.runes, (int) num(cfg.get("runas_max"), 40));
        int d = items.size() + runes.size() + 2;
        double[][] x = new double[fights.size()][d];
        double[] y = new double[fights.size()];
        double[] w = new double[fights.size()];
        for (int i = 0; i < fights.size(); i++) {
            FightRow f = fights.get(i);
            for (String it : f.items) {
                int j = items.indexOf(it);
                if (j >= 0) {
                    x[i][j] = 1;
                }
            }
            for (String r : f.runes) {
                int j = runes.indexOf(r);
                if (j >= 0) {
                    x[i][items.size() + j] = 1;
                }
            }
            x[i][d - 2] = f.minute;
            x[i][d - 1] = f.level;
            y[i] = f.advantage;
            w[i] = 1;
        }
        Ml.Linear m = Ml.ridgeCv(x, y, w, 5);
        Map<String, Double> itemWeight = new LinkedHashMap<>();
        for (int j = 0; j < items.size(); j++) {
            itemWeight.put(items.get(j), m.weights[j] / m.scale[1][j]);   // per item held (unstandardized)
        }
        Map<String, Double> runeWeight = new LinkedHashMap<>();
        for (int j = 0; j < runes.size(); j++) {
            runeWeight.put(runes.get(j), m.weights[items.size() + j] / m.scale[1][items.size() + j]);
        }
        out.put("itens", itemWeight);
        out.put("runas", runeWeight);
        out.put("erro", m.cvError);
        out.put("erroMedia", m.baselineError);
        out.put("propositos", purposes(fights, items));
        return out;
    }

    /** Purposes found: the winning builds grouped by the items they hold, each group's typical items and its champions. */
    static List<Map<String, Object>> purposes(List<FightRow> fights, List<String> items) {
        List<FightRow> winners = new ArrayList<>();
        for (FightRow f : fights) {
            if (f.advantage > 0.3 && f.items.size() >= 3) {
                winners.add(f);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        if (winners.size() < 30 || items.isEmpty()) {
            return out;
        }
        double[][] x = new double[winners.size()][items.size()];
        for (int i = 0; i < winners.size(); i++) {
            for (String it : winners.get(i).items) {
                int j = items.indexOf(it);
                if (j >= 0) {
                    x[i][j] = 1;
                }
            }
        }
        int k = Math.min(6, Math.max(2, winners.size() / 40));
        Ml.Clusters c = Ml.kmeans(x, k, 22);
        for (int q = 0; q < k; q++) {
            Integer[] order = new Integer[items.size()];
            for (int j = 0; j < order.length; j++) {
                order[j] = j;
            }
            double[] center = c.centers[q];
            java.util.Arrays.sort(order, Comparator.comparingDouble(j -> -center[j]));
            List<String> typical = new ArrayList<>();
            for (int j = 0; j < Math.min(4, order.length); j++) {
                if (center[order[j]] >= 0.3) {
                    typical.add(items.get(order[j]));
                }
            }
            Map<String, Integer> champs = new LinkedHashMap<>();
            for (int i = 0; i < winners.size(); i++) {
                if (c.of[i] == q) {
                    champs.merge(winners.get(i).champion, 1, Integer::sum);
                }
            }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("itens", typical);
            p.put("campeoes", champs);
            out.add(p);
        }
        return out;
    }

    static List<String> top(List<FightRow> fights, java.util.function.Function<FightRow, List<String>> f, int n) {
        Map<String, Integer> count = new HashMap<>();
        for (FightRow r : fights) {
            for (String s : f.apply(r)) {
                count.merge(s, 1, Integer::sum);
            }
        }
        List<String> out = new ArrayList<>(count.keySet());
        out.sort(Comparator.comparingInt((String s) -> -count.get(s)).thenComparing(s -> s));
        return new ArrayList<>(out.subList(0, Math.min(n, out.size())));
    }

    /** The surrogate's prediction for a set of items held (by name): the sum of their learned weights. */
    @SuppressWarnings("unchecked")
    public java.util.function.ToDoubleFunction<List<String>> surrogateScore() {
        Map<String, Object> s = stored("substituto");
        Map<String, Object> w = s == null ? null : (Map<String, Object>) s.get("itens");
        if (w == null) {
            return null;
        }
        return names -> {
            double v = 0;
            for (String n : names) {
                v += num(w.get(n), 0);
            }
            return v;
        };
    }

    // ------------------------------------------------------------------ relearn and storage

    /** Learns everything again from the data set and keeps it (part 6's button). */
    public synchronized Map<String, Object> relearn() {
        long start = System.nanoTime();
        List<FightRow> fights = fights();
        List<MatchRow> matches = matches();
        Map<String, Object> cal = calibrate(fights, matches);
        @SuppressWarnings("unchecked")
        Map<String, Double> sampleWeight = (Map<String, Double>) cal.get("pesosAmostra");
        Map<String, Object> crit = criteria(fights, matches, sampleWeight);
        Map<String, Object> st = styles(fights);
        Map<String, Object> sur = surrogate(fights);
        String now = Instant.now().toString();
        save("calibracao", cal, now);
        save("criterios", crit, now);
        save("estilos", st, now);
        save("substituto", sur, now);
        Map<String, Object> hist = new LinkedHashMap<>();
        hist.put("porFuncao", cal.get("porFuncao"));
        hist.put("lutas", fights.size());
        hist.put("partidas", matches.size());
        jdbc.update("INSERT INTO aprendizado_historico (data, chave, valor) VALUES (?,?,?)", now, "calibracao", json(hist));
        Map<String, Object> out = state();
        out.put("segundos", (System.nanoTime() - start) / 1e9);
        return out;
    }

    /** Everything learned, with when, the calibration over time and the data set's size. */
    public Map<String, Object> state() {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : List.of("calibracao", "criterios", "estilos", "substituto", "busca_guiada")) {
            out.put(k, stored(k));
        }
        List<Map<String, Object>> hist = jdbc.query("SELECT data, valor FROM aprendizado_historico WHERE chave = 'calibracao' ORDER BY id",
                (rs, n) -> {
                    Map<String, Object> h = new LinkedHashMap<>(read(rs.getString(2)));
                    h.put("data", rs.getString(1));
                    return h;
                });
        out.put("historico", hist);
        List<String> when = jdbc.queryForList("SELECT MAX(atualizado) FROM aprendizado", String.class);
        out.put("atualizado", when.isEmpty() ? null : when.get(0));
        out.put("seed", seed);
        return out;
    }

    /** The user's names for the style groups (group -> name). */
    public void renameStyles(Map<String, String> names) {
        save("estilos_nomes", new LinkedHashMap<>(names), Instant.now().toString());
    }

    /** The calibration's suspicions of a champion (Admin › Fichas), empty before any calibration. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> suspicions() {
        Map<String, Object> c = stored("calibracao");
        return c == null ? List.of() : (List<Map<String, Object>>) c.getOrDefault("suspeitas", List.of());
    }

    void save(String key, Object value, String now) {
        jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado", key, json(value), now);
    }

    Map<String, Object> stored(String key) {
        List<String> v = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, key);
        return v.isEmpty() ? null : read(v.get(0));
    }

    // ------------------------------------------------------------------ helpers

    private static double[][] column(double[] a) {
        double[][] out = new double[a.length][1];
        for (int i = 0; i < a.length; i++) {
            out[i][0] = a[i];
        }
        return out;
    }

    static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }

    static double num(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }

    private static List<String> list(String json) {
        if (json == null) {
            return new ArrayList<>();
        }
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private static Map<String, Double> measures(String json) {
        if (json == null) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.readValue(json, new TypeReference<Map<String, Double>>() { });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private static Map<String, Object> read(String json) {
        try {
            return JSON.readValue(json, new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }
}
