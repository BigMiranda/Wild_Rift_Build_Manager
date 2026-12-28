package com.ornnplanner.arena.guide;

import com.ornnplanner.engine.BuildData;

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
        /**
         * item | componente | bota | runas | feiticos | estilo | build (Rodada 22: a build called, its items from here on) |
         * saida | momento | venda | ajustes (Rodada 39)
         */
        public String decision;
        public Long itemId;
        /** Rodada 22: the build a "build" decision calls (a saved build: its items not held yet come in from here). */
        public Long buildId;
        public BuildData.RunePage runePage;
        /** Rodada 38: the summoner spells a "feiticos" decision picks (left out of the JSON when there are none). */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public List<String> spells;
        public String note;
        /** How often this branch's condition holds in the scenarios (the evaluation's weight; null = even). */
        public Double frequency;
        /** Rodada 34: a "saida" decision points to one of the guide's exits by its id (a leaf of the tree). */
        public String exit;
        /**
         * Rodada 39: a "momento" decision, as the planner's purchase moment ({@link BuildData.Step}): what comes after it
         * waits for an exact game minute, or for so many minutes after the previous purchase (one of the two).
         */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public Double atMinute;
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public Double afterMinutes;
        /** Rodada 39: a "venda" decision sells one held copy of this item ({@link #itemId} stays empty: nothing is bought). */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public Long sells;
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public String sellWhen;
        /** Rodada 39: a purchase's own choices in the build it came from (null = the defaults). */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public Boolean includeConditional;
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public String assume;
        /**
         * Rodada 39: an "ajustes" decision carries the rest of an edited build put in the guide: {nome, goldPerMin,
         * xpPerMin, assumeHalfItems, assumeSmallItems, championSetup, itemSetup, matchEnd}. The last one on a path holds.
         */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public java.util.Map<String, Object> setup;
    }

    /**
     * Rodada 34: an exit of a guide, what a path of its tree arrives at: a build (items in order, runes, spells), a style
     * (purpose, plan, posture), tactical rules, the measured qualities and two separate notes in stars (the AI's, from
     * the measures, and the user's). A guide has a few (at most the seed's `saidas.maximo`).
     */
    public static class Exit {
        public String id;
        public String nome;
        public List<Long> itens = new ArrayList<>();
        public BuildData.RunePage runePage;
        public List<String> feiticos = new ArrayList<>();
        public String proposito;
        public String plano;
        public String postura;
        public List<Rule> regras = new ArrayList<>();
        /** The measured qualities (part 4): efetividade, versatilidade, seguranca, carregar, dificuldade, por_perfil... */
        public java.util.Map<String, Object> qualidades = new java.util.LinkedHashMap<>();
        @com.fasterxml.jackson.annotation.JsonProperty("nota_ia")
        public Double notaIa;
        @com.fasterxml.jackson.annotation.JsonProperty("nota_usuario")
        public Double notaUsuario;
        /** Beside the AI's note, never inside it: {n: fights, baixo, alto} (the 95% range of the note, in stars). */
        public java.util.Map<String, Object> confianca;
        /** usuario | ia */
        public String origem;
        /** Rodada 34, part 4: the user renamed it (the measured name no longer replaces it). */
        @com.fasterxml.jackson.annotation.JsonProperty("nome_manual")
        public boolean nomeManual;
        /** True for an exit read from an old guide's path (not stored: the guide has none of its own). */
        public boolean derivada;
        /** The choices of the path it was read from (a derived exit), in words. */
        public List<String> caminho = new ArrayList<>();
    }

    /**
     * Rodada 34, part 3: a tactical rule of an exit: a plan of the seed's `planos_*` from a minute to another ("trocar e
     * recuar até o minuto 6; depois, punir o avanço"), with an optional note.
     */
    public static class Rule {
        public String plano;
        @com.fasterxml.jackson.annotation.JsonProperty("de_minuto")
        public Double deMinuto;
        @com.fasterxml.jackson.annotation.JsonProperty("ate_minuto")
        public Double ateMinuto;
        public String nota;
    }

    /** The plan of an exit's rules at a minute (null = none applies). */
    public static String planAt(List<Rule> rules, double minute) {
        for (Rule r : rules == null ? List.<Rule>of() : rules) {
            if (r == null || r.plano == null) {
                continue;
            }
            if ((r.deMinuto == null || minute >= r.deMinuto) && (r.ateMinuto == null || minute < r.ateMinuto)) {
                return r.plano;
            }
        }
        return null;
    }

    /**
     * Rodada 34: the exits a context arrives at: the ones the "saida" decisions on its path point to, in order (an id with
     * no exit is skipped). A guide with no exits of its own reads its path as one derived exit.
     */
    public static List<Exit> exitsOn(List<Node> nodes, List<Exit> exits, Context ctx) {
        List<Node> taken = read(nodes, ctx);
        if (exits == null || exits.isEmpty()) {
            List<String> choices = new ArrayList<>(trace(nodes, ctx));
            return List.of(derived(taken, choices, 0));
        }
        List<Exit> out = new ArrayList<>();
        for (Node n : taken) {
            if (!"saida".equals(n.decision) || n.exit == null) {
                continue;
            }
            exits.stream().filter(e -> n.exit.equals(e.id) && !out.contains(e)).findFirst().ifPresent(out::add);
        }
        return out;
    }

    /** Rodada 34: an old guide's paths as exits (each path one exit, named by its choices, with no note). */
    public static List<Exit> derivedExits(List<Node> nodes) {
        List<Exit> out = new ArrayList<>();
        List<Path> all = paths(nodes);
        for (int i = 0; i < all.size(); i++) {
            out.add(derived(all.get(i).decisions, all.get(i).choices, i));
        }
        return out;
    }

    private static Exit derived(List<Node> decisions, List<String> choices, int index) {
        Exit e = new Exit();
        e.id = "caminho-" + (index + 1);
        e.derivada = true;
        e.caminho = new ArrayList<>(choices);
        List<String> yes = new ArrayList<>();
        for (String c : choices) {
            if (c.endsWith(": sim")) {
                yes.add(c.substring(0, c.length() - 5));
            }
        }
        e.nome = choices.isEmpty() ? "Caminho único" : yes.isEmpty() ? "Caminho principal" : String.join(" · ", yes);
        for (Node n : decisions) {
            if (n.itemId != null && !e.itens.contains(n.itemId)) {
                e.itens.add(n.itemId);
            }
            if ("runas".equals(n.decision) && n.runePage != null) {
                e.runePage = n.runePage;
            }
            if ("feiticos".equals(n.decision) && n.spells != null && !n.spells.isEmpty()) {
                e.feiticos = new ArrayList<>(n.spells);
            }
        }
        e.origem = "usuario";
        return e;
    }

    /** Rodada 38: the page of runes a path ends with (its last "runas" decision; null = none: the build's own). */
    public static BuildData.RunePage pageOn(List<Node> path) {
        BuildData.RunePage out = null;
        for (Node n : path == null ? List.<Node>of() : path) {
            if ("runas".equals(n.decision) && n.runePage != null) {
                out = n.runePage;
            }
        }
        return out;
    }

    /** Rodada 38: the spells a path ends with (its last "feiticos" decision; null = none: the build's own). */
    public static List<String> spellsOn(List<Node> path) {
        List<String> out = null;
        for (Node n : path == null ? List.<Node>of() : path) {
            if ("feiticos".equals(n.decision) && n.spells != null && !n.spells.isEmpty()) {
                out = new ArrayList<>(n.spells);
            }
        }
        return out;
    }

    /** Rodada 38: whether a decision sets the loadout (runes or spells) instead of buying. */
    public static boolean loadout(Node n) {
        return n != null && ("runas".equals(n.decision) || "feiticos".equals(n.decision));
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
     * inimigos_perfil (the same; count: enemies with one of them); the guide tree: aliados_classe, aliados_subclasse,
     * aliados_dano, aliados_mecanica (as the enemies' ones, over my team without me; count) and proposito (value: what I
     * set out to do, a purpose of the seed or the user's own words); the power timing: adversario_poder, inimigos_poder,
     * aliados_poder (count) and meu_poder (value: keys separated by commas, any of them: a shape of the curve, a mark or
     * a peak of the seed poder_medido), se_demorar (value: nos | eles | parelho, who gains if the match goes long) and
     * meu_pico (number: my level, count: my finished items; both must be there) and situacao (value: the user's own
     * words, "ele não vai de Liandry": only the user says it holds, in Ao vivo; every reading takes it as false) and
     * hipotese (value: its name; a way with no reason yet, kept to be tried: read as situacao is).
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
         * Rodada 39: penetration, resistance reduction and damage types (pen_pct, pen_fixa, red_pct, red_fixa, dano_fisico,
         * dano_magico: the counter-mechanics seed's `atributos`). The "tem" conditions read them beside the mechanics; the
         * automatic assembly of guides does not.
         */
        public List<String> attributes = new ArrayList<>();
        /**
         * Rodada 28, part 6: its threat profile in the lane (the labels' keys and the damage type's), as the recipe reads
         * it. Null = not read yet: {@link #profileOf} asks the context's reader the first time a condition needs it.
         */
        public List<String> profile;
        /** Its power timing: the shape of the curve, the marks and the peak (PowerCurveCatalog's keys). */
        public List<String> power = new ArrayList<>();
        /** How much its strength against its lane's peers changes from early to late (null = not measured). */
        public Double late;
    }

    /** What a guide is read against. */
    public static class Context {
        public List<Enemy> enemies = new ArrayList<>();
        public Enemy laneOpponent;
        /** The guide tree: my team without me (null = not known: those conditions read false). */
        public List<Enemy> allies;
        /** The guide tree: my purpose in the match (null = not told: {@link #mainPurpose} of the guide). */
        public String purpose;
        /** The guide's champion (null = not known: its power timing is not read). */
        public Enemy me;
        /** My level and finished items at this moment (null = not told: "meu_pico" reads false). */
        public Integer level;
        public Integer done;
        /** Gold minus the lane opponent's (0 = even). */
        public double goldDiff;
        public double minute;
        /** Rodada 22: the requested play style and my lane (null = not known: those conditions read false). */
        public String style;
        public String lane;
        /** Rodada 28, part 6: who reads an enemy's threat profile (null = unknown: the profile conditions read false). */
        @com.fasterxml.jackson.annotation.JsonIgnore
        public transient java.util.function.Function<String, List<String>> profiles;
        /** Rodada 34, part 2: the groups of champions by key (the library: GuideGroupService; null = none known). */
        @com.fasterxml.jackson.annotation.JsonIgnore
        public transient java.util.Map<String, Group> groups;
    }

    /** Rodada 34, part 2: a group of champions with a written reason, shared by the guides (table guia_grupo). */
    public static class Group {
        public Long id;
        public String chave;
        public String nome;
        public List<String> campeoes = new ArrayList<>();
        public String motivo;
        /** usuario | ia */
        public String origem = "usuario";
        /** What the AI measured (the profile label and its fights); null for the user's. */
        public java.util.Map<String, Object> medida;
    }

    /** Whether a champion is in a group of the context (by key; an unknown group holds nobody). */
    static boolean inGroup(Context ctx, String key, String champion) {
        Group g = ctx == null || ctx.groups == null || key == null ? null : ctx.groups.get(key.trim());
        return g != null && champion != null && g.campeoes.stream().anyMatch(x -> eq(x, champion));
    }

    private static List<String> one(String v) {
        return java.util.Collections.singletonList(v);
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
                return ctx.enemies.stream().filter(e -> has(e, c.value)).count() >= need;
            case "adversario_mecanica":
                return ctx.laneOpponent != null && has(ctx.laneOpponent, c.value);
            case "adversario_perfil":
                return ctx.laneOpponent != null && anyOf(profileOf(ctx.laneOpponent, ctx), c.value);
            case "inimigos_perfil":
                return ctx.enemies.stream().filter(e -> anyOf(profileOf(e, ctx), c.value)).count() >= need;
            case "aliados_classe":
                return allies(ctx).filter(e -> eq(e.championClass, c.value)).count() >= need;
            case "aliados_subclasse":
                return allies(ctx).filter(e -> anyOf(e.subclasses, c.value)).count() >= need;
            case "aliados_dano":
                return allies(ctx).filter(e -> eq(e.damage, c.value)).count() >= need;
            case "aliados_mecanica":
                return allies(ctx).filter(e -> has(e, c.value)).count() >= need;
            case "adversario_campeao":
                return ctx.laneOpponent != null && anyOf(one(ctx.laneOpponent.champion), c.value);
            case "inimigos_campeao":
                return ctx.enemies.stream().filter(e -> anyOf(one(e.champion), c.value)).count() >= need;
            case "aliado_campeao":
                return allies(ctx).filter(e -> anyOf(one(e.champion), c.value)).count() >= need;
            case "grupo":
                return ctx.laneOpponent != null && inGroup(ctx, c.value, ctx.laneOpponent.champion);
            case "inimigos_grupo":
                return ctx.enemies.stream().filter(e -> inGroup(ctx, c.value, e.champion)).count() >= need;
            case "aliados_grupo":
                return allies(ctx).filter(e -> inGroup(ctx, c.value, e.champion)).count() >= need;
            case "adversario_poder":
                return ctx.laneOpponent != null && anyOf(ctx.laneOpponent.power, c.value);
            case "inimigos_poder":
                return ctx.enemies.stream().filter(e -> anyOf(e.power, c.value)).count() >= need;
            case "aliados_poder":
                return allies(ctx).filter(e -> anyOf(e.power, c.value)).count() >= need;
            case "meu_poder":
                return ctx.me != null && anyOf(ctx.me.power, c.value);
            case "se_demorar":
                return eq(whoScales(ctx), c.value);
            case "meu_pico":
                return ctx.level != null && ctx.done != null && ctx.level >= (c.number == null ? 0 : c.number) && ctx.done >= (c.count == null ? 0 : c.count);
            case "proposito":
                return eq(ctx.purpose, c.value);
            case "estilo":
                return eq(ctx.style, c.value);
            case "rota":
                return eq(ctx.lane, c.value);
            default:
                return false;
        }
    }

    /** From which mean difference a team gains with a longer match (each champion's `late`, in its lane's spreads). */
    public static final double SCALES = 0.25;

    /**
     * Who gains if the match goes long: nos | eles | parelho, by each team's mean change from early to late; null while a
     * team has fewer than three measured champions (a half-told draft says nothing).
     */
    public static String whoScales(Context ctx) {
        List<Enemy> mine = new ArrayList<>(ctx.allies == null ? List.of() : ctx.allies);
        if (ctx.me != null) {
            mine.add(ctx.me);
        }
        double[] mean = new double[2];
        for (int side = 0; side < 2; side++) {
            double sum = 0;
            int n = 0;
            for (Enemy e : side == 0 ? mine : ctx.enemies) {
                if (e.late != null) {
                    sum += e.late;
                    n++;
                }
            }
            if (n < 3) {
                return null;
            }
            mean[side] = sum / n;
        }
        double d = mean[0] - mean[1];
        return d >= SCALES ? "nos" : d <= -SCALES ? "eles" : "parelho";
    }

    /** Whether a champion has one of the mechanics or attributes of a list separated by commas. */
    private static boolean has(Enemy e, String list) {
        return anyOf(e.mechanics, list) || anyOf(e.attributes, list);
    }

    private static java.util.stream.Stream<Enemy> allies(Context ctx) {
        return ctx.allies == null ? java.util.stream.Stream.empty() : ctx.allies.stream();
    }

    /** The guide's main purpose: the first one its tree asks for (what is read when the match tells none), or null. */
    public static String mainPurpose(List<Node> nodes) {
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if (!"condicao".equals(n.kind)) {
                continue;
            }
            if (n.cond != null && "proposito".equals(n.cond.type) && n.cond.value != null) {
                return n.cond.value;
            }
            String deeper = mainPurpose(n.then);
            deeper = deeper == null ? mainPurpose(n.otherwise) : deeper;
            if (deeper != null) {
                return deeper;
            }
        }
        return null;
    }

    /** The draft's conditions a context can decide: without my team or my purpose told, theirs stay as branches. */
    public static java.util.Set<String> known(Context ctx) {
        java.util.Set<String> out = new java.util.HashSet<>(DRAFT);
        if (ctx.allies == null) {
            out.removeIf(x -> x.startsWith("aliados_") || "aliado_campeao".equals(x));
        }
        if (ctx.purpose == null) {
            out.remove("proposito");
        }
        if (ctx.me == null) {
            out.remove("meu_poder");
        }
        if (whoScales(ctx) == null) {
            out.remove("se_demorar");
        }
        return out;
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

    /**
     * The guide tree: what each condition of the guide (by node id) answers in a context; a type outside {@code known}
     * is left out (the match does not tell it yet). Every condition is answered, not only the ones on the way.
     */
    public static java.util.Map<String, Boolean> answers(List<Node> nodes, Context ctx, java.util.Set<String> known) {
        java.util.Map<String, Boolean> out = new java.util.LinkedHashMap<>();
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if (!"condicao".equals(n.kind)) {
                continue;
            }
            if (n.id != null && n.cond != null && known.contains(n.cond.type)) {
                out.put(n.id, holds(n.cond, ctx));
            }
            out.putAll(answers(n.then, ctx, known));
            out.putAll(answers(n.otherwise, ctx, known));
        }
        return out;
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
                return n + "inimigos com " + hasWords(c.value);
            case "adversario_mecanica":
                return "adversário de rota com " + hasWords(c.value);
            case "adversario_perfil":
                return "adversário de rota com perfil " + profileWords(c.value);
            case "inimigos_perfil":
                return n + "inimigos com perfil " + profileWords(c.value);
            case "adversario_poder":
                return "adversário de rota " + powerWords(c.value);
            case "inimigos_poder":
                return n + "inimigos " + powerWords(c.value);
            case "aliados_poder":
                return n + "aliados " + powerWords(c.value);
            case "meu_poder":
                return "meu campeão " + powerWords(c.value);
            case "se_demorar":
                return "nos".equals(c.value) ? "se a partida demorar, nós ganhamos" : "eles".equals(c.value) ? "se a partida demorar, eles ganham"
                        : "a demora não favorece ninguém";
            case "meu_pico":
                return "cheguei ao nível " + (c.number == null ? 1 : c.number.intValue()) + " com " + (c.count == null ? 0 : c.count) + " itens";
            case "aliados_classe":
                return n + "aliados " + c.value;
            case "aliados_subclasse":
                return n + "aliados " + String.join(" ou ", c.value == null ? new String[0] : c.value.split(","));
            case "aliados_dano":
                return n + "aliados com dano " + ("magico".equals(c.value) ? "mágico" : "físico") + " alto";
            case "aliados_mecanica":
                return n + "aliados com " + hasWords(c.value);
            case "proposito":
                return "propósito " + (c.value == null ? "?" : c.value.replace('_', ' '));
            case "estilo":
                return "estilo " + c.value;
            case "rota":
                return "na rota " + c.value;
            case "adversario_campeao":
                return "adversário de rota " + String.join(" ou ", list(c.value));
            case "inimigos_campeao":
                return n + "inimigos entre " + String.join(", ", list(c.value));
            case "aliado_campeao":
                return n + "aliados entre " + String.join(", ", list(c.value));
            case "grupo":
                return "adversário de rota do grupo " + c.value;
            case "inimigos_grupo":
                return n + "inimigos do grupo " + c.value;
            case "aliados_grupo":
                return n + "aliados do grupo " + c.value;
            case "situacao":
                return c.value == null ? "?" : c.value;
            case "hipotese":
                return c.value == null || c.value.isBlank() ? "hipótese" : "hipótese: " + c.value;
            default:
                return c.type;
        }
    }

    /** The power timing in words (the seed poder_medido's keys). */
    private static final java.util.Map<String, String> POWER = java.util.Map.of("cedo", "domina cedo e cai depois", "sempre", "forte o tempo todo",
            "meio", "forte no meio", "fim", "fraco cedo e forte no fim", "vantagem", "precisa de vantagem", "acumulos", "cresce com acúmulos",
            "pico_1", "pico com 1 item", "pico_2", "pico com 2 itens", "pico_3", "pico com 3 itens", "pico_4", "pico com 4 itens ou mais");

    private static String powerWords(String value) {
        List<String> out = new ArrayList<>();
        for (String k : value == null ? new String[0] : value.split(",")) {
            out.add(POWER.getOrDefault(k.trim(), k));
        }
        return "(" + String.join(" ou ", out) + ")";
    }

    /** Rodada 39: the attributes in words (the mechanics keep their keys, as the readings have always written them). */
    private static final java.util.Map<String, String> ATTRIBUTES = java.util.Map.of("pen_pct", "penetração em %", "pen_fixa", "penetração fixa",
            "red_pct", "redução de resistência em %", "red_fixa", "redução de resistência fixa", "dano_fisico", "dano físico", "dano_magico", "dano mágico");

    private static String hasWords(String value) {
        List<String> out = new ArrayList<>();
        for (String k : value == null ? new String[0] : value.split(",")) {
            out.add(ATTRIBUTES.getOrDefault(k.trim(), k));
        }
        return String.join(" ou ", out);
    }

    private static List<String> list(String v) {
        List<String> out = new ArrayList<>();
        for (String x : v == null ? new String[0] : v.split(",")) {
            if (!x.isBlank()) {
                out.add(x.trim());
            }
        }
        return out;
    }

    /**
     * Rodada 34, part 2: why a champion or group condition holds, in words: "o adversário de rota é Darius (grupo: contato
     * repetitivo físico — o motivo)". Null for the other types or when it does not hold.
     */
    public static String explain(Condition c, Context ctx) {
        if (c == null || c.type == null || !holds(c, ctx)) {
            return null;
        }
        Group g = ctx.groups == null || c.value == null ? null : ctx.groups.get(c.value.trim());
        String group = g == null ? "" : " (grupo: " + g.nome + (g.motivo == null || g.motivo.isBlank() ? "" : " — " + g.motivo) + ")";
        switch (c.type) {
            case "adversario_campeao":
            case "grupo":
                return "o adversário de rota é " + ctx.laneOpponent.champion + group;
            case "inimigos_campeao":
            case "inimigos_grupo":
                return "inimigos: " + String.join(", ", who(ctx.enemies, c, ctx)) + group;
            case "aliado_campeao":
            case "aliados_grupo":
                return "aliados: " + String.join(", ", who(ctx.allies, c, ctx)) + group;
            default:
                return null;
        }
    }

    private static List<String> who(List<Enemy> side, Condition c, Context ctx) {
        List<String> out = new ArrayList<>();
        for (Enemy e : side == null ? List.<Enemy>of() : side) {
            boolean in = c.type.endsWith("_grupo") ? inGroup(ctx, c.value, e.champion) : anyOf(one(e.champion), c.value);
            if (in) {
                out.add(e.champion);
            }
        }
        return out;
    }

    /** Rodada 34, part 2: the explanations of the champion and group conditions on a context's way through the guide. */
    public static List<String> why(List<Node> nodes, Context ctx) {
        List<String> out = new ArrayList<>();
        whyInto(nodes, ctx, out);
        return out;
    }

    private static void whyInto(List<Node> nodes, Context ctx, List<String> out) {
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if ("condicao".equals(n.kind)) {
                boolean yes = holds(n.cond, ctx);
                String w = yes ? explain(n.cond, ctx) : null;
                if (w != null) {
                    out.add(w);
                }
                whyInto(yes ? n.then : n.otherwise, ctx, out);
            }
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
        public BuildData.RunePage runePage;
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

    /**
     * Rodada 38: the old pre-match block as the top of the tree (mirror of guideTree.js › absorbPre). The block is read
     * as before: its lines in order, the first that holds wins, a line without a condition always holds. As a tree, each
     * line with a condition is a condition whose "sim" side sets its page and spells and whose "não" side goes on to the
     * next line; the line without a condition (the first one) is the last "não"; the lines after it never ran and go.
     * Everything the tree had comes after, for every line. The new nodes' ids come from the line's place, so the same
     * block always gives the same ids.
     */
    public static List<Node> absorbPre(List<Node> nodes, List<PreMatch> block) {
        List<Node> rest = nodes == null ? new ArrayList<>() : new ArrayList<>(nodes);
        if (block == null || block.isEmpty()) {
            return rest;
        }
        List<Node> top = new ArrayList<>();
        List<Node> into = top;
        int i = 0;
        for (PreMatch p : block) {
            i++;
            if (p == null) {
                continue;
            }
            List<Node> steps = loadoutSteps(p, "pre" + i);
            if (p.cond == null) {
                into.addAll(steps);
                break;
            }
            Node c = new Node();
            c.id = "pre" + i;
            c.kind = "condicao";
            c.cond = p.cond;
            c.then = steps;
            into.add(c);
            into = c.otherwise;
        }
        top.addAll(rest);
        return top;
    }

    private static List<Node> loadoutSteps(PreMatch p, String id) {
        List<Node> out = new ArrayList<>();
        if (p.runePage != null) {
            Node r = new Node();
            r.id = id + "r";
            r.decision = "runas";
            r.runePage = p.runePage;
            r.note = p.note;
            out.add(r);
        }
        if (p.spells != null && !p.spells.isEmpty()) {
            Node s = new Node();
            s.id = id + "f";
            s.decision = "feiticos";
            s.spells = new ArrayList<>(p.spells);
            s.note = p.runePage == null ? p.note : null;
            out.add(s);
        }
        return out;
    }

    // ------------------------------------------------------------------ Rodada 22: the guide as a branched build

    /** What a condition is about: the ways of one decision on the tree screen are conditions of the same subject (guideTree.js, SUBJECTS). */
    static String subject(Condition c) {
        String type = c == null || c.type == null ? "" : c.type;
        if (type.startsWith("inimigos_") || "item_adversario".equals(type)) {
            return "inimigos";
        }
        if (type.startsWith("adversario_")) {
            return "adversario";
        }
        if (type.startsWith("aliados_") || "aliado_campeao".equals(type)) {
            return "aliados";
        }
        if ("grupo".equals(type)) {
            return "adversario";
        }
        if ("meu_poder".equals(type) || "se_demorar".equals(type)) {
            return "poder";
        }
        return "ouro".equals(type) || "minuto".equals(type) || "meu_pico".equals(type) || "situacao".equals(type) ? "momento" : type;
    }

    /**
     * The reconnection of an assembled guide: where every way of a decision starts with the same step, it goes before the
     * decision, and where they end alike, after it, where the sides meet again (the branch "rejoins the core"). A decision
     * of several ways (conditions of one subject linked by their "otherwise") moves as a whole, so it stays one decision.
     * The reading never changes: a branch is followed by what comes after the condition, so [if X: A, C else B, C] reads
     * as [if X: A else B], C. Recursive.
     */
    public static List<Node> normalize(List<Node> nodes) {
        List<Node> out = new ArrayList<>();
        for (Node n : nodes == null ? List.<Node>of() : nodes) {
            if (!"condicao".equals(n.kind)) {
                out.add(n);
                continue;
            }
            List<Node> links = new ArrayList<>(List.of(n));
            for (Node l = n; l.otherwise.size() == 1 && "condicao".equals(l.otherwise.get(0).kind)
                    && subject(l.otherwise.get(0).cond).equals(subject(n.cond)); ) {
                l = l.otherwise.get(0);
                links.add(l);
            }
            Node last = links.get(links.size() - 1);
            List<List<Node>> ways = new ArrayList<>();
            links.forEach(l -> ways.add(l.then = normalize(l.then)));
            ways.add(last.otherwise = normalize(last.otherwise));
            while (alike(ways, false)) {
                out.add(ways.get(0).get(0));
                ways.forEach(w -> w.remove(0));
            }
            List<Node> common = new ArrayList<>();
            while (alike(ways, true)) {
                common.add(0, ways.get(0).get(ways.get(0).size() - 1));
                ways.forEach(w -> w.remove(w.size() - 1));
            }
            out.add(n);
            out.addAll(common);
        }
        return out;
    }

    /** Whether every way starts (or ends) with the same step. */
    private static boolean alike(List<List<Node>> ways, boolean end) {
        Node first = null;
        for (List<Node> w : ways) {
            Node x = w.isEmpty() ? null : w.get(end ? w.size() - 1 : 0);
            if (x == null || "condicao".equals(x.kind) || (first != null && !sameStep(first, x))) {
                return false;
            }
            first = first == null ? x : first;
        }
        return true;
    }

    /**
     * The conditions the draft decides (the compositions, the lanes, the style): with them known, a guide reduces to the
     * branches of that match; the others (gold, minute, finished items) stay for the game.
     */
    public static final java.util.Set<String> DRAFT = java.util.Set.of("inimigos_classe", "inimigos_dano", "inimigos_subclasse",
            "inimigos_mecanica", "adversario_rota", "adversario_subclasse", "adversario_mecanica", "rota", "estilo",
            "adversario_perfil", "inimigos_perfil", "aliados_classe", "aliados_subclasse", "aliados_dano", "aliados_mecanica",
            "proposito", "adversario_campeao", "inimigos_campeao", "aliado_campeao", "grupo", "inimigos_grupo", "aliados_grupo",
            "adversario_poder", "inimigos_poder", "aliados_poder", "meu_poder", "se_demorar");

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
        if ("feiticos".equals(a.decision)) {
            return a.spells != null && java.util.Objects.equals(a.spells, b.spells);
        }
        if ("estilo".equals(a.decision)) {
            return java.util.Objects.equals(a.note, b.note);
        }
        if ("build".equals(a.decision)) {
            return java.util.Objects.equals(a.buildId, b.buildId);
        }
        if ("saida".equals(a.decision)) {
            return java.util.Objects.equals(a.exit, b.exit);
        }
        if ("momento".equals(a.decision)) {
            return java.util.Objects.equals(a.atMinute, b.atMinute) && java.util.Objects.equals(a.afterMinutes, b.afterMinutes);
        }
        if ("venda".equals(a.decision)) {
            return java.util.Objects.equals(a.sells, b.sells);
        }
        if ("ajustes".equals(a.decision)) {
            return java.util.Objects.equals(a.setup, b.setup);
        }
        return java.util.Objects.equals(a.itemId, b.itemId);
    }
}
