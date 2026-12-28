package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.guide.ExitQualities;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.guide.GuideSettings;
import com.ornnplanner.arena.guide.GuideStars;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.style.StyleService;
import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import com.ornnplanner.arena.track.TrunkService;
import com.ornnplanner.repo.BuildRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rodada 34, parts 5 and 6, remade on 27/12/2026 (docs/rodada-34.md, "Depois: guias que rendem"): the AI builds a
 * champion's guide. (1) the most used build: the first trunk of its track (Rodada 33) with the page and the spells real
 * players take the most, played by the plan it does best with; (2) what to try on it, only what real players use: their
 * other keystones, other items as the second one, other boots, the champion's other archetypes, all by the same plan and
 * read by one purpose; (3) every candidate is fought on the training seed and the best ones, with the best
 * page and the best items together, again on a confirmation seed: the main exit is the one with the largest gain over
 * the trunk that luck does not explain and the new matches repeat (else the trunk itself, which is always an exit); (4) a
 * branch, a question on the lane opponent or on the enemy team, sends to another exit only when that exit beats the main
 * one on those same fights by the seed's z; (5) the AI's notes, the gain of each exit and a sentence per branch. The
 * guide is saved, private, as the champion's "da IA" guide (the same one is replaced). The proof measures, on matches and
 * lane opponents the guide did not see, whether it beats the trunk, whether the AI in use beats the tactical rules on its
 * bank, whether 70% of its items are on the track and whether it has 3 named exits; the campaign for the other champions
 * runs only when the proof is kept as passed (table aprendizado, {@link #PROOF_KEY}).
 */
@Service
public class GuideCampaignService {

    private static final Logger log = LoggerFactory.getLogger(GuideCampaignService.class);
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    public static final String PROOF_KEY = "guias_prova";

    private final ExitMeasureService exits;
    private final RealCaseService cases;
    private final GuideService guides;
    private final GuideMeasureService measure;
    private final GuideSettings settings;
    private final TrunkService trunks;
    private final TrackService tracks;
    private final StyleService styles;
    private final LeagueService league;
    private final JdbcTemplate jdbc;
    private final com.ornnplanner.service.PlannerService planner;
    private final com.ornnplanner.arena.fight.ChampionProfiles championProfiles;
    private final com.ornnplanner.arena.guide.ChampionExamples examples;
    private final PurposeService purposes;

    public GuideCampaignService(ExitMeasureService exits, RealCaseService cases, @Lazy GuideService guides, GuideMeasureService measure,
                                GuideSettings settings, TrunkService trunks, TrackService tracks, @Lazy StyleService styles,
                                @Lazy LeagueService league, JdbcTemplate jdbc,
                                com.ornnplanner.service.PlannerService planner, com.ornnplanner.arena.fight.ChampionProfiles championProfiles,
                                @Lazy com.ornnplanner.arena.guide.ChampionExamples examples, PurposeService purposes) {
        this.purposes = purposes;
        this.examples = examples;
        this.planner = planner;
        this.championProfiles = championProfiles;
        this.exits = exits;
        this.cases = cases;
        this.guides = guides;
        this.measure = measure;
        this.settings = settings;
        this.trunks = trunks;
        this.tracks = tracks;
        this.styles = styles;
        this.league = league;
        this.jdbc = jdbc;
    }

    /** The seed's `campanha` block, with defaults. */
    static final class Rules {
        int trunks = 3;
        /** Ways to play the most used build tried before anything else (every exit then plays the best one). */
        int plans = 3;
        /** Other keystones real players of the champion take. */
        int pages = 3;
        int itemVariants = 6;
        int bootVariants = 2;
        /** How many builds of the user's own guides (Ao vivo's plans, by hand) are tried beside the trunks. */
        int ownPlans = 4;
        /**
         * An item is tried only when real players of the champion hold it: two of its builds, when it has this many in the
         * archetype, else one; a champion with none reads this part of the archetype's.
         */
        int ownBuilds = 8;
        double minShare = 0.1;
        int finalists = 4;
        double mainZ = 2.0;
        double mainMargin = 1.0;
        double z = 2.5;
        int minFights = 16;
        double margin = 2.0;
        int maxQuestions = 3;
        long trainSeed = 1;
        long confirmSeed = 3;
        long testSeed = 2;
        double onTrack = 0.7;
        int namedExits = 3;
        String budget = "rapido";
        /** The cases of the campaign (seed `casos`; null = the budget named above). */
        Map<String, Object> cases;

        @SuppressWarnings("unchecked")
        static Rules of(Map<String, Object> m) {
            Rules r = new Rules();
            r.trunks = (int) num(m.get("troncos"), r.trunks);
            r.plans = (int) num(m.get("planos"), r.plans);
            r.pages = (int) num(m.get("variantes_de_runa"), r.pages);
            r.ownBuilds = (int) num(m.get("builds_do_campeao"), r.ownBuilds);
            r.itemVariants = (int) num(m.get("variantes_de_item"), r.itemVariants);
            r.bootVariants = (int) num(m.get("variantes_de_bota"), r.bootVariants);
            r.ownPlans = (int) num(m.get("planos_do_usuario"), r.ownPlans);
            r.minShare = num(m.get("parcela_minima"), r.minShare);
            r.finalists = (int) num(m.get("finalistas"), r.finalists);
            r.mainZ = num(m.get("z_principal"), r.mainZ);
            r.mainMargin = num(m.get("margem_principal"), r.mainMargin);
            r.confirmSeed = (long) num(m.get("semente_confirma"), r.confirmSeed);
            if (m.get("casos") instanceof Map) {
                r.cases = (Map<String, Object>) m.get("casos");
            }
            r.z = num(m.get("z_ramo"), r.z);
            r.minFights = (int) num(m.get("lutas_minimas_ramo"), r.minFights);
            r.margin = num(m.get("margem_ramo"), r.margin);
            r.maxQuestions = (int) num(m.get("perguntas_por_caminho"), r.maxQuestions);
            r.trainSeed = (long) num(m.get("semente_treino"), r.trainSeed);
            r.testSeed = (long) num(m.get("semente_prova"), r.testSeed);
            r.onTrack = num(m.get("prova_no_trilho"), r.onTrack);
            r.namedExits = (int) num(m.get("prova_saidas"), r.namedExits);
            if (m.get("orcamento") != null) {
                r.budget = String.valueOf(m.get("orcamento"));
            }
            return r;
        }
    }

    Rules rules() {
        return Rules.of(settings.block("campanha"));
    }

    private RealCaseModel.Budget budgetFor(Rules r) {
        return r.cases != null ? RealCaseService.budgetOf(r.cases) : cases.budget(r.budget);
    }

    /** A candidate exit: the exit, what it changes in the trunk and its fights (the screening's, then the confirmation's). */
    static final class Candidate {
        Guide.Exit exit;
        String change;
        Double gain;
        Double error;
        List<ExitQualities.Fight> fights;
        Map<String, Object> qualities;
    }

    /** One job at a time (the campaign or the proof), in its own thread. */
    public static class Job {
        public String state = "parado";   // parado | rodando | pronto | erro | cancelado
        public String kind;
        public List<String> champions = new ArrayList<>();
        public int done;
        public int total;
        public String current;
        public String stage;
        public String error;
        public String started;
        public String finished;
        public List<Map<String, Object>> results = new ArrayList<>();
        public volatile boolean stop;
    }

    private volatile Job job = new Job();

    public Job job() {
        return job;
    }

    public void cancel() {
        job.stop = true;
    }

    /** Starts the proof (one champion) or the campaign (the champions given; refused while the proof is not passed). */
    public synchronized Job start(String kind, List<String> champions, boolean force) {
        if ("rodando".equals(job.state)) {
            throw new IllegalStateException("Já há uma campanha de guias rodando.");
        }
        if ("campanha".equals(kind) && !force && !proofPassed()) {
            throw new IllegalStateException("A campanha de guias só roda depois que a prova do Ornn passar (Rodada 34, parte 6).");
        }
        Job j = new Job();
        j.kind = kind;
        j.champions = new ArrayList<>(champions);
        j.total = champions.size();
        j.state = "rodando";
        j.started = LocalDateTime.now().toString();
        job = j;
        Thread t = new Thread(() -> {
            try {
                for (String c : j.champions) {
                    if (j.stop) {
                        break;
                    }
                    j.current = c;
                    j.results.add("prova".equals(kind) ? proof(c, j) : buildAndSave(c, j));
                    j.done++;
                }
                j.state = j.stop ? "cancelado" : "pronto";
            } catch (RuntimeException e) {
                log.warn("campanha de guias", e);
                j.state = "erro";
                j.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            j.finished = LocalDateTime.now().toString();
        }, "campanha-guias");
        t.setDaemon(true);
        t.start();
        return j;
    }

    // ------------------------------------------------------------------ building

    /** The champion's trunks (kept by the trunks campaign, else computed now without the simulator's suggestion). */
    List<TrunkService.Trunk> trunksOf(String champion) {
        TrunkService.Champion c = trunks.stored().champions.get(champion);
        if (c == null || c.trunks.isEmpty()) {
            TrackModel.Track t = tracks.track(champion);
            if (t == null) {
                return List.of();
            }
            c = trunks.champion(t, TrunkService.hash(t), false);
        }
        List<TrunkService.Trunk> out = new ArrayList<>();
        for (TrunkService.Trunk k : c.trunks) {
            if (k.build != null && !k.build.steps.isEmpty()) {
                out.add(k);
            }
        }
        return out;
    }

    /**
     * The candidate exits, the most used build first: the first trunk's items with the page and the spells real players of
     * the champion take the most; then its other archetypes' trunks, their other keystones, and {@link #swaps}. All of
     * them play {@code style} (null = none): what changes between two exits is the build, never the way to play it.
     */
    List<Guide.Exit> candidates(String champion, List<TrunkService.Trunk> ks, StyleService.Style style, Rules r) {
        com.ornnplanner.arena.guide.ChampionExamples.Loadouts real = examples.loadouts(champion);
        BuildData.RunePage page = real.pages.isEmpty() ? null : real.pages.get(0);
        TrackModel.Track track = tracks.track(champion);
        Map<Long, com.ornnplanner.engine.Model.ItemDef> byId = planner.referenceData().items;
        List<Guide.Exit> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < ks.size() && i < r.trunks; i++) {
            TrunkService.Trunk k = ks.get(i);
            List<Long> items = itemsOf(k);
            if (i > 0) {
                List<String> names = items.stream().map(byId::get).filter(d -> d != null && (d.finished() || d.boots()))
                        .map(d -> d.name).collect(java.util.stream.Collectors.toList());
                if (!played(track, k.archetype, names)) {
                    continue;
                }
                add(out, seen, exitOf(k, items, page, real.spells, style, "Build de " + k.archetypeName));
                continue;
            }
            add(out, seen, exitOf(k, items, page, real.spells, style, null));
            for (int p = 1; p < real.pages.size() && p <= r.pages; p++) {
                add(out, seen, exitOf(k, items, real.pages.get(p), real.spells, style, "Com " + real.pages.get(p).keystone));
            }
            swaps(champion, k, items, r).forEach((change, swapped) ->
                    add(out, seen, exitOf(k, swapped, page, real.spells, style, change)));
            for (Own o : ownBuilds(guides.list(league.unitOf(champion)), items, byId, r.ownPlans)) {
                add(out, seen, exitOf(k, o.items, o.page == null ? page : o.page, o.spells == null ? real.spells : o.spells, style, o.name));
            }
        }
        return out;
    }

    /** A build the user wrote: a path of one of their guides. */
    static final class Own {
        String name;
        List<Long> items = new ArrayList<>();
        BuildData.RunePage page;
        List<String> spells;
    }

    /**
     * The builds of the user's own guides (never the AI's): each path's purchases, the likeliest paths first, then the
     * guide's loose proposals, one of each.
     * A path with fewer items than the most used build is completed with that build's, so the fights compare whole builds;
     * one under three finished items says too little to be tried. They pass by the same ruler as every candidate.
     */
    static List<Own> ownBuilds(List<GuideService.View> views, List<Long> trunk, Map<Long, com.ornnplanner.engine.Model.ItemDef> byId, int max) {
        List<Own> all = new ArrayList<>();
        Set<List<Long>> seen = new LinkedHashSet<>();
        for (GuideService.View g : views) {
            if ("ia".equals(g.origem)) {
                continue;
            }
            List<Guide.Path> paths = new ArrayList<>(Guide.paths(g.nodes));
            paths.sort(Comparator.comparingDouble((Guide.Path p) -> -p.weight));
            g.hipoteses.forEach(h -> paths.addAll(Guide.paths(h.nodes)));
            for (Guide.Path p : paths) {
                Own o = new Own();
                int finished = 0;
                for (Guide.Node n : p.decisions) {
                    if ("runas".equals(n.decision) && n.runePage != null) {
                        o.page = n.runePage;
                    } else if ("feiticos".equals(n.decision) && n.spells != null && n.spells.size() == 2) {
                        o.spells = n.spells;
                    }
                    com.ornnplanner.engine.Model.ItemDef d = n.itemId == null || "venda".equals(n.decision) ? null : byId.get(n.itemId);
                    if (d != null && (d.finished() || d.boots()) && !o.items.contains(d.id) && fits(d, o.items, byId)) {
                        o.items.add(d.id);
                        finished += d.boots() ? 0 : 1;
                    }
                }
                if (finished < 3) {
                    continue;
                }
                for (Long id : trunk) {
                    if (o.items.size() < trunk.size() && !o.items.contains(id) && byId.get(id) != null && fits(byId.get(id), o.items, byId)) {
                        o.items.add(id);
                    }
                }
                if (seen.add(o.items) && all.size() < max) {
                    o.name = "Plano feito à mão " + (all.size() + 1);
                    all.add(o);
                }
            }
        }
        return all;
    }

    /** Whether an item goes with the ones held: one pair of boots, one of each exclusive group. */
    private static boolean fits(com.ornnplanner.engine.Model.ItemDef d, List<Long> held, Map<Long, com.ornnplanner.engine.Model.ItemDef> byId) {
        return held.stream().map(byId::get).noneMatch(x -> x != null && (d.boots() && x.boots() || exclusive(x, d)));
    }

    private static List<Long> itemsOf(TrunkService.Trunk k) {
        List<Long> items = new ArrayList<>();
        k.build.steps.forEach(st -> {
            if (st.itemId != null && !items.contains(st.itemId)) {
                items.add(st.itemId);
            }
        });
        return items;
    }

    /**
     * The purpose the guide is read by: the one the most used build serves (its archetype's: a support's protects, a tank's
     * holds the line), else the first the champion's own profile has. Never the likeliest style's, which may be another role.
     */
    private String purposeOf(String champion, String archetype) {
        String byBuild = purposes.model().ofArchetype(archetype);
        if (byBuild != null) {
            return byBuild;
        }
        PurposeModel.Champion c = purposes.champion(champion);
        List<PurposeModel.Fit> fits = c == null ? List.of() : purposes.model().purposesOf(c, List.of(), List.of());
        fits = fits.isEmpty() ? purposes.purposesOf(champion) : fits;
        return fits.isEmpty() ? null : fits.get(0).key;
    }

    /** The champion's styles with a plan of their own, those of the purpose first, then the likeliest (at least one, maybe null). */
    private List<StyleService.Style> plansOf(String champion, String purpose, Rules r) {
        List<StyleService.Style> ss = new ArrayList<>(styles.styles(champion));
        ss.sort(Comparator.comparing((StyleService.Style s) -> !java.util.Objects.equals(s.purpose, purpose))
                .thenComparingDouble(s -> -s.prior).thenComparing(s -> s.key));
        List<StyleService.Style> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (StyleService.Style s : ss) {
            if (out.size() < r.plans && s.plan != null && seen.add(s.plan)) {
                out.add(s);
            }
        }
        if (out.isEmpty()) {
            out.add(ss.isEmpty() ? null : ss.get(0));
        }
        return out;
    }

    /**
     * What to try on a trunk, by the change in words: an item real builds of the archetype hold as the second finished
     * one (the others wait and the last falls out), and the archetype's other boots. The second is the item whose choice
     * the fights feel (the first two are in hand at the cases' minutes); never two of an exclusive group.
     */
    Map<String, List<Long>> swaps(String champion, TrunkService.Trunk k, List<Long> items, Rules r) {
        Map<String, List<Long>> out = new LinkedHashMap<>();
        TrackModel.Track t = tracks.track(champion);
        if (t == null) {
            return out;
        }
        Map<Long, com.ornnplanner.engine.Model.ItemDef> byId = planner.referenceData().items;
        Map<String, com.ornnplanner.engine.Model.ItemDef> byName = new HashMap<>();
        byId.values().forEach(d -> byName.put(d.name, d));
        List<Integer> slots = new ArrayList<>();   // the finished items that are not boots
        int boots = -1;
        for (int i = 0; i < items.size(); i++) {
            com.ornnplanner.engine.Model.ItemDef d = byId.get(items.get(i));
            if (d != null && d.boots()) {
                boots = i;
            } else if (d != null && d.finished()) {
                slots.add(i);
            }
        }
        for (TrackModel.Lane l : t.lanes) {
            if (!l.archetype.equals(k.archetype)) {
                continue;
            }
            List<TrackModel.ItemShare> shares = new ArrayList<>(l.items);
            shares.sort(Comparator.comparingDouble((TrackModel.ItemShare x) -> -x.share).thenComparing(x -> x.name));
            int nItems = 0;
            int nBoots = 0;
            for (TrackModel.ItemShare sh : shares) {
                com.ornnplanner.engine.Model.ItemDef d = byName.get(sh.name);
                if (d == null || !held(l, sh, r)) {
                    continue;
                }
                if (d.boots()) {
                    if (boots < 0 || nBoots >= r.bootVariants || d.components.isEmpty() || sameLine(d, byId.get(items.get(boots)))) {
                        continue;
                    }
                    List<Long> v = new ArrayList<>(items);
                    v.set(boots, d.id);
                    out.put("Com " + d.name, v);
                    nBoots++;
                    continue;
                }
                if (!d.finished() || slots.size() < 3 || nItems >= r.itemVariants
                        || d.id == items.get(slots.get(0)) || d.id == items.get(slots.get(1))) {
                    continue;
                }
                List<Long> queue = new ArrayList<>();
                queue.add(items.get(slots.get(0)));
                queue.add(d.id);
                for (int s = 1; s < slots.size() && queue.size() < slots.size(); s++) {
                    long other = items.get(slots.get(s));
                    if (other != d.id && !exclusive(byId.get(other), d)) {
                        queue.add(other);
                    }
                }
                if (exclusive(byId.get(queue.get(0)), d)) {
                    continue;
                }
                List<Long> v = new ArrayList<>();
                int next = 0;
                for (int i = 0; i < items.size(); i++) {
                    if (!slots.contains(i)) {
                        v.add(items.get(i));
                    } else if (next < queue.size()) {
                        v.add(queue.get(next++));
                    }
                }
                out.put("Com " + d.name + " de 2º item", v);
                nItems++;
            }
        }
        return out;
    }

    /**
     * Whether real players of the champion play another archetype of its track: two of its builds, and every item of the
     * trunk bought on it at least once (a short trunk is filled with the items of the archetype's other champions).
     */
    static boolean played(TrackModel.Track track, String archetype, List<String> items) {
        return track != null && track.lanes.stream().anyMatch(l -> l.archetype.equals(archetype) && l.ownBuilds >= 2)
                && items.stream().allMatch(name -> track.lanes.stream().flatMap(l -> l.items.stream())
                        .anyMatch(i -> i.name.equals(name) && i.own >= 1));
    }

    /** Whether real players of the champion hold an item in the archetype (none of them seen: the archetype's players do). */
    static boolean held(TrackModel.Lane l, TrackModel.ItemShare item, Rules r) {
        if (l.ownBuilds >= r.ownBuilds) {
            return item.own >= 2;
        }
        return l.ownBuilds > 0 ? item.own >= 1 : item.share >= r.minShare;
    }

    /** One pair of boots is the other's upgrade. */
    private static boolean sameLine(com.ornnplanner.engine.Model.ItemDef a, com.ornnplanner.engine.Model.ItemDef b) {
        return b != null && (a.id == b.id || a.components.stream().anyMatch(c -> c.itemId == b.id)
                || b.components.stream().anyMatch(c -> c.itemId == a.id));
    }

    private static boolean exclusive(com.ornnplanner.engine.Model.ItemDef a, com.ornnplanner.engine.Model.ItemDef b) {
        return a != null && a.exclusiveGroups != null && b.exclusiveGroups != null
                && a.exclusiveGroups.stream().anyMatch(b.exclusiveGroups::contains);
    }

    private static void add(List<Guide.Exit> out, Set<String> seen, Guide.Exit e) {
        String key = e.itens + "|" + (e.runePage == null ? "" : e.runePage.keystone + "/" + e.runePage.secondaryRune) + "|" + e.plano;
        if (seen.add(key)) {
            e.id = "ia-" + (out.size() + 1);
            out.add(e);
        }
    }

    /** An exit: the items, page and spells given, played by a style's plan; {@code change} = what it changes in the most used build. */
    private Guide.Exit exitOf(TrunkService.Trunk k, List<Long> items, BuildData.RunePage page, List<String> spells,
                              StyleService.Style play, String change) {
        BuildData.Build b = k.build;
        Guide.Exit e = new Guide.Exit();
        e.itens = new ArrayList<>(items);
        BuildData.RunePage p = page != null ? page : b.runePage;
        e.runePage = p == null ? new BuildData.RunePage() : JSON.convertValue(p, BuildData.RunePage.class);
        e.feiticos = !spells.isEmpty() ? new ArrayList<>(spells) : b.spells == null ? new ArrayList<>() : new ArrayList<>(b.spells);
        if (play != null) {
            e.proposito = play.purpose;
            e.plano = play.plan;
            e.postura = play.posture;
            if (play.plan != null) {
                Guide.Rule rule = new Guide.Rule();
                rule.plano = play.plan;
                e.regras.add(rule);
            }
        }
        e.nome = change != null ? change : k.archetypeName;
        e.origem = "ia";
        e.qualidades.put("tronco", k.archetypeName);
        if (change != null) {
            e.qualidades.put("mudanca", change);
        }
        return e;
    }

    /** A branch: a label of the lane opponent's profile that sends to another exit, with its paired gain. */
    static final class Branch {
        String label;
        int to;
        double gain;
        double z;
        int n;
    }

    /**
     * What a branch can ask about the lane opponent, as "type:value": its threat-profile labels (Rodada 28) when it has
     * measured fights, else its subclasses (Rodada 14; the profiles' fights may not have run yet).
     */
    java.util.function.Function<String, List<String>> questions() {
        java.util.function.Function<String, List<String>> prof = guides.profileReader();
        return champion -> {
            List<String> out = new ArrayList<>();
            try {
                List<String> ls = prof == null ? null : prof.apply(champion);
                (ls == null ? List.<String>of() : ls).forEach(l -> out.add("adversario_perfil:" + l));
            } catch (RuntimeException e) {
                // no profile: the subclasses below
            }
            if (out.isEmpty()) {
                championProfiles.subclassesOf(champion).forEach(sc -> out.add("adversario_subclasse:" + sc));
            }
            return out;
        };
    }

    /** The questions of a fight: the lane opponent's ({@link #questions}) and the enemy team's, as "type:value:count". */
    private java.util.function.Function<ExitQualities.Fight, List<String>> questionsOf() {
        java.util.function.Function<String, List<String>> lane = questions();
        Map<String, List<String>> kept = new HashMap<>();
        return f -> {
            List<String> out = new ArrayList<>(kept.computeIfAbsent(f.opponent, lane));
            Map<String, Integer> n = new TreeMap<>();
            for (String e : f.enemies) {
                TrackModel.Track t = tracks.track(e);
                if (t != null) {
                    n.merge("inimigos_dano:" + t.damage, 1, Integer::sum);
                    n.merge("inimigos_classe:" + t.cls, 1, Integer::sum);
                }
            }
            n.forEach((q, c) -> {
                int need = q.startsWith("inimigos_dano") ? 3 : 2;
                if (c >= need) {
                    out.add(q + ":" + need);
                }
            });
            return out;
        };
    }

    /** {mean, standard error, n} of a's score minus b's on the cases both fought. */
    static double[] paired(List<ExitQualities.Fight> a, List<ExitQualities.Fight> b) {
        Map<String, Double> other = new HashMap<>();
        b.forEach(f -> other.put(caseKey(f), f.score));
        List<Double> d = new ArrayList<>();
        for (ExitQualities.Fight f : a) {
            Double o = other.get(caseKey(f));
            if (o != null) {
                d.add(f.score - o);
            }
        }
        double mean = 0;
        for (double x : d) {
            mean += x / d.size();
        }
        double var = 0;
        for (double x : d) {
            var += (x - mean) * (x - mean);
        }
        return new double[] {mean, d.size() < 2 ? 0 : Math.sqrt(var / (d.size() - 1) / d.size()), d.size()};
    }

    /** Key of a fight across exits: the same case (its own key; without one, opponent, type and minute). */
    private static String caseKey(ExitQualities.Fight f) {
        return f.key != null ? f.key : f.opponent + "|" + f.type + "|" + String.format(Locale.ROOT, "%.1f", f.minute);
    }

    /**
     * The branches: for each label, the kept exit (other than the main one) with the largest paired gain over the main
     * one on that label's fights, if its z passes the seed's and the gain passes the margin; the best `maxQuestions`.
     */
    static List<Branch> branches(List<Candidate> kept, java.util.function.Function<String, List<String>> labels, Rules r) {
        return branchesBy(kept, f -> labels == null ? null : labels.apply(f.opponent), r);
    }

    /** The same with the questions of a whole fight (its lane opponent and its enemy team). */
    static List<Branch> branchesBy(List<Candidate> kept, java.util.function.Function<ExitQualities.Fight, List<String>> labels, Rules r) {
        Candidate main = kept.get(0);
        Map<String, Double> mainScore = new HashMap<>();
        main.fights.forEach(f -> mainScore.put(caseKey(f), f.score));
        Map<String, List<String>> labelsOf = new HashMap<>();
        Set<String> all = new TreeSet<>();
        for (ExitQualities.Fight f : main.fights) {
            List<String> ls = labelsOf.computeIfAbsent(caseKey(f), o -> {
                try {
                    List<String> x = labels.apply(f);
                    return x == null ? List.of() : x;
                } catch (RuntimeException e) {
                    return List.of();
                }
            });
            all.addAll(ls);
        }
        List<Branch> out = new ArrayList<>();
        for (String label : all) {
            Branch best = null;
            for (int i = 1; i < kept.size(); i++) {
                List<Double> d = new ArrayList<>();
                for (ExitQualities.Fight f : kept.get(i).fights) {
                    Double m = mainScore.get(caseKey(f));
                    if (m != null && labelsOf.getOrDefault(caseKey(f), List.of()).contains(label)) {
                        d.add(f.score - m);
                    }
                }
                if (d.size() < r.minFights) {
                    continue;
                }
                double mean = d.stream().mapToDouble(x -> x).average().orElse(0);
                double var = 0;
                for (double x : d) {
                    var += (x - mean) * (x - mean);
                }
                double se = Math.sqrt(var / Math.max(1, d.size() - 1) / d.size());
                double z = se <= 1e-9 ? (mean > 0 ? Double.MAX_VALUE : 0) : mean / se;
                if (z >= r.z && mean >= r.margin && (best == null || mean > best.gain)) {
                    best = new Branch();
                    best.label = label;
                    best.to = i;
                    best.gain = mean;
                    best.z = z;
                    best.n = d.size();
                }
            }
            if (best != null) {
                out.add(best);
            }
        }
        out.sort(Comparator.comparingDouble((Branch b) -> -b.gain).thenComparing(b -> b.label));
        return out.size() > r.maxQuestions ? new ArrayList<>(out.subList(0, r.maxQuestions)) : out;
    }

    /** The tree: a chain of questions on the lane opponent's label, each to its exit, otherwise the main exit. */
    static List<Guide.Node> tree(List<Branch> bs, List<Candidate> kept) {
        Guide.Node leaf = leaf(kept.get(0).exit.id);
        List<Guide.Node> tail = new ArrayList<>(List.of(leaf));
        for (int i = bs.size() - 1; i >= 0; i--) {
            Branch b = bs.get(i);
            Guide.Node q = new Guide.Node();
            q.id = "ia-q" + (i + 1);
            q.kind = "condicao";
            q.cond = new Guide.Condition();
            int colon = b.label.indexOf(':');
            q.cond.type = colon < 0 ? "adversario_perfil" : b.label.substring(0, colon);
            q.cond.value = colon < 0 ? b.label : b.label.substring(colon + 1);
            int count = q.cond.value.lastIndexOf(':');
            if (q.cond.type.startsWith("inimigos_") && count > 0) {
                q.cond.count = Integer.valueOf(q.cond.value.substring(count + 1));
                q.cond.value = q.cond.value.substring(0, count);
            }
            q.then = new ArrayList<>(List.of(leaf(kept.get(b.to).exit.id)));
            q.otherwise = tail;
            q.note = String.format(new Locale("pt", "BR"), "\"%s\" rende %+.1f pontos sobre \"%s\", em %d lutas pareadas do simulador (z %.1f).",
                    kept.get(b.to).exit.nome, b.gain, kept.get(0).exit.nome, b.n, Math.min(b.z, 99));
            tail = new ArrayList<>(List.of(q));
        }
        return tail;
    }

    private static Guide.Node leaf(String exitId) {
        Guide.Node n = new Guide.Node();
        n.id = "ia-" + exitId;
        n.kind = "decisao";
        n.decision = "saida";
        n.exit = exitId;
        return n;
    }

    /** The guide built (not saved): the view, the candidates measured and the branches. */
    public Map<String, Object> build(String champion, long seed, Job j) {
        return build(champion, seed, j, false);
    }

    /**
     * The guide built. {@code fallback} (the proof did not pass, part 6): the exits are the trunks with their styles
     * (only the dominated ones go, not the close ones) and no branch is generated.
     */
    public Map<String, Object> build(String champion, long seed, Job j, boolean fallback) {
        long t0 = System.nanoTime();
        Rules r = rules();
        List<TrunkService.Trunk> ks = trunksOf(champion);
        if (ks.isEmpty()) {
            throw new IllegalStateException(champion + " não tem trilho (Rodada 33): sem troncos, sem guia.");
        }
        BuildData.Build base = ks.get(0).build;
        RealCaseModel.Budget budget = budgetFor(r);
        ExitQualities.Rules qr = exits.rules();
        // every exit is read by one purpose: two purposes are two rulers, and their notes do not compare
        String purpose = purposeOf(champion, ks.get(0).archetype);
        List<StyleService.Style> ways = plansOf(champion, purpose, r);
        int[] fights = {0};
        java.util.function.BiConsumer<Candidate, Long> fight = (c, s) -> {
            RealCaseService.Report rep = cases.measure(exits.buildOf(base, c.exit), purpose, null, budget, s, (d, t) -> { },
                    () -> j != null && j.stop);
            c.fights.addAll(ExitMeasureService.fights(rep));
            fights[0] += rep.fights;
        };
        // 0. how to play it: the plan the most used build does best with, the same for every exit
        StyleService.Style style = ways.get(0);
        double best = -1;
        for (int i = 0; ways.size() > 1 && i < ways.size() && (j == null || !j.stop); i++) {
            Candidate c = new Candidate();
            c.exit = candidates(champion, ks, ways.get(i), r).get(0);
            c.fights = new ArrayList<>();
            if (j != null) {
                j.stage = champion + ": o jeito de jogar " + (i + 1) + " de " + ways.size() + " (" + ways.get(i).planName + ")";
            }
            fight.accept(c, seed);
            double mean = c.fights.stream().mapToDouble(f -> f.score).average().orElse(-1);
            if (mean > best) {
                best = mean;
                style = ways.get(i);
            }
        }
        List<Guide.Exit> cand = candidates(champion, ks, style, r);
        // 1. the screening: every candidate on the training seed
        List<Candidate> measured = new ArrayList<>();
        for (int i = 0; i < cand.size() && (j == null || !j.stop); i++) {
            Candidate c = new Candidate();
            c.exit = cand.get(i);
            c.fights = new ArrayList<>();
            Object change = c.exit.qualidades.get("mudanca");
            c.change = change != null ? String.valueOf(change) : i == 0 ? null : c.exit.nome;
            if (j != null) {
                j.stage = champion + ": saída candidata " + (i + 1) + " de " + cand.size() + " (" + c.exit.nome + ")";
            }
            fight.accept(c, seed);
            measured.add(c);
        }
        if (measured.isEmpty() || measured.get(0).fights.isEmpty()) {
            throw new IllegalStateException(champion + ": nenhuma saída candidata lutou.");
        }
        Candidate trunk = measured.get(0);
        measured.removeIf(c -> c.fights.isEmpty());
        measured.forEach(c -> c.gain = c == trunk ? 0 : paired(c.fights, trunk.fights)[0]);
        List<Candidate> order = new ArrayList<>(measured);
        order.remove(trunk);
        order.sort(Comparator.comparingDouble((Candidate c) -> -c.gain).thenComparing(c -> c.exit.id));
        // 2. the confirmation: the best of the screening, and the best page with the best items, on another seed
        List<Candidate> finalists = new ArrayList<>();
        for (Candidate c : order) {
            if (c.gain > 0 && finalists.size() < r.finalists) {
                finalists.add(c);
            }
        }
        Candidate page = finalists.stream().filter(c -> c.exit.itens.equals(trunk.exit.itens)).findFirst().orElse(null);
        Candidate items = finalists.stream().filter(c -> !c.exit.itens.equals(trunk.exit.itens)).findFirst().orElse(null);
        if (page != null && items != null) {
            Candidate both = new Candidate();
            both.exit = JSON.convertValue(page.exit, Guide.Exit.class);
            both.exit.itens = new ArrayList<>(items.exit.itens);
            both.exit.id = "ia-" + (cand.size() + 1);
            both.change = items.change + " · " + page.change.replaceFirst("^Com ", "");
            both.exit.nome = both.change;
            both.fights = new ArrayList<>();
            fight.accept(both, seed);
            measured.add(both);
            finalists.add(both);
        }
        if (j != null) {
            j.stage = champion + ": conferindo as " + finalists.size() + " melhores em partidas novas";
        }
        Map<Candidate, Double> confirmed = new HashMap<>();
        List<ExitQualities.Fight> screened = new ArrayList<>(trunk.fights);
        fight.accept(trunk, r.confirmSeed);
        List<ExitQualities.Fight> fresh = trunk.fights.subList(screened.size(), trunk.fights.size());
        for (Candidate c : finalists) {
            int before = c.fights.size();
            fight.accept(c, r.confirmSeed);
            confirmed.put(c, paired(c.fights.subList(before, c.fights.size()), fresh)[0]);
            double[] g = paired(c.fights, trunk.fights);
            c.gain = g[0];
            c.error = g[1];
        }
        if (j != null && j.stop) {
            throw new IllegalStateException(champion + ": parado antes de terminar.");
        }
        // 3. the main exit: the largest gain over the trunk that luck does not explain and the new matches repeat
        List<Candidate> good = new ArrayList<>();
        for (Candidate c : finalists) {
            if (confirmed.get(c) > 0 && c.gain >= r.mainMargin && c.gain >= r.mainZ * c.error) {
                good.add(c);
            }
        }
        good.sort(Comparator.comparingDouble((Candidate c) -> -c.gain).thenComparing(c -> c.exit.id));
        for (Candidate c : measured) {
            c.qualities = ExitQualities.of(c.fights, guides.profileReader(), qr);
        }
        List<Candidate> kept = new ArrayList<>();
        kept.add(good.isEmpty() ? trunk : good.get(0));
        // 4. the branches: only among what was fought on both seeds
        List<Candidate> pool = new ArrayList<>(kept);
        if (!pool.contains(trunk)) {
            pool.add(trunk);
        }
        finalists.stream().filter(c -> !pool.contains(c)).forEach(pool::add);
        List<Branch> bs = fallback ? new ArrayList<>() : branchesBy(pool, questionsOf(), r);
        for (Branch b : bs) {
            if (!kept.contains(pool.get(b.to))) {
                kept.add(pool.get(b.to));
            }
        }
        // the build real players use the most is always an exit, then the other gains that held
        if (!kept.contains(trunk)) {
            kept.add(trunk);
        }
        for (Candidate c : good) {
            if (!kept.contains(c) && kept.size() < settings.maxExits) {
                kept.add(c);
            }
        }
        Set<String> names = new LinkedHashSet<>();
        for (Candidate c : kept) {
            Object trunkName = c.exit.qualidades.get("tronco");
            exits.apply(c.exit, c.qualities);
            c.exit.qualidades.put("tronco", trunkName);
            c.exit.proposito = purpose;
            String wanted = c == trunk ? "A mais usada" : c.change;
            c.exit.nome = wanted;
            for (int n = 2; !names.add(c.exit.nome); n++) {
                c.exit.nome = wanted + " (" + n + ")";
            }
            c.exit.nomeManual = true;   // the name says what changes in the build: a new measure must not replace it
            if (c != trunk) {
                Map<String, Object> gain = new LinkedHashMap<>();
                gain.put("pontos", round1(c.gain));
                gain.put("erro", round1(c.error));
                gain.put("lutas", c.fights.size());
                c.exit.qualidades.put("ganho", gain);
            }
        }
        GuideService.View g = new GuideService.View();
        g.unitCode = base.unitCode;
        g.name = champion + " · guia da IA";
        g.origem = "ia";
        g.publico = false;   // the user decides what goes to the site
        g.nodes = tree(bs, pool);
        Candidate main = kept.get(0);
        if (main != trunk) {
            leafOf(g.nodes).note = String.format(new Locale("pt", "BR"), "Rende %+.1f pontos (erro de %.1f) sobre a build mais usada, em %d lutas do simulador.",
                    main.gain, main.error, main.fights.size());
        }
        g.saidas = new ArrayList<>();
        kept.forEach(c -> g.saidas.add(c.exit));
        Map<Long, com.ornnplanner.engine.Model.ItemDef> byId = planner.referenceData().items;
        g.nodes = withSteps(g.nodes, g.saidas, id -> byId.containsKey(id) && byId.get(id).boots());
        g.notaIa = kept.get(0).exit.notaIa;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeao", champion);
        out.put("reserva", fallback);
        out.put("guia", g);
        out.put("base", base);
        out.put("candidatas", measured.size());
        // each candidate's measures and fate (kept, dominated by another, or too close to one kept)
        List<Map<String, Object>> fates = new ArrayList<>();
        for (int i = 0; i < measured.size(); i++) {
            Candidate c = measured.get(i);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("nome", c.exit.nome);
            row.put("runa", c.exit.runePage == null ? null : c.exit.runePage.keystone);
            row.put("plano", c.exit.plano);
            row.put("itens", c.exit.itens);
            Map<String, Object> axes = new LinkedHashMap<>();
            ExitQualities.AXES.forEach(a -> axes.put(a, c.qualities.get(a)));
            row.put("qualidades", axes);
            String fate = kept.contains(c) ? "fica" : c.error == null ? "não passou da triagem"
                    : "não ganhou da mais usada por mais que a sorte";
            row.put("ganho", c.gain == null ? null : round1(c.gain));
            row.put("destino", fate);
            fates.add(row);
        }
        out.put("candidatas_medidas", fates);
        out.put("descartadas", measured.size() - kept.size());
        List<String> texts = new ArrayList<>();
        g.nodes.forEach(n -> collectNotes(n, texts));
        out.put("ramos", texts);
        out.put("lutas", fights[0]);
        out.put("segundos", Math.round((System.nanoTime() - t0) / 1e8) / 10.0);
        return out;
    }

    /**
     * The tree with what each way buys: before each exit its runes, its spells and its items in order, so the guide reads
     * as a build and not only as the name of one. What every way of a question starts with goes before the question.
     */
    static List<Guide.Node> withSteps(List<Guide.Node> nodes, List<Guide.Exit> exits, java.util.function.LongPredicate boots) {
        return Guide.normalize(steps(nodes, exits, boots, ""));
    }

    private static List<Guide.Node> steps(List<Guide.Node> nodes, List<Guide.Exit> exits, java.util.function.LongPredicate boots, String way) {
        List<Guide.Node> out = new ArrayList<>();
        for (Guide.Node n : nodes) {
            if ("condicao".equals(n.kind)) {
                n.then = steps(n.then, exits, boots, way + n.id + "-");
                n.otherwise = steps(n.otherwise, exits, boots, way);
            } else if ("saida".equals(n.decision)) {
                Guide.Exit e = exits.stream().filter(x -> x.id.equals(n.exit)).findFirst().orElse(null);
                n.id = way + n.id;   // two ways may arrive at the same exit
                String id = n.id + "-";
                if (e != null && e.runePage != null && e.runePage.keystone != null) {
                    step(out, id + "r", "runas").runePage = e.runePage;
                }
                if (e != null && e.feiticos != null && !e.feiticos.isEmpty()) {
                    step(out, id + "f", "feiticos").spells = new ArrayList<>(e.feiticos);
                }
                for (int i = 0; e != null && i < e.itens.size(); i++) {
                    long item = e.itens.get(i);
                    step(out, id + i, boots.test(item) ? "bota" : "item").itemId = item;
                }
            }
            out.add(n);
        }
        return out;
    }

    private static Guide.Node step(List<Guide.Node> out, String id, String decision) {
        Guide.Node n = new Guide.Node();
        n.id = id;
        n.kind = "decisao";
        n.decision = decision;
        out.add(n);
        return n;
    }

    /** The exit when no question holds: the end of the chain. */
    private static Guide.Node leafOf(List<Guide.Node> nodes) {
        Guide.Node n = nodes.get(0);
        return "condicao".equals(n.kind) ? leafOf(n.otherwise) : n;
    }

    private static void collectNotes(Guide.Node n, List<String> out) {
        if (n.note != null && "condicao".equals(n.kind)) {
            out.add(n.note);
        }
        n.then.forEach(x -> collectNotes(x, out));
        n.otherwise.forEach(x -> collectNotes(x, out));
    }

    /** Builds and saves the champion's AI guide (replacing its previous AI guide). */
    public Map<String, Object> buildAndSave(String champion, Job j) {
        Rules r = rules();
        Map<String, Object> built = build(champion, r.trainSeed, j, !proofPassed());
        GuideService.View g = (GuideService.View) built.get("guia");
        for (GuideService.View old : guides.list(g.unitCode)) {
            if ("ia".equals(old.origem)) {
                g.id = old.id;
                g.publico = old.publico;
                break;
            }
        }
        GuideService.View saved = guides.save(g);
        Map<String, Object> out = new LinkedHashMap<>(built);
        out.remove("base");
        out.put("guia", Map.of("id", saved.id, "nome", saved.name, "saidas", saved.saidas.size()));
        return out;
    }

    // ------------------------------------------------------------------ the proof (part 6)

    /** The guide's build for a case: the exit its reading gives first. */
    private BuildData.Build exitFor(GuideService.View g, BuildData.Build base, RealCaseModel.Case k, String lane,
                                          Map<String, BuildData.Build> cache) {
        Guide.Context ctx = measure.context(k, lane);
        List<Map<String, Object>> ex = guides.exitsIn(g, ctx);
        String id = ex.isEmpty() ? g.saidas.get(0).id : String.valueOf(ex.get(0).get("id"));
        return cache.computeIfAbsent(id, x -> exits.buildOf(base, g.saidas.stream().filter(e -> e.id.equals(x)).findFirst().orElseThrow()));
    }

    /** The meta's presence without the lane opponents the guide was built on (null = too few others in the lane: all). */
    private Map<String, Map<String, Double>> unseen(String champion, String lane, RealCaseModel.Budget budget) {
        Map<String, Map<String, Double>> all = cases.presence();
        Map<String, Double> rest = new LinkedHashMap<>(all.getOrDefault(lane, Map.of()));
        rest.remove(champion);
        if (budget.opponents <= 0) {
            return null;
        }
        for (RealCaseModel.Case k : RealCaseModel.cases(champion, lane, all, budget, 1)) {
            rest.remove(k.opponent);
        }
        if (rest.size() < budget.opponents) {
            return null;
        }
        Map<String, Map<String, Double>> out = new LinkedHashMap<>(all);
        out.put(lane, rest);
        return out;
    }

    /**
     * Part 6: the guide built on the training seeds and measured on the proof seed (cases and lane opponents it did not
     * see) against the build real players use the most, its trunk; the AI in use against the tactical rules (its newest bank matrix); the share of its items on
     * the track; its named exits. Passed only if all four hold; kept in aprendizado.
     */
    public Map<String, Object> proof(String champion, Job j) {
        long t0 = System.nanoTime();
        Rules r = rules();
        Map<String, Object> built = build(champion, r.trainSeed, j);
        GuideService.View g = (GuideService.View) built.get("guia");
        BuildData.Build base = (BuildData.Build) built.get("base");
        RealCaseModel.Budget budget = budgetFor(r);
        String lane = cases.laneOf(champion);
        String purpose = g.saidas.get(0).proposito;
        // lane opponents the guide did not see either, when the lane has enough of them
        Map<String, Map<String, Double>> presence = unseen(champion, lane, budget);
        if (j != null) {
            j.stage = champion + ": a guia nas partidas da prova";
        }
        Map<String, BuildData.Build> cache = new ConcurrentHashMap<>();
        RealCaseService.Report guideRep = cases.measure(k -> exitFor(g, base, k, lane, cache), base, purpose, lane, budget, r.testSeed,
                presence, null, (d, t) -> { }, () -> j != null && j.stop);
        if (j != null) {
            j.stage = champion + ": a build mais usada nas mesmas partidas";
        }
        Guide.Exit used = g.saidas.stream().filter(e -> !e.qualidades.containsKey("ganho")).findFirst().orElse(g.saidas.get(0));
        BuildData.Build mainBuild = exits.buildOf(base, used);
        RealCaseService.Report mainRep = cases.measure(k -> mainBuild, base, purpose, lane, budget, r.testSeed, presence, null,
                (d, t) -> { }, () -> j != null && j.stop);
        Map<String, Double> mainScore = new HashMap<>();
        mainRep.cells.forEach(c -> {
            if (c.error == null) {
                mainScore.put(c.kase.key(), 100 * c.score);
            }
        });
        List<Double> diffs = new ArrayList<>();
        guideRep.cells.forEach(c -> {
            Double m = c.error == null ? mainScore.get(c.kase.key()) : null;
            if (m != null) {
                diffs.add(100 * c.score - m);
            }
        });
        double mean = diffs.stream().mapToDouble(x -> x).average().orElse(0);
        double var = 0;
        for (double x : diffs) {
            var += (x - mean) * (x - mean);
        }
        double se = diffs.size() < 2 ? 0 : Math.sqrt(var / (diffs.size() - 1) / diffs.size());
        boolean branched = g.nodes.stream().anyMatch(n -> "condicao".equals(n.kind));
        // 1. the guide beats the build real players use the most (its trunk) by more than luck explains
        boolean beats = mean > 0 && mean >= r.mainZ * se;
        // 2. the AI in use beats the tactical rules on its newest bank matrix (the champion's, else its class's)
        Map<String, Object> ai = aiAgainstTactical(champion);
        boolean aiBeats = Boolean.TRUE.equals(ai.get("ganha"));
        // 3. the share of the guide's items on the track
        TrackModel.Track t = tracks.track(champion);
        Set<Long> guideItems = new LinkedHashSet<>();
        g.saidas.forEach(e -> guideItems.addAll(e.itens));
        Set<String> onTrackNames = new java.util.HashSet<>();
        if (t != null) {
            t.lanes.forEach(l -> l.items.forEach(s -> onTrackNames.add(s.name)));
        }
        Map<Long, String> names = new HashMap<>();
        planner.referenceData().items.forEach((id, d) -> names.put(id, d.name));
        long on = guideItems.stream().filter(id -> onTrackNames.contains(names.get(id))).count();
        double share = guideItems.isEmpty() ? 0 : on / (double) guideItems.size();
        boolean trackOk = share >= r.onTrack - 1e-9;
        // 4. named exits
        Set<String> named = new TreeSet<>();
        g.saidas.forEach(e -> {
            if (e.nome != null && !e.nome.isBlank()) {
                named.add(e.nome);
            }
        });
        boolean exitsOk = named.size() >= r.namedExits;
        boolean passed = beats && aiBeats && trackOk && exitsOk;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campeao", champion);
        out.put("passou", passed);
        Map<String, Object> pts = new LinkedHashMap<>();
        pts.put("guia_ganha_do_tronco", Map.of("ok", beats, "delta", round1(mean), "erro_padrao", round1(se), "lutas", diffs.size(),
                "nota_guia", round1(guideRep.note), "nota_tronco", round1(mainRep.note), "tem_ramos", branched));
        pts.put("ia_ganha_das_regras", ai);
        pts.put("itens_no_trilho", Map.of("ok", trackOk, "parcela", round1(100 * share), "itens", guideItems.size()));
        pts.put("saidas_com_nome", Map.of("ok", exitsOk, "saidas", new ArrayList<>(named)));
        out.put("pontos", pts);
        out.put("ramos", built.get("ramos"));
        out.put("candidatas", built.get("candidatas"));
        out.put("candidatas_medidas", built.get("candidatas_medidas"));
        out.put("descartadas", built.get("descartadas"));
        List<Map<String, Object>> ex = new ArrayList<>();
        for (Guide.Exit e : g.saidas) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("nome", e.nome);
            row.put("itens", e.itens.stream().map(id -> names.getOrDefault(id, String.valueOf(id))).collect(java.util.stream.Collectors.toList()));
            row.put("runa", e.runePage == null ? null : e.runePage.keystone);
            row.put("plano", e.plano);
            row.put("proposito", e.proposito);
            row.put("nota_ia", e.notaIa);
            row.put("confianca", e.confianca);
            row.put("qualidades", e.qualidades);
            ex.add(row);
        }
        out.put("saidas", ex);
        out.put("lutas", num(built.get("lutas"), 0) + guideRep.fights + mainRep.fights);
        out.put("segundos", Math.round((System.nanoTime() - t0) / 1e8) / 10.0);
        if (j == null || !j.stop) {
            keepProof(out);
        }
        return out;
    }

    /** The AI in use for a champion against the tactical rules: the newest bank matrix of its own AI, else its class's. */
    Map<String, Object> aiAgainstTactical(String champion) {
        TrackModel.Track t = tracks.track(champion);
        String cls = t == null ? null : t.cls;
        LeagueService.Saved own = null;
        LeagueService.Saved ofClass = null;
        for (LeagueService.Saved s : league.list()) {
            if (s.policyId == null) {
                continue;
            }
            if (own == null && (champion.equalsIgnoreCase(s.owner) || champion.equalsIgnoreCase(s.champion))) {
                own = s;
            }
            if (ofClass == null && cls != null && ("class:" + cls).equalsIgnoreCase(s.owner)) {
                ofClass = s;
            }
        }
        LeagueService.Saved s = own != null ? own : ofClass;
        Map<String, Object> out = new LinkedHashMap<>();
        if (s == null) {
            out.put("ok", false);
            out.put("ganha", false);
            out.put("motivo", "nenhuma IA medida para " + champion + (cls == null ? "" : " nem para a classe " + cls));
            return out;
        }
        out.put("ok", s.mean > s.tacticalMean);
        out.put("ganha", s.mean > s.tacticalMean);
        out.put("dona", s.owner);
        out.put("media", round1(s.mean));
        out.put("regras_taticas", round1(s.tacticalMean));
        out.put("banco", s.bank);
        out.put("nota", "a matriz do banco de validação (Rodada 21), não as medidas do propósito: os casos reais guardam as lutas por build, sem o cérebro na chave");
        return out;
    }

    private void keepProof(Map<String, Object> proof) {
        try {
            Map<String, Object> all = proofs();
            all.put(String.valueOf(proof.get("campeao")), proof);
            jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                    + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado",
                    PROOF_KEY, JSON.writeValueAsString(all), LocalDateTime.now().toString());
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The proofs kept, by champion. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> proofs() {
        List<String> rows = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, PROOF_KEY);
        if (rows.isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.readValue(rows.get(0), LinkedHashMap.class);
        } catch (java.io.IOException e) {
            return new LinkedHashMap<>();
        }
    }

    /** The proof's champion, from the seed (`campanha.prova_campeao`; null = none). */
    public String proofChampion() {
        Object c = settings.block("campanha").get("prova_campeao");
        return c == null ? null : String.valueOf(c);
    }

    /** True when some champion's kept proof passed (the seed names the proof's champion as data, never the code). */
    public boolean proofPassed() {
        Object champion = settings.block("campanha").get("prova_campeao");
        Object p = champion == null ? null : proofs().get(String.valueOf(champion));
        return p instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) p).get("passou"));
    }

    static double num(Object o, double fallback) {
        return o instanceof Number ? ((Number) o).doubleValue() : fallback;
    }

    static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** Stars of a mean case score, for a summary line. */
    static double stars(double points, ExitQualities.Rules r) {
        return GuideStars.stars(points, r.stars);
    }
}
