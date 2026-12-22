package com.ornnplanner.arena.guide;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 22, part 3: a guide as a branched build. The tree the editor writes (conditions with "sim" and "não", each
 * followed by what comes after it) is a graph without cycles: every path walks the purchases, and the branches meet
 * again where their remaining steps are the same. This reads it as a core and its branches:
 * <ul>
 *   <li>the <b>core</b> is the default path (no condition holds);</li>
 *   <li>a <b>branch</b> is every other path, cut to the piece that differs from the core: it leaves the core after the
 *   common start and rejoins it where both have the same remaining steps (compared from the end), or goes on to the end
 *   by itself;</li>
 *   <li>the <b>graph</b>: the core's steps chained, each branch's steps between its exit and its return, the conditions on
 *   the branch's first edge.</li>
 * </ul>
 * Pure; no rule names a champion or an item.
 */
public final class GuideGraph {

    private GuideGraph() {
    }

    /** One path of the tree with the conditions it takes. */
    public static class Walk {
        public List<Guide.Node> steps = new ArrayList<>();
        public List<Guide.Condition> yes = new ArrayList<>();
        public List<Guide.Condition> no = new ArrayList<>();
        public double weight = 1;
    }

    /** A branch: where it leaves the core, the steps it buys instead of the core's, and where it rejoins. */
    public static class Branch {
        public int index;
        /** The conditions that send the reading here, in words (pt-BR). */
        public List<String> when = new ArrayList<>();
        public List<Guide.Condition> conditions = new ArrayList<>();
        /** The core's step index it leaves at (the steps before are common). */
        public int at;
        /** Its own steps. */
        public List<Guide.Node> steps = new ArrayList<>();
        /** The core's steps it replaces. */
        public List<Guide.Node> replaced = new ArrayList<>();
        /** The core's step index it rejoins at (null = it goes to the end by itself). */
        public Integer rejoin;
        /** How often its conditions hold (the product of the frequencies; 0.5 per unknown one). */
        public double weight;
        /** The whole path, for "a build completa daquele caminho". */
        public List<Guide.Node> path = new ArrayList<>();
    }

    /** A graph node (a step) and edge. */
    public static class GraphNode {
        public String id;
        public Guide.Node step;
        public boolean core;
    }

    public static class Edge {
        public String from;
        public String to;
        /** Words of the conditions on this edge (empty = the default way). */
        public List<String> when = new ArrayList<>();
    }

    /** The guide's shape. */
    public static class Shape {
        public List<Guide.Node> core = new ArrayList<>();
        public List<Branch> branches = new ArrayList<>();
        public List<GraphNode> nodes = new ArrayList<>();
        public List<Edge> edges = new ArrayList<>();
    }

    /** Every path of the tree, the core first. */
    public static List<Walk> walks(List<Guide.Node> nodes) {
        List<Walk> out = new ArrayList<>();
        expand(nodes == null ? List.of() : nodes, 0, new Walk(), out);
        return out;
    }

    private static void expand(List<Guide.Node> nodes, int i, Walk w, List<Walk> out) {
        if (i >= nodes.size()) {
            out.add(w);
            return;
        }
        Guide.Node n = nodes.get(i);
        if (!"condicao".equals(n.kind)) {
            w.steps.add(n);
            expand(nodes, i + 1, w, out);
            return;
        }
        double f = n.frequency == null ? 0.5 : Math.max(0, Math.min(1, n.frequency));
        List<Guide.Node> rest = nodes.subList(i + 1, nodes.size());
        // "não" first: the core is the first walk
        Walk no = copy(w);
        no.weight *= 1 - f;
        no.no.add(n.cond);
        List<Guide.Node> b = new ArrayList<>(n.otherwise);
        b.addAll(rest);
        expand(b, 0, no, out);
        Walk yes = copy(w);
        yes.weight *= f;
        yes.yes.add(n.cond);
        List<Guide.Node> a = new ArrayList<>(n.then);
        a.addAll(rest);
        expand(a, 0, yes, out);
    }

