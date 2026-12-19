package com.ornnplanner.arena.guide;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 22, part 4: a guide assembled from real cases. The core is the first candidate (the best natural build: its
 * first two items and boots are what a winnable match closes); every condition the cases can be told apart by (the lane
 * opponent's subclass or mechanic, the enemy team's mechanics or damage) splits the cases, and where another candidate
 * beats the core on the cases where the condition holds by {@code minGain} points, the condition becomes a branch to it.
 * Cases that give the same start become the core; what differs becomes a branch with the condition that separates the
 * cases (the reconnection then cuts each branch to the piece that changes). Pure and deterministic.
 */
public final class GuideAssembly {

    private GuideAssembly() {
    }

    /** A candidate build: its label and its purchase order (finished items and boots, components left out). */
    public static class Candidate {
        public String label;
        public List<Long> order = new ArrayList<>();
        public Set<Long> boots = Set.of();
    }

    /** One case: the match as the guide reads it, its weight and each candidate's score there (0..1; NaN = not measured). */
    public static class CaseScores {
        public Guide.Context ctx;
        public double weight = 1;
        public double[] scores;
    }

    /** A branch found: its condition, the candidate it sends to, the gain and the share of the cases it covers. */
    public static class Found {
        public Guide.Condition condition;
        public String when;
        public int candidate;
        public String label;
        public double gain;
        public double support;
        public double coreScore;
        public double branchScore;
    }

    /** The result: the guide's tree and the branches with their reasons. */
    public static class Result {
        public List<Guide.Node> nodes = new ArrayList<>();
        public List<Found> branches = new ArrayList<>();
        public double coreNote;
        public double guideNote;
    }

    /** The conditions a case can be told apart by, from its context (no name: subclasses and mechanics). */
    public static List<Guide.Condition> conditionsOf(Guide.Context ctx) {
        Map<String, Guide.Condition> out = new LinkedHashMap<>();
        if (ctx.laneOpponent != null) {
            for (String s : ctx.laneOpponent.subclasses) {
                add(out, "adversario_subclasse", s, null);
            }
            for (String m : ctx.laneOpponent.mechanics) {
                add(out, "adversario_mecanica", m, null);
            }
            // Rodada 28, part 6: the lane opponent's threat profile (labels and damage type), when the context reads it
            for (String p : Guide.profileOf(ctx.laneOpponent, ctx)) {
                add(out, "adversario_perfil", p, null);
            }
        }
        Map<String, Integer> prof = new LinkedHashMap<>();
        for (Guide.Enemy e : ctx.enemies) {
            new java.util.LinkedHashSet<>(Guide.profileOf(e, ctx)).forEach(p -> prof.merge(p, 1, Integer::sum));
        }
        prof.forEach((p, n) -> {
            for (int k = 1; k <= Math.min(n, 3); k++) {
                add(out, "inimigos_perfil", p, k);
            }
        });
        Map<String, Integer> mech = new LinkedHashMap<>();
        Map<String, Integer> dmg = new LinkedHashMap<>();
        for (Guide.Enemy e : ctx.enemies) {
            new java.util.LinkedHashSet<>(e.mechanics).forEach(m -> mech.merge(m, 1, Integer::sum));
            if (e.damage != null) {
                dmg.merge(e.damage, 1, Integer::sum);
            }
        }
        mech.forEach((m, n) -> {
            for (int k = 1; k <= Math.min(n, 3); k++) {
                add(out, "inimigos_mecanica", m, k);
            }
        });
        dmg.forEach((d, n) -> {
            if (!"misto".equals(d)) {
                for (int k = 2; k <= Math.min(n, 4); k++) {
                    add(out, "inimigos_dano", d, k);
                }
            }
        });
        // the guide tree: my team's composition (its main classes and what it hits with), so a branch can follow it
        Map<String, Integer> classes = new LinkedHashMap<>();
        Map<String, Integer> mine = new LinkedHashMap<>();
        for (Guide.Enemy a : ctx.allies == null ? List.<Guide.Enemy>of() : ctx.allies) {
            if (a.championClass != null) {
                classes.merge(a.championClass, 1, Integer::sum);
            }
            if (a.damage != null && !"misto".equals(a.damage)) {
                mine.merge(a.damage, 1, Integer::sum);
            }
        }
        classes.forEach((c, n) -> {
            for (int k = 1; k <= Math.min(n, 2); k++) {
                add(out, "aliados_classe", c, k);
            }
        });
        mine.forEach((d, n) -> {
            for (int k = 2; k <= Math.min(n, 4); k++) {
                add(out, "aliados_dano", d, k);
            }
        });
        return new ArrayList<>(out.values());
    }

    private static void add(Map<String, Guide.Condition> out, String type, String value, Integer count) {
        Guide.Condition c = new Guide.Condition();
        c.type = type;
        c.value = value;
        c.count = count;
        out.putIfAbsent(type + "|" + value + "|" + count, c);
    }

