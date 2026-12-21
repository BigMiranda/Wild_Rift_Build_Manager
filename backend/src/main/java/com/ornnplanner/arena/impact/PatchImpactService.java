package com.ornnplanner.arena.impact;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.OrnnPlannerApplication;
import com.ornnplanner.arena.discovery.CampaignService;
import com.ornnplanner.arena.discovery.DiscoveryModel;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.MetaStats;
import com.ornnplanner.arena.draft.PatchCalendar;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.progressao.ProgressionService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.seed.ChampionCatalog;
import com.ornnplanner.seed.ReferenceSeeder;
import com.ornnplanner.service.PlannerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * "Impacto do patch" (Admin › Patches › Impacto): what a patch changes, and for whom, before running campaigns. The
 * changes come from the two patches' seeds ({@link SeedDiff}); who they reach from the known builds ({@link ImpactModel#graph});
 * the measures run on each patch's seeds in a Spring context of its own over a copy of the database
 * ({@link ImpactProbe}), with the same builds and the same AIs on both sides, so the Δ is only the seeds'. Each run is
 * kept (table {@code impacto_patch}) with its prediction and the meta of that day, to check against the next meta.
 */
@Service
public class PatchImpactService {

    private static final Logger log = LoggerFactory.getLogger(PatchImpactService.class);
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    /** The meta's lanes and the calibration's roles (Rodada 21.b). */
    static final Map<String, String> ROLE_OF_LANE = Map.of("Barão", "barao", "Selva", "selva", "Meio", "meio",
            "Dragão", "dupla", "Suporte", "suporte");

    /** The job's state, read by the screen. */
    public static class Status {
        public boolean running;
        public String stage;
        public String startedAt;
        public Double seconds;
        public Double estimated;
        public String error;
        public Long runId;
        public String from;
        public String to;
        public String budget;
    }

    /** The changes and who they reach, before any fight. */
    public static class Graph {
        public String from;
        public String to;
        public Map<String, String> filesFrom = new LinkedHashMap<>();
        public Map<String, String> filesTo = new LinkedHashMap<>();
        public List<SeedDiff.Change> changes = new ArrayList<>();
        public List<ImpactModel.Affected> affected = new ArrayList<>();
        /** Direct champion -> its most common lane opponents. */
        public Map<String, List<String>> opponents = new TreeMap<>();
        /** Changed item / rune / spell -> the champion that uses it most (whose build values it). */
        public Map<String, String> topUser = new TreeMap<>();
        public int knownBuilds;
    }

    public static class Estimate {
        public Graph graph;
        public Map<String, Integer> counts = new LinkedHashMap<>();
        public Map<String, Double> seconds = new LinkedHashMap<>();
        public double total;
        /** seed | medido (the last run's times) */
        public String basis;
    }

    private final JdbcTemplate jdbc;
    private final PublicMode publicMode;
    private final ChampionCatalog champions;
    private final ChampionProfiles profiles;
    private final MetaStats meta;
    private final BuildRepository builds;
    private final DiscoveryRepository discovery;
    private final PlannerService planner;
    private final ProgressionService progression;
    private final Map<String, Object> seed;
    private final PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
    private final Status status = new Status();

    public PatchImpactService(JdbcTemplate jdbc, PublicMode publicMode, ChampionCatalog champions, @Lazy ChampionProfiles profiles,
                              MetaStats meta, BuildRepository builds, DiscoveryRepository discovery, PlannerService planner,
                              @Lazy ProgressionService progression,
                              @Value("${planner.seed.impact:classpath:seed/impacto_patch_7_3h.yml}") Resource file) {
        this.jdbc = jdbc;
        this.publicMode = publicMode;
        this.champions = champions;
        this.profiles = profiles;
        this.meta = meta;
        this.builds = builds;
        this.discovery = discovery;
        this.planner = planner;
        this.progression = progression;
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }

    // ------------------------------------------------------------------ seeds of each patch

    @SuppressWarnings("unchecked")
    Map<String, String> seedKeys() {
        Map<String, String> out = new LinkedHashMap<>();
        ((Map<String, Object>) seed.get("seeds")).forEach((k, v) -> out.put(k, String.valueOf(v)));
        return out;
    }

    @SuppressWarnings("unchecked")
    List<String> ignored() {
        return (List<String>) seed.getOrDefault("ignorar_chaves", List.of("fonte", "marcador"));
    }

