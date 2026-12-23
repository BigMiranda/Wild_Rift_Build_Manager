package com.ornnplanner.arena.style;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.purpose.RealCaseModel;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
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
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Rodada 28, part 2: the threat profile of each game style, by phase. A fight puts the champion in the style (its page,
 * plan and posture, the items of its natural progression at the phase's minute within the archetype of the style's
 * purpose) against a fixed opponent of its lane ({@code perfis_ameaca_<patch>.yml}), measures how it delivers its damage
 * ({@code FighterStats.delivery}) and keeps the measures in table {@code perfil_luta}: a batch that stops resumes from
 * the fights already there. The labels are read from those rows ({@link ThreatProfileModel}). A champion's profile is
 * its likeliest style's.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ThreatProfileService {

    /** Goes up when a change in how a fight is built or measured makes the kept fights stale. */
    public static final int RULES = 6;   // 6: the entry and the brain of team fights (LeagueModel.FIGHT_RULES 3)
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private final Map<String, Object> seed;
    private final StyleService styles;
    private final LeagueService league;
    private final ArenaService arena;
    private final ChampionProfiles profiles;
    private final JdbcTemplate jdbc;
    private final String patch;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "perfil-ameaca");
        t.setDaemon(true);
        return t;
    });
    /** Wall seconds per fight by type, measured in this process (the estimate's source once there are some). */
    private final Map<String, double[]> clock = new ConcurrentHashMap<>();

    private final com.ornnplanner.arena.calc.BuildScore scorer;
    private final com.ornnplanner.arena.draft.MetaStats meta;
    private final com.ornnplanner.arena.purpose.PurposeService purposes;
    private final BuildRepository builds;

    public ThreatProfileService(@Value("${planner.seed.threats:classpath:seed/perfis_ameaca_7_3h.yml}") Resource file,
                                StyleService styles, @Lazy LeagueService league, ArenaService arena, ChampionProfiles profiles,
                                JdbcTemplate jdbc, com.ornnplanner.seed.ChampionCatalog champions,
                                @Lazy com.ornnplanner.arena.calc.BuildScore scorer, com.ornnplanner.arena.draft.MetaStats meta,
                                @Lazy com.ornnplanner.arena.purpose.PurposeService purposes, BuildRepository builds) {
        this.scorer = scorer;
        this.meta = meta;
        this.purposes = purposes;
        this.builds = builds;
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.styles = styles;
        this.league = league;
        this.arena = arena;
        this.profiles = profiles;
        this.jdbc = jdbc;
        this.patch = champions.patch();
    }

    public Map<String, Object> seed() {
        return seed;
    }

    public String patch() {
        return patch;
    }

    // ------------------------------------------------------------------ the fights

    /** One fight of a profile. */
    public static class Spec {
        public String champion;
        public StyleService.Style style;
        public String phase;
        public double minute;
        /** rota | dupla | equipe3 | equipe5 */
        public String type;
        public String opponent;
        public int seed;
        public String key;
    }

    /** The phases of a budget (rapido | completo), in the seed's order. */
    @SuppressWarnings("unchecked")
    public List<String> phases(String budget) {
        List<String> out = new ArrayList<>();
        ThreatProfileModel.map(seed.get("fases")).forEach((k, v) -> {
            Object b = ThreatProfileModel.map(v).get("orcamentos");
            if (!(b instanceof List) || ((List<Object>) b).contains(budget)) {
                out.add(k);
            }
        });
        return out;
    }

    /** The lane's fixed opponents (the champion itself is skipped). */
    @SuppressWarnings("unchecked")
    public List<String> opponents(String champion, String lane) {
        Object o = ThreatProfileModel.map(seed.get("oponentes")).get(lane);
        List<String> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object x : (List<Object>) o) {
                if (!String.valueOf(x).equals(champion)) {
                    out.add(String.valueOf(x));
                }
            }
        }
        return out;
    }

    /** The fights of a champion's styles in a budget ({@code top}: only its likeliest style). */
    @SuppressWarnings("unchecked")
    public List<Spec> specs(String champion, String budget, boolean top) {
        ChampionProfiles.Profile prof = profiles.of(champion);
        if (prof == null) {
            throw new IllegalArgumentException("Campeão desconhecido: " + champion + ".");
        }
        List<StyleService.Style> all = styles.styles(prof.name);
        if (top && all.size() > 1) {
            all = all.subList(0, 1);
        }
        return specs(prof, all, budget);
    }

    /** The fights of these styles of a champion in a budget. */
    @SuppressWarnings("unchecked")
    private List<Spec> specs(ChampionProfiles.Profile prof, List<StyleService.Style> all, String budget) {
        int seeds = (int) ThreatProfileModel.num(ThreatProfileModel.map(seed.get("sementes")).get(budget), 2);
        List<Spec> out = new ArrayList<>();
        for (StyleService.Style s : all) {
            for (String phase : phases(budget)) {
                Map<String, Object> ph = ThreatProfileModel.map(ThreatProfileModel.map(seed.get("fases")).get(phase));
                List<Object> types = ph.get("lutas") instanceof List ? (List<Object>) ph.get("lutas") : List.of("rota");
                for (Object type : types) {
                    for (String opp : opponents(prof.name, s.lane)) {
                        for (int i = 0; i < seeds; i++) {
                            Spec sp = new Spec();
                            sp.champion = prof.name;
                            sp.style = s;
                            sp.phase = phase;
                            sp.minute = ThreatProfileModel.num(ph.get("minuto"), 6);
                            sp.type = String.valueOf(type);
                            sp.opponent = opp;
                            sp.seed = i;
                            sp.key = key(sp);
                            out.add(sp);
                        }
                    }
                }
            }
            if (notaIn(budget)) {
                Spec sp = new Spec();
                sp.champion = prof.name;
                sp.style = s;
                sp.phase = NOTA;
                sp.minute = ThreatProfileModel.num(notaSeed().get("minuto"), 20);
                sp.type = NOTA;
                sp.opponent = "-";
                sp.seed = 0;
                sp.key = key(sp);
                out.add(sp);
            }
        }
        return out;
    }

    /** The phase and type of the style path's build score (part 3). */
    public static final String NOTA = "nota";

    private Map<String, Object> notaSeed() {
        return ThreatProfileModel.map(ThreatProfileModel.map(seed.get("efetividade")).get("nota_builds"));
    }

    @SuppressWarnings("unchecked")
    private boolean notaIn(String budget) {
        Object b = notaSeed().get("orcamentos");
        return b instanceof List && ((List<Object>) b).contains(budget);
    }

    private String key(Spec sp) {
        Map<String, Object> fp = new LinkedHashMap<>();
        fp.put("v", RULES);
        fp.put("c", sp.champion);
        fp.put("rota", sp.style.lane);
        fp.put("prop", sp.style.purpose);
        fp.put("plano", sp.style.plan);
        fp.put("ess", sp.style.keystone);
        fp.put("sec", sp.style.secondary);
        fp.put("post", sp.style.posture);
        fp.put("fase", sp.phase);
        fp.put("min", sp.minute);
        fp.put("tipo", sp.type);
        fp.put("o", sp.opponent);
        fp.put("s", sp.seed);
        fp.put("dur", seed.get("duracao"));
        fp.put("cer", seed.get("cerebro"));
        fp.put("par", seed.get("par_da_rota"));
        fp.put("eq", seed.get("equipe"));
        try {
            return sha(JSON.writeValueAsString(fp));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The fights already kept (key -> measures). */
    public Map<String, Map<String, Double>> kept(String champion) {
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT chave, medidas FROM perfil_luta WHERE patch = ? AND campeao = ?", patch, champion)) {
            try {
                out.put(String.valueOf(row.get("chave")), JSON.readValue(String.valueOf(row.get("medidas")),
                        new TypeReference<LinkedHashMap<String, Double>>() { }));
            } catch (IOException e) {
                // a row that does not read is fought again
            }
        }
        return out;
    }

    /** A fight's spec built by hand (part 4: the response experiments reuse the part 2 lane duel). */
    public Spec spec(String champion, StyleService.Style style, String phase, String type, String opponent, int seedIndex) {
        Spec sp = new Spec();
        sp.champion = champion;
        sp.style = style;
        sp.phase = phase;
        sp.minute = ThreatProfileModel.num(ThreatProfileModel.map(ThreatProfileModel.map(seed.get("fases")).get(phase)).get("minuto"), 6);
        sp.type = type;
        sp.opponent = opponent;
        sp.seed = seedIndex;
        sp.key = key(sp);
        return sp;
    }

    /** One fight run and kept. */
    Map<String, Double> fight(Spec sp) {
        if (NOTA.equals(sp.type)) {
            return scoreBuild(sp);
        }
        long t0 = System.nanoTime();
        Map<String, Double> m = duel(sp, null);
        double secs = (System.nanoTime() - t0) / 1e9;
        clock.compute(sp.type, (k, v) -> v == null ? new double[] {secs, 1} : new double[] {v[0] + secs, v[1] + 1});
        try {
            jdbc.update("INSERT OR REPLACE INTO perfil_luta (patch, chave, campeao, estilo, fase, tipo, oponente, semente, medidas, criado_em)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", patch, sp.key, sp.champion, sp.style.key, sp.phase, sp.type,
                    sp.opponent, sp.seed, JSON.writeValueAsString(m), Instant.now().toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return m;
    }

    /**
     * A fight of a spec, measured and not kept; {@code change} (null = none) edits my slot after the style's page, plan
     * and posture are set and before the fight: the part 4 responses.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Double> duel(Spec sp, java.util.function.Consumer<ArenaSetup.Slot> change) {
        String brain = String.valueOf(seed.getOrDefault("cerebro", "auto"));
        Map<String, Object> durations = ThreatProfileModel.map(seed.get("duracao"));
        LeagueModel.Bout b = new LeagueModel.Bout();
        b.player = sp.champion;
        b.opponent = sp.opponent;
        b.minute = sp.minute;
        b.seed = sp.seed;
        b.sample = Long.parseLong(sp.key.substring(0, 12), 16);
        b.archetype = archetypeOf(sp.style.purpose);
        String lane = sp.style.lane;
        String rift = "Suporte".equals(lane) ? "dragao" : RealCaseModel.riftLane(lane);
        Map<String, Object> pair = ThreatProfileModel.map(ThreatProfileModel.map(seed.get("par_da_rota")).get(lane));
        Map<String, Object> team = ThreatProfileModel.map(seed.get("equipe"));
        List<String> allies = names(team.get("aliados"), sp.champion, sp.opponent);
        List<String> enemies = names(team.get("inimigos"), sp.champion, sp.opponent);
        switch (sp.type) {
            case "rota":
                b.type = rift == null ? "aberto" : "rota";
                b.lane = rift;
                b.duration = ThreatProfileModel.num(durations.get("rota"), 30);
                break;
            case "dupla":
                b.type = "dupla";
                b.myAlly = pair.isEmpty() ? first(allies) : String.valueOf(pair.get("meu"));
                b.theirAlly = pair.isEmpty() ? first(enemies) : String.valueOf(pair.get("deles"));
                b.duration = ThreatProfileModel.num(durations.get("dupla"), 25);
                break;
            default:
                b.type = "aberto";
                b.duration = ThreatProfileModel.num(durations.get("equipe"), 25);
        }
        ArenaSetup.Scenario sc = league.scenario(b, brain);
        ArenaSetup.Slot me = sc.fighters.get(0);
        BuildData.Build build = JSON.convertValue(me.build, BuildData.Build.class);
        if (build.runePage == null) {
            build.runePage = new BuildData.RunePage();
        }
        if (sp.style.keystone != null) {
            build.runePage.keystone = sp.style.keystone;
        }
        if (sp.style.secondary != null) {
            build.runePage.secondaryRune = sp.style.secondary;
        }
        me.build = build;
        me.brain = brain;
        me.plan = sp.style.plan;
        me.style = sp.style.posture;
        me.delivery = true;
        if (change != null) {
            change.accept(me);
        }
        if ("rota".equals(sp.type) && !pair.isEmpty() && rift != null) {
            ArenaSetup.Slot opp = sc.fighters.get(1);
            ArenaSetup.Slot a = league.slot(String.valueOf(pair.get("meu")), 0, b, List.of(sp.opponent), b.sample * 31 + 3, brain);
            a.x = me.x - 80;
            a.y = me.y - 80;
            ArenaSetup.Slot e = league.slot(String.valueOf(pair.get("deles")), 1, b, List.of(sp.champion), b.sample * 31 + 4, brain);
            e.x = opp.x + 80;
            e.y = opp.y + 80;
            sc.fighters.add(a);
            sc.fighters.add(e);
        }
        if (sp.type.startsWith("equipe")) {
            int side = sp.type.endsWith("5") ? 5 : 3;
            double dist = ThreatProfileModel.num(team.get("distancia"), 700);
            double cx = me.x == null ? 4650 : me.x;
            for (int i = 0; i < side - 1 && i < allies.size(); i++) {
                ArenaSetup.Slot a = league.slot(allies.get(i), 0, b, enemies, b.sample * 13 + i, brain);
                a.x = cx - 80 - 60.0 * i;
                a.y = (i % 2 == 0 ? 1 : -1) * (150.0 + 60 * i);
                sc.fighters.add(a);
            }
            for (int i = 0; i < side - 1 && i < enemies.size(); i++) {
                ArenaSetup.Slot e = league.slot(enemies.get(i), 1, b, allies, b.sample * 17 + i, brain);
                e.x = cx + dist + 80 + 60.0 * i;
                e.y = (i % 2 == 0 ? 1 : -1) * (150.0 + 60 * i);
                sc.fighters.add(e);
            }
        }
        ArenaModel.Result r = arena.runQuiet(sc);
        ArenaModel.FighterStats f = r.fighters.get(0);
        Map<String, Double> m = new LinkedHashMap<>(f.delivery == null ? Map.of() : f.delivery);
        m.put("recebido", f.taken);
        m.put("cura_propria", f.care.healSelf);
        m.put("escudo_proprio", f.care.shieldSelf);
        m.put("cura_aliados", f.care.healAllies);
        m.put("escudo_aliados", f.care.shieldAllies);
        m.put("controle", f.events.getOrDefault("controle_causado", 0.0));
        m.put("sobreviveu", f.deathTime == null ? 1.0 : 0.0);
        m.put("venceu", r.winner == 0 ? 1.0 : 0.0);
        // part 3: the health margin (the champion's team's health share left minus the other team's) and the first kill
        double[] hp = new double[2];
        int[] count = new int[2];
        double firstKill = r.duration;
        for (int i = 0; i < Math.min(sc.fighters.size(), r.fighters.size()); i++) {
            ArenaModel.FighterStats x = r.fighters.get(i);
            int side = x.team == 0 ? 0 : 1;
            hp[side] += x.deathTime != null || x.maxHealth <= 0 ? 0 : Math.max(0, Math.min(1, x.health / x.maxHealth));
            count[side]++;
            if (side == 1 && x.deathTime != null) {
                firstKill = Math.min(firstKill, x.deathTime);
            }
        }
        m.put("vida_final", f.deathTime != null || f.maxHealth <= 0 ? 0.0 : ThreatProfileModel.round(f.health / f.maxHealth));
        m.put("margem", ThreatProfileModel.round(hp[0] / Math.max(1, count[0]) - hp[1] / Math.max(1, count[1])));
        m.put("empate", r.winner < 0 ? 1.0 : 0.0);
        m.put("primeiro_abate", ThreatProfileModel.round(firstKill));
        return m;
    }

    /**
     * The robust build score (nota_builds) of the style's path: the base build with the style's page, holding the natural
     * progression's items up to the seed's minute within the archetype of the style's purpose.
     */
    Map<String, Double> scoreBuild(Spec sp) {
        long t0 = System.nanoTime();
        BuildData.Build b = JSON.convertValue(league.base(sp.champion), BuildData.Build.class);
        b.id = null;
        b.name = sp.champion + " · " + sp.style.name;
        if (b.runePage == null) {
            b.runePage = new BuildData.RunePage();
        }
        if (sp.style.keystone != null) {
            b.runePage.keystone = sp.style.keystone;
        }
        if (sp.style.secondary != null) {
            b.runePage.secondaryRune = sp.style.secondary;
        }
        List<String> enemies = names(ThreatProfileModel.map(seed.get("equipe")).get("inimigos"), sp.champion);
        List<Long> items = league.items(sp.champion, sp.minute, enemies, Long.parseLong(sp.key.substring(0, 12), 16),
                archetypeOf(sp.style.purpose));
        b.steps = new ArrayList<>();
        for (Long id : items) {
            BuildData.Step st = new BuildData.Step();
            st.itemId = id;
            b.steps.add(st);
        }
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("itens", (double) items.size());
        if (!items.isEmpty()) {
            com.ornnplanner.arena.calc.BuildScore.Robust rob = scorer.robust(b, null, com.ornnplanner.arena.calc.BuildScore.Options.quick());
            m.put("nota", ThreatProfileModel.round(rob.total));
            m.put("media", ThreatProfileModel.round(rob.mean));
            m.put("p20", ThreatProfileModel.round(rob.p20));
        }
        double secs = (System.nanoTime() - t0) / 1e9;
        clock.compute(NOTA, (k, v) -> v == null ? new double[] {secs, 1} : new double[] {v[0] + secs, v[1] + 1});
        try {
            jdbc.update("INSERT OR REPLACE INTO perfil_luta (patch, chave, campeao, estilo, fase, tipo, oponente, semente, medidas, criado_em)"
                    + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", patch, sp.key, sp.champion, sp.style.key, sp.phase, sp.type,
                    sp.opponent, sp.seed, JSON.writeValueAsString(m), Instant.now().toString());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return m;
    }

    /** The archetype of a purpose (the first one the purposes' seed maps to it), for the progression. */
    @SuppressWarnings("unchecked")
    private String archetypeOf(String purpose) {
        Map<String, Object> arch = ThreatProfileModel.map(styles.purposeSeed().get("arquetipos"));
        for (Map.Entry<String, Object> e : arch.entrySet()) {
            if (String.valueOf(e.getValue()).equals(purpose)) {
                return e.getKey();
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<String> names(Object o, String... skip) {
        List<String> out = new ArrayList<>();
        if (o instanceof List) {
            for (Object x : (List<Object>) o) {
                String n = String.valueOf(x);
                if (!List.of(skip).contains(n) && !out.contains(n)) {
                    out.add(n);
                }
            }
        }
        return out;
    }

    private static String first(List<String> l) {
        return l.isEmpty() ? null : l.get(0);
    }

    // ------------------------------------------------------------------ the estimate and the batches

    /** Fights to run and the time they would take (s), for the champions in a budget. */
    public Map<String, Object> estimate(List<String> champions, String budget, boolean top) {
        int total = 0;
        int missing = 0;
        double seconds = 0;
        Map<String, Object> per = new LinkedHashMap<>();
        for (String c : champions) {
            List<Spec> sp = specs(c, budget, top);
            Map<String, Map<String, Double>> have = kept(profiles.of(c).name);
            int miss = 0;
            for (Spec s : sp) {
                if (!have.containsKey(s.key)) {
                    miss++;
                    seconds += secondsOf(s.type);
                }
            }
            total += sp.size();
            missing += miss;
            per.put(profiles.of(c).name, Map.of("lutas", sp.size(), "faltam", miss));
        }
        int threads = threads();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("orcamento", budget);
        out.put("lutas", total);
        out.put("faltam", missing);
        out.put("segundos", Math.round(seconds / threads));
        out.put("linhas", threads);
        out.put("por_campeao", per);
        out.put("fonte_tempo", clock.isEmpty() ? "estimativa do seed (segundos_por_luta)" : "média medida neste processo");
        return out;
    }

    private double secondsOf(String type) {
        String k = type.startsWith("equipe") ? "equipe" : type;
        double[] c = clock.get(type);
        if (c != null && c[1] > 0) {
            return c[0] / c[1];
        }
        return ThreatProfileModel.num(ThreatProfileModel.map(seed.get("segundos_por_luta")).get(k), 1);
    }

    private static int threads() {
        return Math.max(1, Math.min(Runtime.getRuntime().availableProcessors() - 1, 8));
    }

    /** A batch running in the background. */
    public static class Job {
        public long id;
        public String state = "rodando";
        public String budget;
        public List<String> champions = new ArrayList<>();
        public int done;
        public int total;
        public int kept;
        public int failed;
        public double seconds;
        public String error;
        public volatile boolean stop;
    }

    public Job start(List<String> champions, String budget, boolean top) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        j.budget = budget;
        for (String c : champions) {
            ChampionProfiles.Profile p = profiles.of(c);
            if (p == null) {
                throw new IllegalArgumentException("Campeão desconhecido: " + c + ".");
            }
            j.champions.add(p.name);
        }
        jobs.put(j.id, j);
        runner.submit(() -> run(j, top));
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

    /** Runs the missing fights of the batch (the kept ones are skipped: a stopped batch resumes). */
    public void run(Job j, boolean top) {
        long t0 = System.nanoTime();
        try {
            List<Spec> todo = new ArrayList<>();
            for (String c : j.champions) {
                Map<String, Map<String, Double>> have = kept(c);
                for (Spec s : specs(c, j.budget, top)) {
                    if (have.containsKey(s.key)) {
                        j.kept++;
                    } else {
                        todo.add(s);
                    }
                }
            }
            // the fights first, the build scores (slow, many fights each) at the end: the profiles read sooner
            todo.sort(java.util.Comparator.comparing((Spec s) -> NOTA.equals(s.type)));
            j.total = todo.size();
            ExecutorService pool = Executors.newFixedThreadPool(threads(), r -> {
                Thread t = new Thread(r, "perfil-luta");
                t.setDaemon(true);
                return t;
            });
            AtomicInteger done = new AtomicInteger();
            AtomicInteger failed = new AtomicInteger();
            List<Future<?>> fs = new ArrayList<>();
            for (Spec s : todo) {
                fs.add(pool.submit(() -> {
                    if (j.stop) {
                        return;
                    }
                    try {
                        fight(s);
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
            j.state = j.stop ? "parado" : "pronto";
        } catch (RuntimeException e) {
            j.state = "erro";
            j.error = e.getMessage();
        }
        j.seconds = (System.nanoTime() - t0) / 1e9;
    }

    /** Runs a champion's fights now, in this thread (tests, reports). */
    public void runNow(String champion, String budget, boolean top) {
        Job j = new Job();
        j.budget = budget;
        j.champions.add(profiles.of(champion).name);
        run(j, top);
        if (j.error != null) {
            throw new IllegalStateException(j.error);
        }
    }

    // ------------------------------------------------------------------ the profiles

    /** A style's profile: its phases, read from the kept fights. */
    public static class StyleProfile {
        public StyleService.Style style;
        public List<ThreatProfileModel.Phase> phases = new ArrayList<>();
        /** The lane phases together ("rotas"), the profile the expected table compares. */
        public ThreatProfileModel.Phase lanes;
        public int fights;
        /** Part 3: effectiveness, probability, viable and the highlight. */
        public StyleRatingModel.Rating rating;
        /** The real win rate of the champion in the style's lane, from the imported meta (null without one). */
        public Double metaWin;
    }

    /** The champion's profiles: one per style, the likeliest first; plus the real matches' damage type. */
    public static class ChampionThreat {
        public String champion;
        public String patch;
        public List<StyleProfile> styles = new ArrayList<>();
        /** The likeliest style's (null with no fight yet). */
        public StyleProfile profile;
        /** The damage type in the user's real matches (the tooltips' bars), by the same rule. */
        public Map<String, Object> real;
        /** Where the probability leaned: the meta's lane shares and the saved builds by purpose. */
        public Map<String, Object> probability = new LinkedHashMap<>();
        /** Whether the 21.b calibration exists (without it the meta's win rate is only shown beside). */
        public boolean calibrated;
        public List<String> notes = new ArrayList<>();
    }

    @SuppressWarnings("unchecked")
    public ChampionThreat profile(String champion) {
        ChampionProfiles.Profile prof = profiles.of(champion);
        if (prof == null) {
            throw new IllegalArgumentException("Campeão desconhecido: " + champion + ".");
        }
        ChampionThreat out = new ChampionThreat();
        out.champion = prof.name;
        out.patch = patch;
        Map<String, Object> kit = styles.kitOf(prof.name);
        List<String> gaps = new ArrayList<>();
        if (kit != null && kit.get("lacunas") instanceof List) {
            ((List<Object>) kit.get("lacunas")).forEach(g -> gaps.add(String.valueOf(g)));
        }
        String quality = kit == null ? null : (String) kit.get("qualidade");
        // only the fights of today's rules and styles (a change of RULES, of the seed or of a style leaves old rows behind)
        List<StyleService.Style> mine = styles.styles(prof.name);
        java.util.Set<String> current = new java.util.HashSet<>();
        specs(prof, mine, "completo").forEach(s -> current.add(s.key));
        specs(prof, mine, "rapido").forEach(s -> current.add(s.key));
        Map<String, List<Map<String, Double>>> byStylePhase = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT chave, estilo, fase, medidas FROM perfil_luta WHERE patch = ? AND campeao = ? ORDER BY id", patch, prof.name)) {
            if (!current.contains(String.valueOf(row.get("chave")))) {
                continue;
            }
            try {
                Map<String, Double> m = JSON.readValue(String.valueOf(row.get("medidas")), new TypeReference<LinkedHashMap<String, Double>>() { });
                byStylePhase.computeIfAbsent(row.get("estilo") + "\u0000" + row.get("fase"), k -> new ArrayList<>()).add(m);
            } catch (IOException e) {
                // skip
            }
        }
        List<String> lanePhases = new ArrayList<>();
        for (String ph : phases("rapido")) {
            lanePhases.add(ph);
        }
        for (StyleService.Style s : mine) {
            StyleProfile sp = new StyleProfile();
            sp.style = s;
            List<Map<String, Double>> lane = new ArrayList<>();
            for (String ph : ThreatProfileModel.map(seed.get("fases")).keySet()) {
                List<Map<String, Double>> rows = byStylePhase.get(s.key + "\u0000" + ph);
                if (rows == null || rows.isEmpty()) {
                    continue;
                }
                sp.phases.add(ThreatProfileModel.read(seed, ph, ThreatProfileModel.derive(rows), rows.size(), gaps, quality));
                sp.fights += rows.size();
                if (lanePhases.contains(ph)) {
                    lane.addAll(rows);
                }
            }
            if (!lane.isEmpty()) {
                sp.lanes = ThreatProfileModel.read(seed, "rotas", ThreatProfileModel.derive(lane), lane.size(), gaps, quality);
                sp.lanes.name = "Rotas";
                sp.lanes.nameEn = "Lanes";
            }
            out.styles.add(sp);
        }
        rate(prof, out, byStylePhase);
        out.profile = out.styles.isEmpty() || out.styles.get(0).fights == 0 ? null : out.styles.get(0);
        out.real = realDamage(prof.name);
        if (out.profile == null) {
            out.notes.add("Nenhuma luta medida ainda para o estilo mais provável.");
        }
        return out;
    }

    // ------------------------------------------------------------------ part 7: the tags beside the portraits

    /** A style in a tag: what it is and how it rates, never where its page came from (the user's own counts). */
    public static class TagStyle {
        public String key;
        public String name;
        public String lane;
        public String purpose;
        public String purposeName;
        public String plan;
        public String planName;
        public String keystone;
        public String posture;
        public boolean viable;
        public String highlight;
        public String why;
        public String whyEn;
        public StyleRatingModel.Part effectiveness;
        public double probability;
        /** The style's lane profile (labels and damage type). */
        public ThreatProfileModel.Phase lanes;
    }

    /**
     * Part 7: a champion's tag, the likeliest style's profile (the lanes' labels and damage type) with its phases and
     * the styles in short. Only what the Arena measured and the seed say: nothing of the user's real matches.
     */
    public static class Tag {
        public String champion;
        public String patch;
        public String style;
        public String styleKey;
        public String lane;
        public String plan;
        public String planName;
        public ThreatProfileModel.Phase lanes;
        public List<ThreatProfileModel.Phase> phases = new ArrayList<>();
        public List<TagStyle> styles = new ArrayList<>();
    }

    private final Map<String, Object[]> tagCache = new ConcurrentHashMap<>();
    private static final long TAG_TTL_MS = 30 * 60_000L;
    private volatile boolean tagsWarm;

    /**
     * The tags of every profiled champion, computed once in the background after the start (a profile takes about a
     * second): the screens find them cached, and the draft reads them only once ready ({@link #tagsIfReady}).
     */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void warmTags() {
        Thread t = new Thread(() -> {
            try {
                tags(null);
            } catch (RuntimeException e) {
                // a profile that fails stays out; the screens ask again
            }
            tagsWarm = true;
        }, "perfis-etiquetas");
        t.setDaemon(true);
        t.start();
    }

    /**
     * The cached tags once the warm-up ended (null before): what the draft reads, never computing on the way. Until
     * then the counter-pick reads no profile, as with the mechanics.
     */
    public Map<String, Tag> tagsIfReady() {
        if (!tagsWarm) {
            return null;
        }
        Map<String, Tag> out = new java.util.TreeMap<>();
        tagCache.forEach((k, v) -> {
            if (v[2] != null) {
                out.put(k, (Tag) v[2]);
            }
        });
        return out;
    }

    /** Rodada 39: a champion's tag when it is cached and still fresh (null otherwise: nothing is computed). */
    Tag tagIfFresh(String champion) {
        ChampionProfiles.Profile prof = champion == null ? null : profiles.of(champion);
        Object[] hit = prof == null ? null : tagCache.get(prof.name);
        return hit != null && System.currentTimeMillis() - (long) hit[1] < TAG_TTL_MS ? (Tag) hit[2] : null;
    }

    /** The champions with a fight kept in this patch, in name order. */
    public List<String> profiled() {
        return jdbc.queryForList("SELECT DISTINCT campeao FROM perfil_luta WHERE patch = ? ORDER BY campeao", String.class, patch);
    }

    /**
     * The tags of some champions (all profiled when empty); a champion with no fight measured has none. Cached by
     * champion until the kept fights change or 10 minutes pass (the styles lean on the saved builds).
     */
    public Map<String, Tag> tags(List<String> champions) {
        List<String> have = profiled();
        List<String> names = champions == null || champions.isEmpty() ? have : champions;
        Map<String, Object> stamp = jdbc.queryForMap("SELECT COUNT(*) AS n, COALESCE(MAX(id), 0) AS m FROM perfil_luta WHERE patch = ?", patch);
        String version = stamp.get("n") + ":" + stamp.get("m");
        long now = System.currentTimeMillis();
        Map<String, Tag> out = new LinkedHashMap<>();
        for (String name : new LinkedHashSet<>(names)) {
            ChampionProfiles.Profile prof = name == null ? null : profiles.of(name);
            if (prof == null || !have.contains(prof.name)) {
                continue;   // no fight kept: no tag (and no profile computed for nothing)
            }
            Object[] hit = tagCache.get(prof.name);
            Tag tag;
            if (hit != null && version.equals(hit[0]) && now - (long) hit[1] < TAG_TTL_MS) {
                tag = (Tag) hit[2];
            } else {
                tag = tagOf(profile(prof.name));
                tagCache.put(prof.name, new Object[] {version, now, tag});
            }
            if (tag != null) {
                out.put(name, tag);
            }
        }
        return out;
    }

    /** A profile in short (null with no fight measured). */
    public static Tag tagOf(ChampionThreat ct) {
        if (ct == null || ct.profile == null) {
            return null;
        }
        Tag t = new Tag();
        t.champion = ct.champion;
        t.patch = ct.patch;
        StyleService.Style top = ct.profile.style;
        t.style = top.name;
        t.styleKey = top.key;
        t.lane = top.lane;
        t.plan = top.plan;
        t.planName = top.planName;
        t.lanes = ct.profile.lanes;
        t.phases = ct.profile.phases;
        for (StyleProfile sp : ct.styles) {
            TagStyle ts = new TagStyle();
            ts.key = sp.style.key;
            ts.name = sp.style.name;
            ts.lane = sp.style.lane;
            ts.purpose = sp.style.purpose;
            ts.purposeName = sp.style.purposeName;
            ts.plan = sp.style.plan;
            ts.planName = sp.style.planName;
            ts.keystone = sp.style.keystone;
            ts.posture = sp.style.posture;
            ts.lanes = sp.lanes;
            if (sp.rating != null) {
                ts.viable = sp.rating.viable;
                ts.highlight = sp.rating.highlight;
                ts.why = sp.rating.why;
                ts.whyEn = sp.rating.whyEn;
                ts.effectiveness = sp.rating.effectiveness;
                ts.probability = sp.rating.probability;
            }
            t.styles.add(ts);
        }
        return t;
    }

    /** The damage type of the champion in the user's real matches: the "Dano causado" tooltip bars, by type. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> realDamage(String champion) {
        double[] sum = new double[3];
        int players = 0;
        for (Map<String, Object> row : jdbc.queryForList(
                "SELECT medidas FROM partida_importada_jogador WHERE campeao = ? AND medidas LIKE '%dicas%'", champion)) {
            try {
                Map<String, Object> m = JSON.readValue(String.valueOf(row.get("medidas")), Map.class);
                Map<String, Object> bars = ThreatProfileModel.map(ThreatProfileModel.map(ThreatProfileModel.map(m.get("dicas")).get("geral")).get("Dano causado"));
                if (!(bars.get("linhas") instanceof List)) {
                    continue;
                }
                boolean any = false;
                for (Object o : (List<Object>) bars.get("linhas")) {
                    Map<String, Object> d = ThreatProfileModel.map(ThreatProfileModel.map(o).get("dano"));
                    sum[0] += ThreatProfileModel.num(d.get("fisico"), 0);
                    sum[1] += ThreatProfileModel.num(d.get("magico"), 0);
                    sum[2] += ThreatProfileModel.num(d.get("verdadeiro"), 0);
                    any = true;
                }
                if (any) {
                    players++;
                }
            } catch (IOException | RuntimeException e) {
                // skip
            }
        }
        double total = sum[0] + sum[1] + sum[2];
        if (players == 0 || total <= 0) {
            return null;
        }
        Map<String, Double> shares = new LinkedHashMap<>();
        shares.put("fisico", ThreatProfileModel.round(sum[0] / total));
        shares.put("magico", ThreatProfileModel.round(sum[1] / total));
        shares.put("verdadeiro", ThreatProfileModel.round(sum[2] / total));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogadores", players);
        out.put("partes", shares);
        String[] t = ThreatProfileModel.damageType(seed, shares);
        out.put("tipo", t[0]);
        out.put("tipo_en", t[1]);
        return out;
    }

    /** Part 3: each style's effectiveness (the kept fights' points and build score), probability and highlight. */
    @SuppressWarnings("unchecked")
    void rate(ChampionProfiles.Profile prof, ChampionThreat out, Map<String, List<Map<String, Double>>> byStylePhase) {
        Map<String, Object> block = ThreatProfileModel.map(seed.get("efetividade"));
        Map<String, Object> parts = ThreatProfileModel.map(block.get("partes"));
        Map<String, Object> prob = ThreatProfileModel.map(block.get("probabilidade"));
        // the meta's lane shares of the champion
        Map<String, Double> laneShare = new LinkedHashMap<>();
        Map<String, Double> laneWin = new LinkedHashMap<>();
        Map<String, com.ornnplanner.arena.draft.DraftModel.Meta> m = meta.of(null).get(prof.name);
        if (m != null) {
            double sum = m.values().stream().mapToDouble(x -> x.presence).sum();
            m.forEach((lane, x) -> {
                laneShare.put(lane, sum <= 0 ? 0 : ThreatProfileModel.round(x.presence / sum));
                laneWin.put(lane, x.win);
            });
        }
        out.probability.put("meta_rotas", laneShare);
        // the saved builds of the champion, read by purpose
        Map<String, Integer> byPurpose = new java.util.TreeMap<>();
        for (BuildData.Build s : builds.findBuildSummaries()) {
            if (prof.code == null || !prof.code.equals(s.unitCode)) {
                continue;
            }
            try {
                BuildData.Build b = builds.findBuild(s.id).orElse(null);
                com.ornnplanner.arena.purpose.PurposeModel.Coherence c = b == null || b.steps.isEmpty() ? null
                        : purposes.coherence(b, null, java.util.Set.of(), false);
                if (c != null && c.purpose != null) {
                    byPurpose.merge(c.purpose, 1, Integer::sum);
                }
            } catch (RuntimeException e) {
                // a build the purpose cannot read leans nothing
            }
        }
        out.probability.put("builds_por_proposito", byPurpose);
        java.util.Set<String> stylePurposes = new LinkedHashSet<>();
        out.styles.forEach(sp -> stylePurposes.add(sp.style.purpose));
        double savedMean = stylePurposes.isEmpty() ? 0
                : stylePurposes.stream().mapToInt(p -> byPurpose.getOrDefault(p, 0)).sum() / (double) stylePurposes.size();
        String mainLane = prof.lanes.isEmpty() ? "Meio" : prof.lanes.get(0);
        List<StyleRatingModel.Input> ins = new ArrayList<>();
        for (StyleProfile sp : out.styles) {
            StyleRatingModel.Input in = new StyleRatingModel.Input();
            in.key = sp.style.key;
            in.name = sp.style.name;
            in.prior = sp.style.prior;
            if (!laneShare.isEmpty()) {
                double factor = mainLane.equals(sp.style.lane) ? ThreatProfileModel.num(prob.get("fator_rota_principal"), 1)
                        : ThreatProfileModel.num(prob.get("fator_rota_outra"), 0.4);
                in.laneLean = (laneShare.getOrDefault(sp.style.lane, 0.0) + ThreatProfileModel.num(prob.get("rota_minimo"), 0.05)) / factor;
            }
            if (!byPurpose.isEmpty()) {
                in.purposeLean = (byPurpose.getOrDefault(sp.style.purpose, 0) + 1) / (savedMean + 1);
            }
            for (Map.Entry<String, Object> e : parts.entrySet()) {
                List<Double> pts = new ArrayList<>();
                if (e.getKey().equals("nota_builds")) {
                    for (Map<String, Double> row : byStylePhase.getOrDefault(sp.style.key + "\u0000" + NOTA, List.of())) {
                        if (row.get("nota") != null) {
                            pts.add(row.get("nota"));
                        }
                    }
                } else {
                    Object phs = ThreatProfileModel.map(e.getValue()).get("fases");
                    for (Object ph : phs instanceof List ? (List<Object>) phs : List.of()) {
                        for (Map<String, Double> row : byStylePhase.getOrDefault(sp.style.key + "\u0000" + ph, List.of())) {
                            if (row.get("margem") != null) {
                                pts.add(50 + 50 * row.get("margem"));
                            }
                        }
                    }
                }
                if (!pts.isEmpty()) {
                    in.points.put(e.getKey(), pts);
                }
            }
            ins.add(in);
            sp.metaWin = laneWin.get(sp.style.lane);
        }
        List<StyleRatingModel.Rating> rs = StyleRatingModel.rate(seed, ins);
        for (int i = 0; i < rs.size(); i++) {
            out.styles.get(i).rating = rs.get(i);
        }
        out.calibrated = !jdbc.queryForList("SELECT 1 FROM aprendizado WHERE chave = 'calibracao'").isEmpty();
    }

    /**
     * The expected profiles of the seed against the measured ones: per row, the style compared (the champion's likeliest,
     * or the likeliest with the row's keystone), the measured labels of the lane phases, and whether each expected label
     * and the damage type agree.
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> expected() {
        List<Map<String, Object>> out = new ArrayList<>();
        Object list = seed.get("esperados");
        if (!(list instanceof List)) {
            return out;
        }
        Map<String, Object> labels = ThreatProfileModel.map(seed.get("rotulos"));
        for (Object o : (List<Object>) list) {
            Map<String, Object> e = ThreatProfileModel.map(o);
            String champion = String.valueOf(e.get("campeao"));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("campeao", champion);
            row.put("pagina", e.get("pagina"));
            row.put("rota", e.get("rota"));
            ChampionThreat ct;
            try {
                ct = profile(champion);
            } catch (RuntimeException ex) {
                row.put("erro", ex.getMessage());
                out.add(row);
                continue;
            }
            StyleProfile sp = null;
            for (StyleProfile s : ct.styles) {
                if (s.lanes != null && (e.get("pagina") == null || String.valueOf(e.get("pagina")).equals(s.style.keystone))
                        && (e.get("rota") == null || String.valueOf(e.get("rota")).equals(s.style.lane))) {
                    sp = s;
                    break;
                }
            }
            List<String> want = new ArrayList<>();
            if (e.get("rotulos") instanceof List) {
                ((List<Object>) e.get("rotulos")).forEach(x -> want.add(String.valueOf(x)));
            }
            List<String> wantNames = new ArrayList<>();
            for (String w : want) {
                wantNames.add(String.valueOf(ThreatProfileModel.map(labels.get(w)).getOrDefault("nome", w)));
            }
            row.put("esperado", String.join(" · ", wantNames) + (e.get("tipo") == null ? "" : " · " + typeName(String.valueOf(e.get("tipo")))));
            if (sp == null) {
                row.put("medido", null);
                row.put("concorda", null);
                out.add(row);
                continue;
            }
            row.put("estilo", sp.style.name);
            row.put("medido", sp.lanes.text);
            List<String> got = new ArrayList<>();
            sp.lanes.labels.forEach(l -> got.add(l.key));
            List<String> missing = new ArrayList<>();
            for (String w : want) {
                if (!got.contains(w)) {
                    missing.add(w);
                }
            }
            boolean typeOk = e.get("tipo") == null || typeName(String.valueOf(e.get("tipo"))).equals(sp.lanes.damageType);
            row.put("faltam", missing);
            row.put("tipo_concorda", typeOk);
            row.put("concorda", missing.isEmpty() && typeOk);
            row.put("medidas", sp.lanes.measures);
            row.put("real", ct.real);
            out.add(row);
        }
        return out;
    }

    /** "fisico + magico" of the expected table in the seed's words ("físico + mágico"). */
    @SuppressWarnings("unchecked")
    public String typeName(String keys) {
        Map<String, Object> names = ThreatProfileModel.map(ThreatProfileModel.map(seed.get("tipo_dano")).get("nomes"));
        List<String> out = new ArrayList<>();
        for (String k : keys.split("\\s*\\+\\s*")) {
            out.add(String.valueOf(names.getOrDefault(k.trim(), k.trim())));
        }
        return String.join(" + ", out);
    }

    public static String sha(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The champions of a list or, with none, those of the expected table. */
    @SuppressWarnings("unchecked")
    public List<String> expectedChampions() {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (seed.get("esperados") instanceof List) {
            for (Object o : (List<Object>) seed.get("esperados")) {
                out.add(String.valueOf(ThreatProfileModel.map(o).get("campeao")));
            }
        }
        return new ArrayList<>(out);
    }
}
