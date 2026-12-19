package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.EffectModel;
import com.ornnplanner.arena.EffectTestService;
import com.ornnplanner.arena.calc.BuildScore;
import com.ornnplanner.arena.calc.CalculatorService;
import com.ornnplanner.arena.discovery.DiscoveryModel;
import com.ornnplanner.arena.discovery.DiscoveryService;
import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.engine.Model;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The guides (Rodada 9, part 7): saving them ({@code build_guide}), reading one against a match (the enemies' builds, the
 * lane opponent, gold, minute), turning it into a purchase order by the planner's timeline, weighing it over its
 * branches, and suggesting one from the calculator's tree of both sides or from a discovery.
 */
@Service
public class GuideService implements com.ornnplanner.arena.ArenaService.GuideReader {

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /** A guide as the screens see it. */
    public static class View {
        public Long id;
        public String unitCode;
        public String name;
        public List<Guide.Node> nodes = new ArrayList<>();
        public String updatedAt;
        /** Goes to the public version's export (Rodada 11). */
        public boolean publico;
        /** Rodada 28, part 6: the pre-match block (runes and spells per condition; empty = the build's own). */
        @com.fasterxml.jackson.annotation.JsonProperty("pre_partida")
        public List<Guide.PreMatch> prePartida = new ArrayList<>();
    }

    /** A match to read a guide against: builds (saved) of the enemies, the lane opponent among them, gold and minute. */
    public static class Match {
        public Long buildId;
        public BuildRepository.Build build;
        public List<Long> enemies = new ArrayList<>();
        public Long laneOpponent;
        public double goldDiff;
        public Double minute;
        /** Rodada 22: the requested play style and my lane (null = unknown). */
        public String style;
        public String lane;
        /** The guide tree: my team's builds without mine (null = unknown) and my purpose (null = the guide's main one). */
        public List<Long> allies;
        public String purpose;
    }

    /** What a reading gives: the decisions on the way and the build they make. */
    public static class Reading {
        public List<Guide.Node> decisions = new ArrayList<>();
        public List<Long> order = new ArrayList<>();
        public BuildRepository.RunePage runePage;
        public Guide.Context context;
        /** Rodada 28, part 6: the pre-match line taken (null = none) and its spells (null = the build's). */
        public Guide.PreMatch preMatch;
        public List<String> spells;
    }

    /** A guide's evaluation: each path's score and weight, and the weighted mean. */
    public static class Evaluation {
        public double score;
        public List<Map<String, Object>> paths = new ArrayList<>();
    }

    public static class Suggest {
        public String unitCode;
        public Long calcJobId;
        public Long discoveryJobId;
        /** Read the champion's newest stored discovery when no job is given. */
        public boolean latest = true;
    }

    private final DiscoveryRepository repo;
    private final BuildRepository builds;
    private final PlannerService planner;
    private final BuildScore scorer;
    private final BuildArchetypes archetypes;
    private final CalculatorService calc;
    private final DiscoveryService discovery;
    private final EffectTestService effect;
    private final com.ornnplanner.arena.fight.ChampionProfiles profiles;
    /** Rodada 28, part 6: who reads a champion's threat profile (local only: absent in the public version). */
    private final org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ResponseService> responses;
    private final Map<String, List<String>> profileCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles;
    private volatile long profileCacheAt;

    public GuideService(DiscoveryRepository repo, BuildRepository builds, PlannerService planner, BuildScore scorer,
                        BuildArchetypes archetypes, CalculatorService calc, DiscoveryService discovery, EffectTestService effect,
                        com.ornnplanner.arena.fight.ChampionProfiles profiles,
                        org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ResponseService> responses,
                        org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles) {
        this.profiles = profiles;
        this.responses = responses;
        this.styles = styles;
        this.repo = repo;
        this.builds = builds;
        this.planner = planner;
        this.scorer = scorer;
        this.archetypes = archetypes;
        this.calc = calc;
        this.discovery = discovery;
        this.effect = effect;
    }

    // ------------------------------------------------------------------ storage

    public List<View> list(String unit) {
        List<View> out = new ArrayList<>();
        repo.guides(unit).forEach(g -> out.add(view(g)));
        return out;
    }

