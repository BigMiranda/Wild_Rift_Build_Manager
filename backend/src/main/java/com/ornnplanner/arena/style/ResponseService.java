package com.ornnplanner.arena.style;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.purpose.PurposeModel;
import com.ornnplanner.arena.purpose.PurposeService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.RuneCatalog;
import com.ornnplanner.arena.ArenaSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Rodada 28, part 4: the measured responses. A controlled experiment on the part 2 lane duel (same pair, phase, state
 * and seeds): my champion in its likeliest style against an opponent of its lane, once as it is and once with each
 * candidate response of {@code respostas_candidatas_<patch>.yml} (a keystone, a secondary rune, a spell, boots by
 * resistance, a first defensive item, an item with a combat effect), described there by effect and found in the
 * catalogs. The fights are kept in table {@code resposta_luta} (a batch resumes); the recipe gathers the pairs by the
 * opponent's profile and my group ({@link ResponseModel}) and is written to the generated {@code respostas_<patch>.yml},
 * which keeps the hand-written part.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ResponseService {

    /** Goes up when a change in how a response fight is built or measured makes the kept fights stale. */
    public static final int RULES = 1;
    public static final String BASE = "base";
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private final Map<String, Object> seed;
    private final ThreatProfileService threats;
    private final StyleService styles;
    private final PurposeService purposes;
    private final ChampionProfiles profiles;
    private final RuneCatalog runes;
    private final JdbcTemplate jdbc;
    private final String patch;
    private final String outPath;
    private final com.ornnplanner.arena.league.LeagueService league;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "respostas");
        t.setDaemon(true);
        return t;
    });

    public ResponseService(@Value("${planner.seed.responses:classpath:seed/respostas_candidatas_7_3h.yml}") Resource file,
                           @Value("${planner.responses-path:./src/main/resources/seed/respostas_7_3h.yml}") String outPath,
                           ThreatProfileService threats, StyleService styles, @Lazy PurposeService purposes,
                           ChampionProfiles profiles, RuneCatalog runes, JdbcTemplate jdbc,
                           @Lazy com.ornnplanner.arena.league.LeagueService league) {
        this.league = league;
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.threats = threats;
        this.styles = styles;
        this.purposes = purposes;
        this.profiles = profiles;
        this.runes = runes;
        this.jdbc = jdbc;
        this.patch = threats.patch();
        this.outPath = outPath;
    }

    public Map<String, Object> seed() {
        return seed;
    }

    // ------------------------------------------------------------------ the candidates

    /** A response as applied to my slot: a page, a spell or an item swap (null fields stay). */
    public static class Candidate {
        public String key;
        public String kind;
        public String name;
        public String nameEn;
        public String keystone;
        public String secondary;
        public String spell;
        /** bota: the stat; item: the stat or the combat effect. */
        public String stat;
        public String effect;
        /** Fixed item by name (the user's case). */
        public String itemName;
    }

    /** The candidates for my champion in a style (pages and spells resolved; items resolved on the held items). */
    @SuppressWarnings("unchecked")
    public List<Candidate> candidates(String champion, StyleService.Style style) {
        List<Candidate> out = new ArrayList<>();
        Object list = seed.get("candidatas");
        if (!(list instanceof List)) {
            return out;
        }
        Map<String, Double> keystones = new LinkedHashMap<>();
        Map<String, Double> seconds = new LinkedHashMap<>();
        styles.knownPages(champion, keystones, seconds, new LinkedHashMap<>());
        for (Object o : (List<Object>) list) {
            Map<String, Object> c = ThreatProfileModel.map(o);
            String kind = String.valueOf(c.get("tipo"));
            int max = (int) ThreatProfileModel.num(c.get("maximo"), 3);
            String key = String.valueOf(c.get("chave"));
            switch (kind) {
                case "essencial": {
                    Set<String> pick = new LinkedHashSet<>();
                    Map<String, Object> windows = ThreatProfileModel.map(styles.plans().seed().get("pagina_por_janela"));
                    for (Object w : windows.values()) {
                        pick.addAll(styles.plans().keystonesWith(String.valueOf(w)));
                    }
                    keystones.entrySet().stream().sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                            .forEach(e -> pick.add(e.getKey()));
                    int n = 0;
                    for (String k : pick) {
                        if (k == null || k.equals(style.keystone) || !styles.plans().isKeystone(k) || n >= max) {
                            continue;
                        }
                        Candidate x = new Candidate();
                        x.key = key + ":" + k;
                        x.kind = kind;
                        x.name = k;
                        x.nameEn = k;
                        x.keystone = k;
                        out.add(x);
                        n++;
                    }
                    break;
                }
                case "secundaria": {
                    int n = 0;
                    for (Map.Entry<String, Double> e : seconds.entrySet().stream()
                            .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).toArray(Map.Entry[]::new)) {
                        if (e.getKey() == null || e.getKey().equals(style.secondary) || n >= max) {
                            continue;
                        }
                        Candidate x = new Candidate();
                        x.key = key + ":" + e.getKey();
                        x.kind = kind;
                        x.name = e.getKey();
                        x.nameEn = e.getKey();
                        x.secondary = e.getKey();
                        out.add(x);
                        n++;
                    }
                    break;
                }
                case "feitico": {
                    List<String> mine = league.base(champion).spells == null ? List.of() : league.base(champion).spells;
                    for (RuneCatalog.Spell sp : runes.catalog().spells) {
                        if (sp.maps != null && !sp.maps.contains("Rift") || mine.contains(sp.name)) {
                            continue;
                        }
                        Candidate x = new Candidate();
                        x.key = key + ":" + sp.name;
                        x.kind = kind;
                        x.name = sp.name;
                        x.nameEn = sp.name;
                        x.spell = sp.name;
                        out.add(x);
                    }
                    break;
                }
                case "bota":
                case "item": {
                    Candidate x = new Candidate();
                    x.key = key;
                    x.kind = kind;
                    x.name = String.valueOf(c.getOrDefault("nome", key));
                    x.nameEn = String.valueOf(c.getOrDefault("nome_en", x.name));
                    x.stat = (String) c.get("status");
                    x.effect = (String) c.get("efeito");
                    out.add(x);
                    break;
                }
                default:
            }
        }
        return out;
    }

    /** Applies a response to my slot; returns the item put in (null for pages and spells, or when none fits). */
    public PurposeModel.Item apply(Candidate c, ArenaSetup.Slot me) {
        if (c == null) {
            return null;
        }
        BuildData.Build b = me.build;
        if (c.keystone != null) {
            b.runePage.keystone = c.keystone;
        }
        if (c.secondary != null) {
            b.runePage.secondaryRune = c.secondary;
        }
        if (c.spell != null) {
            List<String> sp = b.spells == null ? new ArrayList<>() : new ArrayList<>(b.spells);
            if (sp.contains(c.spell)) {
                return null;
            }
            if (sp.size() >= 2) {
                sp.set(1, c.spell);
            } else {
                sp.add(c.spell);
            }
            b.spells = sp;
        }
        if (c.kind.equals("bota") || c.kind.equals("item") || c.itemName != null) {
            return swapItem(c, me);
        }
        return null;
    }

    /** The item swap of a response on the held items (boots for boots; else the first finished item, or the dearest). */
    PurposeModel.Item swapItem(Candidate c, ArenaSetup.Slot me) {
        Map<Long, PurposeModel.Item> shop = new LinkedHashMap<>();
        purposes.shop().forEach(it -> shop.put(it.id, it));
        List<Long> held = me.holdItems == null ? new ArrayList<>() : new ArrayList<>(me.holdItems);
        PurposeModel.Item pick = null;
        if (c.itemName != null) {
            pick = shop.values().stream().filter(it -> it.name.equals(c.itemName)).findFirst().orElse(null);
        } else {
            Map<String, Double> price = purposes.prices();
            Map<String, Double> mine = new LinkedHashMap<>();
            for (Long id : held) {
                PurposeModel.Item it = shop.get(id);
                if (it != null) {
                    it.stats.forEach((k, v) -> mine.merge(k, v * price.getOrDefault(k, 0.0), Double::sum));
                }
            }
            boolean boots = c.kind.equals("bota");
            double best = Double.NEGATIVE_INFINITY;
            for (PurposeModel.Item it : shop.values()) {
                if (boots ? !it.boots : !it.finished) {
                    continue;
                }
                if (c.effect != null && !it.effects.contains(c.effect)) {
                    continue;
                }
                double own = c.stat == null ? 0 : it.stats.getOrDefault(c.stat, 0.0) * price.getOrDefault(c.stat, 0.0);
                if (c.stat != null && own <= 0) {
                    continue;
                }
                double like = 0;
                for (Map.Entry<String, Double> e : it.stats.entrySet()) {
                    if (mine.containsKey(e.getKey())) {
                        like += e.getValue() * price.getOrDefault(e.getKey(), 0.0);
                    }
                }
                // boots: the most of the stat; items: the stat's gold, then the likeness to the held items
                double score = boots ? own * 1e6 - it.cost : own + like - 1e-3 * it.cost;
                if (score > best || (score == best && pick != null && it.id < pick.id)) {
                    best = score;
                    pick = it;
                }
            }
        }
        if (pick == null) {
            return null;
        }
        if (held.contains(pick.id)) {
            return null;
        }
        int at = -1;
        if (pick.boots) {
            for (int i = 0; i < held.size(); i++) {
                PurposeModel.Item it = shop.get(held.get(i));
                if (it != null && it.boots) {
                    at = i;
                }
            }
        } else {
            for (int i = 0; i < held.size() && at < 0; i++) {
                PurposeModel.Item it = shop.get(held.get(i));
                if (it != null && it.finished) {
                    at = i;
                }
            }
            if (at < 0) {
                int dear = -1;
                for (int i = 0; i < held.size(); i++) {
                    PurposeModel.Item it = shop.get(held.get(i));
                    if (it != null && !it.boots && (dear < 0 || it.cost > shop.get(held.get(dear)).cost)) {
                        dear = i;
                    }
                }
                at = dear;
            }
        }
        if (at >= 0) {
            held.set(at, pick.id);
        } else {
            held.add(pick.id);
        }
        me.holdItems = held;
        return pick;
    }

    // ------------------------------------------------------------------ the pairs and the fights

    /** One response fight (or the base, response == null) of a pair at a seed. */
    public static class Fight {
        public ThreatProfileService.Spec spec;
        public Candidate response;
        public String key;
        /** The user's case: several responses together (a combination's parts), else null. */
        public List<Candidate> together;
    }

    /** The lane champions of the experiment (the part 2 fixed opponents of each lane). */
    @SuppressWarnings("unchecked")
    public Map<String, List<String>> lanes() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        ThreatProfileModel.map(threats.seed().get("oponentes")).forEach((lane, v) -> {
            List<String> l = new ArrayList<>();
            if (v instanceof List) {
                ((List<Object>) v).forEach(x -> l.add(String.valueOf(x)));
            }
            out.put(lane, l);
        });
        return out;
    }

    /** The likeliest style of a champion in a lane (the likeliest in another lane, moved, when none is there). */
    public StyleService.Style styleIn(String champion, String lane) {
        List<StyleService.Style> all = styles.styles(champion);
        for (StyleService.Style s : all) {
            if (lane.equals(s.lane)) {
                return s;
            }
        }
        if (all.isEmpty()) {
            return null;
        }
        StyleService.Style s = JSON.convertValue(all.get(0), StyleService.Style.class);
        s.lane = lane;
        s.key = lane + s.key.substring(s.key.indexOf('|'));
        return s;
    }

    /** The fights of the experiment in a budget: every ordered pair of a lane, the base and each response, by seed. */
    public List<Fight> fights(String budget, String onlyLane) {
        Map<String, Object> exp = ThreatProfileModel.map(seed.get("experimento"));
        String phase = String.valueOf(exp.getOrDefault("fase", "rota_fim"));
        int seeds = (int) ThreatProfileModel.num(ThreatProfileModel.map(exp.get("sementes")).get(budget), 2);
        List<Fight> out = new ArrayList<>();
        lanes().forEach((lane, champs) -> {
            if (onlyLane != null && !onlyLane.equals(lane)) {
                return;
            }
            for (String me : champs) {
                StyleService.Style style = styleIn(me, lane);
                if (style == null) {
                    continue;
                }
                List<Candidate> cands = candidates(me, style);
                for (String opp : champs) {
                    if (opp.equals(me)) {
                        continue;
                    }
                    for (int i = 0; i < seeds; i++) {
                        ThreatProfileService.Spec sp = threats.spec(me, style, phase, "rota", opp, i);
                        out.add(fight(sp, null, null));
                        for (Candidate c : cands) {
                            out.add(fight(sp, c, null));
                        }
                    }
                }
            }
        });
        return out;
    }

    Fight fight(ThreatProfileService.Spec sp, Candidate c, List<Candidate> together) {
        Fight f = new Fight();
        f.spec = sp;
        f.response = c;
        f.together = together;
        f.key = ThreatProfileService.sha(RULES + "|" + sp.key + "|" + (c == null ? BASE : c.key));
        return f;
    }

    /** Runs and keeps one fight. */
    Map<String, Double> run(Fight f) {
        PurposeModel.Item[] put = new PurposeModel.Item[1];
        Consumer<ArenaSetup.Slot> change = me -> {
            if (f.together != null) {
                for (Candidate c : f.together) {
                    PurposeModel.Item it = apply(c, me);
                    if (it != null) {
                        put[0] = it;
                    }
                }
            } else {
                put[0] = apply(f.response, me);
            }
        };
        Map<String, Double> m = new LinkedHashMap<>(threats.duel(f.spec, f.response == null && f.together == null ? null : change));
        if (put[0] != null) {
            m.put("item_id", (double) put[0].id);
            m.put("item_custo", (double) put[0].cost);
        }
        try {
            jdbc.update("INSERT OR REPLACE INTO resposta_luta (patch, chave, campeao, estilo, oponente, resposta, semente, medidas, criado_em)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", patch, f.key, f.spec.champion, f.spec.style.key, f.spec.opponent,
                    f.response == null ? BASE : f.response.key, f.spec.seed, JSON.writeValueAsString(m), Instant.now().toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return m;
    }

    /** The kept fights (key -> measures). */
    public Map<String, Map<String, Double>> kept() {
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT chave, medidas FROM resposta_luta WHERE patch = ?", patch)) {
            try {
                out.put(String.valueOf(row.get("chave")), JSON.readValue(String.valueOf(row.get("medidas")),
                        new TypeReference<LinkedHashMap<String, Double>>() { }));
            } catch (IOException e) {
                // fought again
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ batches

    public static class Job {
        public long id;
        public String state = "rodando";
        public String step;
        public String budget;
        public int done;
        public int total;
        public int kept;
        public int failed;
        public double seconds;
        public String error;
        public volatile boolean stop;
    }

    public Map<String, Object> estimate(String budget) {
        List<Fight> fs = fights(budget, null);
        Map<String, Map<String, Double>> have = kept();
        long missing = fs.stream().filter(f -> !have.containsKey(f.key)).count();
        double per = ThreatProfileModel.num(ThreatProfileModel.map(seed.get("experimento")).get("segundos_por_luta"), 0.8);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("orcamento", budget);
        out.put("lutas", fs.size());
        out.put("faltam", missing);
        out.put("segundos", Math.round(missing * per / threads()));
        return out;
    }

    private static int threads() {
        return Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
    }

    public Job start(String budget) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        j.budget = budget;
        jobs.put(j.id, j);
        runner.submit(() -> runJob(j));
        return j;
    }

    public Job job(long id) {
        return jobs.get(id);
    }

    public List<Job> jobs() {
        return new ArrayList<>(jobs.values());
    }

    public void stop(long id) {
        Job j = jobs.get(id);
        if (j != null) {
            j.stop = true;
        }
    }

    /** The opponents' profiles first (part 2, fast budget, likeliest style), then the missing response fights. */
    public void runJob(Job j) {
        long t0 = System.nanoTime();
        try {
            j.step = "perfis";
            Set<String> champs = new LinkedHashSet<>();
            lanes().values().forEach(champs::addAll);
            if (seed.get("caso_usuario") != null) {
                Map<String, Object> uc = ThreatProfileModel.map(seed.get("caso_usuario"));
                for (String k : List.of("meus", "adversarios")) {
                    if (uc.get(k) instanceof List) {
                        ((List<?>) uc.get(k)).forEach(x -> champs.add(String.valueOf(x)));
                    }
                }
            }
            for (String c : champs) {
                if (j.stop) {
                    break;
                }
                threats.runNow(c, "rapido", true);
            }
            j.step = "respostas";
            List<Fight> todo = new ArrayList<>();
            Map<String, Map<String, Double>> have = kept();
            List<Fight> all = new ArrayList<>(fights(j.budget, null));
            all.addAll(userCaseFights(j.budget));
            Set<String> seen = new java.util.HashSet<>();
            for (Fight f : all) {
                if (!seen.add(f.key)) {
                    continue;
                }
                if (have.containsKey(f.key)) {
                    j.kept++;
                } else {
                    todo.add(f);
                }
            }
            j.total = todo.size();
            ExecutorService pool = Executors.newFixedThreadPool(threads(), r -> {
                Thread t = new Thread(r, "resposta-luta");
                t.setDaemon(true);
                return t;
            });
            AtomicInteger done = new AtomicInteger();
            AtomicInteger failed = new AtomicInteger();
            List<Future<?>> fs = new ArrayList<>();
            for (Fight f : todo) {
                fs.add(pool.submit(() -> {
                    if (j.stop) {
                        return;
                    }
                    try {
                        run(f);
                    } catch (RuntimeException e) {
                        failed.incrementAndGet();
                    }
                    j.done = done.incrementAndGet();
                    j.failed = failed.get();
                }));
            }
            for (Future<?> f : fs) {
                try {
                    f.get();
                } catch (Exception e) {
                    failed.incrementAndGet();
                }
            }
            pool.shutdown();
            j.failed = failed.get();
            if (!j.stop) {
                j.step = "receita";
                writeRecipe(j.budget);
            }
            j.state = j.stop ? "parado" : "pronto";
        } catch (RuntimeException e) {
            j.state = "erro";
            j.error = e.getMessage();
        }
        j.seconds = (System.nanoTime() - t0) / 1e9;
    }

    // ------------------------------------------------------------------ the recipe

    /** Rodada 39: a lane phase's keys as the conditions compare them: its labels, then its damage type. */
    public static List<String> keysOf(ThreatProfileModel.Phase lanes) {
        List<String> out = new ArrayList<>();
        if (lanes != null) {
            lanes.labels.forEach(l -> out.add(l.key));
            if (lanes.damageType != null) {
                out.add(lanes.damageType);
            }
        }
        return out;
    }

    /** The opponent's profile keys: its lane labels and its damage type (part 2, likeliest style). */
    public List<String> profileOf(String opponent) {
        // Rodada 39: the tag beside the portraits is this same profile, already computed: never a second time
        ThreatProfileService.Tag tag = threats.tagIfFresh(opponent);
        if (tag != null) {
            return keysOf(tag.lanes);
        }
        List<String> out = new ArrayList<>();
        try {
            ThreatProfileService.ChampionThreat ct = threats.profile(opponent);
            if (ct.profile != null && ct.profile.lanes != null) {
                ct.profile.lanes.labels.forEach(l -> out.add(l.key));
                if (ct.profile.lanes.damageType != null) {
                    out.add(ct.profile.lanes.damageType);   // the damage type in the seed's words ("físico + mágico")
                }
            }
        } catch (RuntimeException e) {
            // no profile: no pair
        }
        return out;
    }

    /** My group: class, purpose and plan. */
    public String groupOf(String champion, StyleService.Style s) {
        ChampionProfiles.Profile p = profiles.of(champion);
        String cls = p == null || p.mainClasses.isEmpty() ? "?" : p.mainClasses.get(0);
        return cls + " · " + s.purposeName + " · " + s.planName;
    }

    /** The pairs' deltas of the kept fights (response minus base, means over the seeds). */
    public List<ResponseModel.Pair> pairs(String budget) {
        Map<String, Map<String, Double>> have = kept();
        Map<String, List<String>> profileCache = new LinkedHashMap<>();
        Map<String, ResponseModel.Pair> by = new LinkedHashMap<>();
        Map<String, int[]> counts = new LinkedHashMap<>();
        Map<String, Map<String, Double>> baseBy = new LinkedHashMap<>();
        List<Fight> fs = fights(budget, null);
        for (Fight f : fs) {
            if (f.response == null && have.containsKey(f.key)) {
                baseBy.put(f.spec.key, have.get(f.key));
            }
        }
        for (Fight f : fs) {
            if (f.response == null || !have.containsKey(f.key) || !baseBy.containsKey(f.spec.key)) {
                continue;
            }
            Map<String, Double> r = have.get(f.key);
            Map<String, Double> b = baseBy.get(f.spec.key);
            String pk = f.spec.champion + "|" + f.spec.opponent + "|" + f.response.key;
            ResponseModel.Pair p = by.computeIfAbsent(pk, k -> {
                ResponseModel.Pair x = new ResponseModel.Pair();
                x.me = f.spec.champion;
                x.opponent = f.spec.opponent;
                x.group = groupOf(f.spec.champion, f.spec.style);
                x.profile = profileCache.computeIfAbsent(f.spec.opponent, this::profileOf);
                x.response = f.response.key;
                x.responseName = f.response.name;
                return x;
            });
            counts.computeIfAbsent(pk, k -> new int[1])[0]++;
            add(p.delta, ResponseModel.POINTS, 50 * (num(r, "margem") - num(b, "margem")));
            for (String m : List.of("venceu", "vida_final", "primeiro_abate")) {
                add(p.delta, m, num(r, m) - num(b, m));
            }
        }
        by.forEach((k, p) -> {
            int n = counts.get(k)[0];
            p.delta.replaceAll((m, v) -> ThreatProfileModel.round(v / n));
        });
        List<ResponseModel.Pair> out = new ArrayList<>();
        by.values().forEach(p -> {
            if (!p.profile.isEmpty()) {
                out.add(p);
            }
        });
        return out;
    }

    private static void add(Map<String, Double> m, String k, double v) {
        m.merge(k, v, Double::sum);
    }

    private static double num(Map<String, Double> m, String k) {
        Double v = m.get(k);
        return v == null ? 0 : v;
    }

    /** The recipe of the kept fights (every entry with its verdict). */
    public List<ResponseModel.Entry> recipe(String budget) {
        return ResponseModel.aggregate(ThreatProfileModel.map(seed.get("receita")), pairs(budget));
    }

    /** Writes the generated file (keeps its hand-written part); returns its path. */
    /** Part 5: the recipe as last written (the file writeRecipe keeps), else the seed's copy; never measured again here. */
    public List<ResponseModel.Entry> written() {
        try {
            Path p = Paths.get(outPath);
            if (!Files.exists(p)) {
                p = Paths.get("./data/respostas_" + patch.replace('.', '_') + ".yml");
            }
            if (Files.exists(p)) {
                return ResponseModel.read(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
            }
            try (InputStream in = getClass().getResourceAsStream("/seed/respostas_" + patch.replace('.', '_') + ".yml")) {
                return in == null ? List.of() : ResponseModel.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            return List.of();
        }
    }

    public String writeRecipe(String budget) {
        List<ResponseModel.Entry> es = recipe(budget);
        Path p = Paths.get(outPath);
        if (p.getParent() != null && !Files.isDirectory(p.getParent())) {
            p = Paths.get("./data/respostas_" + patch.replace('.', '_') + ".yml");
        }
        try {
            String previous = Files.exists(p) ? new String(Files.readAllBytes(p), StandardCharsets.UTF_8) : null;
            Files.createDirectories(p.toAbsolutePath().getParent());
            Files.write(p, ResponseModel.write(patch, LocalDate.now().toString(), ThreatProfileModel.map(seed.get("receita")), es, previous)
                    .getBytes(StandardCharsets.UTF_8));
            return p.toString();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot write " + p + ": " + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------ the user's case

    /** The user's case fights: each of `meus` against each of `adversarios` in the case's lane, base, the combination and each part. */
    @SuppressWarnings("unchecked")
    public List<Fight> userCaseFights(String budget) {
        List<Fight> out = new ArrayList<>();
        Map<String, Object> uc = ThreatProfileModel.map(seed.get("caso_usuario"));
        if (uc.isEmpty()) {
            return out;
        }
        Map<String, Object> exp = ThreatProfileModel.map(seed.get("experimento"));
        String phase = String.valueOf(exp.getOrDefault("fase", "rota_fim"));
        int seeds = (int) ThreatProfileModel.num(ThreatProfileModel.map(exp.get("sementes")).get(budget), 2);
        String lane = String.valueOf(uc.get("rota"));
        List<Candidate> parts = userCaseParts(uc);
        for (Object me : uc.get("meus") instanceof List ? (List<Object>) uc.get("meus") : List.of()) {
            StyleService.Style style = styleIn(String.valueOf(me), lane);
            if (style == null) {
                continue;
            }
            for (Object opp : uc.get("adversarios") instanceof List ? (List<Object>) uc.get("adversarios") : List.of()) {
                if (opp.equals(me)) {
                    continue;
                }
                for (int i = 0; i < seeds; i++) {
                    ThreatProfileService.Spec sp = threats.spec(String.valueOf(me), style, phase, "rota", String.valueOf(opp), i);
                    out.add(fight(sp, null, null));
                    Candidate all = new Candidate();
                    all.key = "caso_usuario";
                    all.kind = "combinacao";
                    all.name = String.join(" + ", parts.stream().map(c -> c.name).toArray(String[]::new));
                    all.nameEn = all.name;
                    out.add(fight(sp, all, parts));
                    for (Candidate c : parts) {
                        out.add(fight(sp, c, null));
                    }
                }
            }
        }
        return out;
    }

    private List<Candidate> userCaseParts(Map<String, Object> uc) {
        List<Candidate> parts = new ArrayList<>();
        if (uc.get("pagina") != null) {
            Candidate c = new Candidate();
            c.key = "caso:pagina";
            c.kind = "essencial";
            c.name = String.valueOf(uc.get("pagina"));
            c.keystone = c.name;
            parts.add(c);
        }
        if (uc.get("efeito") != null) {
            Candidate c = new Candidate();
            c.key = "caso:efeito";
            c.kind = "item";
            c.effect = String.valueOf(uc.get("efeito"));
            c.name = "item com " + c.effect;
            parts.add(c);
        }
        if (uc.get("bota") != null) {
            Candidate c = new Candidate();
            c.key = "caso:bota";
            c.kind = "bota";
            c.itemName = String.valueOf(uc.get("bota"));
            c.name = c.itemName;
            parts.add(c);
        }
        return parts;
    }

    /** The user's case read: per my champion and opponent profile match, the deltas of the combination and its parts. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> userCase(String budget) {
        Map<String, Object> uc = ThreatProfileModel.map(seed.get("caso_usuario"));
        Map<String, Map<String, Double>> have = kept();
        List<String> wantLabels = new ArrayList<>();
        if (uc.get("adversario_rotulos") instanceof List) {
            ((List<Object>) uc.get("adversario_rotulos")).forEach(x -> wantLabels.add(String.valueOf(x)));
        }
        String wantType = uc.get("adversario_tipo") == null ? null : threats.typeName(String.valueOf(uc.get("adversario_tipo")));
        Map<String, Map<String, Double>> base = new LinkedHashMap<>();
        List<Fight> fs = userCaseFights(budget);
        fs.forEach(f -> {
            if (f.response == null && have.containsKey(f.key)) {
                base.put(f.spec.key, have.get(f.key));
            }
        });
        Map<String, List<String>> profileCache = new LinkedHashMap<>();
        // response -> [all pairs, matching pairs] -> list of point deltas per pair (means over seeds)
        Map<String, Map<String, double[]>> perPair = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, Object> pairsOut = new LinkedHashMap<>();
        for (Fight f : fs) {
            if (f.response == null || !have.containsKey(f.key) || !base.containsKey(f.spec.key)) {
                continue;
            }
            names.put(f.response.key, f.response.name);
            String pk = f.spec.champion + " x " + f.spec.opponent;
            double d = 50 * (num(have.get(f.key), "margem") - num(base.get(f.spec.key), "margem"));
            perPair.computeIfAbsent(f.response.key, k -> new LinkedHashMap<>()).merge(pk, new double[] {d, 1},
                    (a, b) -> new double[] {a[0] + b[0], a[1] + b[1]});
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("caso", uc);
        double z = ThreatProfileModel.num(ThreatProfileModel.map(seed.get("receita")).get("z"), 1.96);
        Map<String, Object> rs = new LinkedHashMap<>();
        perPair.forEach((resp, pairs) -> {
            List<Double> all = new ArrayList<>();
            List<Double> match = new ArrayList<>();
            pairs.forEach((pk, v) -> {
                double d = v[0] / v[1];
                all.add(d);
                String opp = pk.substring(pk.indexOf(" x ") + 3);
                List<String> prof = profileCache.computeIfAbsent(opp, this::profileOf);
                if (prof.containsAll(wantLabels) && (wantType == null || prof.contains(wantType))) {
                    match.add(d);
                }
            });
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("nome", names.get(resp));
            r.put("todos", StyleRatingModel.part(all, z));
            r.put("perfil_do_caso", StyleRatingModel.part(match, z));
            rs.put(resp, r);
        });
        out.put("respostas", rs);
        Map<String, Object> profs = new LinkedHashMap<>();
        if (uc.get("adversarios") instanceof List) {
            for (Object o : (List<Object>) uc.get("adversarios")) {
                profs.put(String.valueOf(o), profileCache.computeIfAbsent(String.valueOf(o), this::profileOf));
            }
        }
        out.put("perfis_adversarios", profs);
        return out;
    }

    public String patch() {
        return patch;
    }
}
