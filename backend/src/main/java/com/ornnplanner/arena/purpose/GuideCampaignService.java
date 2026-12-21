package com.ornnplanner.arena.purpose;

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
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rodada 34, parts 5 and 6: the AI builds a champion's guide. (1) the trunks of its track (Rodada 33: one per archetype,
 * never the simulator's choice); (2) the exits: each trunk with its likeliest styles (purpose, plan, the style's
 * keystone and secondary rune), measured on the real cases, kept when different enough and not dominated in everything
 * (`ExitQualities.keep`); (3) the branches: a question on the lane opponent's threat-profile label sends to another exit
 * only when that exit beats the main one on the same fights of that label by more than luck explains (z on the paired
 * difference, seed `campanha`), at most 3 questions per path; (4) the AI's notes and a sentence per branch. The guide is
 * saved as the champion's "da IA" guide (the same one is replaced). The proof (part 6) measures, on seeds the guide did
 * not see, whether it beats its own main exit alone, whether the AI in use beats the tactical rules on its bank, whether
 * 70% of its items are on the track and whether it has 3 named exits; the campaign for the other champions runs only
 * when the proof is kept as passed (table aprendizado, {@link #PROOF_KEY}).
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

    public GuideCampaignService(ExitMeasureService exits, RealCaseService cases, @Lazy GuideService guides, GuideMeasureService measure,
                                GuideSettings settings, TrunkService trunks, TrackService tracks, @Lazy StyleService styles,
                                @Lazy LeagueService league, JdbcTemplate jdbc,
                                com.ornnplanner.service.PlannerService planner, com.ornnplanner.arena.fight.ChampionProfiles championProfiles) {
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
        int stylesPerTrunk = 2;
        int itemVariants = 2;
        double z = 2.0;
        int minFights = 8;
        double margin = 2.0;
        int maxQuestions = 3;
        long trainSeed = 1;
        long testSeed = 2;
        double onTrack = 0.7;
        int namedExits = 3;
        String budget = "rapido";

        static Rules of(Map<String, Object> m) {
            Rules r = new Rules();
            r.trunks = (int) num(m.get("troncos"), r.trunks);
            r.stylesPerTrunk = (int) num(m.get("estilos_por_tronco"), r.stylesPerTrunk);
            r.itemVariants = (int) num(m.get("variantes_de_item"), r.itemVariants);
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

    /** A candidate exit: the exit and its fights on the training seed. */
    static final class Candidate {
        Guide.Exit exit;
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

    /** The candidate exits: each trunk alone (its page, the likeliest style's plan) and with each of its likeliest styles. */
    List<Guide.Exit> candidates(String champion, List<TrunkService.Trunk> ks, Rules r) {
        List<StyleService.Style> ss = new ArrayList<>(styles.styles(champion));
        ss.sort(Comparator.comparingDouble((StyleService.Style s) -> -s.prior).thenComparing(s -> s.key));
        List<Guide.Exit> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < ks.size() && i < r.trunks; i++) {
            TrunkService.Trunk k = ks.get(i);
            BuildRepository.Build b = k.build;
            List<Long> items = new ArrayList<>();
            b.steps.forEach(st -> {
                if (st.itemId != null && !items.contains(st.itemId)) {
                    items.add(st.itemId);
                }
            });
            StyleService.Style top = ss.isEmpty() ? null : ss.get(0);
            add(out, seen, exitOf(k, b, items, null, top));
            for (int s = 0; s < ss.size() && s < r.stylesPerTrunk; s++) {
                add(out, seen, exitOf(k, b, items, ss.get(s), ss.get(s)));
            }
            // the track's next items in the third finished slot (still on the track: the archetype's frequent items)
            for (List<Long> swapped : swaps(champion, k, items, r.itemVariants)) {
                Guide.Exit e = exitOf(k, b, swapped, null, top);
                e.nome = e.nome + " · variação";
                add(out, seen, e);
            }
        }
        return out;
    }

    /**
     * The trunk with its third finished non-boots item (the last one held at the cases' minutes; the core, the first two,
     * stays) swapped for the archetype's next most frequent ones.
     */
    List<List<Long>> swaps(String champion, TrunkService.Trunk k, List<Long> items, int max) {
        List<List<Long>> out = new ArrayList<>();
        TrackModel.Track t = tracks.track(champion);
        if (t == null || max <= 0) {
            return out;
        }
        Map<String, com.ornnplanner.engine.Model.ItemDef> byName = new HashMap<>();
        Map<Long, com.ornnplanner.engine.Model.ItemDef> byId = planner.referenceData().items;
        byId.values().forEach(d -> byName.put(d.name, d));
        int last = -1;
        int seen = 0;
        for (int i = 0; i < items.size() && seen < 3; i++) {
            com.ornnplanner.engine.Model.ItemDef d = byId.get(items.get(i));
            if (d != null && d.finished() && !d.boots()) {
                last = i;
                seen++;
            }
        }
        if (seen < 3) {
            return out;   // no third item: the core alone is the trunk
        }
        if (last < 0) {
            return out;
        }
        for (TrackModel.Lane l : t.lanes) {
            if (!l.archetype.equals(k.archetype)) {
                continue;
            }
            List<TrackModel.ItemShare> shares = new ArrayList<>(l.items);
            shares.sort(Comparator.comparingDouble((TrackModel.ItemShare x) -> -x.share).thenComparing(x -> x.name));
            for (TrackModel.ItemShare sh : shares) {
                com.ornnplanner.engine.Model.ItemDef d = byName.get(sh.name);
                if (out.size() >= max) {
                    break;
                }
                if (d == null || !d.finished() || d.boots() || items.contains(d.id)) {
                    continue;
                }
                List<Long> v = new ArrayList<>(items);
                v.set(last, d.id);
                out.add(v);
            }
        }
        return out;
    }

    private static void add(List<Guide.Exit> out, Set<String> seen, Guide.Exit e) {
        String key = e.itens + "|" + (e.runePage == null ? "" : e.runePage.keystone + "/" + e.runePage.secondaryRune) + "|" + e.plano;
        if (seen.add(key)) {
            e.id = "ia-" + (out.size() + 1);
            out.add(e);
        }
    }

    /** An exit from a trunk, with a style's page (null = the trunk's own) and a style's purpose and plan. */
    private Guide.Exit exitOf(TrunkService.Trunk k, BuildRepository.Build b, List<Long> items, StyleService.Style page, StyleService.Style play) {
        Guide.Exit e = new Guide.Exit();
        e.itens = new ArrayList<>(items);
        e.runePage = b.runePage == null ? new BuildRepository.RunePage() : JSON.convertValue(b.runePage, BuildRepository.RunePage.class);
        if (page != null && page.keystone != null) {
            e.runePage.keystone = page.keystone;
            if (page.secondary != null) {
                e.runePage.secondaryRune = page.secondary;
            }
        }
        e.feiticos = b.spells == null ? new ArrayList<>() : new ArrayList<>(b.spells);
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
        e.nome = k.archetypeName + (page != null && page.keystone != null ? " · " + page.keystone : "");
        e.origem = "ia";
        e.qualidades.put("tronco", k.archetypeName);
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

    /** Key of a fight across exits: the same case (opponent, type, minute). */
    private static String caseKey(ExitQualities.Fight f) {
        return f.opponent + "|" + f.type + "|" + String.format(Locale.ROOT, "%.1f", f.minute);
    }

    /**
     * The branches: for each label, the kept exit (other than the main one) with the largest paired gain over the main
     * one on that label's fights, if its z passes the seed's and the gain passes the margin; the best `maxQuestions`.
     */
    static List<Branch> branches(List<Candidate> kept, java.util.function.Function<String, List<String>> labels, Rules r) {
        Candidate main = kept.get(0);
        Map<String, Double> mainScore = new HashMap<>();
        main.fights.forEach(f -> mainScore.put(caseKey(f), f.score));
        Map<String, List<String>> labelsOf = new HashMap<>();
        Set<String> all = new TreeSet<>();
        for (ExitQualities.Fight f : main.fights) {
            List<String> ls = labelsOf.computeIfAbsent(f.opponent, o -> {
                try {
                    List<String> x = labels == null ? null : labels.apply(o);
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
                    if (m != null && labelsOf.getOrDefault(f.opponent, List.of()).contains(label)) {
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
            q.then = new ArrayList<>(List.of(leaf(kept.get(b.to).exit.id)));
            q.otherwise = tail;
            q.note = String.format(Locale.ROOT, "Adversário de rota com %s \"%s\": %s rende %+.1f pontos de nota dos casos sobre %s, em %d lutas pareadas (z %.1f).",
                    "adversario_subclasse".equals(q.cond.type) ? "a subclasse" : "o perfil", q.cond.value, kept.get(b.to).exit.nome, b.gain, kept.get(0).exit.nome, b.n, Math.min(b.z, 99));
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
        BuildRepository.Build base = ks.get(0).build;
        List<Guide.Exit> cand = candidates(champion, ks, r);
        RealCaseModel.Budget budget = cases.budget(r.budget);
        ExitQualities.Rules qr = exits.rules();
        List<Candidate> measured = new ArrayList<>();
        int fights = 0;
        for (int i = 0; i < cand.size() && (j == null || !j.stop); i++) {
            Guide.Exit e = cand.get(i);
            if (j != null) {
                j.stage = champion + ": saída candidata " + (i + 1) + " de " + cand.size() + " (" + e.nome + ")";
            }
            RealCaseService.Report rep = cases.measure(exits.buildOf(base, e), e.proposito, null, budget, seed, (d, t) -> { },
                    () -> j != null && j.stop);
            Candidate c = new Candidate();
            c.exit = e;
            c.fights = ExitMeasureService.fights(rep);
            c.qualities = ExitQualities.of(c.fights, guides.profileReader(), qr);
            fights += rep.fights;
            measured.add(c);
        }
        measured.removeIf(c -> c.fights.isEmpty());
        if (measured.isEmpty()) {
            throw new IllegalStateException(champion + ": nenhuma saída candidata lutou.");
        }
        measured.sort(Comparator.comparingDouble((Candidate c) -> -num(c.qualities.get("efetividade"), 0)).thenComparing(c -> c.exit.id));
        List<Map<String, Object>> qs = new ArrayList<>();
        measured.forEach(c -> qs.add(c.qualities));
        List<Candidate> kept = new ArrayList<>();
        ExitQualities.Rules keepRules = qr;
        if (fallback) {
            keepRules = ExitQualities.Rules.of(settings.block("qualidades"));
            keepRules.minDistance = 0;
        }
        for (int i : ExitQualities.keep(qs, keepRules, settings.maxExits)) {
            kept.add(measured.get(i));
        }
        // the branches may also send to a candidate close to a kept one but not dominated: a significant gain in a
        // context earns it a place (it joins the exits)
        List<Candidate> pool = new ArrayList<>(kept);
        for (Candidate c : measured) {
            boolean dominated = false;
            for (Candidate o : measured) {
                if (o != c && ExitQualities.dominated(c.qualities, o.qualities)) {
                    dominated = true;
                    break;
                }
            }
            if (!pool.contains(c) && !dominated) {
                pool.add(c);
            }
        }
        List<Branch> bs = fallback ? new ArrayList<>() : branches(pool, questions(), r);
        for (Branch b : bs) {
            if (!kept.contains(pool.get(b.to)) && kept.size() < settings.maxExits) {
                kept.add(pool.get(b.to));
            }
        }
        bs.removeIf(b -> !kept.contains(pool.get(b.to)));
        // the names, unique, from the qualities
        Set<String> names = new LinkedHashSet<>();
        for (Candidate c : kept) {
            Object trunk = c.exit.qualidades.get("tronco");
            exits.apply(c.exit, c.qualities);
            c.exit.qualidades.put("tronco", trunk);
            String name = c.exit.nome;
            for (int n = 2; !names.add(name); n++) {
                name = c.exit.nome + " (" + n + ")";
            }
            c.exit.nome = name;
        }
        GuideService.View g = new GuideService.View();
        g.unitCode = base.unitCode;
        g.name = champion + " · guia da IA";
        g.origem = "ia";
        g.publico = true;
        g.nodes = tree(bs, pool);
        g.saidas = new ArrayList<>();
        kept.forEach(c -> g.saidas.add(c.exit));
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
            String fate = kept.contains(c) ? "fica" : null;
            for (int o = 0; o < measured.size() && fate == null; o++) {
                if (o != i && ExitQualities.dominated(c.qualities, measured.get(o).qualities)) {
                    fate = "dominada por " + measured.get(o).exit.nome;
                }
            }
            if (fate == null) {
                double near = Double.MAX_VALUE;
                String who = null;
                for (Candidate k2 : kept) {
                    double d = ExitQualities.distance(c.qualities, k2.qualities);
                    if (d < near) {
                        near = d;
                        who = k2.exit.nome;
                    }
                }
                fate = String.format(Locale.ROOT, "perto demais de %s (distância %.1f)", who, near);
            }
            row.put("destino", fate);
            fates.add(row);
        }
        out.put("candidatas_medidas", fates);
        out.put("descartadas", measured.size() - kept.size());
        List<String> texts = new ArrayList<>();
        g.nodes.forEach(n -> collectNotes(n, texts));
        out.put("ramos", texts);
        out.put("lutas", fights);
        out.put("segundos", Math.round((System.nanoTime() - t0) / 1e8) / 10.0);
        return out;
    }

    private static void collectNotes(Guide.Node n, List<String> out) {
        if (n.note != null) {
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
    private BuildRepository.Build exitFor(GuideService.View g, BuildRepository.Build base, RealCaseModel.Case k, String lane,
                                          Map<String, BuildRepository.Build> cache) {
        Guide.Context ctx = measure.context(k, lane);
        List<Map<String, Object>> ex = guides.exitsIn(g, ctx);
        String id = ex.isEmpty() ? g.saidas.get(0).id : String.valueOf(ex.get(0).get("id"));
        return cache.computeIfAbsent(id, x -> exits.buildOf(base, g.saidas.stream().filter(e -> e.id.equals(x)).findFirst().orElseThrow()));
    }

    /**
     * Part 6: the guide built on the training seed and measured on the proof seed (cases it did not see) against its
     * own main exit alone; the AI in use against the tactical rules (its newest bank matrix); the share of its items on
     * the track; its named exits. Passed only if all four hold; kept in aprendizado.
     */
    public Map<String, Object> proof(String champion, Job j) {
        long t0 = System.nanoTime();
        Rules r = rules();
        Map<String, Object> built = build(champion, r.trainSeed, j);
        GuideService.View g = (GuideService.View) built.get("guia");
        BuildRepository.Build base = (BuildRepository.Build) built.get("base");
        RealCaseModel.Budget budget = cases.budget(r.budget);
        String lane = cases.laneOf(champion);
        if (j != null) {
            j.stage = champion + ": a guia nas partidas da prova";
        }
        Map<String, BuildRepository.Build> cache = new ConcurrentHashMap<>();
        RealCaseService.Report guideRep = cases.measure(k -> exitFor(g, base, k, lane, cache), base, null, lane, budget, r.testSeed,
                null, null, (d, t) -> { }, () -> j != null && j.stop);
        if (j != null) {
            j.stage = champion + ": a saída principal sozinha nas mesmas partidas";
        }
        BuildRepository.Build mainBuild = exits.buildOf(base, g.saidas.get(0));
        RealCaseService.Report mainRep = cases.measure(k -> mainBuild, base, null, lane, budget, r.testSeed, null, null,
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
        // 1. the guide beats its main exit alone (a guide with no branch is its main exit: it does not beat it)
        boolean beats = branched && mean > 0;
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