    public View get(long id) {
        DiscoveryRepository.GuideRow g = repo.guide(id);
        if (g == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return view(g);
    }

    public View save(View v) {
        if (v.unitCode == null || v.unitCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uma guia é de um campeão.");
        }
        DiscoveryRepository.GuideRow g = new DiscoveryRepository.GuideRow();
        g.id = v.id;
        g.unitCode = v.unitCode;
        g.name = v.name == null || v.name.isBlank() ? "Guia" : v.name.trim();
        // as the user drew it: the tree screen saves at every change, and moving a common step out of two ways would
        // break a decision of several ways in two (an assembled guide arrives normalized, GuideAssembly)
        g.tree = write(v.nodes == null ? List.of() : v.nodes);
        g.publico = v.publico;
        g.prePartida = v.prePartida == null || v.prePartida.isEmpty() ? null : write(v.prePartida);
        return view(repo.saveGuide(g));
    }

    public void delete(long id) {
        repo.deleteGuide(id);
    }

    private static View view(DiscoveryRepository.GuideRow g) {
        View v = new View();
        v.id = g.id;
        v.unitCode = g.unitCode;
        v.name = g.name;
        v.updatedAt = g.updatedAt;
        v.publico = g.publico;
        try {
            v.nodes = JSON.readValue(g.tree, new TypeReference<List<Guide.Node>>() { });
        } catch (Exception e) {
            v.nodes = new ArrayList<>();
        }
        if (g.prePartida != null && !g.prePartida.isBlank()) {
            try {
                v.prePartida = JSON.readValue(g.prePartida, new TypeReference<List<Guide.PreMatch>>() { });
            } catch (Exception e) {
                v.prePartida = new ArrayList<>();
            }
        }
        return v;
    }

    // ------------------------------------------------------------------ reading

    /** One enemy from a saved build: champion, class, the build's archetype, its damage and finished items. */
    public Guide.Enemy enemy(BuildRepository.Build b) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = scorer.championOf(b);
        e.championClass = scorer.classOf(b);
        e.subclasses = new ArrayList<>(profiles.subclassesOf(e.champion));
        BuildArchetypes.Archetype a = archetypes.of(b, null);
        e.archetype = a == null ? null : a.key;
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        Map<String, Double> prices = planner.referenceData().statPrices;
        double phys = 0;
        double mag = 0;
        for (BuildRepository.Step st : b.steps) {
            Model.ItemDef d = st.itemId == null ? null : items.get(st.itemId);
            if (d == null) {
                continue;
            }
            if ("aprimorado".equals(d.section) && !d.boots()) {
                e.items.add(d.id);
            }
            for (Model.StatLine l : d.stats) {
                double g = (l.value == null ? 0 : l.value) * prices.getOrDefault(l.type, 0.0);
                if ("Ability Power".equals(l.type) || l.type != null && l.type.contains("Magic Penetration")) {
                    mag += g;
                } else if ("Attack Damage".equals(l.type) || l.type != null && (l.type.contains("Armor Penetration") || l.type.contains("Critical"))) {
                    phys += g;
                }
            }
        }
        e.damage = phys + mag < 1 ? null : phys > 2 * mag ? "fisico" : mag > 2 * phys ? "magico" : "misto";
        e.mechanics = mechanics(e.champion);
        return e;
    }

    /** Rodada 22: the counter-mechanics (Rodada 20.b), absent in hand-built services. */
    private org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.draft.CounterMechanics> counter;

    @org.springframework.beans.factory.annotation.Autowired
    void setCounter(org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.draft.CounterMechanics> counter) {
        this.counter = counter;
    }

    /**
     * A champion's mechanics as the guide's conditions read them: the counter-mechanics' vulnerabilities and punishments
     * of it (cura, escudos, dano_pct_vida, item_feridas...), linha_de_frente (a tank) and split (a skirmisher of the
     * Baron lane). No name.
     */
    public List<String> mechanics(String champion) {
        List<String> out = new ArrayList<>();
        if (champion == null) {
            return out;
        }
        com.ornnplanner.arena.draft.CounterMechanics cm = counter == null ? null : counter.getIfAvailable();
        if (cm != null) {
            try {
                com.ornnplanner.arena.draft.CounterMechanics.Traits t = cm.traits().get(champion);
                if (t != null) {
                    out.addAll(t.vulnerabilities);
                    out.addAll(t.punishments);
                }
            } catch (RuntimeException e) {
                // the traits need the whole catalog: without them, only the profile's
            }
        }
        com.ornnplanner.arena.fight.ChampionProfiles.Profile p = profiles.of(champion);
        if (p != null) {
            if (p.mainClasses.contains("Tanque")) {
                out.add("linha_de_frente");
            }
            // split: a skirmisher of the Baron lane (the duelists that win 1 x 1 and push alone; the first reading, any
            // fighter of the lane, marked every Baron opponent)
            if (p.lanes.contains("Barão") && p.subclasses.contains("Escaramuçador")) {
                out.add("split");
            }
        }
        return out;
    }

