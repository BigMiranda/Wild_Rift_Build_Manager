package com.ornnplanner.arena;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaSetup.Scenario;
import com.ornnplanner.arena.ArenaSetup.Slot;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.rift.Match;
import com.ornnplanner.arena.rift.MatchModel;
import com.ornnplanner.arena.rift.ScriptedMacro;
import com.ornnplanner.engine.Model;
import com.ornnplanner.engine.Stats;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Runs whole matches on the saved builds: the shop and the stats by the planner, the fights on the arena. */
@Service
public class MatchService {

    private static final List<String> ROLES = List.of("barao", "selva", "meio", "dupla", "suporte");
    private static final Map<String, String> LANE_OF = Map.of("barao", "Barão", "selva", "Selva", "meio", "Meio", "dupla", "Dragão", "suporte", "Suporte");
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ArenaService arena;
    private final PlannerService planner;
    private final BuildRepository builds;
    private final ChampionProfiles profiles;
    private final Map<String, Object> macro;

    private final com.ornnplanner.arena.guide.GuideService guides;
    /** Rodada 28, part 6: a guide seat's plan from its page (local only). */
    private final org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles;
    private final MacroPolicyRepository macros;

    /**
     * The seats with a guide (Rodada 9, part 7) buy by it: it is read at the draft against this match (the other side's
     * builds, the lane opponent by role) and becomes the build's order, by the planner's timeline. Gold and enemy items
     * are not known at the draft: those conditions read as false (no live re-reading during the match).
     */
    private void guides(List<MatchModel.Slot> slots, List<BuildData.Build> chosen, List<String> roles, List<String> names) {
        for (int i = 0; i < slots.size(); i++) {
            MatchModel.Slot s = slots.get(i);
            if (s.guideId == null) {
                continue;
            }
            com.ornnplanner.arena.guide.GuideService.Match m = new com.ornnplanner.arena.guide.GuideService.Match();
            m.build = chosen.get(i);
            m.allies = new ArrayList<>();
            for (int k = 0; k < slots.size(); k++) {
                if (slots.get(k).team != s.team) {
                    m.enemies.add(slots.get(k).buildId);
                    if (roles.get(k).equals(roles.get(i))) {
                        m.laneOpponent = slots.get(k).buildId;
                    }
                } else if (k != i) {
                    m.allies.add(slots.get(k).buildId);
                }
            }
            m.lane = LANE_OF.getOrDefault(roles.get(i), roles.get(i));
            m.style = s.style;
            com.ornnplanner.arena.guide.GuideService.Reading r = guides.resolve(guides.get(s.guideId), m);
            // Rodada 34: an exit gives its build and its rules' plan (the lane style it maps to, at the lane's start)
            com.ornnplanner.arena.guide.Guide.Exit exit = guides.exitOf(s.guideId, r, s.guideExit);
            if (exit != null && !exit.itens.isEmpty()) {
                r.order = new ArrayList<>(exit.itens);
                if (exit.runePage != null) {
                    r.runePage = exit.runePage;
                }
                if (exit.feiticos != null && !exit.feiticos.isEmpty()) {
                    r.spells = new ArrayList<>(exit.feiticos);
                }
            }
            if (exit != null && s.style == null) {
                com.ornnplanner.arena.style.StyleService st = styles.getIfAvailable();
                String byRule = com.ornnplanner.arena.guide.Guide.planAt(exit.regras, 0);
                String lane = st == null ? null : st.laneStyleOf(byRule != null ? byRule : exit.plano);
                if (lane != null) {
                    s.style = lane;
                }
            }
            if (!r.order.isEmpty() || r.runePage != null || r.spells != null) {
                BuildData.Build b = r.order.isEmpty() ? chosen.get(i) : guides.withOrderPublic(chosen.get(i), r.order);
                if (r.runePage != null) {
                    b.runePage = r.runePage;
                }
                if (r.spells != null) {
                    b.spells = new ArrayList<>(r.spells);   // Rodada 28, part 6: the pre-match block's spells
                }
                b.name = chosen.get(i).name + " (guia)";
                chosen.set(i, b);
            }
            // Rodada 28, part 6: a seat with no lane style plays its page's plan (the likeliest style with that keystone)
            com.ornnplanner.arena.style.StyleService st = styles.getIfAvailable();
            if (s.style == null && st != null) {
                BuildData.Build b = chosen.get(i);
                String champion = names.get(i);
                com.ornnplanner.arena.style.StyleService.Style style = b.runePage == null ? null
                        : st.withKeystone(champion, b.runePage.keystone, m.lane);
                String lane = style == null ? null : st.laneStyleOf(style.plan);
                if (lane != null) {
                    s.style = lane;
                }
            }
        }
    }

