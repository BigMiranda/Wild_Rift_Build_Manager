package com.ornnplanner.arena.purpose;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.calc.CalculatorService;
import com.ornnplanner.arena.discovery.DiscoveryModel;
import com.ornnplanner.arena.discovery.DiscoveryService;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideAssembly;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.repo.DiscoveryRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Rodada 22, part 4: the Discovery and the calculator give a guide, not a linear build. The candidates (the discovery's
 * natural builds, or the calculator's best and alternatives) are fought on the champion's real cases; the core comes
 * first (the best natural build), and the branches arrive as the other candidates' cases finish ({@link GuideAssembly}),
 * with the progress in the bell. With a draft, the cases are that match's (its lane opponent and teams): a smaller
 * search, and the guide is then reduced to the match's branches.
 */
@Service
public class GuideAssemblyService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public static class Request {
        public Long buildId;
        public BuildRepository.Build build;
        /** descoberta | calculadora | ordens */
        public String fonte = "descoberta";
        public Long jobId;
        public List<List<Long>> ordens = new ArrayList<>();
        public String orcamento = "rapido";
        public String rota;
        public long semente = 1;
        public String nome;
        /** The match's draft, when known: the cases are its own and the guide is reduced to it. */
        public GuideService.DraftContext draft;
        /** At most this many candidates (the core included). */
        public int candidatos = 4;
    }

    public static class Job {
        public long id;
        public String state = "rodando";
        public String stage = "núcleo";
        public int done;
        public int total;
        /** The guide so far: the core first, the branches as they arrive. */
        public GuideService.View guide;
        public List<GuideAssembly.Found> branches = new ArrayList<>();
        public List<String> candidates = new ArrayList<>();
        public double coreNote;
        public double guideNote;
        /** Rodada 28, part 6: the pre-match lines from the recipe (pages and spells against a profile), with their reason. */
        public List<Guide.PreMatch> preMatch = new ArrayList<>();
        public List<String> notes = new ArrayList<>();
        public String error;
        public volatile boolean stop;
    }

    private final RealCaseService cases;
    private final GuideService guides;
    private final PlannerService planner;
    private final DiscoveryRepository discoveries;
    private final DiscoveryService discovery;
    private final CalculatorService calc;
    private final BuildRepository builds;
    /** Rodada 28, part 6: the recipe of responses and the styles (local only, like this service's screens). */
    private final org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ResponseService> responses;
    private final org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "montar-guia");
        t.setDaemon(true);
        return t;
    });

    public GuideAssemblyService(RealCaseService cases, @Lazy GuideService guides, PlannerService planner, DiscoveryRepository discoveries,
                                @Lazy DiscoveryService discovery, @Lazy CalculatorService calc, BuildRepository builds,
                                org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.ResponseService> responses,
                                org.springframework.beans.factory.ObjectProvider<com.ornnplanner.arena.style.StyleService> styles) {
        this.responses = responses;
        this.styles = styles;
        this.cases = cases;
        this.guides = guides;
        this.planner = planner;
        this.discoveries = discoveries;
        this.discovery = discovery;
        this.calc = calc;
        this.builds = builds;
    }

    public Job start(Request r) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                run(r, j);
                j.state = j.stop ? "parado" : "pronto";
            } catch (RuntimeException e) {
                j.state = "erro";
                j.error = e.getMessage();
            }
        });
        return j;
    }

    public Job job(long id) {
        return jobs.get(id);
    }

    public void stop(long id) {
        Job j = jobs.get(id);
        if (j != null) {
            j.stop = true;
        }
    }

    /** The assembly (see the class), the job updated as it goes. */
    public void run(Request r, Job j) {
        BuildRepository.Build base = r.build != null ? r.build : r.buildId == null ? null : builds.findBuild(r.buildId).orElse(null);
        if (base == null) {
            throw new IllegalArgumentException("Escolha uma build.");
        }
        List<GuideAssembly.Candidate> cands = candidates(r, base);
        if (cands.isEmpty()) {
            throw new IllegalArgumentException("Sem candidatas: rode a Descoberta (ou a calculadora) deste campeão antes.");
        }
        String champion = guides == null ? null : cases.purposes().championOf(base.unitCode);
        Recipe recipe = recipe(champion, base);
        int added = recipe.addItemCandidates(cands, base);
        if (added > 0) {
            j.notes.add("Receita da Rodada 28: " + added + " resposta(s) de item do grupo " + recipe.group + " entram como candidatas.");
        }
        cands.forEach(c -> j.candidates.add(c.label));
        String lane = r.rota != null ? r.rota : r.draft != null && r.draft.rota != null ? r.draft.rota : cases.laneOf(champion);
        RealCaseModel.Budget budget = cases.budget(r.orcamento);
        Map<String, Map<String, Double>> presence = null;
        if (r.draft != null && r.draft.adversario != null) {
            presence = narrowed(r.draft, lane);
            budget.opponents = 1;
            budget.compositions = 1;
            j.notes.add("Com o draft: só o adversário de rota e os times da partida (raio de busca menor).");
        }
        List<RealCaseModel.Case> list = RealCaseModel.cases(champion, lane, presence == null ? cases.presence() : presence, budget, r.semente);
        j.total = list.size() * cands.size();
        // the cases as the guide reads them
        List<GuideAssembly.CaseScores> scored = new ArrayList<>();
        Map<String, Integer> index = new LinkedHashMap<>();
        for (RealCaseModel.Case k : list) {
            GuideService.DraftContext d = new GuideService.DraftContext();
            d.inimigos = new ArrayList<>(k.enemies);
            d.inimigos.add(k.opponent);
            d.adversario = k.opponent;
            d.aliados = new ArrayList<>(k.allies);
            d.rota = lane;
            d.minuto = k.minute;
            GuideAssembly.CaseScores cs = new GuideAssembly.CaseScores();
            cs.ctx = guides.context(d);
            cs.weight = k.weight;
            cs.scores = new double[cands.size()];
            java.util.Arrays.fill(cs.scores, Double.NaN);
            index.put(k.key(), scored.size());
            scored.add(cs);
        }
        for (int c = 0; c < cands.size() && !j.stop; c++) {
            j.stage = c == 0 ? "núcleo" : "ramos (" + c + " de " + (cands.size() - 1) + ")";
            BuildRepository.Build b = guides.withOrderPublic(base, cands.get(c).order);
            b.name = cands.get(c).label;
            final int done0 = j.done;
            RealCaseService.Report rep = cases.measure(k -> b, b, null, lane, budget, r.semente, presence, null,
                    (d, t) -> j.done = done0 + d, () -> j.stop);
            for (RealCaseService.Cell cell : rep.cells) {
                Integer at = index.get(cell.kase.key());
                if (at != null && cell.error == null) {
                    scored.get(at).scores[c] = cell.score;
                }
            }
            publish(r, base, cands, scored, j, recipe);
        }
    }

    /** The guide so far, reduced to the draft when there is one. */
    private void publish(Request r, BuildRepository.Build base, List<GuideAssembly.Candidate> cands, List<GuideAssembly.CaseScores> scored, Job j,
                         Recipe recipe) {
        GuideAssembly.Result res = GuideAssembly.assemble(cands, scored, 3, 0.1, 4);
        GuideService.View v = new GuideService.View();
        v.unitCode = base.unitCode;
        v.name = r.nome != null ? r.nome : "Montada pelos casos reais";
        v.nodes = res.nodes;
        // Rodada 28, part 6: the pages and spells of the recipe as the pre-match block, where the profile splits the cases
        v.prePartida = recipe.preMatch(base, scored, 0.1, Math.max(0, 4 - res.branches.size()));
        j.preMatch = v.prePartida;
        if (r.draft != null) {
            v = guides.reduce(v, r.draft);
        }
        j.guide = v;
        j.branches = res.branches;
        j.coreNote = res.coreNote;
        j.guideNote = res.guideNote;
    }

    // ------------------------------------------------------------------ Rodada 28, part 6: the recipe in the assembly

    /** The recipe lines that enter for the champion's group (its style by the base page), and how to apply them. */
    final class Recipe {
        String group;
        String champion;
        com.ornnplanner.arena.style.StyleService.Style style;
        List<com.ornnplanner.arena.style.ResponseModel.Entry> lines = new ArrayList<>();
        List<com.ornnplanner.arena.style.ResponseService.Candidate> candidates = new ArrayList<>();

        com.ornnplanner.arena.style.ResponseService.Candidate candidate(String key) {
            return candidates.stream().filter(c -> c.key.equals(key)).findFirst().orElse(null);
        }

        /** The item responses (boots, items) as candidates: the core's order with the response's item in; at most 3. */
        int addItemCandidates(List<GuideAssembly.Candidate> cands, BuildRepository.Build base) {
            com.ornnplanner.arena.style.ResponseService rs = responses.getIfAvailable();
            if (rs == null || cands.isEmpty() || lines.isEmpty()) {
                return 0;
            }
            Set<String> seen = new LinkedHashSet<>();
            cands.forEach(c -> seen.add(c.order.toString()));
            int n = 0;
            for (com.ornnplanner.arena.style.ResponseModel.Entry e : lines) {
                com.ornnplanner.arena.style.ResponseService.Candidate x = candidate(e.response);
                if (x == null || !("bota".equals(x.kind) || "item".equals(x.kind)) || n >= 3) {
                    continue;
                }
                com.ornnplanner.arena.ArenaSetup.Slot slot = new com.ornnplanner.arena.ArenaSetup.Slot();
                slot.build = JSON.convertValue(base, BuildRepository.Build.class);
                slot.holdItems = new ArrayList<>(cands.get(0).order);
                if (rs.apply(x, slot) == null || !seen.add(slot.holdItems.toString())) {
                    continue;
                }
                GuideAssembly.Candidate c = new GuideAssembly.Candidate();
                c.label = "resposta " + e.responseName + " (contra " + e.profile.replace('_', ' ') + ")";
                c.order = new ArrayList<>(slot.holdItems);
                c.boots = cands.get(0).boots;
                cands.add(c);
                n++;
            }
            return n;
        }

        /**
         * The page and spell responses as pre-match lines: "adversario_perfil = the line's profile" where it covers
         * between {@code minSupport} and 1 - minSupport of the cases' weight, the biggest Δ first, one per profile, at
         * most {@code room}. The recipe measured them (Δ over its threshold, 3 points): the reason goes in the note.
         */
        List<Guide.PreMatch> preMatch(BuildRepository.Build base, List<GuideAssembly.CaseScores> cases, double minSupport, int room) {
            List<Guide.PreMatch> out = new ArrayList<>();
            com.ornnplanner.arena.style.ResponseService rs = responses.getIfAvailable();
            if (rs == null || room <= 0) {
                return out;
            }
            double total = cases.stream().mapToDouble(c -> c.weight).sum();
            Set<String> profiles = new LinkedHashSet<>();
            List<com.ornnplanner.arena.style.ResponseModel.Entry> sorted = new ArrayList<>(lines);
            sorted.sort((a, b) -> Double.compare(b.mean, a.mean));
            for (com.ornnplanner.arena.style.ResponseModel.Entry e : sorted) {
                com.ornnplanner.arena.style.ResponseService.Candidate x = candidate(e.response);
                if (x == null || "bota".equals(x.kind) || "item".equals(x.kind) || profiles.contains(e.profile) || out.size() >= room) {
                    continue;
                }
                Guide.Condition c = new Guide.Condition();
                c.type = "adversario_perfil";
                c.value = e.profile;
                double w = 0;
                for (GuideAssembly.CaseScores k : cases) {
                    if (Guide.holds(c, k.ctx)) {
                        w += k.weight;
                    }
                }
                double support = total <= 0 ? 0 : w / total;
                if (support < minSupport || support > 1 - minSupport) {
                    continue;
                }
                com.ornnplanner.arena.ArenaSetup.Slot slot = new com.ornnplanner.arena.ArenaSetup.Slot();
                slot.build = JSON.convertValue(base, BuildRepository.Build.class);
                if (slot.build.runePage == null) {
                    slot.build.runePage = new BuildRepository.RunePage();
                }
                rs.apply(x, slot);
                Guide.PreMatch p = new Guide.PreMatch();
                p.cond = c;
                p.runePage = slot.build.runePage;
                p.spells = slot.build.spells == null ? null : new ArrayList<>(slot.build.spells);
                p.note = String.format(java.util.Locale.ROOT, "receita: %s %+.1f pontos (%.1f a %.1f; %d pares), %.0f%% dos casos",
                        e.responseName, e.mean, e.low, e.high, e.pairs, 100 * support).replace('.', ',');
                out.add(p);
                profiles.add(e.profile);
            }
            return out;
        }
    }

    /** The recipe of the champion's group (empty in the public version, without styles or a written recipe). */
    Recipe recipe(String champion, BuildRepository.Build base) {
        Recipe out = new Recipe();
        out.champion = champion;
        com.ornnplanner.arena.style.ResponseService rs = responses.getIfAvailable();
        com.ornnplanner.arena.style.StyleService st = styles.getIfAvailable();
        if (rs == null || st == null || champion == null) {
            return out;
        }
        com.ornnplanner.arena.style.StyleService.Style s = st.withKeystone(champion, base.runePage == null ? null : base.runePage.keystone, null);
        if (s == null) {
            List<com.ornnplanner.arena.style.StyleService.Style> all = st.candidates(champion);
            s = all.isEmpty() ? null : all.get(0);
        }
        if (s == null) {
            return out;
        }
        out.style = s;
        out.group = rs.groupOf(champion, s);
        for (com.ornnplanner.arena.style.ResponseModel.Entry e : rs.written()) {
            if ("entra".equals(e.verdict) && out.group.equals(e.group)) {
                out.lines.add(e);
            }
        }
        out.candidates = rs.candidates(champion, s);
        return out;
    }

    /** The presence of a draft: the lane opponent alone in the lane, the drafted enemies and allies in every other lane. */
    static Map<String, Map<String, Double>> narrowed(GuideService.DraftContext d, String lane) {
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        for (String l : RealCaseModel.LANES) {
            Map<String, Double> m = new java.util.TreeMap<>();
            if (l.equals(lane)) {
                m.put(d.adversario, 1.0);
            } else {
                d.inimigos.stream().filter(c -> !c.equals(d.adversario)).forEach(c -> m.put(c, 1.0));
            }
            out.put(l, m);
        }
        return out;
    }

    /** The candidates of the source, the core (the natural standard build) first, without repeats. */
    List<GuideAssembly.Candidate> candidates(Request r, BuildRepository.Build base) {
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        Set<Long> boots = new LinkedHashSet<>();
        items.values().forEach(d -> {
            if (d.boots()) {
                boots.add(d.id);
            }
        });
        List<List<Long>> orders = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if ("ordens".equals(r.fonte)) {
            for (int i = 0; i < r.ordens.size(); i++) {
                orders.add(r.ordens.get(i));
                labels.add(i == 0 ? "núcleo" : "candidata " + i);
            }
        } else if ("calculadora".equals(r.fonte) && r.jobId != null) {
            CalculatorService.Answer a = calc.job(r.jobId).answer;
            if (a != null && a.best != null) {
                orders.add(a.best.order);
                labels.add("melhor da calculadora");
                for (int i = 0; i < a.alternatives.size(); i++) {
                    orders.add(a.alternatives.get(i).order);
                    labels.add("alternativa " + (i + 1));
                }
            }
        } else {
            DiscoveryModel.Result res = discoveryResult(r, base);
            if (res != null) {
                List<DiscoveryModel.KitView> kits = new ArrayList<>();
                if (res.standard != null) {
                    kits.add(res.standard);
                }
                (res.natural == null || res.natural.isEmpty() ? res.ranked : res.natural).forEach(kits::add);
                for (DiscoveryModel.KitView k : kits) {
                    List<Long> o = new ArrayList<>(k.order != null && !k.order.isEmpty() ? k.order : k.items);
                    if (k.boots != null && !o.contains(k.boots)) {
                        o.add(Math.min(2, o.size()), k.boots);
                    }
                    orders.add(o);
                    labels.add(k.label != null ? k.label : String.join(", ", k.names));
                }
            }
        }
        List<GuideAssembly.Candidate> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < orders.size() && out.size() < Math.max(1, r.candidatos); i++) {
            List<Long> o = new ArrayList<>();
            for (Long id : orders.get(i)) {
                Model.ItemDef d = items.get(id);
                if (d != null && ("aprimorado".equals(d.section) || d.boots()) && !o.contains(id)) {
                    o.add(id);
                }
            }
            if (o.isEmpty() || !seen.add(o.toString())) {
                continue;
            }
            GuideAssembly.Candidate c = new GuideAssembly.Candidate();
            c.label = labels.get(i);
            c.order = o;
            c.boots = boots;
            out.add(c);
        }
        return out;
    }

    private DiscoveryModel.Result discoveryResult(Request r, BuildRepository.Build base) {
        if (r.jobId != null) {
            DiscoveryModel.Job dj = discovery.job(r.jobId);
            return dj == null ? null : dj.result;
        }
        DiscoveryRepository.DiscoveryRow row = discoveries.latestDone(base.unitCode, discovery.patch());
        if (row == null || row.result == null) {
            return null;
        }
        try {
            Map<String, Object> m = JSON.readValue(row.result, new TypeReference<Map<String, Object>>() { });
            return JSON.convertValue(m.get("discovery"), DiscoveryModel.Result.class);
        } catch (Exception e) {
            return null;
        }
    }
}