    public Guide.Context context(Match m) {
        Guide.Context ctx = new Guide.Context();
        for (long id : m.enemies) {
            BuildRepository.Build b = find(id);
            Guide.Enemy e = enemy(b);
            ctx.enemies.add(e);
            if (m.laneOpponent != null && m.laneOpponent == id) {
                ctx.laneOpponent = e;
            }
        }
        if (m.allies != null) {
            ctx.allies = new ArrayList<>();
            for (long id : m.allies) {
                ctx.allies.add(enemy(find(id)));
            }
        }
        ctx.purpose = m.purpose;
        ctx.goldDiff = m.goldDiff;
        ctx.minute = m.minute == null ? 0 : m.minute;
        ctx.style = m.style;
        ctx.lane = m.lane;
        ctx.profiles = profileReader();
        return ctx;
    }

    private volatile java.util.function.Function<String, List<String>> profileOverride;

    /** Tests: the profiles read from a table instead of the kept fights (null = the fights again). */
    void profileOverride(java.util.function.Function<String, List<String>> reader) {
        this.profileOverride = reader;
    }

    /**
     * Rodada 28, part 6: the reader of a champion's threat profile in the lane (the recipe's keys: labels and damage
     * type), kept ten minutes (a profile batch changes it); null in the public version.
     */
    public java.util.function.Function<String, List<String>> profileReader() {
        if (profileOverride != null) {
            return profileOverride;
        }
        com.ornnplanner.arena.style.ResponseService rs = responses.getIfAvailable();
        if (rs == null) {
            return null;
        }
        return champion -> {
            if (System.currentTimeMillis() - profileCacheAt > 600_000) {
                profileCache.clear();
                profileCacheAt = System.currentTimeMillis();
            }
            return profileCache.computeIfAbsent(champion, c -> List.copyOf(rs.profileOf(c)));
        };
    }

    /**
     * A guide read against a match, as a purchase order: the decisions are taken one at a time, each with the minute the
     * planner's timeline reaches with the ones before (so "a partir dos 10 min" turns when the build gets there).
     */
    public Reading resolve(View g, Match m) {
        BuildRepository.Build base = m.build != null ? m.build : find(m.buildId);
        return resolve(g, base, context(m));
    }

    /** A guide read in a context already made (the simulated match's, live: Rodada 22). */
    public Reading resolve(View g, BuildRepository.Build base, Guide.Context ctx) {
        Reading r = new Reading();
        r.context = ctx;
        if (ctx.profiles == null) {
            ctx.profiles = profileReader();
        }
        if (ctx.purpose == null) {
            ctx.purpose = Guide.mainPurpose(g.nodes);
        }
        // Rodada 28, part 6: the pre-match line first (a "runas" decision of the tree, when the path has one, comes after)
        Guide.PreMatch pm = Guide.preMatch(g.prePartida, ctx);
        if (pm != null) {
            r.preMatch = pm;
            if (pm.runePage != null) {
                r.runePage = pm.runePage;
            }
            if (pm.spells != null && !pm.spells.isEmpty()) {
                r.spells = new ArrayList<>(pm.spells);
            }
        }
        double start = ctx.minute;
        for (int guard = 0; guard < 20; guard++) {
            BuildRepository.Build b = withOrder(base, r.order);
            ctx.minute = Math.max(start, lastMinute(b));
            List<Guide.Node> path = Guide.read(g.nodes, ctx);
            List<Long> buys = new ArrayList<>();
            for (Guide.Node n : path) {
                if ("runas".equals(n.decision)) {
                    r.runePage = n.runePage;
                } else {
                    buys.addAll(itemsOf(n, buys));
                }
            }
            if (buys.size() <= r.order.size()) {
                r.decisions = path;
                break;
            }
            r.order.add(buys.get(r.order.size()));
            r.decisions = path;
        }
        return r;
    }

    /**
     * The items a decision buys: its item, or (Rodada 22) the items of the build it calls that are not bought yet, in
     * that build's order.
     */
    public List<Long> itemsOf(Guide.Node n, List<Long> already) {
        if ("build".equals(n.decision) && n.buildId != null) {
            List<Long> out = new ArrayList<>();
            builds.findBuild(n.buildId).ifPresent(b -> b.steps.forEach(st -> {
                if (st.itemId != null && !st.sell() && !already.contains(st.itemId) && !out.contains(st.itemId)) {
                    out.add(st.itemId);
                }
            }));
            return out;
        }
        return n.itemId == null ? List.of() : List.of(n.itemId);
    }

