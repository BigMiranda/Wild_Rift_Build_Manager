package com.ornnplanner.arena.guide;

import com.ornnplanner.engine.BuildData;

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

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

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
        /** Rodada 34: the exits the tree's leaves point to (empty = an old guide: its paths are read as exits). */
        public List<Guide.Exit> saidas = new ArrayList<>();
        /** Rodada 34: the guide's own stars, the user's and the AI's (0.0 to 5.0, one decimal; null = none). */
        @com.fasterxml.jackson.annotation.JsonProperty("nota_usuario")
        public Double notaUsuario;
        @com.fasterxml.jackson.annotation.JsonProperty("nota_ia")
        public Double notaIa;
        /** usuario | ia: who made the guide (a guide the AI made is published as "da IA"). */
        public String origem = "usuario";
        /** The user's loose proposals: builds with no place in the tree yet, kept to be tried (never published). */
        public List<Loose> hipoteses = new ArrayList<>();
        /** Read only: the warning beside the AI's notes while the real calibration does not follow (null = none). */
        @com.fasterxml.jackson.annotation.JsonProperty("aviso_ia")
        public String avisoIa;
        /** Read only: an old guide's paths as exits (when it has none of its own). */
        @com.fasterxml.jackson.annotation.JsonProperty("saidas_derivadas")
        public List<Guide.Exit> saidasDerivadas;
    }

    /** A proposal outside the tree: a name and its steps. */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public static class Loose {
        public String id;
        public String nome;
        public List<Guide.Node> nodes = new ArrayList<>();
        /** A variation of a match's plan (frontend planVariations.js): the user's words, and the draft it was written for. */
        public String nota;
        public Map<String, Object> contra;
    }

    /** A match to read a guide against: builds (saved) of the enemies, the lane opponent among them, gold and minute. */
    public static class Match {
        public Long buildId;
        public BuildData.Build build;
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
        /** Rodada 39: the same order as a build's sequence, with the guide's purchase moments and sales in their places. */
        public List<BuildData.Step> steps = new ArrayList<>();
        public BuildData.RunePage runePage;
        public Guide.Context context;
        /** Rodada 28, part 6: the pre-match line taken (null = none) and its spells (null = the build's). */
        public Guide.PreMatch preMatch;
        public List<String> spells;
        /** Rodada 34: the exits this match arrives at, best first, each with its note in this context (`nota_contexto`). */
        public List<Map<String, Object>> saidas = new ArrayList<>();
        /** Rodada 34, part 2: why the champion and group conditions on the way held ("o adversário de rota é Darius (grupo: …)"). */
        public List<String> porque = new ArrayList<>();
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
    /** Rodada 34: the guides' settings (exits, stars, names: seed guias_<patch>.yml). */
    private final GuideSettings settings;
    private final org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.draft.RealCalibrationService> calibration;
    private final GuideGroupService groups;
    private volatile String calibrationWarning;
    private volatile long calibrationAt;

    public GuideService(DiscoveryRepository repo, BuildRepository builds, PlannerService planner, BuildScore scorer,
                        BuildArchetypes archetypes, CalculatorService calc, DiscoveryService discovery, EffectTestService effect,
                        com.ornnplanner.arena.fight.ChampionProfiles profiles,
                        org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ResponseService> responses,
                        org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles,
                        GuideSettings settings,
                        org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.draft.RealCalibrationService> calibration,
                        GuideGroupService groups) {
        this.settings = settings;
        this.groups = groups;
        this.calibration = calibration;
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
        repo.guides(unit).forEach(g -> out.add(decorate(view(g))));
        return out;
    }

    public View get(long id) {
        DiscoveryRepository.GuideRow g = repo.guide(id);
        if (g == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return decorate(view(g));
    }

    /** Rodada 34: what a guide shows besides what is stored: an old guide's paths as exits and the AI notes' warning. */
    private View decorate(View v) {
        if (v.saidas.isEmpty()) {
            v.saidasDerivadas = Guide.derivedExits(v.nodes);
        }
        boolean aiNotes = v.notaIa != null || v.saidas.stream().anyMatch(e -> e.notaIa != null);
        v.avisoIa = aiNotes ? calibrationWarning() : null;
        return v;
    }

    /** The warning while the newest test-set verdict of the real calibration says it does not follow (kept a minute). */
    private String calibrationWarning() {
        long now = System.currentTimeMillis();
        if (now - calibrationAt < 60_000) {
            return calibrationWarning;
        }
        String out = null;
        com.ornnplanner.arena.draft.RealCalibrationService c = calibration.getIfAvailable();
        if (c != null) {
            try {
                Object v = c.latest().get("veredito");
                if (v instanceof Map && !Boolean.TRUE.equals(((Map<?, ?>) v).get("acompanha"))) {
                    out = settings.calibrationWarning;
                }
            } catch (Exception e) {
                out = null;   // no calibration yet: nothing to warn about
            }
        }
        calibrationWarning = out;
        calibrationAt = now;
        return out;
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
        // Rodada 34: the exits (at most the seed's maximum, each with an id) and the stars, kept between 0.0 and 5.0
        List<Guide.Exit> exits = v.saidas == null ? List.of() : v.saidas;
        if (exits.size() > settings.maxExits) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uma guia tem no máximo " + settings.maxExits + " saídas.");
        }
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (int i = 0; i < exits.size(); i++) {
            Guide.Exit e = exits.get(i);
            if (e.id == null || e.id.isBlank() || !ids.add(e.id)) {
                e.id = "s" + (i + 1) + "-" + Integer.toHexString(java.util.Objects.hash(e.nome, e.itens, i));
                ids.add(e.id);
            }
            e.notaIa = GuideStars.clamp(e.notaIa);
            e.notaUsuario = GuideStars.clamp(e.notaUsuario);
            e.derivada = false;
            e.origem = e.origem == null ? "usuario" : e.origem;
        }
        g.saidas = exits.isEmpty() ? null : write(exits);
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("usuario", GuideStars.clamp(v.notaUsuario));
        notes.put("ia", GuideStars.clamp(v.notaIa));
        notes.put("origem", "ia".equals(v.origem) ? "ia" : "usuario");
        if (v.hipoteses != null && !v.hipoteses.isEmpty()) {
            notes.put("hipoteses", v.hipoteses);
        }
        g.notas = write(notes);
        return decorate(view(repo.saveGuide(g)));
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
            // Rodada 38: the old block becomes the top of the tree (saved like that the next time the guide is saved)
            v.nodes = Guide.absorbPre(v.nodes, v.prePartida);
            v.prePartida = new ArrayList<>();
        }
        if (g.saidas != null && !g.saidas.isBlank()) {
            try {
                v.saidas = JSON.readValue(g.saidas, new TypeReference<List<Guide.Exit>>() { });
            } catch (Exception e) {
                v.saidas = new ArrayList<>();
            }
        }
        if (g.notas != null && !g.notas.isBlank()) {
            try {
                Map<String, Object> n = JSON.readValue(g.notas, new TypeReference<Map<String, Object>>() { });
                v.notaUsuario = n.get("usuario") instanceof Number ? ((Number) n.get("usuario")).doubleValue() : null;
                v.notaIa = n.get("ia") instanceof Number ? ((Number) n.get("ia")).doubleValue() : null;
                v.origem = "ia".equals(n.get("origem")) ? "ia" : "usuario";
                if (n.get("hipoteses") != null) {
                    v.hipoteses = JSON.convertValue(n.get("hipoteses"), new TypeReference<List<Loose>>() { });
                }
            } catch (Exception e) {
                v.origem = "usuario";
            }
        }
        return v;
    }

    // ------------------------------------------------------------------ reading

    /** One enemy from a saved build: champion, class, the build's archetype, its damage and finished items. */
    public Guide.Enemy enemy(BuildData.Build b) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = scorer.championOf(b);
        e.championClass = scorer.classOf(b);
        e.subclasses = new ArrayList<>(profiles.subclassesOf(e.champion));
        corrected(e, false);
        BuildArchetypes.Archetype a = archetypes.of(b, null);
        e.archetype = a == null ? null : a.key;
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        Map<String, Double> prices = planner.referenceData().statPrices;
        List<Model.ItemDef> worn = new ArrayList<>();
        double phys = 0;
        double mag = 0;
        for (BuildData.Step st : b.steps) {
            Model.ItemDef d = st.itemId == null ? null : items.get(st.itemId);
            if (d == null) {
                continue;
            }
            if (!st.sell()) {
                worn.add(d);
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
        e.attributes = attributes(e.champion, worn);
        power(e);
        return e;
    }

    /** The user's corrections of what a champion is taken for, absent in hand-built services. */
    private ClassificationService corrections;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setCorrections(ClassificationService corrections) {
        this.corrections = corrections;
    }

    /** The user's word on the class, the kind and (of a champion without a build of its own) the damage. */
    private void corrected(Guide.Enemy e, boolean damage) {
        ClassificationService.Correction c = corrections == null ? null : corrections.of(e.champion);
        if (c == null) {
            return;
        }
        e.championClass = c.classe != null ? c.classe : e.championClass;
        e.subclasses = c.subclasses != null ? new ArrayList<>(c.subclasses) : e.subclasses;
        e.damage = damage && c.dano != null ? c.dano : e.damage;
    }

    /** The power timing (measured: PowerCurveCatalog), absent in hand-built services. */
    private com.ornnplanner.arena.style.PowerCurveCatalog powers;

    @org.springframework.beans.factory.annotation.Autowired
    void setPowers(com.ornnplanner.arena.style.PowerCurveCatalog powers) {
        this.powers = powers;
    }

    private void power(Guide.Enemy e) {
        com.ornnplanner.arena.style.PowerCurveCatalog.Power p = powers == null ? null : powers.of(e.champion);
        if (p != null) {
            e.power = new ArrayList<>(p.keys);
            e.late = p.tendencia;
        }
    }

    /**
     * Rodada 39: what a champion has for the "tem" conditions besides its mechanics (penetration, resistance reduction,
     * damage types), with the given items, or with its likely build's when there are none.
     */
    private List<String> attributes(String champion, List<Model.ItemDef> worn) {
        com.ornnplanner.arena.draft.CounterMechanics cm = counter == null || champion == null ? null : counter.getIfAvailable();
        if (cm == null) {
            return new ArrayList<>();
        }
        try {
            if (worn != null && !worn.isEmpty()) {
                return new ArrayList<>(cm.attributesWith(champion, worn));
            }
            com.ornnplanner.arena.draft.CounterMechanics.Traits t = cm.traits().get(champion);
            return t == null ? new ArrayList<>() : new ArrayList<>(t.attributes);
        } catch (RuntimeException ex) {
            return new ArrayList<>();   // no catalog in hand: nothing known
        }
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
            ClassificationService.Correction c = corrections == null ? null : corrections.of(p.name);
            if (c != null && c.classe != null ? "Tanque".equals(c.classe) : p.mainClasses.contains("Tanque")) {
                out.add("linha_de_frente");
            }
            // split: a skirmisher of the Baron lane (the duelists that win 1 x 1 and push alone; the first reading, any
            // fighter of the lane, marked every Baron opponent)
            if (p.lanes.contains("Barão") && (c != null && c.subclasses != null ? c.subclasses : p.subclasses).contains("Escaramuçador")) {
                out.add("split");
            }
            if (c != null) {
                c.tem.forEach((k, has) -> {
                    if (ClassificationService.DERIVED.contains(k)) {
                        out.remove(k);
                        if (has) {
                            out.add(k);
                        }
                    }
                });
            }
        }
        return out;
    }

    public Guide.Context context(Match m) {
        Guide.Context ctx = new Guide.Context();
        for (long id : m.enemies) {
            BuildData.Build b = find(id);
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
        BuildData.Build base = m.build != null ? m.build : find(m.buildId);
        return resolve(g, base, context(m));
    }

    /** A guide read in a context already made (the simulated match's, live: Rodada 22). */
    public Reading resolve(View g, BuildData.Build base, Guide.Context ctx) {
        Reading r = new Reading();
        r.context = ctx;
        if (ctx.profiles == null) {
            ctx.profiles = profileReader();
        }
        if (ctx.groups == null) {
            ctx.groups = groups.map();
        }
        if (ctx.purpose == null) {
            ctx.purpose = Guide.mainPurpose(g.nodes);
        }
        me(g, ctx);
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
            BuildData.Build b = withSteps(base, r.steps);
            ctx.minute = Math.max(start, lastMinute(b));
            ctx.level = levelAt(base.xpPerMin * ctx.minute);
            ctx.done = finished(r.order);
            List<Guide.Node> path = Guide.read(g.nodes, ctx);
            List<Long> buys = new ArrayList<>();
            for (Guide.Node n : path) {
                if ("runas".equals(n.decision)) {
                    r.runePage = n.runePage;
                } else if ("feiticos".equals(n.decision)) {
                    if (n.spells != null && !n.spells.isEmpty()) {
                        r.spells = new ArrayList<>(n.spells);   // Rodada 38: a spells step of the tree
                    }
                } else {
                    buys.addAll(itemsOf(n, buys));
                }
            }
            if (buys.size() <= r.order.size()) {
                r.decisions = path;
                break;
            }
            r.steps.addAll(leg(path, r.order.size()));
            r.order.add(buys.get(r.order.size()));
            r.decisions = path;
        }
        r.saidas = exitsIn(g, ctx);
        r.porque = Guide.why(g.nodes, ctx);
        return r;
    }

    /**
     * Rodada 34: the exits a context arrives at, best first by the note in that context: the AI's note against the lane
     * opponent's profile when the exit measured it (`qualidades.por_perfil`), else its note.
     */
    public List<Map<String, Object>> exitsIn(View g, Guide.Context ctx) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Guide.Exit e : Guide.exitsOn(g.nodes, g.saidas, ctx)) {
            Map<String, Object> row = JSON.convertValue(e, new TypeReference<Map<String, Object>>() { });
            Double inContext = e.notaIa;
            String why = null;
            Object byProfile = e.qualidades == null ? null : e.qualidades.get("por_perfil");
            if (byProfile instanceof Map && ctx.laneOpponent != null) {
                for (String label : Guide.profileOf(ctx.laneOpponent, ctx)) {
                    Object v = ((Map<?, ?>) byProfile).get(label);
                    if (v instanceof Map && ((Map<?, ?>) v).get("nota") instanceof Number) {
                        inContext = ((Number) ((Map<?, ?>) v).get("nota")).doubleValue();
                        why = label;
                        break;
                    }
                }
            }
            row.put("nota_contexto", GuideStars.clamp(inContext));
            row.put("contexto", why);
            out.add(row);
        }
        out.sort((a, b) -> Double.compare(num(b.get("nota_contexto")), num(a.get("nota_contexto"))));
        return out;
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : -1;
    }

    /**
     * Rodada 39: the steps of the {@code k}-th purchase of a path: the moments and sales written right before it, and the
     * purchase itself (with its own choices, when it came from an edited build).
     */
    private List<BuildData.Step> leg(List<Guide.Node> path, int k) {
        List<BuildData.Step> before = new ArrayList<>();
        List<Long> buys = new ArrayList<>();
        for (Guide.Node n : path) {
            if (stepOf(n) != null) {
                before.add(stepOf(n));
                continue;
            }
            for (Long id : itemsOf(n, buys)) {
                if (buys.size() == k) {
                    before.add(purchase(n, id));
                    return before;
                }
                buys.add(id);
                before.clear();
            }
        }
        return before;
    }

    private static BuildData.Step purchase(Guide.Node n, long id) {
        BuildData.Step s = new BuildData.Step(id, !Boolean.FALSE.equals(n.includeConditional));
        s.assume = n.assume;
        return s;
    }

    /** A "momento" or "venda" decision as a step of a build's sequence (null = the decision is neither). */
    private static BuildData.Step stepOf(Guide.Node n) {
        BuildData.Step s = new BuildData.Step();
        if ("momento".equals(n.decision)) {
            s.kind = BuildData.Step.MOMENT;
            s.atMinute = n.atMinute;
            s.afterMinutes = n.atMinute == null && n.afterMinutes == null ? Double.valueOf(0) : n.afterMinutes;
            return s;
        }
        if ("venda".equals(n.decision) && n.sells != null) {
            s.kind = BuildData.Step.SELL;
            s.itemId = n.sells;
            s.sellWhen = n.sellWhen;
            return s;
        }
        return null;
    }

    /** Rodada 39: a path as a build's sequence: every purchase once, the moments and sales in their places. */
    List<BuildData.Step> stepsOf(List<Guide.Node> path) {
        List<BuildData.Step> out = new ArrayList<>();
        List<Long> order = new ArrayList<>();
        for (Guide.Node n : path) {
            BuildData.Step own = stepOf(n);
            if (own != null) {
                out.add(own);
                continue;
            }
            for (Long id : itemsOf(n, order)) {
                if (!order.contains(id)) {
                    order.add(id);
                    out.add(purchase(n, id));
                }
            }
        }
        return out;
    }

    /**
     * The base build with this sequence (its id gone, nothing else changed). A sequence with no moment, sale or choice of
     * its own is {@link #withOrder}'s.
     */
    public BuildData.Build withSteps(BuildData.Build base, List<BuildData.Step> steps) {
        BuildData.Build b = JSON.convertValue(base, BuildData.Build.class);
        b.id = null;
        b.steps = new ArrayList<>(steps);
        return b;
    }

    /** The champion's and the items' choices of the path's last "ajustes" decision, on a build made from it. */
    private static void adjust(BuildData.Build b, List<Guide.Node> path) {
        Map<String, Object> setup = null;
        for (Guide.Node n : path) {
            if ("ajustes".equals(n.decision) && n.setup != null) {
                setup = n.setup;
            }
        }
        if (setup == null) {
            return;
        }
        if (setup.get("championSetup") != null) {
            b.championSetup = JSON.convertValue(setup.get("championSetup"), BuildData.ChampionSetup.class);
        }
        if (setup.get("itemSetup") != null) {
            b.itemSetup = JSON.convertValue(setup.get("itemSetup"), BuildData.ItemSetup.class);
        }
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
            corrected(e, true);
        }
        e.mechanics = mechanics(champion);
        e.attributes = attributes(champion, null);
        power(e);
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
        /** My champion (null = the guide's). */
        public String campeao;
    }

    public Guide.Context context(DraftContext d) {
        Guide.Context ctx = contextOf(d, this::enemyOfChampion);
        ctx.profiles = profileReader();
        ctx.groups = groups.map();
        return ctx;
    }

    /** The same for a guide: its champion is mine. */
    public Guide.Context context(View g, DraftContext d) {
        Guide.Context ctx = context(d);
        me(g, ctx);
        return ctx;
    }

    private void me(View g, Guide.Context ctx) {
        if (ctx.me == null && g != null && g.unitCode != null) {
            ctx.me = profiles.all().stream().filter(p -> g.unitCode.equals(p.code)).findFirst()
                    .map(p -> enemyOfChampion(p.name)).orElse(null);
        }
    }

    /** The draft's context with each champion as {@code enemyOf} reads it (the box's export gives the same ones). */
    static Guide.Context contextOf(DraftContext d, java.util.function.Function<String, Guide.Enemy> enemyOf) {
        Guide.Context ctx = new Guide.Context();
        for (String c : d.inimigos) {
            Guide.Enemy e = enemyOf.apply(c);
            ctx.enemies.add(e);
            if (c.equals(d.adversario)) {
                ctx.laneOpponent = e;
            }
        }
        if (ctx.laneOpponent == null && d.adversario != null) {
            ctx.laneOpponent = enemyOf.apply(d.adversario);
        }
        if (d.aliados != null) {
            ctx.allies = new ArrayList<>();
            d.aliados.forEach(c -> ctx.allies.add(enemyOf.apply(c)));
        }
        if (d.campeao != null) {
            ctx.me = enemyOf.apply(d.campeao);
        }
        ctx.purpose = d.proposito;
        ctx.lane = d.rota;
        ctx.style = d.estilo;
        ctx.minute = d.minuto;
        ctx.goldDiff = d.ouro;
        return ctx;
    }

    /** Rodada 22, part 4: the guide reduced to the branches of a match whose draft is known. */
    public View reduce(View g, DraftContext d) {
        View v = new View();
        v.id = g.id;
        v.unitCode = g.unitCode;
        v.name = g.name;
        v.publico = g.publico;
        Guide.Context ctx = context(g, d);
        v.nodes = Guide.reduce(g.nodes, ctx, Guide.known(ctx));
        v.prePartida = Guide.reducePre(g.prePartida, ctx, Guide.known(ctx));
        return v;
    }

    /** The guide tree: what each condition answers in a match (node id -> yes / no; what the draft does not tell is out). */
    public Map<String, Boolean> answers(View g, DraftContext d) {
        return answers(g.nodes, context(g, d), d);
    }

    /** The answers in a context made from a draft (mirror: {@code guideShape.draftAnswers}, the box's). */
    static Map<String, Boolean> answers(List<Guide.Node> nodes, Guide.Context ctx, DraftContext d) {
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
        return Guide.answers(nodes, ctx, known);
    }

    /** Rodada 22: the guide as a core and its branches (only the piece that changes), and the graph. */
    public GuideGraph.Shape shape(View g) {
        return GuideGraph.shape(g.nodes);
    }

    /**
     * Rodada 22: the linear builds of a guide, one per path (the "build completa daquele caminho"): the conditions taken,
     * its weight, its order (called builds expanded) and the build itself on the base, to compare or save.
     */
    public List<Map<String, Object>> linear(View g, BuildData.Build base) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (GuideGraph.Walk w : GuideGraph.walks(g.nodes)) {
            List<Long> order = new ArrayList<>();
            BuildData.RunePage page = null;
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
                BuildData.Build b = withSteps(base, stepsOf(w.steps));
                adjust(b, w.steps);
                if (page != null) {
                    b.runePage = page;
                }
                List<String> spells = Guide.spellsOn(w.steps);
                if (spells != null) {
                    b.spells = spells;
                }
                b.name = (g.name == null ? "Guia" : g.name) + (when.isEmpty() ? " (núcleo)" : " (" + String.join("; ", when) + ")");
                row.put("build", b);
            }
            out.add(row);
        }
        return out;
    }

    public BuildData.Build withOrderPublic(BuildData.Build base, List<Long> order) {
        return withOrder(base, order);
    }

    /**
     * Rodada 28, part 6: a guide read for an Arena slot (Lab, 1 x 1, 5 x 5): against the other side's champions, the
     * lane opponent among them; its order (the base's when the guide buys nothing), page and spells, and the plan of the
     * page (the champion's likeliest style with that keystone; null in the public version or with no such style).
     */
    @Override
    public com.ornnplanner.arena.ArenaService.GuideRead read(long guideId, BuildData.Build base, String champion,
                                                             List<String> enemies, String laneOpponent, List<String> allies) {
        return read(guideId, base, champion, enemies, laneOpponent, allies, Double.NaN, null);
    }

    @Override
    public com.ornnplanner.arena.ArenaService.GuideRead read(long guideId, BuildData.Build base, String champion,
                                                             List<String> enemies, String laneOpponent, List<String> allies,
                                                             double minute, String exitId) {
        View g = get(guideId);
        DraftContext d = new DraftContext();
        d.inimigos = new ArrayList<>(enemies);
        d.adversario = laneOpponent;
        d.aliados = allies;
        Guide.Context ctx = context(d);
        Reading r = resolve(g, base, ctx);
        com.ornnplanner.arena.ArenaService.GuideRead out = new com.ornnplanner.arena.ArenaService.GuideRead();
        if (r.order.isEmpty()) {
            out.build = JSON.convertValue(base, BuildData.Build.class);
            out.build.id = null;
        } else {
            out.build = withSteps(base, r.steps);
            adjust(out.build, r.decisions);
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
        // Rodada 34: an exit (asked by id, else the best of this match) gives its build, page, spells and the plan of its
        // rules at the fight's minute (its own plan when no rule applies)
        Guide.Exit exit = pickExit(g, r, exitId);
        if (exit != null) {
            out.exit = exit.nome;
            if (!exit.itens.isEmpty()) {
                out.build = withOrder(base, exit.itens);
                out.build.name = base.name + " (guia " + g.name + " · " + exit.nome + ")";
            }
            if (exit.runePage != null) {
                out.build.runePage = exit.runePage;
            }
            if (exit.feiticos != null && !exit.feiticos.isEmpty()) {
                out.build.spells = new ArrayList<>(exit.feiticos);
            }
            String byRule = Double.isNaN(minute) ? null : Guide.planAt(exit.regras, minute);
            out.plan = byRule != null ? byRule : exit.plano;
            if (out.plan != null) {
                return out;
            }
        }
        com.ornnplanner.arena.style.StyleService st = styles.getIfAvailable();
        if (st != null && out.build.runePage != null) {
            com.ornnplanner.arena.style.StyleService.Style s = st.withKeystone(champion, out.build.runePage.keystone, null);
            out.plan = s == null ? null : s.plan;
        }
        return out;
    }

    /** Rodada 34: the exit a match plays (asked by id, else the reading's best); null when the guide has no exits. */
    public Guide.Exit exitOf(long guideId, Reading r, String exitId) {
        return pickExit(get(guideId), r, exitId);
    }

    /** The exit asked by id (any of the guide's), else the first of the reading (the best in context); null = none. */
    private Guide.Exit pickExit(View g, Reading r, String exitId) {
        if (exitId != null) {
            Guide.Exit asked = g.saidas.stream().filter(e -> exitId.equals(e.id)).findFirst().orElse(null);
            if (asked == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A guia não tem a saída " + exitId + ".");
            }
            return asked;
        }
        if (g.saidas.isEmpty() || r.saidas.isEmpty()) {
            return null;
        }
        Object id = r.saidas.get(0).get("id");
        return g.saidas.stream().filter(e -> e.id.equals(id)).findFirst().orElse(null);
    }

    /** The base build with this order (and nothing else changed). */
    BuildData.Build withOrder(BuildData.Build base, List<Long> order) {
        BuildData.Build b = JSON.convertValue(base, BuildData.Build.class);
        b.id = null;
        b.steps = new ArrayList<>();
        for (long id : order) {
            b.steps.add(new BuildData.Step(id, true));
        }
        return b;
    }

    private int levelAt(double xp) {
        int level = 1;
        for (Map.Entry<Integer, Double> e : planner.referenceData().xpTable.entrySet()) {
            level = e.getValue() <= xp + 1e-9 ? Math.max(level, e.getKey()) : level;
        }
        return level;
    }

    /** The finished items of an order, without the boots. */
    private int finished(List<Long> order) {
        return (int) order.stream().map(planner.referenceData().items::get).filter(d -> d != null && "aprimorado".equals(d.section) && !d.boots()).count();
    }

    private double lastMinute(BuildData.Build b) {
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
    public Evaluation evaluate(View g, BuildData.Build base) {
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
            BuildData.RunePage page = null;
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
            BuildData.Build b = withSteps(base, stepsOf(p.decisions));
            adjust(b, p.decisions);
            if (pm != null && pm.runePage != null) {
                b.runePage = pm.runePage;
            }
            if (pm != null && pm.spells != null && !pm.spells.isEmpty()) {
                b.spells = new ArrayList<>(pm.spells);
            }
            if (page != null) {
                b.runePage = page;
            }
            if (Guide.spellsOn(p.decisions) != null) {
                b.spells = Guide.spellsOn(p.decisions);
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

    private BuildData.Build find(Long id) {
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