    public MatchService(ArenaService arena, PlannerService planner, BuildRepository builds, ChampionProfiles profiles,
                        @org.springframework.context.annotation.Lazy com.ornnplanner.arena.guide.GuideService guides,
                        MacroPolicyRepository macros,
                        @Value("${planner.seed.macro:classpath:seed/macro_7_3h.yml}") Resource macroFile,
                        org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles) {
        this.guides = guides;
        this.styles = styles;
        this.macros = macros;
        this.arena = arena;
        this.planner = planner;
        this.builds = builds;
        this.profiles = profiles;
        try (InputStream in = macroFile.getInputStream()) {
            macro = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + macroFile, e);
        }
    }

    /** A kit good enough for a whole match: quality A or B (the Discovery's matches use only these). */
    public boolean playable(String champion) {
        String q = quality(champion);
        return "A".equals(q) || "B".equals(q);
    }

    /** The quality of a champion's kit sheet (A to D), null when it has none. */
    public String quality(String champion) {
        Object kit = ((Map<?, ?>) arena.kits().get("campeoes")).get(champion);
        Object q = kit instanceof Map ? ((Map<?, ?>) kit).get("qualidade") : null;
        return q == null ? null : String.valueOf(q);
    }

    /**
     * Whether a champion may play a match asked for by the user (the Partida screen, "abrir em…", the what-if's match
     * mode, the macro's training): any sheet; one of quality C or D plays with a warning (its geometry is estimated).
     */
    public boolean hasSheet(String champion) {
        return quality(champion) != null;
    }

    /**
     * A match's draft, ready to be played many times (the macro's training): the seats, their builds after the guides,
     * their roles, the planner's timelines and the fighters made so far. Shared by every match played on it, also across
     * threads: the fighters' cache is keyed by everything that makes a fighter, so it gives the same fighter whoever
     * asks first.
     */
    public final class Draft {
        final List<MatchModel.Slot> slots;
        final List<BuildData.Build> chosen;
        final List<String> roles;
        final List<String> names;
        final List<String> left;
        /** The seats whose sheet is of quality C or D: they play, with a warning. */
        final List<String> estimated = new ArrayList<>();
        final List<List<Model.TimelineStep>> steps = new ArrayList<>();
        final Model.ReferenceData ref = planner.referenceData();
        final Map<String, Arena.Input> inputs = new java.util.concurrent.ConcurrentHashMap<>();

        /** The champions other drafts of the same batch already made (null = this draft alone). */
        final Pool pool;

        Draft(List<MatchModel.Slot> slots, List<BuildData.Build> chosen, List<String> roles, List<String> names, List<String> left) {
            this(slots, chosen, roles, names, left, null);
        }

        Draft(List<MatchModel.Slot> slots, List<BuildData.Build> chosen, List<String> roles, List<String> names, List<String> left, Pool pool) {
            this.pool = pool;
            this.slots = slots;
            this.chosen = chosen;
            this.roles = roles;
            this.names = names;
            this.left = left;
            for (BuildData.Build b : chosen) {
                steps.add(pool == null ? planner.calculate(b).steps : pool.steps.computeIfAbsent(b, x -> planner.calculate(x).steps));
            }
        }

        public List<String> roles() {
            return roles;
        }

        public List<String> champions() {
            return names;
        }

        public List<Integer> teams() {
            List<Integer> out = new ArrayList<>();
            slots.forEach(s -> out.add(s.team));
            return out;
        }

        public List<MatchModel.Slot> slots() {
            return slots;
        }

        public int fightersMade() {
            return inputs.size();
        }
    }

    /**
     * The champions made for a batch of matches that share their builds (the very same objects, not changed while it
     * lasts): the same build at the same moment is the same fighter in every match, and making one costs more than its
     * fights. It lives as long as the batch, so a new AI or catalog is seen by the next one. Two generations bound it:
     * when the young one fills up it becomes the old one, and what is asked again comes back from there.
     */
    public static final class Pool {
        static final int GENERATION = 2500;
        final Map<BuildData.Build, List<Model.TimelineStep>> steps = new java.util.concurrent.ConcurrentHashMap<>();
        private Map<List<Object>, Arena.Input> young = new java.util.concurrent.ConcurrentHashMap<>();
        private Map<List<Object>, Arena.Input> old = Map.of();

        Arena.Input get(List<Object> key, java.util.function.Supplier<Arena.Input> make) {
            Map<List<Object>, Arena.Input> y;
            Map<List<Object>, Arena.Input> o;
            synchronized (this) {
                if (young.size() >= GENERATION) {
                    old = young;
                    young = new java.util.concurrent.ConcurrentHashMap<>();
                }
                y = young;
                o = old;
            }
            Arena.Input in = y.get(key);
            if (in == null) {
                in = o.get(key);
                if (in == null) {
                    in = make.get();
                }
                Arena.Input first = y.putIfAbsent(key, in);
                in = first != null ? first : in;
            }
            return in;
        }
    }

    /** The scripted macro of {@code macro_<patch>.yml}. */
    public com.ornnplanner.arena.rift.MacroPolicy scripted() {
        return new ScriptedMacro(macro);
    }

    /** The parameters of {@code macro_<patch>.yml}, read-only. */
    public Map<String, Object> macroParams() {
        return java.util.Collections.unmodifiableMap(macro);
    }

    public MatchModel.Result run(MatchModel.Request req) {
        com.ornnplanner.arena.rift.MacroPolicy script = scripted();
        com.ornnplanner.arena.rift.MacroPolicy blue = macroOf(req.macroBlue, script);
        com.ornnplanner.arena.rift.MacroPolicy red = macroOf(req.macroRed, script);
        MatchModel.Result r = run(draft(req), req.seed, req.limit, blue, red);
        r.macros = List.of(macroLabel(req.macroBlue), macroLabel(req.macroRed));
        return r;
    }

    private static Long macroId(String ref) {
        if (ref == null || ref.isBlank() || "script".equals(ref)) {
            return null;
        }
        if (!ref.startsWith("macro:")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Macro desconhecida: " + ref);
        }
        try {
            return Long.parseLong(ref.substring("macro:".length()));
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Macro desconhecida: " + ref);
        }
    }

    /**
     * A side's macro: the script, or a trained one ("macro:&lt;id&gt;") over the same script. One of another observation
     * schema or action count is refused.
     */
    public com.ornnplanner.arena.rift.MacroPolicy macroOf(String ref, com.ornnplanner.arena.rift.MacroPolicy script) {
        Long id = macroId(ref);
        if (id == null) {
            return script;
        }
        MacroPolicyRepository.Record rec = macros.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "A macro treinada " + id + " não existe."));
        if (rec.obsSchema != com.ornnplanner.arena.rift.MacroObservation.SCHEMA || rec.actions != com.ornnplanner.arena.rift.MacroActions.SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A macro treinada v" + rec.version
                    + " é de outro esquema de observação ou de ações: treine de novo.");
        }
        MacroPolicyRepository.Weights w = macros.weights(id);
        return new com.ornnplanner.arena.rift.NeuralMacro(w.network(), new ScriptedMacro(macro), w.bonus);
    }

    private String macroLabel(String ref) {
        Long id = macroId(ref);
        return id == null ? "Roteiro" : macros.find(id).map(r -> "Macro treinada v" + r.version).orElse("?");
    }

    /** The seats of a request with a kit sheet (C or D with a warning), their builds (after the guides) and roles. */
    public Draft draft(MatchModel.Request req) {
        List<MatchModel.Slot> slots = new ArrayList<>();
        List<String> left = new ArrayList<>();
        List<BuildData.Build> chosen = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<String> warned = new ArrayList<>();
        for (MatchModel.Slot s : req.slots) {
            BuildData.Build b;
            com.ornnplanner.arena.fight.FighterBuilder.Combatant c = new com.ornnplanner.arena.fight.FighterBuilder.Combatant();
            if (s.build != null) {
                // Rodada 29: a build not saved (a real match's player)
                b = s.build;
                b.id = null;
                s.buildId = 0;
                c.build = b;
            } else {
                b = builds.findBuild(s.buildId).orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Build " + s.buildId + " não existe."));
                c.buildId = s.buildId;
            }
            String champion = arena.championOf(c);
            // a real match's build is already named after its champion
            String who = b.name != null && b.name.startsWith(champion) ? b.name : champion + " (" + b.name + ")";
            if (!hasSheet(champion)) {
                left.add(who + ": sem ficha, fica fora");
                continue;
            }
            if (!playable(champion)) {
                warned.add(who + ": ficha de qualidade " + quality(champion)
                        + ", com alcances e áreas estimados" + ("D".equals(quality(champion)) ? " e mecânicas faltando" : ""));
            }
            slots.add(s);
            chosen.add(b);
            names.add(champion);
        }
        if (slots.stream().noneMatch(s -> s.team == 0) || slots.stream().noneMatch(s -> s.team == 1)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada lado precisa de ao menos 1 campeão com ficha.");
        }
        List<String> roles = roles(slots, names);
        guides(slots, chosen, roles, names);
        Draft d = new Draft(slots, chosen, roles, names, left);
        d.estimated.addAll(warned);
        return d;
    }

    /**
     * Plays a match of a draft: the blue side's macro and the red side's (the same one for both is the plain match).
     * Deterministic by the seed, whatever else runs on the same draft at the same time.
     */
    public MatchModel.Result run(Draft d, long seed, double limitMinutes, com.ornnplanner.arena.rift.MacroPolicy blue, com.ornnplanner.arena.rift.MacroPolicy red) {
        return run(d, seed, limitMinutes, blue, red, null).result;
    }

    /**
     * Rodada 27, part 2: a decision one copy of a fork takes. Every copy plays the same match (same draft, same seed) up
     * to the decision, taken at the seat's first shop with {@link #atSteps} timeline steps done (and not before
     * {@link #minSeconds}); there the copy changes only what this says and draws from {@link #after} on.
     */
    public static final class Fork {
        public int seat;
        public int atSteps;
        public double minSeconds;
        /** The item order from the decision on (what is bought stays); null = the build's own. */
        public List<Long> order;
        /** The lane style from the decision on; null = the same. */
        public String style;
        /** The seed after the decision. */
        public long after;
        /** Also take the match's state this many seconds after the decision. */
        public List<Double> later = new ArrayList<>();
    }

    /** A copy of a fork as it was played: the match, its state at the decision (null: never reached) and later. */
    public static final class Forked {
        public MatchModel.Result result;
        public com.ornnplanner.arena.rift.MatchState at;
        public List<com.ornnplanner.arena.rift.MatchState> later = new ArrayList<>();
        /** The decision's order applied (false: it would have undone purchases, the build stayed). */
        public boolean applied;
    }

    /** As {@link #run(Draft, long, double, com.ornnplanner.arena.rift.MacroPolicy, com.ornnplanner.arena.rift.MacroPolicy)}, one copy of a fork (null: no fork). */
    public Forked run(Draft d, long seed, double limitMinutes, com.ornnplanner.arena.rift.MacroPolicy blue, com.ornnplanner.arena.rift.MacroPolicy red, Fork fork) {
        return run(d, seed, limitMinutes, blue, red, fork, fork == null);
    }

    /** As above; {@code sample}: offer the match to the data set's sink (false when the caller keeps it itself). */
    public Forked run(Draft d, long seed, double limitMinutes, com.ornnplanner.arena.rift.MacroPolicy blue, com.ornnplanner.arena.rift.MacroPolicy red,
                      Fork fork, boolean sample) {
        long start = System.nanoTime();
        List<MatchModel.Slot> slots = d.slots;
        List<BuildData.Build> chosen = d.chosen;
        List<String> roles = d.roles;
        List<String> names = d.names;
        Live world = new Live(d);
        Forked out = new Forked();
        world.fork = fork;
        world.out = out;
        com.ornnplanner.arena.rift.MacroPolicy policy = blue == red ? blue : new com.ornnplanner.arena.rift.SeatMacro(blue, red);
        Match m = new Match(arena.riftMap(), arena.riftRules(), macro, world, policy, seed, roles, d.teams());
        List<String> styles = new ArrayList<>();
        slots.forEach(s -> styles.add(s.style));
        m.styles(styles);
        for (int i = 0; i < slots.size(); i++) {
            MatchModel.Player p = new MatchModel.Player();
            p.seat = i;
            p.buildId = slots.get(i).buildId;
            p.champion = names.get(i);
            p.build = chosen.get(i).name;
            p.team = slots.get(i).team;
            p.role = roles.get(i);
            p.plannedGoldPerMin = chosen.get(i).goldPerMin;
            p.plannedXpPerMin = chosen.get(i).xpPerMin;
            m.result.players.add(p);
        }
        MatchModel.Result r = m.run(Math.max(1, limitMinutes) * 60);
        for (Match.Seat s : m.seats()) {
            MatchModel.Player p = r.players.get(s.index);
            double minutes = Math.max(0.1, r.seconds / 60);
            p.level = s.level;
            p.kills = s.kills;
            p.deaths = s.deaths;
            p.minions = s.minions;
            p.monsters = s.monsters;
            p.goldEarned = Math.round(s.gold);
            p.goldPerMin = Math.round((s.gold - 500) / minutes);
            p.xp = Math.round(s.xp);
            p.xpPerMin = Math.round(s.xp / minutes);
            p.purchases = s.purchases;
            world.chosen.get(s.index).steps.forEach(st -> p.order.add(st.itemId));
        }
        m.towers.forEach(t -> r.towers.add(new double[] {t.team, t.x, t.y}));
        r.world = arena.riftMap().drawing();
        r.left = d.left;
        r.estimated = d.estimated;
        r.runSeconds = (System.nanoTime() - start) / 1e9;
        r.fightSeconds = world.fightNanos / 1e9;
        if (com.ornnplanner.learn.Samples.active() && sample) {
            com.ornnplanner.learn.Samples.offer(matchSample(r, slots));
        }
        out.result = r;
        out.later = new ArrayList<>(m.extraStates());
        return out;
    }

    /** Rodada 21.b: the whole match as a row of the data set (compositions, builds, styles, result, gold gap at 10/15/20). */
    public static com.ornnplanner.learn.Samples.Match matchSample(MatchModel.Result r, List<MatchModel.Slot> slots) {
        com.ornnplanner.learn.Samples.Match m = new com.ornnplanner.learn.Samples.Match();
        for (MatchModel.Player p : r.players) {
            (p.team == 0 ? m.blue : m.red).add(p.champion);
            m.roles.add(p.role);
            m.builds.add(p.build);
            m.styles.add(p.seat < slots.size() ? slots.get(p.seat).style : null);
        }
        m.winner = r.winner;
        m.minutes = r.seconds / 60;
        double[] at = {600, 900, 1200};
        Double[] gap = new Double[3];
        for (MatchModel.Second s : r.timeline) {
            for (int k = 0; k < 3; k++) {
                if (gap[k] == null && s.t >= at[k] && s.gold != null) {
                    double g = 0;
                    for (int i = 0; i < s.gold.length && i < r.players.size(); i++) {
                        g += r.players.get(i).team == 0 ? s.gold[i] : -s.gold[i];
                    }
                    gap[k] = g;
                }
            }
        }
        m.gold10 = gap[0];
        m.gold15 = gap[1];
        m.gold20 = gap[2];
        m.states = r.states;
        return m;
    }

    /**
     * Rodada 14: a draft of builds that need not be saved (the campaign's kits), each with its champion, team, role and
     * lane style; no guide. The champions must be playable (sheet A or B).
     */
    public Draft draftOf(List<BuildData.Build> chosen, List<String> names, List<Integer> teams, List<String> roles, List<String> styles) {
        return draftOf(chosen, names, teams, roles, styles, null);
    }

    /** As above, with the champions of a batch of matches ({@link Pool}). */
    public Draft draftOf(List<BuildData.Build> chosen, List<String> names, List<Integer> teams, List<String> roles, List<String> styles, Pool pool) {
        List<MatchModel.Slot> slots = new ArrayList<>();
        for (int i = 0; i < chosen.size(); i++) {
            MatchModel.Slot s = new MatchModel.Slot();
            s.buildId = chosen.get(i).id == null ? 0 : chosen.get(i).id;
            s.team = teams.get(i);
            s.role = roles.get(i);
            s.style = styles.get(i);
            slots.add(s);
        }
        return new Draft(slots, new ArrayList<>(chosen), new ArrayList<>(roles), new ArrayList<>(names), new ArrayList<>(), pool);
    }

    /** The match role of a champion's first lane (barao | selva | meio | dupla | suporte), "barao" when it has none. */
    public String roleOf(String champion) {
        List<String> lanes = laneNames(champion);
        for (Map.Entry<String, String> e : new java.util.TreeMap<>(LANE_OF).entrySet()) {
            if (!lanes.isEmpty() && lanes.get(0).equals(e.getValue())) {
                return e.getKey();
            }
        }
        return "barao";
    }

    /** Asked roles first; the others by the champion's lanes, then whatever is free on the side. */
    private List<String> roles(List<MatchModel.Slot> slots, List<String> names) {
        List<String> out = new ArrayList<>();
        Map<Integer, List<String>> free = new HashMap<>();
        free.put(0, new ArrayList<>(ROLES));
        free.put(1, new ArrayList<>(ROLES));
        for (MatchModel.Slot s : slots) {
            out.add(s.role);
            if (s.role != null) {
                free.get(s.team).remove(s.role);
            }
        }
        for (int i = 0; i < slots.size(); i++) {
            if (out.get(i) != null) {
                continue;
            }
            List<String> open = free.get(slots.get(i).team);
            List<String> lanes = laneNames(names.get(i));
            String pick = open.stream().filter(r -> lanes.contains(LANE_OF.get(r))).findFirst().orElse(open.isEmpty() ? "meio" : open.get(0));
            open.remove(pick);
            out.set(i, pick);
        }
        return out;
    }

    private List<String> laneNames(String champion) {
        for (ChampionProfiles.Profile p : profiles.all()) {
            if (champion.equals(p.name)) {
                return p.lanes;
            }
        }
        return List.of();
    }

    /** The match's world: real builds, the planner's shop, and fights on the arena at the fine step. */
    private final class Live implements Match.World {
        final List<MatchModel.Slot> slots;
        /** Rodada 22: this match's own lists (a guide read again changes its seat's build in this match only). */
        final List<BuildData.Build> chosen;
        final List<List<Model.TimelineStep>> steps;
        final Model.ReferenceData ref;
        final Map<String, Arena.Input> inputs;
        final Pool pool;
        final List<String> roles;
        final Map<Long, com.ornnplanner.arena.guide.GuideService.View> guideViews = new java.util.HashMap<>();
        final double[] lastRead;
        long fightNanos;
        /** Rodada 27: this copy's decision (null: none), whether it was taken, and what it saw. */
        Fork fork;
        boolean forked;
        Forked out;

        final List<String> names;

        Live(Draft d) {
            this.names = d.names;
            this.slots = d.slots;
            this.chosen = new ArrayList<>(d.chosen);
            this.steps = new ArrayList<>(d.steps);
            this.ref = d.ref;
            this.inputs = d.inputs;
            this.pool = d.pool;
            this.roles = d.roles;
            this.lastRead = new double[d.slots.size()];
            java.util.Arrays.fill(lastRead, -1);
        }

        /** A guide seat's order in the fighters' cache key (another order is another fighter); empty for the others. */
        private String orderKey(int seat) {
            if (slots.get(seat).guideId == null && !forkedSeat(seat)) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            chosen.get(seat).steps.forEach(st -> sb.append(st.itemId).append(','));
            return sb.toString();
        }

        /**
         * Rodada 22 (the Rodada 9 pendency): the seat's guide read again before it shops, at most once a game minute,
         * with the match as it is: the minute, its gold against the lane opponent's, the items each enemy finished so
         * far, its lane and style. The purchases done stay; what is not bought yet follows the guide's new reading.
         */
        /** Rodada 27: the seat whose order a fork changed (its fighters follow this match's order). */
        private boolean forkedSeat(int seat) {
            return forked && fork.seat == seat && fork.order != null;
        }

        /** Rodada 27: takes the fork's decision at its moment (see {@link Fork}); true when it was taken now. */
        private boolean takeFork(int seat, com.ornnplanner.arena.rift.Match m) {
            if (fork == null || forked || seat != fork.seat || m.seconds() < fork.minSeconds
                    || m.seats().get(seat).steps < fork.atSteps) {
                return false;
            }
            out.at = m.state();
            com.ornnplanner.arena.rift.Match.Seat me = m.seats().get(seat);
            out.applied = fork.order == null || reorder(seat, me, fork.order);
            forked = true;
            if (fork.style != null) {
                me.style = fork.style;
            }
            m.reseed(fork.after);
            for (double k : fork.later) {
                m.stateAlso(m.seconds() + k);
            }
            return true;
        }

        /**
         * The seat's build from now on follows this order: what is bought stays (in its order), the rest comes as asked.
         * False when the new timeline would undo a purchase (the old build stays).
         */
        private boolean reorder(int seat, com.ornnplanner.arena.rift.Match.Seat me, List<Long> wanted) {
            BuildData.Build current = chosen.get(seat);
            List<Long> bought = new ArrayList<>();
            for (int i = 0; i < me.steps && i < steps.get(seat).size(); i++) {
                Model.TimelineStep st = steps.get(seat).get(i);
                if (!st.implied && !bought.contains(st.itemId)) {
                    bought.add(st.itemId);
                }
            }
            List<Long> order = new ArrayList<>(bought);
            for (Long id : wanted) {
                if (!order.contains(id)) {
                    order.add(id);
                }
            }
            List<Long> now = new ArrayList<>();
            current.steps.forEach(st -> now.add(st.itemId));
            if (order.equals(now)) {
                return true;
            }
            BuildData.Build b = guides.withOrderPublic(current, order);
            b.name = current.name;
            List<Model.TimelineStep> again = planner.calculate(b).steps;
            if (again.size() < me.steps) {
                return false;
            }
            chosen.set(seat, b);
            steps.set(seat, again);
            return true;
        }

        @Override
        public void beforeShop(int seat, com.ornnplanner.arena.rift.Match m) {
            if (takeFork(seat, m)) {
                return;
            }
            Long guideId = slots.get(seat).guideId;
            double minute = m.minute();
            if (guideId == null || minute < lastRead[seat] + 1) {
                return;
            }
            lastRead[seat] = minute;
            com.ornnplanner.arena.guide.GuideService.View view = guideViews.computeIfAbsent(guideId, id -> guides.get(id));
            List<com.ornnplanner.arena.rift.Match.Seat> seats = m.seats();
            com.ornnplanner.arena.rift.Match.Seat me = seats.get(seat);
            com.ornnplanner.arena.guide.Guide.Context ctx = new com.ornnplanner.arena.guide.Guide.Context();
            ctx.minute = minute;
            ctx.style = slots.get(seat).style;
            ctx.lane = LANE_OF.getOrDefault(roles.get(seat), roles.get(seat));
            ctx.profiles = guides.profileReader();
            ctx.allies = new ArrayList<>();
            for (int k = 0; k < seats.size(); k++) {
                if (seats.get(k).team == me.team) {
                    if (k != seat) {
                        ctx.allies.add(guides.enemy(chosen.get(k)));
                    }
                    continue;
                }
                com.ornnplanner.arena.guide.Guide.Enemy e = guides.enemy(chosen.get(k));
                e.items = finished(k, seats.get(k).steps);
                ctx.enemies.add(e);
                if (roles.get(k).equals(roles.get(seat))) {
                    ctx.laneOpponent = e;
                    ctx.goldDiff = me.gold - seats.get(k).gold;
                }
            }
            BuildData.Build current = chosen.get(seat);
            List<Long> bought = new ArrayList<>();
            for (int i = 0; i < me.steps && i < steps.get(seat).size(); i++) {
                Model.TimelineStep st = steps.get(seat).get(i);
                if (!st.implied && !bought.contains(st.itemId)) {
                    bought.add(st.itemId);
                }
            }
            com.ornnplanner.arena.guide.GuideService.Reading r;
            try {
                r = guides.resolve(view, current, ctx);
            } catch (RuntimeException e) {
                return;
            }
            List<Long> order = new ArrayList<>(bought);
            for (Long id : r.order) {
                if (!order.contains(id)) {
                    order.add(id);
                }
            }
            List<Long> now = new ArrayList<>();
            current.steps.forEach(st -> now.add(st.itemId));
            if (order.equals(now) || order.size() < bought.size()) {
                return;
            }
            BuildData.Build b = guides.withOrderPublic(current, order);
            b.name = current.name;
            List<Model.TimelineStep> again = planner.calculate(b).steps;
            if (again.size() < me.steps) {
                return;   // the new order would undo what is bought: keep the old one
            }
            chosen.set(seat, b);
            steps.set(seat, again);
        }

        /** The finished items an enemy seat holds after this many steps of its timeline. */
        private List<Long> finished(int seat, int done) {
            List<Long> out = new ArrayList<>();
            for (int i = 0; i < done && i < steps.get(seat).size(); i++) {
                Model.ItemDef d = ref.items.get(steps.get(seat).get(i).itemId);
                if (d != null && "aprimorado".equals(d.section) && !d.boots() && !out.contains(d.id)) {
                    out.add(d.id);
                }
            }
            return out;
        }

        /** How many purchases of the build are done after this many steps of its timeline (assumed parts do not count). */
        private int prefix(int seat, int done) {
            List<Model.TimelineStep> list = steps.get(seat);
            return done == 0 ? 0 : list.get(done - 1).buildIndex + (list.get(done - 1).implied ? 0 : 1);
        }

        private Slot slot(int seat, int done, int level, double minute) {
            Slot s = new Slot();
            s.team = slots.get(seat).team;
            if (slots.get(seat).guideId != null || slots.get(seat).buildId <= 0 || forkedSeat(seat)) {
                s.build = chosen.get(seat);   // the guide's order, not the saved one; or a build not saved (Rodada 14)
            } else {
                s.buildId = slots.get(seat).buildId;
            }
            s.minute = (double) Math.max(1, Math.round(minute));
            s.matchSteps = prefix(seat, done);
            s.matchLevel = level;
            s.brain = slots.get(seat).brain != null ? slots.get(seat).brain : com.ornnplanner.arena.BrainDefaults.of("partida");
            s.skill = slots.get(seat).skill;
            s.skillSeed = seat + 1;
            return s;
        }

        private Arena.Input input(int seat, int done, int level, double minute) {
            // everything that makes the fighter: the slot's minute is rounded the same way below
            String key = seat + "|" + orderKey(seat) + "|" + prefix(seat, done) + "|" + level + "|" + Math.max(1, Math.round(minute));
            Arena.Input known = inputs.get(key);
            if (known != null) {
                return known;
            }
            MatchModel.Slot me = slots.get(seat);
            if (pool == null || me.guideId != null || forkedSeat(seat)) {
                return inputs.computeIfAbsent(key, k -> made(seat, done, level, minute));
            }
            // the same build at the same moment, whatever the match: all that the slot below reads (the seat only
            // seeds the draws of a players' level)
            List<Object> shared = java.util.Arrays.asList(chosen.get(seat), me.buildId, me.team, prefix(seat, done), level,
                    Math.max(1, Math.round(minute)), me.brain, me.skill, me.skill == null ? 0 : seat);
            Arena.Input in = pool.get(shared, () -> made(seat, done, level, minute));
            inputs.put(key, in);
            return in;
        }

        private Arena.Input made(int seat, int done, int level, double minute) {
            Slot other = new Slot();
            other.team = 1 - slots.get(seat).team;
            other.dummy = new ArenaModel.Dummy();
            Scenario sc = new Scenario();
            sc.fighters = List.of(slot(seat, done, level, minute), other);
            return arena.prepare(sc).get(0);
        }

        @Override
        public double[] stats(int seat, int done, int level, double minute) {
            Arena.Input in = input(seat, done, level, minute);
            double as = in.attackSpeed(in.f.stat("% Attack Speed"));
            return new double[] {in.f.stat(Stats.MAX_HEALTH), in.f.stat(Stats.ATTACK_DAMAGE), as, in.f.stat(Stats.ABILITY_POWER), in.f.stat(Stats.MOVE_SPEED)};
        }

        @Override
        public String name(int seat) {
            return names.get(seat);
        }

        @Override
        public boolean teleport(int seat) {
            return chosen.get(seat).spells != null && chosen.get(seat).spells.contains("Teleporte");
        }

        @Override
        public boolean shopsAnywhere(int seat) {
            return Boolean.TRUE.equals(kit(seat).get("compra_fora_da_base"));
        }

        @Override
        public boolean sellsToAllies(int seat) {
            return Boolean.TRUE.equals(kit(seat).get("compra_para_aliados"));
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> kit(int seat) {
            Object all = arena.kits().get("campeoes");
            Object k = all instanceof Map ? ((Map<String, Object>) all).get(names.get(seat)) : null;
            return k instanceof Map ? (Map<String, Object>) k : Map.of();
        }

        @Override
        public int steps(int seat) {
            return steps.get(seat).size();
        }

        @Override
        public double cost(int seat, int done) {
            return done == 0 ? 0 : steps.get(seat).get(done - 1).cumulativeGold;
        }

        @Override
        public boolean sold(int seat, int index, double minute) {
            Model.ItemDef item = ref.items.get(steps.get(seat).get(index).itemId);
            return item == null || planner.shopRuleCheck().allowedAt(item, minute);
        }

        @Override
        public int levelFor(double xp) {
            return levelOf(xp);
        }

        private int levelOf(double xp) {
            int level = 1;
            for (Map.Entry<Integer, Double> e : ref.xpTable.entrySet()) {
                if (xp >= e.getValue()) {
                    level = e.getKey();
                }
            }
            return level;
        }

        @Override
        public Match.FightOutcome fight(List<Match.Seat> who, double x, double y, double minute, List<int[]> fallen, Match match) {
            long t0 = System.nanoTime();
            Scenario sc = new Scenario();
            sc.name = "Luta da partida aos " + (int) minute + ":" + String.format("%02d", (int) (minute * 60) % 60);
            sc.duration = RiftValue.of(macro, "luta_duracao", 20);
            sc.rift = new ArenaModel.RiftOptions();
            sc.rift.minute = minute;
            sc.rift.minions = false;
            sc.rift.jungle = false;
            sc.rift.plants = false;
            sc.rift.objectives = false;
            sc.rift.around = new double[] {x, y, 1800};
            sc.rift.fallen = new ArrayList<>();
            for (int[] f : fallen) {
                sc.rift.fallen.add(f[0]);
            }
            sc.objectives = new ArenaModel.ObjectiveBuffs[] {match.buffs[0], match.buffs[1]};
            sc.fighters = new ArrayList<>();
            List<Arena.Input> run = new ArrayList<>();
            for (Match.Seat s : who) {
                Slot slot = slot(s.index, s.steps, s.level, minute);
                slot.x = (double) Math.round(s.x);
                slot.y = (double) Math.round(s.y);
                slot.startHealth = Math.max(0.05, s.hp);
                sc.fighters.add(slot);
                Arena.Input in = input(s.index, s.steps, s.level, minute).copy();
                if (in.skill != null) {
                    // Rodada 35: each fight draws its own limitations (the seat and the moment: deterministic)
                    in.skill = in.skill.withSeed(SkillLevels.fighterSeed(in.skill.seed, (int) Math.round(minute * 240)));
                }
                in.x = s.x;
                in.y = s.y;
                in.startHealth = slot.startHealth;
                run.add(in);
            }
            ArenaModel.Result r = arena.matchFight(run, sc, RiftValue.of(macro, "luta_calma", 3));
            Match.FightOutcome o = new Match.FightOutcome();
            o.seconds = r.duration;
            o.scenario = JSON.convertValue(sc, Scenario.class);
            for (int i = 0; i < who.size(); i++) {
                ArenaModel.FighterStats f = r.fighters.get(i);
                o.after.put(who.get(i).index, new double[] {f.health / Math.max(1, f.maxHealth), f.endX, f.endY, f.deathTime != null ? 1 : 0,
                    f.goldEarned, f.xpEarned, f.events.getOrDefault("abate", 0.0)});
            }
            fightNanos += System.nanoTime() - t0;
            return o;
        }
    }

    /** Numbers of the macro file. */
    private static final class RiftValue {
        static double of(Map<String, Object> m, String key, double def) {
            return com.ornnplanner.arena.rift.RiftRules.value(m.get(key), def);
        }
    }

    /** The players a match can have, for the screen. */
    public Map<String, Object> meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<String> ok = new ArrayList<>();
        Map<String, String> estimated = new java.util.TreeMap<>();
        ((Map<?, ?>) arena.kits().get("campeoes")).keySet().forEach(k -> {
            String name = String.valueOf(k);
            if (playable(name)) {
                ok.add(name);
            } else if (hasSheet(name)) {
                estimated.put(name, quality(name));
            }
        });
        // A or B: the sheet serves a whole match; C or D play too, with a warning
        m.put("champions", ok);
        m.put("estimated", estimated);
        m.put("roles", ROLES);
        // what a trained macro must match to be current (the screen warns about the others)
        m.put("macroSchema", com.ornnplanner.arena.rift.MacroObservation.SCHEMA);
        m.put("macroActions", com.ornnplanner.arena.rift.MacroActions.SIZE);
        m.put("macroRules", MacroTraining.RULES);
        m.put("patch", macros.gamePatch());
        return m;
    }
}