    Map<String, List<String>> versions() {
        List<String> names = new ArrayList<>();
        try {
            for (Resource r : resolver.getResources("classpath:seed/*.yml")) {
                if (r.getFilename() != null) {
                    names.add(r.getFilename());
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("seed listing", e);
        }
        return PatchSeeds.versions(names);
    }

    /** The patches the seeds know (old to new) and the current one. */
    public Map<String, Object> info() {
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> patches = PatchSeeds.patches(versions(), seedKeys().values());
        String now = champions.patch();
        out.put("patches", patches);
        out.put("atual", now);
        int i = patches.indexOf(now);
        out.put("de", i > 0 ? patches.get(i - 1) : null);
        out.put("para", now);
        out.put("orcamentos", seed.get("orcamentos"));
        out.put("estado", status());
        out.put("execucoes", runs());
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> load(String fileName) {
        try (InputStream in = resolver.getResource("classpath:seed/" + fileName).getInputStream()) {
            Object y = new Yaml().load(in);
            return y instanceof Map ? (Map<String, Object>) y : Map.of();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + fileName, e);
        }
    }

    /** The changes between two patches' seeds, file by file (the seeds' order). */
    @SuppressWarnings("unchecked")
    List<SeedDiff.Change> changes(Map<String, String> from, Map<String, String> to) {
        Map<String, Map<String, Object>> a = new LinkedHashMap<>();
        Map<String, Map<String, Object>> b = new LinkedHashMap<>();
        SeedDiff.Names names = new SeedDiff.Names();
        for (Map.Entry<String, String> e : seedKeys().entrySet()) {
            String key = e.getKey();
            if (from.containsKey(key)) {
                a.put(e.getValue(), load(from.get(key)));
            }
            if (to.containsKey(key)) {
                b.put(e.getValue(), load(to.get(key)));
            }
        }
        for (Map<String, Map<String, Object>> side : List.of(a, b)) {
            names.champions.addAll(keys(side.get("campeoes"), "campeoes"));
            names.champions.addAll(keys(side.get("kits"), "campeoes"));
            names.items.addAll(keys(side.get("loja"), "itens"));
            names.runes.addAll(keys(side.get("runas"), "fundamentais"));
            names.runes.addAll(keys(side.get("runas"), "runas"));
            names.spells.addAll(keys(side.get("feiticos"), "feiticos"));
        }
        List<SeedDiff.Change> out = new ArrayList<>();
        for (String base : seedKeys().values()) {
            Map<String, Object> x = a.get(base);
            Map<String, Object> y = b.get(base);
            if (x != null || y != null) {
                out.addAll(SeedDiff.diff(base, x, y, names, ignored()));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Set<String> keys(Map<String, Object> file, String section) {
        Object s = file == null ? null : file.get(section);
        return s instanceof Map ? ((Map<String, Object>) s).keySet() : Set.of();
    }

    // ------------------------------------------------------------------ the graph

    @SuppressWarnings("unchecked")
    private Map<String, Object> section(String k) {
        Object v = seed.get(k);
        return v instanceof Map ? (Map<String, Object>) v : Map.of();
    }

    private static double num(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> budget(String name) {
        Map<String, Object> all = section("orcamentos");
        Object b = all.get(name == null ? "completo" : name);
        if (!(b instanceof Map)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Orçamento desconhecido: " + name);
        }
        return (Map<String, Object>) b;
    }

    private static boolean on(Map<String, Object> m, String k) {
        return Boolean.TRUE.equals(m.get(k));
    }

    /** The changes between the patches and who they reach. */
    public Graph graph(ImpactModel.Request req) {
        Map<String, List<String>> v = versions();
        List<String> patches = PatchSeeds.patches(v, seedKeys().values());
        if (req.from == null || req.to == null || !patches.contains(req.from) || !patches.contains(req.to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha dois patches entre " + patches + ".");
        }
        Graph g = new Graph();
        g.from = req.from;
        g.to = req.to;
        g.filesFrom = PatchSeeds.files(seedKeys(), req.from, v);
        g.filesTo = PatchSeeds.files(seedKeys(), req.to, v);
        g.changes = changes(g.filesFrom, g.filesTo);
        Map<String, Object> budget = budget(req.budget);
        Map<String, Object> ind = section("indiretos");
        ImpactModel.GraphOptions o = new ImpactModel.GraphOptions();
        o.indirects = on(budget, "indiretos");
        o.minFrequency = num(ind.get("frequencia_minima"), 0.25);
        o.maxIndirects = (int) num(ind.get("maximo"), 30);
        o.opponents = (int) num(section("duelos").get("adversarios"), 3);
        Object w = ind.get("fontes");
        if (w instanceof Map) {
            ((Map<?, ?>) w).forEach((k, x) -> o.sourceWeights.put(String.valueOf(k), num(x, 1)));
        }
        List<ImpactModel.Usage> usages = usages();
        g.knownBuilds = usages.size();
        Set<String> directs = new TreeSet<>();
        Set<String> things = new TreeSet<>();
        for (SeedDiff.Change c : g.changes) {
            if (SeedDiff.CHAMPION.equals(c.kind)) {
                directs.add(c.name);
            } else if (!SeedDiff.SYSTEM.equals(c.kind)) {
                things.add(c.name);
            }
        }
        Set<String> withOpponents = new TreeSet<>(directs);
        withOpponents.addAll(req.extra == null ? List.of() : req.extra);
        for (String d : withOpponents) {
            g.opponents.put(d, laneOpponents(d, o.opponents));
        }
        g.affected = ImpactModel.graph(g.changes, usages, g.opponents, req.extra, o);
        // the champion that uses each changed thing most (its build values the item)
        for (String t : things) {
            Map<String, double[]> f = new TreeMap<>();
            for (ImpactModel.Usage u : usages) {
                double[] x = f.computeIfAbsent(u.champion, k -> new double[2]);
                x[1]++;
                if (u.things.contains(t)) {
                    x[0]++;
                }
            }
            f.entrySet().stream().filter(e -> e.getValue()[0] > 0)
                    .max(Comparator.comparingDouble((Map.Entry<String, double[]> e) -> e.getValue()[0] / e.getValue()[1])
                            .thenComparing(e -> e.getValue()[0]).thenComparing(Map.Entry::getKey, Comparator.reverseOrder()))
                    .ifPresent(e -> g.topUser.put(t, e.getKey()));
        }
        return g;
    }

    private List<ImpactModel.Usage> usagesCache;
    private long usagesAt;
    private static final long USAGES_FOR_NANOS = 300_000_000_000L;

    /** The known builds, read again at most every five minutes (the estimate and the run ask for them in a row). */
    List<ImpactModel.Usage> usages() {
        synchronized (usagesLock) {   // not the job's lock: the screen's polls never wait for this
            long now = System.nanoTime();
            if (usagesCache == null || now - usagesAt > USAGES_FOR_NANOS) {
                usagesCache = readUsages();
                usagesAt = now;
            }
            return usagesCache;
        }
    }

    private final Object usagesLock = new Object();

    /** Every known build as the set of things it uses: saved, the discovery's, the progression's and the meta's. */
    List<ImpactModel.Usage> readUsages() {
        Model.ReferenceData ref = planner.referenceData();
        Map<String, String> nameOfUnit = new LinkedHashMap<>();
        for (Map<String, Object> s : champions.summaries()) {
            nameOfUnit.put(String.valueOf(s.get("code")), String.valueOf(s.get("nome")));
        }
        nameOfUnit.putIfAbsent(ReferenceSeeder.ORNN, "Ornn");
        List<ImpactModel.Usage> out = new ArrayList<>();
        for (BuildData.Build s : builds.findBuildSummaries()) {
            String champ = nameOfUnit.get(s.unitCode);
            BuildData.Build b = champ == null ? null : builds.findBuild(s.id).orElse(null);
            if (b == null || b.steps == null || b.steps.isEmpty()) {
                continue;
            }
            List<Long> ids = new ArrayList<>();
            for (BuildData.Step st : b.steps) {
                if (st.itemId != null && !BuildData.Step.SELL.equals(st.kind)) {
                    ids.add(st.itemId);
                }
            }
            out.add(new ImpactModel.Usage(champ, "salvas", things(ids, b.runePage, b.spells, ref)));
        }
        Set<String> seenUnits = new LinkedHashSet<>();
        for (DiscoveryRepository.DiscoveryRow r : discovery.allDone()) {
            String champ = nameOfUnit.get(r.unitCode);
            if (champ == null || r.result == null || !seenUnits.add(r.unitCode)) {
                continue;   // only the newest campaign of each champion
            }
            CampaignService.ChampionResult res;
            try {
                res = JSON.readValue(r.result, CampaignService.ChampionResult.class);
            } catch (Exception e) {
                continue;
            }
            if (res.discovery == null) {
                continue;
            }
            List<DiscoveryModel.KitView> kits = new ArrayList<>();
            if (res.discovery.standard != null) {
                kits.add(res.discovery.standard);
            }
            for (List<DiscoveryModel.KitView> l : java.util.Arrays.asList(res.discovery.ranked, res.discovery.natural)) {
                if (l != null) {
                    kits.addAll(l.subList(0, Math.min(3, l.size())));
                }
            }
            for (DiscoveryModel.KitView k : kits) {
                List<Long> ids = new ArrayList<>(k.items == null ? List.of() : k.items);
                if (k.boots != null) {
                    ids.add(k.boots);
                }
                out.add(new ImpactModel.Usage(champ, "descoberta", things(ids, k.runePage, null, ref)));
            }
        }
        for (ChampionProfiles.Profile p : profiles.all()) {
            try {
                ProgressionService.Answer a = progression.answer(p.name, List.of(), List.of(), List.of(), null, 1);
                if (!a.continuations.isEmpty()) {
                    List<Long> ids = new ArrayList<>();
                    for (ProgressionService.Step s : a.continuations.get(0).steps) {
                        ids.add(s.itemId);
                    }
                    out.add(new ImpactModel.Usage(p.name, "progressao", things(ids, null, null, ref)));
                }
            } catch (RuntimeException e) {
                // a champion the progression cannot read stays out of this source
            }
        }
        jdbc.query("SELECT unit_code, items, boots, keystone FROM meta_build ORDER BY id", rs -> {
            String champ = nameOfUnit.get(rs.getString("unit_code"));
            if (champ == null) {
                return;
            }
            List<Long> ids = new ArrayList<>();
            try {
                ids.addAll(JSON.readValue(rs.getString("items"), new TypeReference<List<Long>>() { }));
            } catch (Exception e) {
                return;
            }
            long boots = rs.getLong("boots");
            if (!rs.wasNull()) {
                ids.add(boots);
            }
            BuildData.RunePage page = new BuildData.RunePage();
            page.keystone = rs.getString("keystone");
            out.add(new ImpactModel.Usage(champ, "meta", things(ids, page, null, ref)));
        });
        return out;
    }

    /** The names a build uses: its items and every component under them, its runes and spells. */
    static Set<String> things(List<Long> items, BuildData.RunePage page, List<String> spells, Model.ReferenceData ref) {
        Set<String> out = new TreeSet<>();
        for (Long id : items) {
            if (id != null) {
                addItem(id, ref, out, 0);
            }
        }
        if (page != null) {
            if (page.keystone != null) {
                out.add(page.keystone);
            }
            for (String r : page.primaryRunes == null ? List.<String>of() : page.primaryRunes) {
                if (r != null) {
                    out.add(r);
                }
            }
            if (page.secondaryRune != null) {
                out.add(page.secondaryRune);
            }
        }
        for (String s : spells == null ? List.<String>of() : spells) {
            if (s != null) {
                out.add(s);
            }
        }
        return out;
    }

    private static void addItem(long id, Model.ReferenceData ref, Set<String> out, int depth) {
        Model.ItemDef d = ref.items.get(id);
        if (d == null || depth > 6) {
            return;
        }
        out.add(d.name);
        for (Model.ComponentRef c : d.components) {
            addItem(c.itemId, ref, out, depth + 1);
        }
    }

    /** A champion's main lane: the one the meta plays it most in, else its profile's first. */
    String mainLane(String champion) {
        ChampionProfiles.Profile p = profiles.of(champion);
        if (p == null || p.lanes.isEmpty()) {
            return null;
        }
        Map<String, DraftModel.Meta> m = meta.of(null).getOrDefault(champion, Map.of());
        String best = p.lanes.get(0);
        double presence = -1;
        for (String lane : p.lanes) {
            DraftModel.Meta x = m.get(lane);
            if (x != null && x.presence > presence) {
                presence = x.presence;
                best = lane;
            }
        }
        return best;
    }

    /** The most common opponents in a champion's main lane (by the meta's presence; without a meta, by name). */
    List<String> laneOpponents(String champion, int n) {
        String lane = mainLane(champion);
        if (lane == null) {
            return List.of();
        }
        Map<String, Map<String, DraftModel.Meta>> m = meta.of(null);
        List<String> all = new ArrayList<>();
        for (ChampionProfiles.Profile p : profiles.all()) {
            if (p.lanes.contains(lane) && !p.name.equals(champion)) {
                all.add(p.name);
            }
        }
        all.sort(Comparator.comparingDouble((String c) -> {
            DraftModel.Meta x = m.getOrDefault(c, Map.of()).get(lane);
            return x == null ? 0 : -x.presence;
        }).thenComparing(c -> c));
        return new ArrayList<>(all.subList(0, Math.min(n, all.size())));
    }

    // ------------------------------------------------------------------ the plan of the measures

    @SuppressWarnings("unchecked")
    private List<Double> minutes(String key, List<Number> def) {
        List<Double> out = new ArrayList<>();
        for (Object o : (List<Object>) seed.getOrDefault(key, def)) {
            out.add(num(o, 0));
        }
        return out;
    }

    /** The measures each affected champion gets under a budget, and the champions whose builds they need. */
    ImpactModel.ProbeRequest plan(Graph g, String budgetName) {
        Map<String, Object> budget = budget(budgetName);
        Map<String, Object> duelCfg = section("duelos");
        ImpactModel.ProbeRequest p = new ImpactModel.ProbeRequest();
        p.minutes = minutes("minutos", List.of(10, 15, 20));
        p.abilityMinute = num(seed.get("minuto_habilidades"), 20);
        p.itemMinute = num(seed.get("minuto_itens"), 15);
        p.starts = (int) num(duelCfg.get("largadas"), 3);
        p.duration = num(duelCfg.get("duracao"), 30);
        p.brain = String.valueOf(duelCfg.getOrDefault("cerebro", "tactical_stand"));
        List<Double> duelMinutes = new ArrayList<>();
        for (Object o : (List<Object>) duelCfg.getOrDefault("minutos", List.of(8, 15))) {
            duelMinutes.add(num(o, 0));
        }
        for (ImpactModel.Affected a : g.affected) {
            if (ImpactModel.SECOND.equals(a.kind)) {
                continue;   // measured through the direct one's duels
            }
            boolean main = !ImpactModel.INDIRECT.equals(a.kind);
            if (main || on(budget, "indiretos")) {
                p.indexed.add(a.champion);
                if (on(budget, "habilidades")) {
                    p.abilities.add(a.champion);
                }
                if (on(budget, "nota")) {
                    p.scored.add(a.champion);
                }
                if (on(budget, "duelos")) {
                    List<String> opp = g.opponents.containsKey(a.champion) ? g.opponents.get(a.champion)
                            : laneOpponents(a.champion, (int) num(duelCfg.get("adversarios"), 3));
                    for (String o : opp) {
                        for (double m : duelMinutes) {
                            p.duels.add(new ImpactModel.DuelJob(a.champion, o, m));
                        }
                    }
                }
            }
        }
        if (on(budget, "itens")) {
            Set<String> items = new TreeSet<>();
            for (SeedDiff.Change c : g.changes) {
                if (SeedDiff.ITEM.equals(c.kind)) {
                    items.add(c.name);
                }
            }
            for (String it : items) {
                p.items.add(new ImpactModel.ItemJob(it, g.topUser.get(it)));
            }
        }
        return p;
    }

    /** Every champion whose builds the plan needs (the measured, their opponents, the items' users). */
    static List<String> needed(ImpactModel.ProbeRequest p) {
        Set<String> out = new TreeSet<>();
        out.addAll(p.indexed);
        out.addAll(p.abilities);
        out.addAll(p.scored);
        for (ImpactModel.DuelJob d : p.duels) {
            out.add(d.a);
            out.add(d.b);
        }
        for (ImpactModel.ItemJob j : p.items) {
            if (j.champion != null) {
                out.add(j.champion);
            }
        }
        return new ArrayList<>(out);
    }

    /** The plan's size and time: the seed's seconds per measure, or the last run's measured ones. */
    public Estimate estimate(ImpactModel.Request req) {
        Estimate e = new Estimate();
        e.graph = graph(req);
        ImpactModel.ProbeRequest p = plan(e.graph, req.budget);
        e.counts.put("contexto", 2);
        e.counts.put("indice", p.indexed.size() * p.minutes.size());
        e.counts.put("habilidades", p.abilities.size());
        e.counts.put("nota", p.scored.size());
        e.counts.put("duelo", p.duels.size());
        e.counts.put("item", p.items.size());
        Map<String, Double> per = new LinkedHashMap<>();
        Object s = seed.get("estimativa_s");
        if (s instanceof Map) {
            ((Map<?, ?>) s).forEach((k, v) -> per.put(String.valueOf(k), num(v, 1)));
        }
        e.basis = "seed";
        Map<String, Double> measured = lastTimes();
        if (!measured.isEmpty()) {
            per.putAll(measured);
            e.basis = "medido";
        }
        e.counts.forEach((k, n) -> {
            // each measure runs on both sides (the contexts count once each)
            double sec = per.getOrDefault(k, 1.0) * n * ("contexto".equals(k) ? 1 : 2);
            e.seconds.put(k, sec);
            e.total += sec;
        });
        return e;
    }

    /** Seconds per unit of each kind in the newest run (both sides averaged). */
    @SuppressWarnings("unchecked")
    private Map<String, Double> lastTimes() {
        List<String> rows = jdbc.queryForList("SELECT resultado FROM impacto_patch ORDER BY id DESC LIMIT 1", String.class);
        if (rows.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, Object> r = JSON.readValue(rows.get(0), new TypeReference<Map<String, Object>>() { });
            Object per = r.get("segundosPorMedida");
            Map<String, Double> out = new LinkedHashMap<>();
            if (per instanceof Map) {
                ((Map<String, Object>) per).forEach((k, v) -> out.put(k, num(v, 1)));
            }
            return out;
        } catch (Exception e) {
            return Map.of();
        }
    }

    // ------------------------------------------------------------------ the run

    public synchronized Status status() {
        Status s = new Status();
        s.running = status.running;
        s.stage = status.stage;
        s.startedAt = status.startedAt;
        if (status.running && status.startedAt != null) {
            s.seconds = (System.currentTimeMillis() - Instant.parse(status.startedAt).toEpochMilli()) / 1000.0;
        } else {
            s.seconds = status.seconds;
        }
        s.estimated = status.estimated;
        s.error = status.error;
        s.runId = status.runId;
        s.from = status.from;
        s.to = status.to;
        s.budget = status.budget;
        return s;
    }

    /** Starts a run in the background (one at a time). */
    public Status start(ImpactModel.Request req) {
        if (publicMode.on()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        synchronized (this) {
            if (status.running) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Já há um impacto rodando.");
            }
            status.running = true;
            status.stage = "preparando";
            status.startedAt = Instant.now().toString();
            status.seconds = null;
            status.estimated = null;
            status.error = null;
            status.runId = null;
            status.from = req.from;
            status.to = req.to;
            status.budget = req.budget;
        }
        Estimate est;
        try {
            est = estimate(req);   // validates the request before the thread (outside the lock: the polls go on)
        } catch (RuntimeException e) {
            synchronized (this) {
                status.running = false;
                status.stage = null;
            }
            throw e;
        }
        synchronized (this) {
            status.estimated = est.total;
        }
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            try {
                long id = runNow(req, est);
                synchronized (this) {
                    status.runId = id;
                }
            } catch (Exception e) {
                log.warn("Patch impact failed", e);
                synchronized (this) {
                    status.error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
            } finally {
                synchronized (this) {
                    status.seconds = (System.nanoTime() - t0) / 1e9;
                    status.running = false;
                    status.stage = null;
                }
            }
        }, "impacto-patch");
        t.setDaemon(true);
        t.start();
        return status();
    }

    private synchronized void stage(String s) {
        status.stage = s;
        log.info("Impacto do patch: {}", s);
    }

    /** The whole run, on this thread: returns the saved row's id. */
    public long runNow(ImpactModel.Request req, Estimate est) throws IOException {
        long t0 = System.nanoTime();
        Estimate e = est != null ? est : estimate(req);
        Graph g = e.graph;
        ImpactModel.ProbeRequest plan = plan(g, req.budget);
        List<String> needed = needed(plan);
        Path dir = Files.createTempDirectory("impacto-patch");
        Map<String, Double> times = new LinkedHashMap<>();
        ImpactModel.ProbeResult before;
        ImpactModel.ProbeResult after;
        Map<String, ImpactModel.Target> targets = new LinkedHashMap<>();
        try {
            stage("copiando o banco");
            Path copy = dir.resolve("antes.db");
            jdbc.execute("VACUUM INTO '" + copy.toAbsolutePath().toString().replace('\\', '/').replace("'", "''") + "'");
            Path copy2 = dir.resolve("depois.db");
            Files.copy(copy, copy2);
            String aiPatch = champions.patch();

            stage("subindo os seeds do " + g.from);
            long c0 = System.nanoTime();
            try (ConfigurableApplicationContext ctx = side(g.filesFrom, copy, aiPatch)) {
                times.put("contexto", (System.nanoTime() - c0) / 1e9);
                ImpactProbe probe = ctx.getBean(ImpactProbe.class);
                stage("escolhendo as builds (" + needed.size() + " campeões)");
                for (ImpactModel.Target t : probe.targets(needed)) {
                    targets.put(t.champion, t);
                }
                plan.targets = new ArrayList<>(targets.values());
                stage("medindo o " + g.from);
                before = copyOf(probe.measure(plan));
            }
            stage("subindo os seeds do " + g.to);
            c0 = System.nanoTime();
            try (ConfigurableApplicationContext ctx = side(g.filesTo, copy2, aiPatch)) {
                times.merge("contexto", (System.nanoTime() - c0) / 1e9, Double::sum);
                stage("medindo o " + g.to);
                after = copyOf(ctx.getBean(ImpactProbe.class).measure(plan));
            }
        } finally {
            deleteQuietly(dir);
        }
        stage("montando o ranking");
        Map<String, Object> result = assemble(req, g, plan, targets, before, after, times, e);
        result.put("segundos", (System.nanoTime() - t0) / 1e9);
        String now = Instant.now().toString();
        jdbc.update("INSERT INTO impacto_patch (de, para, orcamento, criado_em, segundos, resultado) VALUES (?,?,?,?,?,?)",
                g.from, g.to, req.budget, now, (Double) result.get("segundos"), JSON.writeValueAsString(result));
        Long id = jdbc.queryForObject("SELECT MAX(id) FROM impacto_patch", Long.class);
        return id == null ? -1 : id;
    }

    /** A side: the app with one patch's seeds over a copy of the database, no web server, nothing in the background. */
    ConfigurableApplicationContext side(Map<String, String> files, Path db, String aiPatch) {
        List<String> args = new ArrayList<>();
        args.add("--planner.db-path=" + db.toAbsolutePath());
        files.forEach((key, f) -> args.add("--planner.seed." + key + "=classpath:seed/" + f));
        args.add("--planner.impact.side=true");
        args.add("--planner.impact.ai-patch=" + aiPatch);
        args.add("--planner.learn.enabled=false");
        args.add("--planner.public=false");
        args.add("--spring.main.web-application-type=none");
        args.add("--spring.main.banner-mode=off");
        args.add("--spring.main.register-shutdown-hook=false");
        args.add("--spring.jmx.enabled=false");
        return new SpringApplicationBuilder(OrnnPlannerApplication.class).run(args.toArray(new String[0]));
    }

    private static ImpactModel.ProbeResult copyOf(ImpactModel.ProbeResult r) {
        return JSON.convertValue(r, ImpactModel.ProbeResult.class);
    }

    private static void deleteQuietly(Path dir) {
        try (java.util.stream.Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    // a file still held is left for the system's temp cleanup
                }
            });
        } catch (IOException e) {
            // same
        }
    }

    /** The saved result: the ranking, the items and runes, the campaigns to redo, the prediction and the meta of today. */
    Map<String, Object> assemble(ImpactModel.Request req, Graph g, ImpactModel.ProbeRequest plan, Map<String, ImpactModel.Target> targets,
                                 ImpactModel.ProbeResult before, ImpactModel.ProbeResult after, Map<String, Double> times, Estimate e) {
        ImpactModel.RankOptions o = new ImpactModel.RankOptions();
        Object w = seed.get("forca_pesos");
        if (w instanceof Map) {
            ((Map<?, ?>) w).forEach((k, v) -> o.weights.put(String.valueOf(k), num(v, 1)));
        }
        o.phraseThreshold = num(seed.get("limiar_frase"), 0.5);
        o.campaignThreshold = num(seed.get("limiar_campanha"), 3);
        o.slopes = slopes();
        Map<String, String> lanes = new TreeMap<>();
        for (ImpactModel.Affected a : g.affected) {
            String lane = mainLane(a.champion);
            if (lane != null) {
                lanes.put(a.champion, lane);
                String role = ROLE_OF_LANE.get(lane);
                if (role != null) {
                    o.roles.put(a.champion, role);
                }
            }
        }
        List<ImpactModel.Row> rows = ImpactModel.rank(g.affected, plan, before, after, targets, o);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("de", g.from);
        out.put("para", g.to);
        out.put("orcamento", req.budget);
        out.put("criadoEm", Instant.now().toString());
        out.put("arquivosDe", g.filesFrom);
        out.put("arquivosPara", g.filesTo);
        out.put("mudancas", g.changes);
        out.put("buildsConhecidas", g.knownBuilds);
        out.put("ranking", rows);
        List<Map<String, Object>> items = new ArrayList<>();
        for (ImpactModel.ItemJob j : plan.items) {
            ImpactModel.ItemMeasure b = find(before.items, j.item);
            ImpactModel.ItemMeasure a = find(after.items, j.item);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("item", j.item);
            m.put("campeao", a != null && a.champion != null ? a.champion : b != null ? b.champion : null);
            m.put("antes", b);
            m.put("depois", a);
            m.put("deltaOuroEfetivo", a == null || b == null ? null : a.effective - b.effective);
            m.put("deltaCusto", a == null || b == null ? null : a.cost - b.cost);
            m.put("mudancas", changesOf(g.changes, j.item));
            items.add(m);
        }
        out.put("itens", items);
        List<Map<String, Object>> runes = new ArrayList<>();
        Set<String> runeNames = new TreeSet<>();
        for (SeedDiff.Change c : g.changes) {
            if (SeedDiff.RUNE.equals(c.kind) || SeedDiff.SPELL.equals(c.kind)) {
                runeNames.add(c.kind + "|" + c.name);
            }
        }
        for (String rn : runeNames) {
            String[] kn = rn.split("\\|", 2);
            List<Double> forces = new ArrayList<>();
            List<String> users = new ArrayList<>();
            for (ImpactModel.Row r : rows) {
                for (String b : r.because) {
                    if (b.startsWith(kn[1] + " em ")) {
                        users.add(r.champion);
                        forces.add(r.force);
                    }
                }
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tipo", kn[0]);
            m.put("nome", kn[1]);
            m.put("usuarios", users);
            m.put("forcaMediaDosUsuarios", ImpactModel.mean(forces));
            m.put("mudancas", changesOf(g.changes, kn[1]));
            runes.add(m);
        }
        out.put("runas", runes);
        List<String> redo = new ArrayList<>();
        for (ImpactModel.Row r : rows) {
            if (r.redoCampaign) {
                redo.add(r.champion);
            }
        }
        out.put("campanhasARefazer", redo);
        out.put("limiarCampanha", o.campaignThreshold);
        Map<String, Object> pred = new LinkedHashMap<>();
        pred.put("data", Instant.now().toString());
        pred.put("calibrada", !o.slopes.isEmpty());
        pred.put("inclinacoes", o.slopes);
        Map<String, Object> metaInfo = meta.info();
        pred.put("metaData", metaInfo == null ? null : metaInfo.get("data"));
        pred.put("metaPatch", metaInfo == null ? null : PatchCalendar.load().patchAt(String.valueOf(metaInfo.get("data"))));
        Map<String, Object> wins = new TreeMap<>();
        Map<String, Map<String, DraftModel.Meta>> m = meta.of(null);
        lanes.forEach((c, lane) -> {
            DraftModel.Meta x = m.getOrDefault(c, Map.of()).get(lane);
            if (x != null) {
                wins.put(c, Map.of("rota", lane, "vitoria", x.win));
            }
        });
        pred.put("vitoriaNaMeta", wins);
        out.put("previsao", pred);
        Map<String, Double> perUnit = new LinkedHashMap<>();
        Map<String, Double> spent = new LinkedHashMap<>();
        times.forEach(spent::put);
        for (ImpactModel.ProbeResult r : List.of(before, after)) {
            r.seconds.forEach((k, s) -> spent.merge(k, s, Double::sum));
        }
        spent.forEach((k, s) -> {
            int n = "contexto".equals(k) ? 2 : before.counts.getOrDefault(k, 0) + after.counts.getOrDefault(k, 0);
            if (n > 0) {
                perUnit.put(k, s / n);
            }
        });
        out.put("tempos", spent);
        out.put("segundosPorMedida", perUnit);
        out.put("estimativa", e.total);
        List<String> errors = new ArrayList<>(before.errors);
        for (String x : after.errors) {
            errors.add(g.to + ": " + x);
        }
        out.put("erros", errors);
        out.put("builds", targets.values().stream().map(t -> Map.of("campeao", t.champion, "fonte", t.source == null ? "" : t.source))
                .collect(java.util.stream.Collectors.toList()));
        return out;
    }

    private static ImpactModel.ItemMeasure find(List<ImpactModel.ItemMeasure> l, String item) {
        for (ImpactModel.ItemMeasure m : l) {
            if (item.equals(m.item)) {
                return m;
            }
        }
        return null;
    }

    private static List<SeedDiff.Change> changesOf(List<SeedDiff.Change> all, String name) {
        List<SeedDiff.Change> out = new ArrayList<>();
        for (SeedDiff.Change c : all) {
            if (name.equals(c.name)) {
                out.add(c);
            }
        }
        return out;
    }

    /** Role -> real win per simulated win, from the Rodada 21.b calibration (empty before one with slopes). */
    @SuppressWarnings("unchecked")
    Map<String, Double> slopes() {
        Map<String, Double> out = new TreeMap<>();
        List<String> rows = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = 'calibracao'", String.class);
        if (rows.isEmpty()) {
            return out;
        }
        try {
            Map<String, Object> cal = JSON.readValue(rows.get(0), new TypeReference<Map<String, Object>>() { });
            Object by = cal.get("porFuncao");
            if (by instanceof Map) {
                ((Map<String, Object>) by).forEach((role, v) -> {
                    Object s = v instanceof Map ? ((Map<String, Object>) v).get("inclinacao") : null;
                    if (s instanceof Number) {
                        out.put(role, ((Number) s).doubleValue());
                    }
                });
            }
        } catch (Exception e) {
            // unreadable: no calibration
        }
        return out;
    }

    // ------------------------------------------------------------------ saved runs and the check

    public List<Map<String, Object>> runs() {
        return jdbc.queryForList("SELECT id, de, para, orcamento, criado_em, segundos FROM impacto_patch ORDER BY id DESC");
    }

    public Map<String, Object> run(long id) {
        List<String> rows = jdbc.queryForList("SELECT resultado FROM impacto_patch WHERE id = ?", String.class, id);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Execução " + id + " não existe.");
        }
        try {
            Map<String, Object> r = JSON.readValue(rows.get(0), new TypeReference<Map<String, Object>>() { });
            r.put("id", id);
            return r;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Predicted x real: the Δ of each champion's win rate in the meta imported now against the one kept with the
     * prediction, once the meta is of the new patch; the correlation with the prediction (or the raw force).
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> check(long id) {
        Map<String, Object> run = run(id);
        Map<String, Object> pred = (Map<String, Object>) run.getOrDefault("previsao", Map.of());
        String to = String.valueOf(run.get("para"));
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> info = meta.info();
        String date = info == null ? null : String.valueOf(info.get("data"));
        String metaPatch = date == null ? null : PatchCalendar.load().patchAt(date);
        out.put("para", to);
        out.put("metaData", date);
        out.put("metaPatch", metaPatch);
        out.put("metaDaPrevisao", pred.get("metaData"));
        boolean ready = metaPatch != null && PatchSeeds.ORDER.compare(metaPatch, to) >= 0;
        out.put("metaDoPatchNovo", ready);
        Map<String, Map<String, DraftModel.Meta>> now = meta.of(null);
        out.put("campeoesComMetaDoPatch", ready ? now.size() : 0);
        List<Map<String, Object>> pairs = new ArrayList<>();
        if (ready) {
            Map<String, Object> wins = (Map<String, Object>) pred.getOrDefault("vitoriaNaMeta", Map.of());
            for (Map<String, Object> r : (List<Map<String, Object>>) run.getOrDefault("ranking", List.of())) {
                String c = String.valueOf(r.get("champion"));
                Map<String, Object> old = (Map<String, Object>) wins.get(c);
                if (old == null) {
                    continue;
                }
                DraftModel.Meta x = now.getOrDefault(c, Map.of()).get(String.valueOf(old.get("rota")));
                Object p = r.get("predictedWin") != null ? r.get("predictedWin") : r.get("force");
                if (x == null || !(p instanceof Number)) {
                    continue;
                }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("campeao", c);
                m.put("previsto", ((Number) p).doubleValue());
                m.put("real", 100 * (x.win - num(old.get("vitoria"), 0.5)));
                pairs.add(m);
            }
        }
        double[] xs = pairs.stream().mapToDouble(m -> (Double) m.get("previsto")).toArray();
        double[] ys = pairs.stream().mapToDouble(m -> (Double) m.get("real")).toArray();
        double corr = ImpactModel.pearson(xs, ys);
        out.put("pares", pairs);
        out.put("correlacao", Double.isNaN(corr) ? null : corr);
        out.put("previstoEm", Boolean.TRUE.equals(pred.get("calibrada")) ? "pontos de vitória (calibrado)" : "força bruta (sem calibração)");
        return out;
    }
}
