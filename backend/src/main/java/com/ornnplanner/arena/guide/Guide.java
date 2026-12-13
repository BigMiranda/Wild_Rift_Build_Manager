package com.ornnplanner.arena.guide;

import com.ornnplanner.repo.BuildRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A guide (Rodada 9, part 7): the logic "if X happens, I buy Y" of a champion, as a tree. A condition node holds the
 * branch taken when it holds ({@link Node#then}) and the other ({@link Node#otherwise}); a decision node is the next item
 * or component, a page of runes or a boot swap. Reading a guide walks it in order: nodes one after the other, a condition
 * going down the branch its context picks. No rule names a champion, item or rune.
 */
public final class Guide {

    private Guide() {
    }

    /** A node: a condition with its two branches, or a decision. */
    public static class Node {
        public String id;
        /** condicao | decisao */
        public String kind = "decisao";
        public Condition cond;
        public List<Node> then = new ArrayList<>();
        public List<Node> otherwise = new ArrayList<>();
        /** item | componente | bota | runas | estilo | build (Rodada 22: a build called, its items from here on) */
        public String decision;
        public Long itemId;
        /** Rodada 22: the build a "build" decision calls (a saved build: its items not held yet come in from here). */
        public Long buildId;
        public BuildRepository.RunePage runePage;
        public String note;
        /** How often this branch's condition holds in the scenarios (the evaluation's weight; null = even). */
        public Double frequency;
    }

    /**
     * A condition on the match. Types:
     * inimigos_arquetipo (value: an archetype key; count), inimigos_classe (value: a class; count),
     * inimigos_dano (value: magico | fisico; count: enemies whose damage is mostly that), adversario_rota (value: a
     * class or a champion), ouro (value: frente | atras), minuto (op: >= | <; number), item_adversario (itemId: an
     * enemy finished it); Rodada 14: inimigos_subclasse (value: subclasses separated by commas, any of them; count:
     * enemies with one of them), adversario_subclasse (value: the same, for the lane opponent); Rodada 22:
     * inimigos_mecanica (value: a mechanic the enemies have, from the counter-mechanics seed and the profile: cura,
     * escudos, linha_sem_fuga, saltos_curtos, projeteis, dano_pct_vida, dano_verdadeiro, item_feridas, item_corta_escudo,
     * linha_de_frente, split...; count), estilo (value: the requested play style), rota (value: my lane),
     * adversario_mecanica (value: a mechanic of the lane opponent); Rodada 28, part 6: adversario_perfil (value: threat
     * profile keys separated by commas, any of them: the lane opponent's lane profile, its labels and damage type) and
     * inimigos_perfil (the same; count: enemies with one of them).
     */
    public static class Condition {
        public String type;
        public String value;
        public Integer count;
        public String op = ">=";
        public Double number;
        public Long itemId;
    }

    /** One enemy as the guide sees it. */
    public static class Enemy {
        public String champion;
        public String championClass;
        public String archetype;
        /** Rodada 14: its subclasses (the wiki's, or the nearest by its profile: ChampionProfiles). */
        public List<String> subclasses = new ArrayList<>();
        /** fisico | magico | misto */
        public String damage;
        public List<Long> items = new ArrayList<>();
        /** Rodada 22: its mechanics (vulnerabilities and punishments of the counter-mechanics, linha_de_frente, split). */
        public List<String> mechanics = new ArrayList<>();
        /**
         * Rodada 28, part 6: its threat profile in the lane (the labels' keys and the damage type's), as the recipe reads
         * it. Null = not read yet: {@link #profileOf} asks the context's reader the first time a condition needs it.
         */
        public List<String> profile;
    }

    /** What a guide is read against. */
    public static class Context {
        public List<Enemy> enemies = new ArrayList<>();
        public Enemy laneOpponent;
        /** Gold minus the lane opponent's (0 = even). */
        public double goldDiff;
        public double minute;
        /** Rodada 22: the requested play style and my lane (null = not known: those conditions read false). */
        public String style;
        public String lane;
        /** Rodada 28, part 6: who reads an enemy's threat profile (null = unknown: the profile conditions read false). */
        @com.fasterxml.jackson.annotation.JsonIgnore
        public transient java.util.function.Function<String, List<String>> profiles;
    }

    /** An enemy's threat profile, read once through the context's reader (empty when there is none). */
    public static List<String> profileOf(Enemy e, Context ctx) {
        if (e == null) {
            return List.of();
        }
        if (e.profile == null) {
            List<String> p = null;
            if (ctx != null && ctx.profiles != null && e.champion != null) {
                try {
                    p = ctx.profiles.apply(e.champion);
                } catch (RuntimeException ex) {
                    p = null;   // a champion without fights: no profile
                }
            }
            if (p == null) {
                return List.of();   // not kept: another context may have a reader
            }
            e.profile = new ArrayList<>(p);
        }
        return e.profile;
    }

    /** Whether a condition holds in a context. */
    public static boolean holds(Condition c, Context ctx) {
        if (c == null || c.type == null) {
            return false;
        }
        int need = c.count == null ? 1 : c.count;
        switch (c.type) {
            case "inimigos_arquetipo":
                return ctx.enemies.stream().filter(e -> eq(e.archetype, c.value)).count() >= need;
            case "inimigos_classe":
                return ctx.enemies.stream().filter(e -> eq(e.championClass, c.value)).count() >= need;
            case "inimigos_dano":
                return ctx.enemies.stream().filter(e -> eq(e.damage, c.value)).count() >= need;
            case "adversario_rota":
                return ctx.laneOpponent != null && (eq(ctx.laneOpponent.champion, c.value) || eq(ctx.laneOpponent.championClass, c.value));
            case "ouro":
                return "frente".equals(c.value) ? ctx.goldDiff > 0 : "atras".equals(c.value) && ctx.goldDiff < 0;
            case "minuto": {
                double m = c.number == null ? 0 : c.number;
                return "<".equals(c.op) ? ctx.minute < m : ctx.minute >= m;
            }
            case "item_adversario":
                return c.itemId != null && ctx.enemies.stream().anyMatch(e -> e.items.contains(c.itemId));
            case "inimigos_subclasse":
                return ctx.enemies.stream().filter(e -> anyOf(e.subclasses, c.value)).count() >= need;
            case "adversario_subclasse":
                return ctx.laneOpponent != null && anyOf(ctx.laneOpponent.subclasses, c.value);
            case "inimigos_mecanica":
                return ctx.enemies.stream().filter(e -> anyOf(e.mechanics, c.value)).count() >= need;
            case "adversario_mecanica":
                return ctx.laneOpponent != null && anyOf(ctx.laneOpponent.mechanics, c.value);
            case "adversario_perfil":
                return ctx.laneOpponent != null && anyOf(profileOf(ctx.laneOpponent, ctx), c.value);
            case "inimigos_perfil":
                return ctx.enemies.stream().filter(e -> anyOf(profileOf(e, ctx), c.value)).count() >= need;
            case "estilo":
                return eq(ctx.style, c.value);
            case "rota":
                return eq(ctx.lane, c.value);
            default:
                return false;
        }
    }

    /** Whether one of a champion's subclasses is in a list separated by commas. */
    static boolean anyOf(List<String> subclasses, String list) {
        if (subclasses == null || list == null) {
            return false;
        }
        for (String want : list.split(",")) {
            if (subclasses.stream().anyMatch(s -> eq(s, want))) {
                return true;
            }
        }
        return false;
    }

    private static boolean eq(String a, String b) {
        return a != null && b != null && a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
    }

    /** Rodada 28, part 6: the conditions a context meets on its way through the guide, in words ("X: sim" / "X: não"). */
    public static List<String> trace(List<Node> nodes, Context ctx) {
        List<String> out = new ArrayList<>();
        traceInto(nodes, ctx, out);
        return out;
    }

    private static void traceInto(List<Node> nodes, Context ctx, List<String> out) {
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if ("condicao".equals(n.kind)) {
                boolean yes = holds(n.cond, ctx);
                out.add(describe(n.cond) + (yes ? ": sim" : ": não"));
                traceInto(yes ? n.then : n.otherwise, ctx, out);
            }
        }
    }

    /** The decisions a context takes through the guide, in order. */
    public static List<Node> read(List<Node> nodes, Context ctx) {
        List<Node> out = new ArrayList<>();
        walk(nodes, ctx, out);
        return out;
    }

    private static void walk(List<Node> nodes, Context ctx, List<Node> out) {
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if ("condicao".equals(n.kind)) {
                walk(holds(n.cond, ctx) ? n.then : n.otherwise, ctx, out);
            } else {
                out.add(n);
            }
        }
    }

    /**
     * The paths of a guide: every way through its conditions, each with its decisions and the product of the
     * frequencies on the way (null frequencies split a condition evenly). What the evaluation weighs.
     */
    public static List<Path> paths(List<Node> nodes) {
        List<Path> out = new ArrayList<>();
        expand(nodes == null ? List.of() : nodes, 0, new Path(), out);
        return out;
    }

    /** A path through a guide: its decisions, its weight and the choices on the way. */
    public static class Path {
        public List<Node> decisions = new ArrayList<>();
        public double weight = 1;
        public List<String> choices = new ArrayList<>();

        Path copy() {
            Path p = new Path();
            p.decisions = new ArrayList<>(decisions);
            p.weight = weight;
            p.choices = new ArrayList<>(choices);
            return p;
        }
    }

    private static void expand(List<Node> nodes, int i, Path p, List<Path> out) {
        if (i >= nodes.size()) {
            out.add(p);
            return;
        }
        Node n = nodes.get(i);
        if (!"condicao".equals(n.kind)) {
            p.decisions.add(n);
            expand(nodes, i + 1, p, out);
            return;
        }
        double f = n.frequency == null ? 0.5 : Math.max(0, Math.min(1, n.frequency));
        List<Node> rest = nodes.subList(i + 1, nodes.size());
        Path yes = p.copy();
        yes.weight *= f;
        yes.choices.add(describe(n.cond) + ": sim");
        List<Node> a = new ArrayList<>(n.then);
        a.addAll(rest);
        expand(a, 0, yes, out);
        Path no = p.copy();
        no.weight *= 1 - f;
        no.choices.add(describe(n.cond) + ": não");
        List<Node> b = new ArrayList<>(n.otherwise);
        b.addAll(rest);
        expand(b, 0, no, out);
    }

    /** A condition in words (pt-BR, as the guides are shown). */
    public static String describe(Condition c) {
        if (c == null) {
            return "?";
        }
        String n = c.count == null || c.count <= 1 ? "" : c.count + " ou mais ";
        switch (c.type == null ? "" : c.type) {
            case "inimigos_arquetipo":
                return n + "inimigos com build " + c.value;
            case "inimigos_classe":
                return n + "inimigos " + c.value;
            case "inimigos_dano":
                return n + "inimigos com dano " + ("magico".equals(c.value) ? "mágico" : "físico") + " alto";
            case "adversario_rota":
                return "adversário de rota " + c.value;
            case "ouro":
                return "frente".equals(c.value) ? "estou à frente em ouro" : "estou atrás em ouro";
            case "minuto":
                return ("<".equals(c.op) ? "antes dos " : "a partir dos ") + (c.number == null ? 0 : c.number.intValue()) + " min";
            case "item_adversario":
                return "o adversário fechou o item " + c.itemId;
            case "inimigos_subclasse":
                return n + "inimigos " + String.join(" ou ", c.value == null ? new String[0] : c.value.split(","));
            case "adversario_subclasse":
                return "adversário de rota " + String.join(" ou ", c.value == null ? new String[0] : c.value.split(","));
            case "inimigos_mecanica":
                return n + "inimigos com " + String.join(" ou ", c.value == null ? new String[0] : c.value.split(","));
            case "adversario_mecanica":
                return "adversário de rota com " + String.join(" ou ", c.value == null ? new String[0] : c.value.split(","));
            case "adversario_perfil":
                return "adversário de rota com perfil " + profileWords(c.value);
            case "inimigos_perfil":
                return n + "inimigos com perfil " + profileWords(c.value);
            case "estilo":
                return "estilo " + c.value;
            case "rota":
                return "na rota " + c.value;
            default:
                return c.type;
        }
    }

    /** A profile list in words: the keys with spaces, "ou" between them (contato_repetitivo -> contato repetitivo). */
    static String profileWords(String list) {
        List<String> out = new ArrayList<>();
        for (String k : list == null ? new String[0] : list.split(",")) {
            out.add(k.trim().replace('_', ' '));
        }
        return String.join(" ou ", out);
    }

    // ------------------------------------------------------------------ Rodada 28, part 6: the pre-match block

    /**
     * One line of a guide's pre-match block: the page and spells to start with when its condition holds (null = always).
     * The block is read in order and the first line that holds is the match's; a guide without it starts with the
     * build's page and spells, as before.
     */
    public static class PreMatch {
        public Condition cond;
        public BuildRepository.RunePage runePage;
        public List<String> spells;
        public String note;
    }

    /** The pre-match line a context takes (the first that holds; null = none: the build's own). */
    public static PreMatch preMatch(List<PreMatch> block, Context ctx) {
        for (PreMatch p : block == null ? List.<PreMatch>of() : block) {
            if (p != null && (p.cond == null || holds(p.cond, ctx))) {
                return p;
            }
        }
        return null;
    }

    /**
     * The pre-match block reduced to a match: lines whose condition is of a {@code known} type are decided (the first
     * that holds ends the block; one that fails goes away); lines of other types stay, in order.
     */
    public static List<PreMatch> reducePre(List<PreMatch> block, Context ctx, java.util.Set<String> known) {
        List<PreMatch> out = new ArrayList<>();
        for (PreMatch p : block == null ? List.<PreMatch>of() : block) {
            if (p == null) {
                continue;
            }
            if (p.cond == null || known.contains(p.cond.type) && holds(p.cond, ctx)) {
                PreMatch x = new PreMatch();
                x.runePage = p.runePage;
                x.spells = p.spells;
                x.note = p.note == null && p.cond != null ? describe(p.cond) : p.note;
                out.add(x);
                break;
            }
            if (!known.contains(p.cond.type)) {
                out.add(p);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ Rodada 22: the guide as a branched build

    /**
     * The reconnection, detected on save: a condition whose two branches end with the same decisions has that common end
     * moved after it, where both sides meet again (the branch "rejoins the core"). The reading never changes: a branch is
     * followed by what comes after the condition, so [if X: A, C else B, C] reads as [if X: A else B], C. Recursive.
     */
    public static List<Node> normalize(List<Node> nodes) {
        List<Node> out = new ArrayList<>();
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if (!"condicao".equals(n.kind)) {
                out.add(n);
                continue;
            }
            n.then = normalize(n.then);
            n.otherwise = normalize(n.otherwise);
            // the common start goes before the condition (both sides buy it first)
            while (!n.then.isEmpty() && !n.otherwise.isEmpty() && !"condicao".equals(n.then.get(0).kind)
                    && !"condicao".equals(n.otherwise.get(0).kind) && sameStep(n.then.get(0), n.otherwise.get(0))) {
                out.add(n.then.get(0));
                n.then = new ArrayList<>(n.then.subList(1, n.then.size()));
                n.otherwise = new ArrayList<>(n.otherwise.subList(1, n.otherwise.size()));
            }
            List<Node> common = new ArrayList<>();
            while (!n.then.isEmpty() && !n.otherwise.isEmpty()) {
                Node a = n.then.get(n.then.size() - 1);
                Node b = n.otherwise.get(n.otherwise.size() - 1);
                if ("condicao".equals(a.kind) || "condicao".equals(b.kind) || !sameStep(a, b)) {
                    break;
                }
                common.add(0, a);
                n.then = new ArrayList<>(n.then.subList(0, n.then.size() - 1));
                n.otherwise = new ArrayList<>(n.otherwise.subList(0, n.otherwise.size() - 1));
            }
            out.add(n);
            out.addAll(common);
        }
        return out;
    }

    /**
     * The conditions the draft decides (the compositions, the lanes, the style): with them known, a guide reduces to the
     * branches of that match; the others (gold, minute, finished items) stay for the game.
     */
    public static final java.util.Set<String> DRAFT = java.util.Set.of("inimigos_classe", "inimigos_dano", "inimigos_subclasse",
            "inimigos_mecanica", "adversario_rota", "adversario_subclasse", "adversario_mecanica", "rota", "estilo",
            "adversario_perfil", "inimigos_perfil");

    /**
     * Rodada 22, part 4: a guide reduced to the branches of a match: every condition of {@code known} types is decided by
     * the context and replaced by its branch; the rest stay, their branches reduced too.
     */
    public static List<Node> reduce(List<Node> nodes, Context ctx, java.util.Set<String> known) {
        List<Node> out = new ArrayList<>();
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if (!"condicao".equals(n.kind)) {
                out.add(n);
            } else if (n.cond != null && known.contains(n.cond.type)) {
                out.addAll(reduce(holds(n.cond, ctx) ? n.then : n.otherwise, ctx, known));
            } else {
                Node c = new Node();
                c.id = n.id;
                c.kind = n.kind;
                c.cond = n.cond;
                c.note = n.note;
                c.frequency = n.frequency;
                c.then = reduce(n.then, ctx, known);
                c.otherwise = reduce(n.otherwise, ctx, known);
                out.add(c);
            }
        }
        return normalize(out);
    }

    /** Two decisions that buy the same thing (an item, the runes' keystone, a style, a called build). */
    public static boolean sameStep(Node a, Node b) {
        if (a == null || b == null || !java.util.Objects.equals(a.decision == null ? "item" : a.decision, b.decision == null ? "item" : b.decision)) {
            return false;
        }
        if ("runas".equals(a.decision)) {
            return a.runePage != null && b.runePage != null && java.util.Objects.equals(a.runePage.keystone, b.runePage.keystone)
                    && java.util.Objects.equals(a.runePage.primaryRunes, b.runePage.primaryRunes)
                    && java.util.Objects.equals(a.runePage.secondaryRune, b.runePage.secondaryRune);
        }
        if ("estilo".equals(a.decision)) {
            return java.util.Objects.equals(a.note, b.note);
        }
        if ("build".equals(a.decision)) {
            return java.util.Objects.equals(a.buildId, b.buildId);
        }
        return java.util.Objects.equals(a.itemId, b.itemId);
    }
}
