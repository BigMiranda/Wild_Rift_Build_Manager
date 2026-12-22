package com.ornnplanner.arena.style;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The power timing read from the fights (pure): each champion's mean margin per kind of fight and minute, against its
 * lane's peers in the same fights, gives a curve; the curve's shape is one of four, and the marks and the peak go beside
 * it. The cuts come from the seed ({@code poder_<patch>.yml}); no champion is named here.
 */
public final class PowerCurveModel {

    private PowerCurveModel() {
    }

    public static final String EARLY = "cedo";
    public static final String MID = "meio";
    public static final String LATE = "fim";
    public static final String ALWAYS = "sempre";

    /** One fight, as {@code PowerCurveReportTest} keeps it. */
    public static class Fight {
        public String champion;
        public String lane;
        public String type;
        public double minute;
        public double shift;
        public double margin;
        public double level;
        /** The opponent and the seed: every champion of the lane fights the same ones, so their part is not luck (null = unknown). */
        public String block;

        public Fight(String champion, String lane, String type, double minute, double shift, double margin, double level) {
            this.champion = champion;
            this.lane = lane;
            this.type = type;
            this.minute = minute;
            this.shift = shift;
            this.margin = margin;
            this.level = level;
        }

        String cell() {
            return type + "|" + minute + "|" + shift;
        }
    }

    /** A champion's reading. */
    public static class Curve {
        public String champion;
        public String lane;
        /** Moment (cedo, meio, fim) and team minute -> spreads above the lane's peers. */
        public Map<String, Double> moments = new LinkedHashMap<>();
        public Map<Double, Double> minutes = new TreeMap<>();
        public double trend;
        /** The standard error of the trend, in the same spreads. */
        public double error;
        /** What the lead changes, in the lane's spreads (null = not fought). */
        public Double edge;
        public String shape;
        public boolean needsLead;
        public Double peakMinute;
        public Integer peakLevel;
        public String sure;
    }

    /** Mean, count and variance of a cell of one champion. */
    private static final class Cell {
        int n;
        double sum;
        double squares;
        double level;
        final List<Fight> fights = new ArrayList<>();

        void add(Fight f) {
            fights.add(f);
            n++;
            sum += f.margin;
            squares += f.margin * f.margin;
            level += f.level;
        }

        double mean() {
            return sum / n;
        }

        double errorOfMean() {
            return n < 2 ? 0 : Math.sqrt(Math.max(0, squares / n - mean() * mean()) / (n - 1));
        }
    }

    /** Takes from each fight what its opponent and seed gave to the whole lane; the variance left is the champion's own luck. */
    private static void unblock(Map<String, Cell> cells) {
        Map<String, double[]> by = new TreeMap<>();
        cells.values().forEach(c -> c.fights.stream().filter(f -> f.block != null).forEach(f -> {
            double[] v = by.computeIfAbsent(f.block, k -> new double[2]);
            v[0] += f.margin;
            v[1]++;
        }));
        double all = by.values().stream().mapToDouble(v -> v[0]).sum() / Math.max(1, by.values().stream().mapToDouble(v -> v[1]).sum());
        for (Cell c : cells.values()) {
            c.sum = 0;
            c.squares = 0;
            for (Fight f : c.fights) {
                double[] v = f.block == null ? null : by.get(f.block);
                double m = v == null || v[1] < 2 ? f.margin : f.margin - v[0] / v[1] + all;
                c.sum += m;
                c.squares += m * m;
            }
        }
    }

    /** {z, error of z} of each champion in a cell, against the lane. */
    private static Map<String, double[]> standard(Map<String, Cell> cells) {
        double mean = cells.values().stream().mapToDouble(Cell::mean).average().orElse(0);
        double var = cells.values().stream().mapToDouble(c -> Math.pow(c.mean() - mean, 2)).sum() / Math.max(1, cells.size() - 1);
        double noise = cells.values().stream().mapToDouble(c -> Math.pow(c.errorOfMean(), 2)).average().orElse(0);
        double sd = Math.sqrt(Math.max(var, 1e-9));
        double trust = Math.max(0, 1 - noise / Math.max(var, 1e-9));   // the part of the spread that is not luck
        Map<String, double[]> out = new LinkedHashMap<>();
        cells.forEach((c, x) -> out.put(c, new double[] {trust * (x.mean() - mean) / sd, trust * x.errorOfMean() / sd}));
        return out;
    }