    /**
     * Rodada 22: an enemy known only by its champion (the draft: no build yet): class, subclasses, the damage by its
     * profile and its mechanics.
     */
    public Guide.Enemy enemyOfChampion(String champion) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = champion;
        com.ornnplanner.arena.fight.ChampionProfiles.Profile p = profiles.of(champion);
        if (p != null) {
            List<String> cs = profiles.classesOf(champion);
            e.championClass = cs.isEmpty() ? null : cs.get(0);
            e.subclasses = new ArrayList<>(p.subclasses);
            e.damage = p.physical + p.magic < 1e-9 ? null : p.physical > 2 * p.magic ? "fisico" : p.magic > 2 * p.physical ? "magico" : "misto";
        }
        e.mechanics = mechanics(champion);
        return e;
    }

    /** What the draft tells: the enemy champions, the lane opponent among them, my lane and style. */
    public static class DraftContext {
        public List<String> inimigos = new ArrayList<>();
        public String adversario;
        public String rota;
        public String estilo;
        public double minuto;
        public double ouro;
        /** The guide tree: my team without me (null = not known yet) and my purpose (null = not told). */
        public List<String> aliados;
        public String proposito;
    }

    public Guide.Context context(DraftContext d) {
        Guide.Context ctx = new Guide.Context();
        for (String c : d.inimigos) {
            Guide.Enemy e = enemyOfChampion(c);
            ctx.enemies.add(e);
            if (c.equals(d.adversario)) {
                ctx.laneOpponent = e;
            }
        }
        if (ctx.laneOpponent == null && d.adversario != null) {
            ctx.laneOpponent = enemyOfChampion(d.adversario);
        }
        if (d.aliados != null) {
            ctx.allies = new ArrayList<>();
            d.aliados.forEach(c -> ctx.allies.add(enemyOfChampion(c)));
        }
        ctx.purpose = d.proposito;
        ctx.lane = d.rota;
        ctx.style = d.estilo;
        ctx.minute = d.minuto;
        ctx.goldDiff = d.ouro;
        ctx.profiles = profileReader();
        return ctx;
    }

    /** Rodada 22, part 4: the guide reduced to the branches of a match whose draft is known. */
    public View reduce(View g, DraftContext d) {
        View v = new View();
        v.id = g.id;
        v.unitCode = g.unitCode;
        v.name = g.name;
        v.publico = g.publico;
        Guide.Context ctx = context(d);
        v.nodes = Guide.reduce(g.nodes, ctx, Guide.known(ctx));
        v.prePartida = Guide.reducePre(g.prePartida, ctx, Guide.known(ctx));
        return v;
    }

    /** The guide tree: what each condition answers in a match (node id -> yes / no; what the draft does not tell is out). */
    public Map<String, Boolean> answers(View g, DraftContext d) {
        Guide.Context ctx = context(d);
        java.util.Set<String> known = Guide.known(ctx);
        if (d.ouro != 0) {
            known.add("ouro");
        }
        if (d.minuto > 0) {
            known.add("minuto");
        }
        if (d.estilo == null) {
            known.remove("estilo");
        }
        if (d.rota == null) {
            known.remove("rota");
        }
        if (ctx.laneOpponent == null) {
            known.removeIf(x -> x.startsWith("adversario_"));
        }
        if (ctx.enemies.isEmpty()) {
            known.removeIf(x -> x.startsWith("inimigos_"));
        }
        return Guide.answers(g.nodes, ctx, known);
    }

    /** Rodada 22: the guide as a core and its branches (only the piece that changes), and the graph. */
    public GuideGraph.Shape shape(View g) {
        return GuideGraph.shape(g.nodes);
    }

    /**
     * Rodada 22: the linear builds of a guide, one per path (the "build completa daquele caminho"): the conditions taken,
     * its weight, its order (called builds expanded) and the build itself on the base, to compare or save.
     */
    public List<Map<String, Object>> linear(View g, BuildRepository.Build base) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (GuideGraph.Walk w : GuideGraph.walks(g.nodes)) {
            List<Long> order = new ArrayList<>();
            BuildRepository.RunePage page = null;
            for (Guide.Node n : w.steps) {
                if ("runas".equals(n.decision)) {
                    page = n.runePage;
                } else {
                    for (Long id : itemsOf(n, order)) {
                        if (!order.contains(id)) {
                            order.add(id);
                        }
                    }
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            List<String> when = new ArrayList<>();
            w.yes.forEach(c -> when.add(Guide.describe(c)));
            row.put("quando", when);
            row.put("peso", w.weight);
            row.put("ordem", order);
            if (base != null) {
                BuildRepository.Build b = withOrder(base, order);
                if (page != null) {
                    b.runePage = page;
                }
                b.name = (g.name == null ? "Guia" : g.name) + (when.isEmpty() ? " (núcleo)" : " (" + String.join("; ", when) + ")");
                row.put("build", b);
            }
            out.add(row);
        }
        return out;
    }

    public BuildRepository.Build withOrderPublic(BuildRepository.Build base, List<Long> order) {
        return withOrder(base, order);
    }

    /**
     * Rodada 28, part 6: a guide read for an Arena slot (Lab, 1 x 1, 5 x 5): against the other side's champions, the
     * lane opponent among them; its order (the base's when the guide buys nothing), page and spells, and the plan of the
     * page (the champion's likeliest style with that keystone; null in the public version or with no such style).
     */
    @Override
    public com.ornnplanner.arena.ArenaService.GuideRead read(long guideId, BuildRepository.Build base, String champion,
                                                             List<String> enemies, String laneOpponent, List<String> allies) {
        View g = get(guideId);
        DraftContext d = new DraftContext();
        d.inimigos = new ArrayList<>(enemies);
        d.adversario = laneOpponent;
        d.aliados = allies;
        Guide.Context ctx = context(d);
        Reading r = resolve(g, base, ctx);
        com.ornnplanner.arena.ArenaService.GuideRead out = new com.ornnplanner.arena.ArenaService.GuideRead();
        if (r.order.isEmpty()) {
            out.build = JSON.convertValue(base, BuildRepository.Build.class);
            out.build.id = null;
        } else {
            out.build = withOrder(base, r.order);
        }
        out.build.name = base.name + " (guia " + g.name + ")";
        if (r.runePage != null) {
            out.build.runePage = r.runePage;
        }
        if (r.spells != null) {
            out.build.spells = new ArrayList<>(r.spells);
        }
        out.when = Guide.trace(g.nodes, ctx);
        if (r.preMatch != null && r.preMatch.cond != null) {
            out.when.add(0, "pré-partida: " + Guide.describe(r.preMatch.cond));
        }
        com.ornnplanner.arena.style.StyleService st = styles.getIfAvailable();
        if (st != null && out.build.runePage != null) {
            com.ornnplanner.arena.style.StyleService.Style s = st.withKeystone(champion, out.build.runePage.keystone, null);
            out.plan = s == null ? null : s.plan;
        }
        return out;
    }

    /** The base build with this order (and nothing else changed). */
    BuildRepository.Build withOrder(BuildRepository.Build base, List<Long> order) {
        BuildRepository.Build b = JSON.convertValue(base, BuildRepository.Build.class);
        b.id = null;
        b.steps = new ArrayList<>();
        for (long id : order) {
            b.steps.add(new BuildRepository.Step(id, true));
        }
        return b;
    }

    private double lastMinute(BuildRepository.Build b) {
        if (b.steps.isEmpty()) {
            return 0;
        }
        double m = 0;
        for (Model.TimelineStep s : planner.calculate(b).steps) {
            if (!s.ignored) {
                m = s.minute;
            }
        }
        return m;
    }

    /**
     * A guide's worth: each path through its conditions becomes a build (its decisions in order, its page of runes), the
     * robust class score measures it, and the paths weigh by the frequency of their conditions in the scenarios.
     */
    public Evaluation evaluate(View g, BuildRepository.Build base) {
        Evaluation ev = new Evaluation();
        double sum = 0;
        double w = 0;
        // Rodada 28, part 6: the pre-match lines split each path as a condition does (a line with no frequency known:
        // half the rest; one without a condition takes all that is left; what no line takes keeps the build's page)
        List<Object[]> lines = new ArrayList<>();
        double rest = 1;
        for (Guide.PreMatch pm : g.prePartida == null ? List.<Guide.PreMatch>of() : g.prePartida) {
            double f = pm.cond == null ? 1 : 0.5;
            lines.add(new Object[] {pm, rest * f});
            rest *= 1 - f;
            if (pm.cond == null) {
                break;
            }
        }
        if (rest > 1e-12) {
            lines.add(new Object[] {null, rest});
        }
        for (Guide.Path p : Guide.paths(g.nodes)) {
          for (Object[] line : lines) {
            Guide.PreMatch pm = (Guide.PreMatch) line[0];
            double lw = (Double) line[1];
            List<Long> order = new ArrayList<>();
            BuildRepository.RunePage page = null;
            for (Guide.Node n : p.decisions) {
                if ("runas".equals(n.decision)) {
                    page = n.runePage;
                } else {
                    for (Long id : itemsOf(n, order)) {
                        if (!order.contains(id)) {
                            order.add(id);
                        }
                    }
                }
            }
            BuildRepository.Build b = withOrder(base, order);
            if (pm != null && pm.runePage != null) {
                b.runePage = pm.runePage;
            }
            if (pm != null && pm.spells != null && !pm.spells.isEmpty()) {
                b.spells = new ArrayList<>(pm.spells);
            }
            if (page != null) {
                b.runePage = page;
            }
            double s = order.isEmpty() ? 0 : scorer.robust(b, null).total;
            List<String> choices = new ArrayList<>(p.choices);
            if (pm != null) {
                choices.add("pré-partida: " + (pm.cond == null ? "sempre" : Guide.describe(pm.cond)));
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("choices", choices);
            row.put("order", order);
            row.put("weight", p.weight * lw);
            row.put("score", s);
            ev.paths.add(row);
            sum += p.weight * lw * s;
            w += p.weight * lw;
          }
        }
        ev.score = w > 0 ? sum / w : 0;
        return ev;
    }

    // ------------------------------------------------------------------ suggestions

    /**
     * A suggested guide. From the calculator's tree of both sides: "if the opponent rushes X, our best answer to it;
     * otherwise the maximin line". From a discovery: "2 or more enemies with high magic damage → the found build best
     * against the magic scenarios; 2 or more with physical → the best against the physical ones; otherwise the robust
     * standard build". The scenarios are magic or physical by their attackers' roles (the seed's), never by name.
     */
    public View suggest(Suggest s) {
        View v = new View();
        v.unitCode = s.unitCode;
        if (s.calcJobId != null) {
            CalculatorService.Answer a = calc.job(s.calcJobId).answer;
            if (a == null || a.matrix == null || a.rows.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A calculadora precisa da árvore dos dois lados.");
            }
            v.name = "Sugerida pela árvore dos dois lados";
            List<Guide.Node> chain = v.nodes;
            java.util.Set<Long> seen = new java.util.HashSet<>();
            for (int c = 0; c < a.answers.size(); c++) {
                long first = a.answers.get(c).order.get(0);
                if (!seen.add(first)) {
                    continue;
                }
                int best = 0;
                for (int r = 1; r < a.matrix.length; r++) {
                    if (a.matrix[r][c] > a.matrix[best][c]) {
                        best = r;
                    }
                }
                CalculatorService.TreeRow row = rowOf(a, best);
                Guide.Node cond = condition("item_adversario", null, null);
                cond.cond.itemId = first;
                cond.note = "o adversário rusha " + a.answers.get(c).names.get(0);
                cond.then = decisions(row.ours.order);
                chain.add(cond);
                chain = cond.otherwise;
            }
            CalculatorService.TreeRow safe = a.maximin == null ? a.rows.get(0) : rowOf(a, a.maximin);
            chain.addAll(decisions(safe.ours.order));
            return v;
        }
        DiscoveryModel.Result res = null;
        String older = null;
        List<com.ornnplanner.arena.discovery.CampaignService.Threat> threats = new ArrayList<>();
        List<com.ornnplanner.arena.discovery.CampaignService.LaneStyles> lanes = new ArrayList<>();
        if (s.discoveryJobId != null) {
            res = discovery.job(s.discoveryJobId).result;
        } else if (s.latest && s.unitCode != null) {
            DiscoveryRepository.DiscoveryRow row = repo.latestDone(s.unitCode, patch());
            if (row == null) {
                // a new patch starts with no discovery: the newest one is still a starting point, and its name says so
                row = repo.latestDoneAnyPatch(s.unitCode);
                older = row == null ? null : row.patch;
            }
            if (row != null && row.result != null) {
                try {
                    Map<String, Object> m = JSON.readValue(row.result, new TypeReference<Map<String, Object>>() { });
                    res = JSON.convertValue(m.get("discovery"), DiscoveryModel.Result.class);
                    if (m.get("styles") != null) {
                        lanes = JSON.convertValue(m.get("styles"),
                                new TypeReference<List<com.ornnplanner.arena.discovery.CampaignService.LaneStyles>>() { });
                    }
                    if (m.get("threats") != null) {
                        threats = JSON.convertValue(m.get("threats"),
                                new TypeReference<List<com.ornnplanner.arena.discovery.CampaignService.Threat>>() { });
                    }
                } catch (Exception e) {
                    res = null;
                }
            }
        }
        if (res == null || res.standard == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Rode a Descoberta (ou a calculadora com a árvore) deste campeão antes.");
        }
        v.name = "Sugerida pela Descoberta" + (older == null ? "" : " do " + older);
        java.util.Set<String> magic = new java.util.HashSet<>();
        java.util.Set<String> physical = new java.util.HashSet<>();
        effect.presets().forEach((key, t) -> {
            boolean allMagic = !t.attackers.isEmpty() && t.attackers.stream().allMatch(b -> "mago".equals(b.role));
            boolean allPhysical = !t.attackers.isEmpty() && t.attackers.stream().allMatch(b -> b.attackDamage > 0 && !"mago".equals(b.role));
            if (allMagic) {
                magic.add(BuildScore.DEFENSIVE + "|" + key);
            } else if (allPhysical) {
                physical.add(BuildScore.DEFENSIVE + "|" + key);
            }
        });
        DiscoveryModel.KitView bestMagic = bestOn(res, magic);
        DiscoveryModel.KitView bestPhysical = bestOn(res, physical);
        Guide.Node m = condition("inimigos_dano", "magico", 2);
        m.then = kitDecisions(bestMagic == null ? res.standard : bestMagic);
        Guide.Node p = condition("inimigos_dano", "fisico", 2);
        p.then = kitDecisions(bestPhysical == null ? res.standard : bestPhysical);
        p.otherwise = kitDecisions(res.standard);
        m.otherwise.add(p);
        // Rodada 14: first the enemy team's threats (by subclass), the biggest gain over the standard first; the damage
        // type branches stay as the last ones
        laneChain(lanes, v.nodes);
        List<Guide.Node> chain = v.nodes;
        for (com.ornnplanner.arena.discovery.CampaignService.Threat t : threatBranches(threats)) {
            Guide.Node c = condition("inimigos_subclasse", String.join(",", t.subclasses), t.count);
            c.note = String.format(java.util.Locale.ROOT, "%s: %.1f com esta build, %.1f com a padrão", t.name, t.bestScore, t.standardScore);
            c.then = kitDecisions(t.best);
            chain.add(c);
            chain = c.otherwise;
        }
        chain.add(m);
        v.nodes = Guide.normalize(v.nodes);
        return v;
    }

    /** The lane styles in words (pt-BR, as the guides are shown). */
    static final Map<String, String> STYLE_NAMES = Map.of(
            "padrao", "Padrão: trocar quando der e farmar",
            "trocas_curtas", "Trocas curtas: entrar, soltar o dano e sair",
            "trocas_longas", "Trocas longas: ficar na troca até o fim",
            "recuado", "Farmar recuado e esperar as lutas em equipe",
            "pressao", "Pressão constante: afastar o adversário da onda e negar XP e ouro");

    /**
     * Rodada 14: the lane phase, before the purchases: the lane style that led most at 10 minutes against each rival
     * subclass (the campaign's 1v1 lane matches), a branch only where it differs from the best style overall, which ends
     * the chain. The purchases follow it (a condition's branch goes on with the next nodes).
     */
    static void laneChain(List<com.ornnplanner.arena.discovery.CampaignService.LaneStyles> lanes, List<Guide.Node> into) {
        if (lanes == null || lanes.isEmpty()) {
            return;
        }
        Map<String, double[]> overall = new java.util.TreeMap<>();
        Map<String, Map<String, double[]>> bySub = new java.util.TreeMap<>();
        Map<String, List<String>> rivals = new java.util.TreeMap<>();
        for (com.ornnplanner.arena.discovery.CampaignService.LaneStyles l : lanes) {
            l.leads.forEach((st, v) -> {
                double[] a = overall.computeIfAbsent(st, k -> new double[2]);
                a[0] += v;
                a[1]++;
            });
            for (String sub : l.subclasses) {
                rivals.computeIfAbsent(sub, k -> new ArrayList<>()).add(l.rival);
                l.leads.forEach((st, v) -> {
                    double[] a = bySub.computeIfAbsent(sub, k -> new java.util.TreeMap<>()).computeIfAbsent(st, k -> new double[2]);
                    a[0] += v;
                    a[1]++;
                });
            }
        }
        String best = bestStyle(overall);
        List<Guide.Node> chain = into;
        List<String> subs = new ArrayList<>(bySub.keySet());
        subs.sort((a, b) -> rivals.get(b).size() != rivals.get(a).size() ? rivals.get(b).size() - rivals.get(a).size() : a.compareTo(b));
        for (String sub : subs) {
            String mine = bestStyle(bySub.get(sub));
            if (mine == null || mine.equals(best)) {
                continue;
            }
            Guide.Node c = condition("adversario_subclasse", sub, null);
            c.note = "fase de rotas";
            c.then.add(styleNode(mine, bySub.get(sub).get(mine), rivals.get(sub)));
            chain.add(c);
            chain = c.otherwise;
        }
        if (best != null) {
            chain.add(styleNode(best, overall.get(best), null));
        }
    }

    private static String bestStyle(Map<String, double[]> leads) {
        String best = null;
        double top = Double.NEGATIVE_INFINITY;
        for (Map.Entry<String, double[]> e : leads.entrySet()) {
            double mean = e.getValue()[0] / Math.max(1, e.getValue()[1]);
            if (mean > top) {
                top = mean;
                best = e.getKey();
            }
        }
        return best;
    }

    private static Guide.Node styleNode(String style, double[] lead, List<String> rivals) {
        Guide.Node n = new Guide.Node();
        n.decision = "estilo";
        double mean = lead == null ? 0 : lead[0] / Math.max(1, lead[1]);
        n.note = STYLE_NAMES.getOrDefault(style, style) + String.format(java.util.Locale.ROOT, " (%s%.0f de ouro aos 10 min%s)",
                mean >= 0 ? "+" : "", mean, rivals == null ? ", na média dos rivais" : ": " + String.join(", ", rivals));
        return n;
    }

    /** A threat branch is worth it when another kit beats the standard there by at least this (effectiveness points). */
    static final double THREAT_GAIN = 3;

    /** The threats where another kit beats the standard by {@link #THREAT_GAIN}, the biggest gain first. */
    static List<com.ornnplanner.arena.discovery.CampaignService.Threat> threatBranches(
            List<com.ornnplanner.arena.discovery.CampaignService.Threat> threats) {
        List<com.ornnplanner.arena.discovery.CampaignService.Threat> out = new ArrayList<>();
        for (com.ornnplanner.arena.discovery.CampaignService.Threat t : threats) {
            if (t.best != null && t.bestScore != null && t.bestScore - t.standardScore >= THREAT_GAIN && !t.subclasses.isEmpty()) {
                out.add(t);
            }
        }
        out.sort((a, b) -> Double.compare(b.bestScore - b.standardScore, a.bestScore - a.standardScore));
        return out;
    }

    private String patch() {
        return discovery.patch();
    }

    private static CalculatorService.TreeRow rowOf(CalculatorService.Answer a, int matrixRow) {
        return a.rows.stream().filter(r -> r.matrixRow == matrixRow).findFirst().orElse(a.rows.get(0));
    }

    /** The found build with the best mean points on these scenarios (any minute). */
    private static DiscoveryModel.KitView bestOn(DiscoveryModel.Result res, java.util.Set<String> scenarios) {
        DiscoveryModel.KitView best = null;
        double top = Double.NEGATIVE_INFINITY;
        List<DiscoveryModel.KitView> all = new ArrayList<>(res.ranked);
        all.addAll(res.niches.values());
        for (DiscoveryModel.KitView k : all) {
            double sum = 0;
            int n = 0;
            for (Map.Entry<String, Double> e : k.readings.entrySet()) {
                String partKey = e.getKey().substring(e.getKey().indexOf('|') + 1);
                if (scenarios.contains(partKey)) {
                    sum += e.getValue();
                    n++;
                }
            }
            if (n > 0 && sum / n > top) {
                top = sum / n;
                best = k;
            }
        }
        return best;
    }

    private static Guide.Node condition(String type, String value, Integer count) {
        Guide.Node n = new Guide.Node();
        n.kind = "condicao";
        n.cond = new Guide.Condition();
        n.cond.type = type;
        n.cond.value = value;
        n.cond.count = count;
        return n;
    }

    private List<Guide.Node> decisions(List<Long> order) {
        List<Guide.Node> out = new ArrayList<>();
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        for (long id : order) {
            Guide.Node n = new Guide.Node();
            Model.ItemDef d = items.get(id);
            n.decision = d != null && d.boots() ? "bota" : d != null && !"aprimorado".equals(d.section) ? "componente" : "item";
            n.itemId = id;
            out.add(n);
        }
        return out;
    }

    private List<Guide.Node> kitDecisions(DiscoveryModel.KitView k) {
        List<Long> order = k.order != null && !k.order.isEmpty() ? k.order : new ArrayList<>(k.items);
        List<Guide.Node> out = decisions(order);
        if (k.runePage != null) {
            Guide.Node r = new Guide.Node();
            r.decision = "runas";
            r.runePage = k.runePage;
            out.add(0, r);
        }
        return out;
    }

    private BuildRepository.Build find(Long id) {
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha uma build.");
        }
        return builds.findBuild(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Build " + id + " não existe."));
    }

    static String write(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
