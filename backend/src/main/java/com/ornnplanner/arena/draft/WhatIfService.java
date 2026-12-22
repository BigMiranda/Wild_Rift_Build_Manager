package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.MatchService;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.rift.MatchModel;
import com.ornnplanner.engine.Model;
import com.ornnplanner.learn.Samples;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Rodada 29, part 4: "e se" on a real match. Up to all ten players get a variant (other runes, spells, items or order; a
 * saved build; a guide read against the match's real opponents) and the match is fought again in one of three modes:
 * the calibration's team fights with the same seeds ("time"), the lane duel of one player against its real opponent at
 * some minutes with the items its path holds by then ("duelo"), or the simulated match ("partida"). With k players
 * changed it runs "todos juntos" and, when k is 2 or more, "cada um sozinho": k + 1 simulations per seed (one when k is
 * 1: alone and together are the same). Every one is compared with the simulation of the real builds on the same seeds
 * (paired, by seed), with the real numbers alongside; simulated against real is not a variant comparison, and a measure
 * the calibration does not follow is marked.
 *
 * <p>A run is a job (table {@code partida_simulacao}): its runs per scenario and seed are saved as they finish, so a job
 * the app lost (a restart) resumes from where it stopped.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class WhatIfService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();
    static final String REAL = "real";
    static final String TOGETHER = "juntos";
    static final String ALONE = "so:";
    /** The measures of a player in the fights, and of the user's side. */
    static final List<String> PLAYER_MEASURES = List.of("dano", "sofrido", "cura", "vida", "mortes");
    static final List<String> MATCH_MEASURES = List.of("abates", "mortes", "ouro");

    /** One player's variant: any of its parts; a build or a guide replace items, runes and spells. */
    public static class Change {
        public List<String> itens;
        public List<String> ordem;
        public List<String> runas;
        public List<String> feiticos;
        public Long build;
        public Long guia;
        /** Rodada 34: one of the guide's exits by id (null = the one its reading gives first). */
        public String saida;
    }

    public static class Request {
        /** time | duelo | partida */
        public String modo = "time";
        public int sementes = 6;
        /** The duel's minutes. */
        public List<Double> minutos = new ArrayList<>(List.of(6.0, 10.0, 15.0));
        /** The duel's player (null = the user). */
        public String jogador;
        public Map<String, Change> variantes = new LinkedHashMap<>();
        public boolean separados = true;
    }

    private final JdbcTemplate jdbc;
    private final RealCalibrationService calibration;
    private final RealMatchOpenService open;
    private final ArenaService arena;
    private final MatchService matchService;
    private final BuildRepository builds;
    private final GuideService guides;
    private final PlannerService planner;
    private final UserPathService paths;
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "e-se");
        t.setDaemon(true);
        return t;
    });
    private final Map<Long, Future<?>> running = new ConcurrentHashMap<>();
    private final Map<Long, AtomicBoolean> cancels = new ConcurrentHashMap<>();
    /** The real builds' runs, by what makes them (the match's players, the mode) and the seed. */
    private final Map<String, Map<String, Double>> baseCache = new ConcurrentHashMap<>();
    private final Map<String, Double> secondsPerSim = new ConcurrentHashMap<>();

    public WhatIfService(JdbcTemplate jdbc, RealCalibrationService calibration, RealMatchOpenService open, ArenaService arena,
                         MatchService matchService, BuildRepository builds, GuideService guides, PlannerService planner, UserPathService paths) {
        this.jdbc = jdbc;
        this.calibration = calibration;
        this.open = open;
        this.arena = arena;
        this.matchService = matchService;
        this.builds = builds;
        this.guides = guides;
        this.planner = planner;
        this.paths = paths;
    }

    // ------------------------------------------------------------------ the variants

    /** What a variant made of a player: its items, runes and spells, and where they came from. */
    public static class Resolved {
        public List<String> itens = new ArrayList<>();
        public List<String> ordem;
        public List<String> runas;
        public List<String> feiticos;
        public String fonte;
        /** A guide's reading: the conditions of the branch read (empty = its core). */
        public List<String> quando;
        /** Rodada 34: the guide's exit played (its name and id; null = a guide without exits). */
        public String saida;
        @com.fasterxml.jackson.annotation.JsonProperty("saida_id")
        public String saidaId;
    }

    /**
     * Rodada 34, part 7: what each player's champion guide gives in this match: the champion's AI guide, else its newest
     * guide, read against the match's real opponents (the exit of the reading, or the branch of a guide without exits),
     * beside the build played. A player whose champion has no guide is listed without one.
     */
    public List<Map<String, Object>> guideReadings(long matchId) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (RealCalibrationService.Player p : r.players) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("jogador", p.key);
            row.put("campeao", p.champion);
            row.put("build_real", p.itemNames);
            BuildData.Build base = open.of(r, p, null);
            GuideService.View g = null;
            for (GuideService.View v : guides.list(base.unitCode)) {
                if (g == null || "ia".equals(v.origem) && !"ia".equals(g.origem)) {
                    g = v;
                }
            }
            if (g != null) {
                row.put("guia", Map.of("id", g.id, "nome", g.name, "origem", g.origem == null ? "usuario" : g.origem));
                Change c = new Change();
                c.guia = g.id;
                Map<String, Resolved> described = new LinkedHashMap<>();
                try {
                    variant(r, Map.of(p.key, c), described);
                    row.put("leitura", described.get(p.key));
                } catch (IllegalArgumentException e) {
                    row.put("erro", e.getMessage());
                }
            }
            out.add(row);
        }
        return out;
    }

    /** The match with the variants on its players (a copy: the calibration's match is untouched). */
    RealCalibrationService.Ready variant(RealCalibrationService.Ready r, Map<String, Change> changes, Map<String, Resolved> described) {
        RealCalibrationService.Ready out = new RealCalibrationService.Ready();
        out.id = r.id;
        out.date = r.date;
        out.won = r.won;
        out.me = r.me;
        out.minute = r.minute;
        out.skip = r.skip;
        out.unknown = r.unknown;
        for (RealCalibrationService.Player p : r.players) {
            Change c = changes.get(p.key);
            RealCalibrationService.Player q = copy(p);
            if (c != null) {
                Resolved d = apply(r, q, c);
                if (described != null) {
                    described.put(p.key, d);
                }
            }
            out.players.add(q);
        }
        return out;
    }

    static RealCalibrationService.Player copy(RealCalibrationService.Player p) {
        RealCalibrationService.Player q = new RealCalibrationService.Player();
        q.key = p.key;
        q.team = p.team;
        q.champion = p.champion;
        q.cls = p.cls;
        q.items = new ArrayList<>(p.items);
        q.itemNames = new ArrayList<>(p.itemNames);
        q.page = p.page;
        q.spells = new ArrayList<>(p.spells);
        q.xpFactor = p.xpFactor;
        q.gold = p.gold;
        q.xp = p.xp;
        q.real = p.real;
        q.realCare = p.realCare;
        q.realTypes = p.realTypes;
        q.realTargets = p.realTargets;
        q.path = p.path;
        q.pathMinutes = p.pathMinutes;
        q.pathSource = p.pathSource;
        return q;
    }

    /** Puts a variant on a player (a copy); refuses unknown names. */
    @SuppressWarnings("unchecked")
    Resolved apply(RealCalibrationService.Ready r, RealCalibrationService.Player q, Change c) {
        Map<String, Model.ItemDef> byName = new LinkedHashMap<>();
        Map<Long, Model.ItemDef> byId = new LinkedHashMap<>();
        for (Model.ItemDef i : planner.itemViews()) {
            byName.put(i.name, i);
            byId.put(i.id, i);
        }
        Resolved d = new Resolved();
        List<Long> items = null;
        if (c.build != null) {
            BuildData.Build b = builds.findBuild(c.build).orElseThrow(() -> new IllegalArgumentException("Build " + c.build + " não existe."));
            List<Long> steps = new ArrayList<>();
            for (BuildData.Step s : b.steps) {
                if (s.kind == null && s.itemId != null) {
                    steps.add(s.itemId);
                }
            }
            items = finals(steps, byId, byName);
            if (b.runePage != null) {
                q.page = b.runePage;
            }
            if (b.spells != null && !b.spells.isEmpty()) {
                q.spells = new ArrayList<>(b.spells);
            }
            d.fonte = "build " + b.name;
        }
        if (c.guia != null) {
            GuideService.View g = guides.get(c.guia);
            GuideService.DraftContext ctx = new GuideService.DraftContext();
            for (RealCalibrationService.Player e : r.players) {
                if (e.team != q.team) {
                    ctx.inimigos.add(e.champion);
                }
            }
            String opp = open.laneOpponentOf(r, q.key);
            ctx.adversario = opp == null ? null : r.players.stream().filter(x -> x.key.equals(opp)).map(x -> x.champion).findFirst().orElse(null);
            ctx.rota = open.laneOf(r.id, q.key);
            ctx.minuto = r.minute;
            ctx.ouro = q.gold == null ? 0 : q.gold;
            if (g.saidas != null && !g.saidas.isEmpty()) {
                // Rodada 34: a guide with exits plays the exit asked, else the first of its reading in this match
                com.ornnplanner.arena.guide.Guide.Context gctx = guides.context(g, ctx);
                List<Map<String, Object>> ex = guides.exitsIn(g, gctx);
                String id = c.saida != null ? c.saida : ex.isEmpty() ? g.saidas.get(0).id : String.valueOf(ex.get(0).get("id"));
                com.ornnplanner.arena.guide.Guide.Exit exit = g.saidas.stream().filter(x -> x.id.equals(id)).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("A guia " + g.name + " não tem a saída " + id + "."));
                items = finals(exit.itens, byId, byName);
                if (exit.runePage != null) {
                    q.page = exit.runePage;
                }
                if (exit.feiticos != null && !exit.feiticos.isEmpty()) {
                    q.spells = new ArrayList<>(exit.feiticos);
                }
                d.fonte = "guia " + g.name + " · " + exit.nome;
                d.saida = exit.nome;
                d.saidaId = exit.id;
                d.quando = new ArrayList<>();
                for (Map<String, Object> row : ex) {
                    if (id.equals(String.valueOf(row.get("id"))) && row.get("contexto") != null) {
                        d.quando.add(String.valueOf(row.get("contexto")));
                    }
                }
            } else {
            GuideService.View reduced = guides.reduce(g, ctx);
            BuildData.Build base = open.of(r, q, null);
            List<Map<String, Object>> walks = guides.linear(reduced, base);
            if (walks.isEmpty()) {
                throw new IllegalArgumentException("A guia " + g.name + " não tem itens nesta partida.");
            }
            Map<String, Object> walk = walks.get(0);
            List<Long> order = new ArrayList<>();
            for (Object o : (List<Object>) walk.get("ordem")) {
                order.add(((Number) o).longValue());
            }
            items = finals(order, byId, byName);
            BuildData.Build built = (BuildData.Build) walk.get("build");
            if (built != null && built.runePage != null) {
                q.page = built.runePage;
            }
            // Rodada 28, part 6: the pre-match block read against the real opponents (their threat profiles too)
            com.ornnplanner.arena.guide.Guide.PreMatch pm = reduced.prePartida.isEmpty() ? null : reduced.prePartida.get(0);
            if (pm != null && pm.cond == null) {
                if (pm.runePage != null) {
                    q.page = pm.runePage;
                }
                if (pm.spells != null && !pm.spells.isEmpty()) {
                    q.spells = new ArrayList<>(pm.spells);
                }
            }
            d.fonte = "guia " + g.name;
            // the branch read: the reduced guide has no conditions left, so its order is found among the whole guide's
            // paths, whose "quando" says which conditions held (empty = the core)
            d.quando = new ArrayList<>((List<String>) walk.getOrDefault("quando", List.of()));
            for (Map<String, Object> path : guides.linear(g, base)) {
                if (String.valueOf(path.get("ordem")).equals(String.valueOf(walk.get("ordem")))) {
                    d.quando = new ArrayList<>((List<String>) path.getOrDefault("quando", List.of()));
                    break;
                }
            }
            }
        }
        if (c.itens != null) {
            items = new ArrayList<>();
            for (String n : c.itens) {
                Model.ItemDef it = byName.get(n);
                if (it == null) {
                    throw new IllegalArgumentException("Item desconhecido: " + n);
                }
                items.add(it.id);
            }
        }
        if (c.runas != null) {
            q.page = calibration.pageOf(c.runas);
            d.runas = new ArrayList<>(c.runas);
        }
        if (c.feiticos != null) {
            q.spells = new ArrayList<>(c.feiticos);
        }
        if (items != null) {
            if (items.size() > 6) {
                throw new IllegalArgumentException(q.key + ": no máximo 6 itens (a bota conta como um).");
            }
            q.items = items;
            q.itemNames = new ArrayList<>();
            for (Long id : items) {
                q.itemNames.add(byId.get(id).name);
            }
            q.path = null;   // the progression's order for the new items (the calibration caches it by the items)
            q.pathMinutes = null;
            q.pathSource = "estimativa";
        }
        if (c.ordem != null) {
            List<Long> order = new ArrayList<>();
            for (String n : c.ordem) {
                Model.ItemDef it = byName.get(n);
                if (it == null) {
                    throw new IllegalArgumentException("Item desconhecido: " + n);
                }
                order.add(it.id);
            }
            List<Long> a = new ArrayList<>(order);
            List<Long> b = new ArrayList<>(q.items);
            Collections.sort(a);
            Collections.sort(b);
            if (!a.equals(b)) {
                throw new IllegalArgumentException("A ordem de " + q.key + " tem de ter os mesmos itens da build.");
            }
            q.path = order;
            q.pathMinutes = null;
            q.pathSource = "variante";
            d.ordem = new ArrayList<>(c.ordem);
        }
        d.itens = new ArrayList<>(q.itemNames);
        if (d.runas == null && (c.build != null || c.guia != null)) {
            d.runas = runeNames(q.page);
        }
        d.feiticos = new ArrayList<>(q.spells);
        return d;
    }

    /** A page's runes as the reading lists them: the keystone, the primary rows, the secondary rune. */
    static List<String> runeNames(BuildData.RunePage page) {
        if (page == null) {
            return null;
        }
        List<String> out = new ArrayList<>();
        out.add(page.keystone);
        out.addAll(page.primaryRunes);
        out.add(page.secondaryRune);
        out.removeIf(java.util.Objects::isNull);
        return out;
    }

    /**
     * A build's final items from its purchases: the ones that are no other's component, at most six (the last ones),
     * boots included.
     */
    static List<Long> finals(List<Long> purchases, Map<Long, Model.ItemDef> byId, Map<String, Model.ItemDef> byName) {
        Set<String> parts = new LinkedHashSet<>();
        for (Long id : purchases) {
            Model.ItemDef it = byId.get(id);
            if (it != null) {
                parts.addAll(UserPathService.recipe(it, byName));
            }
        }
        List<Long> out = new ArrayList<>();
        for (Long id : purchases) {
            Model.ItemDef it = byId.get(id);
            if (it != null && !parts.contains(it.name) && !out.contains(id)) {
                out.add(id);
            }
        }
        return out.size() <= 6 ? out : new ArrayList<>(out.subList(out.size() - 6, out.size()));
    }

    // ------------------------------------------------------------------ the scenarios

    /** The scenarios of a request: the real builds, all the variants together and, for 2 or more, each one alone. */
    static List<String> scenarios(Request q) {
        List<String> out = new ArrayList<>(List.of(REAL, TOGETHER));
        if (q.separados && q.variantes.size() >= 2) {
            for (String k : q.variantes.keySet()) {
                out.add(ALONE + k);
            }
        }
        return out;
    }

    /** The variant simulations per seed (the real builds' one apart): k + 1, or 1 when k is 1. */
    static int simsPerSeed(Request q) {
        return scenarios(q).size() - 1;
    }

    private static Map<String, Change> changesOf(Request q, String scenario) {
        if (REAL.equals(scenario)) {
            return Map.of();
        }
        if (TOGETHER.equals(scenario)) {
            return q.variantes;
        }
        String key = scenario.substring(ALONE.length());
        return Map.of(key, q.variantes.get(key));
    }

    // ------------------------------------------------------------------ one simulation

    /** One simulation of a match (with its variants on) at one seed: the measures by "a1.dano" ... and "lado.vitoria". */
    Map<String, Double> simulate(RealCalibrationService.Ready r, Request q, int seed) {
        switch (q.modo == null ? "time" : q.modo) {
            case "duelo":
                return duel(r, q, seed);
            case "partida":
                return match(r, seed);
            default:
                return team(r, seed);
        }
    }

    private static int myTeam(RealCalibrationService.Ready r) {
        return r.me != null && r.me.startsWith("i") ? 1 : 0;
    }

    /** The calibration's fights (its variant's stages), with the same scenarios and seeds. */
    Map<String, Double> team(RealCalibrationService.Ready r, int seed) {
        List<RealCalibrationService.Stage> stages = calibration.stages();
        List<List<RealCalibrationService.Player>> laneGroups = stages.stream().anyMatch(st -> st.lanes) ? calibration.laneGroups(r) : List.of();
        Acc acc = new Acc();
        Map<String, Double> out = new TreeMap<>();
        for (int i = 0; i < stages.size(); i++) {
            RealCalibrationService.Stage st = stages.get(i);
            List<List<RealCalibrationService.Player>> groups = st.lanes ? laneGroups : List.of(r.players);
            for (int g = 0; g < groups.size(); g++) {
                List<Samples.Fight> rows = Collections.synchronizedList(new ArrayList<>());
                arena.runMeasured(calibration.scenario(r, seed, st, groups.get(g), null, null, i * 10 + g), rows::add);
                acc.add(r, rows, st.weight);
                if (st.isEnd() && !st.lanes) {
                    sideOf(r, rows, out);
                }
            }
        }
        acc.finish(r, out);
        return out;
    }

    /** The lane duel of one player against its real opponent, at each minute with the items its path holds by then. */
    Map<String, Double> duel(RealCalibrationService.Ready r, Request q, int seed) {
        String focus = q.jogador != null ? q.jogador : r.me;
        String opp = open.laneOpponentOf(r, focus);
        if (opp == null) {
            throw new IllegalArgumentException("Sem adversário de rota para " + focus + ": informe-o nas anotações.");
        }
        RealCalibrationService.Player a = r.players.stream().filter(p -> p.key.equals(focus)).findFirst().orElseThrow();
        RealCalibrationService.Player b = r.players.stream().filter(p -> p.key.equals(opp)).findFirst().orElseThrow();
        Acc acc = new Acc();
        Map<String, Double> out = new TreeMap<>();
        double wins = 0;
        double firstSum = 0;
        int firsts = 0;
        int part = 0;
        for (Double m : q.minutos) {
            RealCalibrationService.Stage st = new RealCalibrationService.Stage(Math.min(1, m / r.minute), false, 1);
            List<Samples.Fight> rows = Collections.synchronizedList(new ArrayList<>());
            arena.runMeasured(calibration.scenario(r, seed, st, List.of(a, b), null, null, 100 + part++), rows::add);
            acc.add(r, rows, 1);
            Map<String, Double> side = new TreeMap<>();
            sideOf(r, rows, a.team, side);
            wins += side.getOrDefault("lado.vitoria", 0.0);
            if (side.containsKey("lado.primeiro_abate")) {
                firstSum += side.get("lado.primeiro_abate");
                firsts++;
            }
        }
        out.put("lado.vitoria", wins / q.minutos.size());
        if (firsts > 0) {
            out.put("lado.primeiro_abate", firstSum / firsts);
        }
        acc.finish(r, out);
        return out;
    }

    /** The simulated match with the ten builds (every champion with a sheet plays; C or D with a warning). */
    Map<String, Double> match(RealCalibrationService.Ready r, int seed) {
        Map<String, String> roles = open.roles(r.id);
        MatchModel.Request req = new MatchModel.Request();
        for (RealCalibrationService.Player p : r.players) {
            MatchModel.Slot s = new MatchModel.Slot();
            s.team = p.team;
            s.role = roles.get(p.key);
            s.build = open.of(r, p, null);
            req.slots.add(s);
        }
        req.limit = Math.max(5, Math.round(r.minute));
        req.seed = seed + 1;
        MatchModel.Result res = matchService.run(req);
        Map<String, Double> out = new TreeMap<>();
        Map<String, Integer> seen = new LinkedHashMap<>();
        int[] kills = new int[2];
        for (MatchModel.Player mp : res.players) {
            RealCalibrationService.Player p = RealCalibrationService.find(r, mp.team, mp.champion, seen);
            kills[mp.team] += mp.kills;
            if (p != null) {
                out.put(p.key + ".abates", (double) mp.kills);
                out.put(p.key + ".mortes", (double) mp.deaths);
                out.put(p.key + ".ouro", mp.goldEarned);
            }
        }
        int me = myTeam(r);
        out.put("lado.vitoria", res.winner == me ? 1.0 : res.winner >= 0 ? 0.0 : kills[me] > kills[1 - me] ? 1.0 : 0.0);
        out.put("lado.duracao", res.seconds / 60);
        return out;
    }

    private static void sideOf(RealCalibrationService.Ready r, List<Samples.Fight> rows, Map<String, Double> out) {
        sideOf(r, rows, myTeam(r), out);
    }

    /** The side's result of one fight: won (more of its health left), its health left, its first kill (s). */
    private static void sideOf(RealCalibrationService.Ready r, List<Samples.Fight> rows, int team, Map<String, Double> out) {
        double[] hp = new double[2];
        double[] max = new double[2];
        Double first = null;
        for (Samples.Fight row : rows) {
            hp[row.team] += row.survived ? row.measures.getOrDefault("vida_final", 0.0) : 0;
            max[row.team] += row.measures.getOrDefault("vida_max", 0.0);
            if (row.team != team && !row.survived) {
                double t = row.measures.getOrDefault("tempo_vivo", 0.0);
                first = first == null ? t : Math.min(first, t);
            }
        }
        double mine = max[team] <= 0 ? 0 : hp[team] / max[team];
        double theirs = max[1 - team] <= 0 ? 0 : hp[1 - team] / max[1 - team];
        out.put("lado.vitoria", mine > theirs ? 1.0 : 0.0);
        out.put("lado.vida", mine);
        if (first != null) {
            out.put("lado.primeiro_abate", first);
        }
    }

    /** The players' measures over the fights, weighted, and their shares of their side's. */
    private final class Acc {
        final Map<String, Map<String, Double>> sum = new LinkedHashMap<>();
        final Map<String, Double> weight = new LinkedHashMap<>();

        void add(RealCalibrationService.Ready r, List<Samples.Fight> rows, double w) {
            Map<String, Integer> seen = new LinkedHashMap<>();
            for (Samples.Fight row : rows) {
                RealCalibrationService.Player p = RealCalibrationService.find(r, row.team, row.champion, seen);
                if (p == null) {
                    continue;
                }
                Map<String, Double> m = sum.computeIfAbsent(p.key, k -> new LinkedHashMap<>());
                m.merge("dano", w * row.measures.getOrDefault("dano_causado", 0.0), Double::sum);
                m.merge("sofrido", w * row.measures.getOrDefault("dano_recebido", 0.0), Double::sum);
                m.merge("cura", w * calibration.care(row), Double::sum);
                double max = row.measures.getOrDefault("vida_max", 0.0);
                m.merge("vida", w * (row.survived && max > 0 ? row.measures.getOrDefault("vida_final", 0.0) / max : 0), Double::sum);
                m.merge("mortes", w * (row.survived ? 0 : 1), Double::sum);
                weight.merge(p.key, w, Double::sum);
            }
        }

        void finish(RealCalibrationService.Ready r, Map<String, Double> out) {
            Map<String, Double> sides = new LinkedHashMap<>();
            for (RealCalibrationService.Player p : r.players) {
                Map<String, Double> m = sum.get(p.key);
                if (m == null) {
                    continue;
                }
                double w = weight.get(p.key);
                for (Map.Entry<String, Double> e : m.entrySet()) {
                    out.put(p.key + "." + e.getKey(), e.getValue() / w);
                }
                for (String k : List.of("dano", "sofrido", "cura")) {
                    sides.merge(p.team + "." + k, m.get(k) / w, Double::sum);
                }
            }
            for (RealCalibrationService.Player p : r.players) {
                if (!sum.containsKey(p.key)) {
                    continue;
                }
                for (String k : List.of("dano", "sofrido", "cura")) {
                    double total = sides.getOrDefault(p.team + "." + k, 0.0);
                    out.put(p.key + ".parcela_" + k, total <= 0 ? 0 : out.get(p.key + "." + k) / total);
                }
            }
        }
    }

    // ------------------------------------------------------------------ the job

    /** What a request costs: the simulations (the real builds' included unless cached) and an estimate of the time. */
    public Map<String, Object> estimate(long matchId, Request q) {
        check(q);
        RealCalibrationService.Ready r = ready(matchId, q);
        variant(r, q.variantes, null);   // refuses an unknown name now
        int perSeed = scenarios(q).size();
        String key = matchId + "|" + q.modo + "|" + q.minutos;
        // the time of one simulation: the real builds' at seed 0, kept for the run
        double each = secondsPerSim.computeIfAbsent(key, k -> {
            long t0 = System.nanoTime();
            Map<String, Double> base = simulate(r, q, 0);
            baseCache.putIfAbsent(baseKey(r, q, 0), base);
            return (System.nanoTime() - t0) / 1e9;
        });
        int cached = 0;
        for (int s = 0; s < q.sementes; s++) {
            if (baseCache.containsKey(baseKey(r, q, s))) {
                cached++;
            }
        }
        int sims = perSeed * q.sementes - cached;
        int threads = threads();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("simulacoes", sims);
        out.put("por_semente", simsPerSeed(q));
        out.put("segundos_por_simulacao", Math.round(each * 10) / 10.0);
        out.put("segundos", Math.round(each * sims / Math.min(threads, Math.max(1, sims))));
        out.put("linhas_de_execucao", threads);
        return out;
    }

    /** The real builds' run of a seed, cached like the jobs' (the proposals of part 5 share it). */
    Map<String, Double> base(RealCalibrationService.Ready r, Request q, int seed) {
        String key = baseKey(r, q, seed);
        Map<String, Double> m = baseCache.get(key);
        if (m == null) {
            m = simulate(r, q, seed);
            baseCache.putIfAbsent(key, m);
        }
        return m;
    }

    private static void check(Request q) {
        if (q.sementes < 1 || q.sementes > 40) {
            throw new IllegalArgumentException("Sementes: de 1 a 40.");
        }
        if (q.variantes == null || q.variantes.isEmpty()) {
            throw new IllegalArgumentException("Nenhum jogador mudou: escolha ao menos uma variante.");
        }
        if (!List.of("time", "duelo", "partida").contains(q.modo)) {
            throw new IllegalArgumentException("Modo desconhecido: " + q.modo);
        }
        if ("duelo".equals(q.modo) && (q.minutos == null || q.minutos.isEmpty())) {
            throw new IllegalArgumentException("O duelo precisa de ao menos um minuto.");
        }
    }

    private RealCalibrationService.Ready ready(long matchId, Request q) {
        RealCalibrationService.Ready r = calibration.match(matchId);
        if (r.skip != null && !"partida".equals(q.modo)) {
            throw new IllegalArgumentException("Esta partida não pode ser lutada: " + r.skip);
        }
        return r;
    }

    private static int threads() {
        return Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
    }

    /** The real builds' run of a seed: by the match's players as they fight (a path saved changes it) and the mode. */
    private static String baseKey(RealCalibrationService.Ready r, Request q, int seed) {
        StringBuilder sb = new StringBuilder().append(r.id).append('|').append(q.modo).append('|').append(seed);
        if ("duelo".equals(q.modo)) {
            sb.append('|').append(q.jogador).append('|').append(q.minutos);
        }
        for (RealCalibrationService.Player p : r.players) {
            sb.append('|').append(p.key).append(p.items).append(p.path).append(p.pathMinutes).append(p.spells)
                    .append(String.valueOf((Object) JSON.valueToTree(p.page)));
        }
        return sb.toString();
    }

    /** Starts a simulation as a job; returns its row. */
    public Map<String, Object> start(long matchId, Request q) throws IOException {
        check(q);
        RealCalibrationService.Ready r = ready(matchId, q);
        variant(r, q.variantes, null);
        String now = now();
        int total = scenarios(q).size() * q.sementes;
        jdbc.update("INSERT INTO partida_simulacao (partida_id, pedido, estado, feitas, total, parcial, criado_em, atualizado_em) VALUES (?, ?, 'rodando', 0, ?, '{}', ?, ?)",
                matchId, JSON.writeValueAsString(q), total, now, now);
        long id = jdbc.queryForObject("SELECT MAX(id) FROM partida_simulacao WHERE partida_id = ?", Long.class, matchId);
        submit(id);
        return row(id);
    }

    /** Resumes a job the app lost (or a cancelled one): the runs already saved are kept. */
    public Map<String, Object> resume(long id) {
        if (running.containsKey(id)) {
            return row(id);
        }
        jdbc.update("UPDATE partida_simulacao SET estado = 'rodando', erro = NULL, atualizado_em = ? WHERE id = ?", now(), id);
        submit(id);
        return row(id);
    }

    public Map<String, Object> cancel(long id) {
        AtomicBoolean c = cancels.get(id);
        if (c != null) {
            c.set(true);
        }
        return row(id);
    }

    private void submit(long id) {
        AtomicBoolean cancel = new AtomicBoolean();
        cancels.put(id, cancel);
        running.put(id, runner.submit(() -> {
            try {
                work(id, cancel);
            } catch (Exception e) {
                jdbc.update("UPDATE partida_simulacao SET estado = 'erro', erro = ?, atualizado_em = ? WHERE id = ?",
                        e.getMessage() == null ? e.toString() : e.getMessage(), now(), id);
            } finally {
                running.remove(id);
                cancels.remove(id);
            }
        }));
    }

    /** Runs what is missing of a job, saving each scenario's seed as it ends; then the result. */
    void work(long id, AtomicBoolean cancel) throws Exception {
        Map<String, Object> row = jdbc.queryForMap("SELECT partida_id, pedido, parcial FROM partida_simulacao WHERE id = ?", id);
        long matchId = ((Number) row.get("partida_id")).longValue();
        Request q = JSON.readValue(String.valueOf(row.get("pedido")), Request.class);
        Map<String, Map<String, Map<String, Double>>> done = row.get("parcial") == null ? new LinkedHashMap<>()
                : JSON.readValue(String.valueOf(row.get("parcial")), new TypeReference<Map<String, Map<String, Map<String, Double>>>>() { });
        RealCalibrationService.Ready r = ready(matchId, q);
        Map<String, RealCalibrationService.Ready> readies = new LinkedHashMap<>();
        for (String sc : scenarios(q)) {
            RealCalibrationService.Ready v = variant(r, changesOf(q, sc), null);
            readies.put(sc, v);
            for (RealCalibrationService.Player p : v.players) {
                calibration.progressionOrder(v, p);   // filled here, not in the pool's threads
            }
        }
        ExecutorService pool = Executors.newFixedThreadPool(threads(), t -> {
            Thread th = new Thread(t, "e-se-luta");
            th.setDaemon(true);
            return th;
        });
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Map.Entry<String, RealCalibrationService.Ready> e : readies.entrySet()) {
                for (int s = 0; s < q.sementes; s++) {
                    final int seed = s;
                    final String sc = e.getKey();
                    if (done.containsKey(sc) && done.get(sc).containsKey(String.valueOf(seed))) {
                        continue;
                    }
                    if (REAL.equals(sc) && baseCache.containsKey(baseKey(r, q, seed))) {
                        record(id, done, sc, seed, baseCache.get(baseKey(r, q, seed)));
                        continue;
                    }
                    fs.add(pool.submit(() -> {
                        if (cancel.get()) {
                            return null;
                        }
                        Map<String, Double> m = simulate(e.getValue(), q, seed);
                        if (REAL.equals(sc)) {
                            baseCache.put(baseKey(r, q, seed), m);
                        }
                        record(id, done, sc, seed, m);
                        return null;
                    }));
                }
            }
            for (Future<?> f : fs) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        if (cancel.get()) {
            jdbc.update("UPDATE partida_simulacao SET estado = 'cancelada', atualizado_em = ? WHERE id = ?", now(), id);
            return;
        }
        Map<String, Resolved> described = new LinkedHashMap<>();
        variant(r, q.variantes, described);
        Map<String, Object> result = result(r, q, done, described);
        jdbc.update("UPDATE partida_simulacao SET estado = 'pronta', resultado = ?, atualizado_em = ? WHERE id = ?", JSON.writeValueAsString(result), now(), id);
    }

    private synchronized void record(long id, Map<String, Map<String, Map<String, Double>>> done, String sc, int seed, Map<String, Double> m) {
        done.computeIfAbsent(sc, k -> new TreeMap<>()).put(String.valueOf(seed), m);
        int n = done.values().stream().mapToInt(Map::size).sum();
        try {
            jdbc.update("UPDATE partida_simulacao SET parcial = ?, feitas = ?, atualizado_em = ? WHERE id = ?", JSON.writeValueAsString(done), n, now(), id);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ the result

    /**
     * Each scenario's measures (mean and interval over the seeds) and, for the variants, the difference with the real
     * builds seed by seed; the real numbers of the match; which measures the calibration follows.
     */
    Map<String, Object> result(RealCalibrationService.Ready r, Request q, Map<String, Map<String, Map<String, Double>>> done,
                               Map<String, Resolved> described) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("modo", q.modo);
        out.put("sementes", q.sementes);
        out.put("jogador", "duelo".equals(q.modo) ? (q.jogador != null ? q.jogador : r.me) : null);
        out.put("minutos", "duelo".equals(q.modo) ? q.minutos : null);
        out.put("meu", r.me);
        out.put("por_semente", simsPerSeed(q));
        out.put("mudancas", described);
        Map<String, Map<String, Double>> base = done.getOrDefault(REAL, Map.of());
        List<Map<String, Object>> scenarios = new ArrayList<>();
        for (String sc : scenarios(q)) {
            Map<String, Map<String, Double>> runs = done.getOrDefault(sc, Map.of());
            Set<String> keys = new java.util.TreeSet<>();
            runs.values().forEach(m -> keys.addAll(m.keySet()));
            Map<String, Object> measures = new LinkedHashMap<>();
            Map<String, Object> delta = new LinkedHashMap<>();
            for (String k : keys) {
                List<Double> v = new ArrayList<>();
                List<Double> d = new ArrayList<>();
                for (Map.Entry<String, Map<String, Double>> e : runs.entrySet()) {
                    Double x = e.getValue().get(k);
                    if (x == null) {
                        continue;
                    }
                    v.add(x);
                    Map<String, Double> b = base.get(e.getKey());
                    if (b != null && b.get(k) != null) {
                        d.add(x - b.get(k));
                    }
                }
                measures.put(k, summary(v));
                if (!REAL.equals(sc)) {
                    delta.put(k, summary(d));
                }
            }
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("chave", sc);
            s.put("jogadores", REAL.equals(sc) ? List.of() : new ArrayList<>(changesOf(q, sc).keySet()));
            s.put("medidas", measures);
            if (!REAL.equals(sc)) {
                s.put("delta", delta);
            }
            scenarios.add(s);
        }
        out.put("cenarios", scenarios);
        out.put("real", realOf(r));
        out.put("acompanha", follows());
        out.put("aviso", "Simulado × real não é comparação de variantes: compare cada variante com a simulação da build real (Δ), "
                + "nas mesmas sementes.");
        return out;
    }

    /** Mean and 95% interval (Student's t over the seeds). */
    static Map<String, Object> summary(List<Double> v) {
        Map<String, Object> out = new LinkedHashMap<>();
        int n = v.size();
        out.put("n", n);
        if (n == 0) {
            return out;
        }
        double mean = v.stream().mapToDouble(Double::doubleValue).sum() / n;
        double var = 0;
        for (double x : v) {
            var += (x - mean) * (x - mean);
        }
        double half = n < 2 ? 0 : t(n - 1) * Math.sqrt(var / (n - 1) / n);
        out.put("media", round(mean));
        out.put("ic", List.of(round(mean - half), round(mean + half)));
        return out;
    }

    private static double t(int df) {
        double[] table = {12.71, 4.30, 3.18, 2.78, 2.57, 2.45, 2.36, 2.31, 2.26, 2.23};
        if (df <= table.length) {
            return table[df - 1];
        }
        return df < 20 ? 2.13 : df < 30 ? 2.09 : 2.04;
    }

    private static double round(double x) {
        return Math.abs(x) >= 100 ? Math.round(x * 10) / 10.0 : Math.round(x * 10000) / 10000.0;
    }

    /** The match's real numbers in the same keys (damage, taken, healing and their side shares; the result). */
    static Map<String, Object> realOf(RealCalibrationService.Ready r) {
        Map<String, Object> out = new TreeMap<>();
        Map<String, Double> sides = new LinkedHashMap<>();
        for (RealCalibrationService.Player p : r.players) {
            for (String k : List.of("dano", "sofrido", "cura")) {
                Double v = p.real.get(k);
                if (v != null) {
                    out.put(p.key + "." + k, v);
                    sides.merge(p.team + "." + k, v, Double::sum);
                }
            }
        }
        for (RealCalibrationService.Player p : r.players) {
            for (String k : List.of("dano", "sofrido", "cura")) {
                Double v = p.real.get(k);
                double total = sides.getOrDefault(p.team + "." + k, 0.0);
                if (v != null && total > 0) {
                    out.put(p.key + ".parcela_" + k, round(v / total));
                }
            }
        }
        out.put("lado.vitoria", r.won ? 1.0 : 0.0);
        return out;
    }

    /**
     * Which measures the calibration follows, by its last run on the test set (else the last run): damage, taken and
     * healing by the new criterion's rule on each (Spearman at the minimum and above the best baseline by the whole
     * interval), the winner by its hits against the majority's. The others have no calibration.
     */
    @SuppressWarnings("unchecked")
    Map<String, Object> follows() {
        List<String> rows = jdbc.queryForList("SELECT resultado FROM calibracao_real WHERE json_extract(resultado, '$.conjunto') = 'teste' ORDER BY id DESC LIMIT 1", String.class);
        String source = "teste";
        if (rows.isEmpty()) {
            rows = jdbc.queryForList("SELECT resultado FROM calibracao_real ORDER BY id DESC LIMIT 1", String.class);
            source = "ajuste";
        }
        Map<String, Object> out = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            out.put("fonte", null);
            return out;
        }
        Map<String, Object> res = UserPathService.read(rows.get(0));
        out.put("fonte", source);
        out.put("criado_em", res.get("criado_em"));
        Map<String, Object> ruler = (Map<String, Object>) res.getOrDefault("regua", Map.of());
        for (String m : RealCalibrationModel.MEASURES.keySet()) {
            Map<String, Object> e = (Map<String, Object>) ruler.get(m);
            boolean ok = false;
            if (e != null) {
                Object rho = ((Map<String, Object>) e.getOrDefault("simulado", Map.of())).get("spearman");
                Object diff = e.get("diferenca_ic");
                ok = rho instanceof Number && ((Number) rho).doubleValue() >= 0.5
                        && diff instanceof List && ((List<Object>) diff).get(0) instanceof Number && ((Number) ((List<Object>) diff).get(0)).doubleValue() > 0;
            }
            out.put(m, ok);
        }
        Object hits = res.get("vencedor_acerto");
        Object base = res.get("vencedor_base");
        out.put("vitoria", hits instanceof Number && base instanceof Number && ((Number) hits).doubleValue() > ((Number) base).doubleValue());
        return out;
    }

    // ------------------------------------------------------------------ the rows

    /** A job's row, with "interrompida" for one the app lost while it ran. */
    public Map<String, Object> row(long id) {
        Map<String, Object> r = new LinkedHashMap<>(jdbc.queryForMap("SELECT * FROM partida_simulacao WHERE id = ?", id));
        r.put("pedido", UserPathService.read(r.get("pedido")));
        r.put("resultado", UserPathService.read(r.get("resultado")));
        r.remove("parcial");
        if ("rodando".equals(r.get("estado")) && !running.containsKey(id)) {
            r.put("estado", "interrompida");
        }
        return r;
    }

    /** A match's simulations, newest first (no results). */
    public List<Map<String, Object>> list(long matchId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Long id : jdbc.queryForList("SELECT id FROM partida_simulacao WHERE partida_id = ? ORDER BY id DESC", Long.class, matchId)) {
            Map<String, Object> r = row(id);
            r.remove("resultado");
            out.add(r);
        }
        return out;
    }

    /** Keeps a simulation by a name (a named private simulation of the match); null or blank forgets the name. */
    public Map<String, Object> rename(long id, String name) {
        jdbc.update("UPDATE partida_simulacao SET nome = ?, atualizado_em = ? WHERE id = ?", name == null || name.isBlank() ? null : name.trim(), now(), id);
        return row(id);
    }

    public void delete(long id) {
        cancel(id);
        jdbc.update("DELETE FROM partida_simulacao WHERE id = ?", id);
    }

    /**
     * A player's variant as the user's details of the match: only when it changes nothing but the order (it ends in
     * the build read); the path rule refuses anything else.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> asPath(long id, String key) throws IOException {
        Map<String, Object> r = row(id);
        Map<String, Object> q = (Map<String, Object>) r.get("pedido");
        Map<String, Object> c = (Map<String, Object>) ((Map<String, Object>) q.getOrDefault("variantes", Map.of())).get(key);
        if (c == null || c.get("ordem") == null) {
            throw new IllegalArgumentException("A variante de " + key + " não tem uma ordem para virar caminho.");
        }
        if (c.get("itens") != null || c.get("runas") != null || c.get("feiticos") != null || c.get("build") != null || c.get("guia") != null) {
            throw new IllegalArgumentException("Só uma variante que muda apenas a ordem termina na build lida e vira detalhe do usuário.");
        }
        List<Map<String, Object>> steps = new ArrayList<>();
        for (Object n : (List<Object>) c.get("ordem")) {
            steps.add(new LinkedHashMap<>(Map.of("nome", String.valueOf(n))));
        }
        Map<String, Object> path = new LinkedHashMap<>();
        path.put("itens", steps);
        return paths.save(((Number) r.get("partida_id")).longValue(), key, path);
    }

    private static String now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