    /**
     * The guide: the core is candidate 0; the conditions are tried on the cases; each kept branch must cover between
     * {@code minSupport} and 1 - minSupport of the cases' weight and gain {@code minGain} (0..100 points) over the core on
     * them. The best gains first, at most {@code maxBranches}, a later one only if its cases are not mostly already
     * covered by an earlier one's.
     */
    public static Result assemble(List<Candidate> cands, List<CaseScores> cases, double minGain, double minSupport, int maxBranches) {
        Result r = new Result();
        if (cands.isEmpty()) {
            return r;
        }
        double total = cases.stream().mapToDouble(c -> c.weight).sum();
        r.coreNote = mean(cases, 0, null);
        List<Guide.Condition> all = new ArrayList<>();
        Map<String, Guide.Condition> seen = new LinkedHashMap<>();
        for (CaseScores c : cases) {
            for (Guide.Condition k : conditionsOf(c.ctx)) {
                seen.putIfAbsent(k.type + "|" + k.value + "|" + k.count, k);
            }
        }
        all.addAll(seen.values());
        List<Found> found = new ArrayList<>();
        for (Guide.Condition k : all) {
            List<CaseScores> in = new ArrayList<>();
            for (CaseScores c : cases) {
                if (Guide.holds(k, c.ctx)) {
                    in.add(c);
                }
            }
            double w = in.stream().mapToDouble(c -> c.weight).sum();
            double support = total <= 0 ? 0 : w / total;
            if (in.isEmpty() || support < minSupport || support > 1 - minSupport) {
                continue;
            }
            double core = mean(in, 0, null);
            int best = 0;
            double top = core;
            for (int i = 1; i < cands.size(); i++) {
                double m = mean(in, i, null);
                if (!Double.isNaN(m) && m > top + 1e-12) {
                    top = m;
                    best = i;
                }
            }
            if (best == 0 || top - core < minGain) {
                continue;
            }
            Found f = new Found();
            f.condition = k;
            f.when = Guide.describe(k);
            f.candidate = best;
            f.label = cands.get(best).label;
            f.gain = top - core;
            f.support = support;
            f.coreScore = core;
            f.branchScore = top;
            found.add(f);
        }
        found.sort(Comparator.comparingDouble((Found f) -> -(f.gain * f.support)).thenComparing(f -> f.when));
        List<Found> kept = new ArrayList<>();
        List<List<CaseScores>> covered = new ArrayList<>();
        for (Found f : found) {
            if (kept.size() >= maxBranches) {
                break;
            }
            List<CaseScores> in = new ArrayList<>();
            cases.forEach(c -> {
                if (Guide.holds(f.condition, c.ctx)) {
                    in.add(c);
                }
            });
            boolean redundant = false;
            for (List<CaseScores> prev : covered) {
                long shared = in.stream().filter(prev::contains).count();
                if (shared >= 0.8 * in.size()) {
                    redundant = true;
                    break;
                }
            }
            if (!redundant) {
                kept.add(f);
                covered.add(in);
            }
        }
        r.branches = kept;
        // the tree: a chain of conditions, each "sim" the candidate's order, the last "não" the core's
        List<Guide.Node> chain = r.nodes;
        for (Found f : kept) {
            Guide.Node c = new Guide.Node();
            c.kind = "condicao";
            c.cond = f.condition;
            c.frequency = f.support;
            c.note = String.format(Locale.ROOT, "%s: %.0f nos casos em que vale, contra %.0f do núcleo", f.label, f.branchScore, f.coreScore);
            c.then = decisions(cands.get(f.candidate));
            chain.add(c);
            chain = c.otherwise;
        }
        chain.addAll(decisions(cands.get(0)));
        r.nodes = Guide.normalize(r.nodes);
        // the guide's note: each case takes the branch the guide reads for it
        double s = 0;
        double ws = 0;
        for (CaseScores c : cases) {
            int pick = 0;
            for (Found f : kept) {
                if (Guide.holds(f.condition, c.ctx)) {
                    pick = f.candidate;
                    break;
                }
            }
            double v = c.scores[pick];
            if (!Double.isNaN(v)) {
                s += c.weight * v;
                ws += c.weight;
            }
        }
        r.guideNote = ws <= 0 ? 0 : 100 * s / ws;
        return r;
    }

    /** A candidate's order as the guide's decisions (boots as "bota"). */
    public static List<Guide.Node> decisions(Candidate c) {
        List<Guide.Node> out = new ArrayList<>();
        for (Long id : c.order) {
            Guide.Node n = new Guide.Node();
            n.decision = c.boots.contains(id) ? "bota" : "item";
            n.itemId = id;
            out.add(n);
        }
        return out;
    }

    /** The weighted mean (0..100) of a candidate over cases (NaN when none is measured). */
    static double mean(List<CaseScores> cases, int cand, Double dflt) {
        double s = 0;
        double w = 0;
        for (CaseScores c : cases) {
            double v = c.scores[cand];
            if (!Double.isNaN(v)) {
                s += c.weight * v;
                w += c.weight;
            }
        }
        return w <= 0 ? (dflt == null ? Double.NaN : dflt) : 100 * s / w;
    }
}
