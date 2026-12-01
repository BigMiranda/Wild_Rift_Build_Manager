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

    private static final ObjectMapper JSON = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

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
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "montar-guia");
        t.setDaemon(true);
        return t;
    });

    public GuideAssemblyService(RealCaseService cases, @Lazy GuideService guides, PlannerService planner, DiscoveryRepository discoveries,
                                @Lazy DiscoveryService discovery, @Lazy CalculatorService calc, BuildRepository builds) {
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
        cands.forEach(c -> j.candidates.add(c.label));
        String champion = guides == null ? null : cases.purposes().championOf(base.unitCode);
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
            publish(r, base, cands, scored, j);
        }
    }

    /** The guide so far, reduced to the draft when there is one. */
    private void publish(Request r, BuildRepository.Build base, List<GuideAssembly.Candidate> cands, List<GuideAssembly.CaseScores> scored, Job j) {
        GuideAssembly.Result res = GuideAssembly.assemble(cands, scored, 3, 0.1, 4);
        GuideService.View v = new GuideService.View();
        v.unitCode = base.unitCode;
        v.name = r.nome != null ? r.nome : "Montada pelos casos reais";
        v.nodes = res.nodes;
        if (r.draft != null) {
            v = guides.reduce(v, r.draft);
        }
        j.guide = v;
        j.branches = res.branches;
        j.coreNote = res.coreNote;
        j.guideNote = res.guideNote;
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