    private static Walk copy(Walk w) {
        Walk c = new Walk();
        c.steps = new ArrayList<>(w.steps);
        c.yes = new ArrayList<>(w.yes);
        c.no = new ArrayList<>(w.no);
        c.weight = w.weight;
        return c;
    }

    /** The core and the branches (only the piece that changes), and the graph. */
    public static Shape shape(List<Guide.Node> nodes) {
        Shape s = new Shape();
        List<Walk> walks = walks(nodes);
        if (walks.isEmpty()) {
            return s;
        }
        List<Guide.Node> core = walks.get(0).steps;
        s.core = core;
        Map<String, Branch> seen = new LinkedHashMap<>();
        for (int w = 1; w < walks.size(); w++) {
            Walk walk = walks.get(w);
            List<Guide.Node> p = walk.steps;
            int pre = 0;
            while (pre < p.size() && pre < core.size() && Guide.sameStep(p.get(pre), core.get(pre))) {
                pre++;
            }
            int suf = 0;
            while (suf < p.size() - pre && suf < core.size() - pre
                    && Guide.sameStep(p.get(p.size() - 1 - suf), core.get(core.size() - 1 - suf))) {
                suf++;
            }
            List<Guide.Node> own = new ArrayList<>(p.subList(pre, p.size() - suf));
            List<Guide.Node> replaced = new ArrayList<>(core.subList(pre, core.size() - suf));
            if (own.isEmpty() && replaced.isEmpty()) {
                continue;   // the same purchases as the core (a condition that changes nothing)
            }
            String key = pre + "|" + keys(own) + "|" + keys(replaced);
            Branch b = seen.get(key);
            if (b == null) {
                b = new Branch();
                b.index = seen.size();
                b.at = pre;
                b.steps = own;
                b.replaced = replaced;
                b.rejoin = suf > 0 ? core.size() - suf : null;
                b.path = p;
                b.conditions = new ArrayList<>(walk.yes);
                for (Guide.Condition c : walk.yes) {
                    seenWhen(b, Guide.describe(c));
                }
                seen.put(key, b);
            }
            b.weight += walk.weight;
        }
        s.branches = new ArrayList<>(seen.values());
        // the graph
        for (int i = 0; i < core.size(); i++) {
            GraphNode g = new GraphNode();
            g.id = "c" + i;
            g.step = core.get(i);
            g.core = true;
            s.nodes.add(g);
            if (i > 0) {
                s.edges.add(edge("c" + (i - 1), "c" + i, List.of()));
            }
        }
        for (Branch b : s.branches) {
            String prev = b.at == 0 ? "inicio" : "c" + (b.at - 1);
            for (int i = 0; i < b.steps.size(); i++) {
                GraphNode g = new GraphNode();
                g.id = "b" + b.index + "_" + i;
                g.step = b.steps.get(i);
                s.nodes.add(g);
                s.edges.add(edge(prev, g.id, i == 0 ? b.when : List.of()));
                prev = g.id;
            }
            s.edges.add(edge(prev, b.rejoin == null ? "fim" : "c" + b.rejoin, b.steps.isEmpty() ? b.when : List.of()));
        }
        return s;
    }

    private static void seenWhen(Branch b, String w) {
        if (!b.when.contains(w)) {
            b.when.add(w);
        }
    }

    private static Edge edge(String from, String to, List<String> when) {
        Edge e = new Edge();
        e.from = from;
        e.to = to;
        e.when = new ArrayList<>(when);
        return e;
    }

    private static String keys(List<Guide.Node> steps) {
        StringBuilder sb = new StringBuilder();
        for (Guide.Node n : steps) {
            sb.append(n.decision).append(':').append(n.itemId).append(':').append(n.buildId)
                    .append(':').append(n.runePage == null ? "" : n.runePage.keystone)
                    .append(':').append(n.sells == null ? "" : n.sells).append(':').append(n.atMinute == null ? "" : n.atMinute)
                    .append(':').append(n.afterMinutes == null ? "" : n.afterMinutes).append(',');
        }
        return sb.toString();
    }
}