    public static List<Curve> read(List<Fight> fights, Map<String, Object> seed) {
        Map<String, Object> rules = PowerCurveService.map(seed.get("regras"));
        Map<String, Map<String, Map<String, Cell>>> byLane = new TreeMap<>();
        for (Fight f : fights) {
            byLane.computeIfAbsent(f.lane, k -> new TreeMap<>()).computeIfAbsent(f.cell(), k -> new TreeMap<>())
                    .computeIfAbsent(f.champion, k -> new Cell()).add(f);
        }
        List<Curve> out = new ArrayList<>();
        byLane.forEach((lane, cells) -> {
            Map<String, Map<String, double[]>> z = new TreeMap<>();
            cells.values().forEach(PowerCurveModel::unblock);
            cells.forEach((k, v) -> z.put(k, standard(v)));
            java.util.TreeSet<String> names = new java.util.TreeSet<>();
            cells.values().forEach(v -> names.addAll(v.keySet()));
            for (String c : names) {
                Curve x = curve(c, lane, cells, z, seed);
                if (x != null) {
                    out.add(x);
                }
            }
            edges(out, lane, cells, seed, PowerCurveService.num(rules.get("vantagem")));
        });
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Curve curve(String champion, String lane, Map<String, Map<String, Cell>> cells, Map<String, Map<String, double[]>> z,
                               Map<String, Object> seed) {
        Map<String, Object> rules = PowerCurveService.map(seed.get("regras"));
        Curve x = new Curve();
        x.champion = champion;
        x.lane = lane;
        Map<String, Double> errors = new LinkedHashMap<>();
        for (Map.Entry<String, Object> m : PowerCurveService.map(seed.get("momentos")).entrySet()) {
            double sum = 0;
            double var = 0;
            int n = 0;
            for (Map.Entry<String, Object> t : PowerCurveService.map(m.getValue()).entrySet()) {
                for (Object minute : (List<Object>) t.getValue()) {
                    double[] v = z.getOrDefault(t.getKey() + "|" + PowerCurveService.num(minute) + "|0.0", Map.of()).get(champion);
                    if (v != null) {
                        sum += v[0];
                        var += v[1] * v[1];
                        n++;
                    }
                }
            }
            if (n == 0) {
                return null;   // a moment nobody fought: no curve
            }
            x.moments.put(m.getKey(), PowerCurveService.round(sum / n));
            errors.put(m.getKey(), Math.sqrt(var) / n);
        }
        double early = x.moments.get(EARLY);
        double mid = x.moments.get(MID);
        double late = x.moments.get(LATE);
        x.trend = PowerCurveService.round(late - early);
        x.error = PowerCurveService.round(Math.hypot(errors.get(EARLY), errors.get(LATE)));
        double cut = PowerCurveService.num(rules.get("tendencia"));
        double hump = mid - (early + late) / 2;
        double humpError = Math.sqrt(Math.pow(errors.get(MID), 2) + (Math.pow(errors.get(EARLY), 2) + Math.pow(errors.get(LATE), 2)) / 4);
        double humpCut = PowerCurveService.num(rules.get("meio"));
        double level = (early + mid + late) / 3;
        double t;   // how many standard errors back the shape: a change against none, or no change against the cut
        if (Math.abs(x.trend) >= cut) {
            x.shape = x.trend > 0 ? LATE : EARLY;
            t = Math.abs(x.trend) / Math.max(1e-6, x.error);
        } else if (hump >= humpCut) {
            x.shape = MID;
            t = hump / Math.max(1e-6, humpError);
        } else {
            x.shape = level >= PowerCurveService.num(rules.get("sempre")) ? ALWAYS : null;
            t = 1 + Math.min((cut - Math.abs(x.trend)) / Math.max(1e-6, x.error), (humpCut - hump) / Math.max(1e-6, humpError));
        }
        Map<String, Object> sure = PowerCurveService.map(rules.get("confianca"));
        x.sure = t >= PowerCurveService.num(sure.get("alta")) ? "alta" : t >= PowerCurveService.num(sure.get("media")) ? "media" : "baixa";
        // the peak: the first team minute near the best one (a shape that is strong all along has none)
        z.forEach((cell, v) -> {
            String[] k = cell.split("\\|");
            if ("equipe".equals(k[0]) && "0.0".equals(k[2]) && v.containsKey(champion)) {
                x.minutes.put(Double.valueOf(k[1]), PowerCurveService.round(v.get(champion)[0]));
            }
        });
        if (x.shape != null && !ALWAYS.equals(x.shape)) {
            double near = PowerCurveService.num(rules.get("pico_perto"));
            Map<Double, Double> of = inMoment(x, seed);
            double best = of.values().stream().mapToDouble(Double::doubleValue).max().orElse(0);
            for (Map.Entry<Double, Double> e : of.entrySet()) {
                if (e.getValue() >= best - near) {
                    x.peakMinute = e.getKey();
                    Cell at = cells.get("equipe|" + e.getKey() + "|0.0").get(champion);
                    x.peakLevel = (int) Math.round(at.level / at.n);
                    break;
                }
            }
        }
        return x;
    }

    /** The team minutes of the shape's own moment (an early champion peaks early, whatever a later wobble says). */
    @SuppressWarnings("unchecked")
    private static Map<Double, Double> inMoment(Curve x, Map<String, Object> seed) {
        Object own = PowerCurveService.map(PowerCurveService.map(seed.get("momentos")).get(x.shape)).get("equipe");
        Map<Double, Double> out = new TreeMap<>();
        if (own instanceof List) {
            for (Object m : (List<Object>) own) {
                Double v = x.minutes.get(PowerCurveService.num(m));
                if (v != null) {
                    out.put(PowerCurveService.num(m), v);
                }
            }
        }
        return out;
    }

    /** The mark "needs a lead": how much the lead and the deficit change the fight, against the lane's peers. */
    private static void edges(List<Curve> curves, String lane, Map<String, Map<String, Cell>> cells, Map<String, Object> seed, double cut) {
        Map<String, Object> e = PowerCurveService.map(seed.get("vantagem"));
        String at = "equipe|" + PowerCurveService.num(e.get("minuto")) + "|";
        double d = PowerCurveService.num(e.get("diferenca"));
        Map<String, Cell> ahead = cells.getOrDefault(at + d, Map.of());
        Map<String, Cell> behind = cells.getOrDefault(at + -d, Map.of());
        Map<String, Double> gap = new TreeMap<>();
        ahead.forEach((c, v) -> {
            if (behind.containsKey(c)) {
                gap.put(c, v.mean() - behind.get(c).mean());
            }
        });
        double mean = gap.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double sd = Math.sqrt(gap.values().stream().mapToDouble(v -> (v - mean) * (v - mean)).sum() / Math.max(1, gap.size() - 1));
        for (Curve x : curves) {
            Double g = x.lane.equals(lane) ? gap.get(x.champion) : null;
            if (g != null && sd > 1e-9) {
                x.edge = PowerCurveService.round((g - mean) / sd);
                x.needsLead = x.edge >= cut;
            }
        }
    }
}
