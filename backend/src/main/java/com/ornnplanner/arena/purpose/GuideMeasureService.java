package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideAssembly;
import com.ornnplanner.arena.guide.GuideGraph;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Rodada 22, parts 5 and 7: a guide measured on the real cases, each case reading its own branch as the match would
 * (the guide's note, its robustness and its coverage), and the guide's report in the sections of the user's report, each
 * sentence from a seed template with the measured number and its source ({@code relatorio_guia_<patch>.yml}). Guides of
 * the same champion compared on the same cases and seeds. The fights are kept by patch (caso_real_luta), so changing one
 * branch redoes only the cases that branch is chosen in.
 */
@Service
public class GuideMeasureService {

    /** One guide's matrix. */
    public static class Matrix {
        public String guide;
        public double note;
        public double p20;
        /** The core alone on the same cases (the coverage's reference). */
        public Double coreNote;
        public Map<String, Double> byPath = new LinkedHashMap<>();
        public Map<String, Integer> casesByPath = new LinkedHashMap<>();
        /** Cases where a branch was chosen; of those, where it did better than the core. */
        public int branchCases;
        public int branchBetter;
        /** Core cases below the bar with no branch covering them. */
        public int missing;
        public List<String> suggestions = new ArrayList<>();
        public List<String> worst = new ArrayList<>();
        public RealCaseService.Report report;
        public int fights;
        public double seconds;
    }

    /** One section of the report. */
    public static class Section {
        public String title;
        public List<String> sentences = new ArrayList<>();

        Section(String title) {
            this.title = title;
        }
    }

    public static class GuideReport {
        public String guide;
        public String champion;
        public List<Section> sections = new ArrayList<>();
        public Matrix matrix;
        public double seconds;
    }

    /** Guides compared on the same cases. */
    public static class Comparison {
        public List<Matrix> matrices = new ArrayList<>();
        /** Guide -> cases it does best in. */
        public Map<String, Integer> wins = new LinkedHashMap<>();
        /** Cases where the guides differ most: "case: guide=score...". */
        public List<String> differ = new ArrayList<>();
        public double seconds;
    }

    public static class Job {
        public long id;
        public String state = "rodando";
        public String stage = "";
        public int done;
        public int total;
        public Object result;
        public String error;
        public volatile boolean stop;
    }

    private final Map<String, Object> rules;
    private final RealCaseService cases;
    private final GuideService guides;
    private final PlannerService planner;
    private final CombatCatalog combat;
    private final BuildRepository builds;
    private final Map<Long, Job> jobs = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "medir-guia");
        t.setDaemon(true);
        return t;
    });

    public GuideMeasureService(@Value("${planner.seed.guide-report:classpath:seed/relatorio_guia_7_3f.yml}") Resource file, RealCaseService cases,
                               @Lazy GuideService guides, PlannerService planner, CombatCatalog combat, BuildRepository builds) {
        try (InputStream in = file.getInputStream()) {
            this.rules = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.cases = cases;
        this.guides = guides;
        this.planner = planner;
        this.combat = combat;
        this.builds = builds;
    }

    // ------------------------------------------------------------------ jobs

    public interface Work {
        Object run(Job j);
    }

    public Job start(Work w) {
        Job j = new Job();
        j.id = ids.incrementAndGet();
        jobs.put(j.id, j);
        runner.submit(() -> {
            try {
                j.result = w.run(j);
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

    // ------------------------------------------------------------------ the guide on the cases

    /** The case as the guide reads it (its enemies, the lane opponent, the lane, the minute). */
    Guide.Context context(RealCaseModel.Case k, String lane) {
        return context(k, lane, null);
    }

    private Guide.Context context(RealCaseModel.Case k, String lane, GuideService.View g) {
        GuideService.DraftContext d = new GuideService.DraftContext();
        d.inimigos = new ArrayList<>(k.enemies);
        d.inimigos.add(k.opponent);
        d.adversario = k.opponent;
        d.aliados = new ArrayList<>(k.allies);
        d.rota = lane;
        d.minuto = k.minute;
        return guides.context(g, d);
    }

    /** The builds of a guide's paths, by the decisions a case reads (cached by path). */
    final class Paths {
        final GuideService.View g;
        final BuildData.Build base;
        final List<GuideGraph.Walk> walks;
        final Map<String, BuildData.Build> byKey = new ConcurrentHashMap<>();

        Paths(GuideService.View g, BuildData.Build base) {
            this.g = g;
            this.base = base;
            this.walks = GuideGraph.walks(g.nodes);
        }

        String label(List<Guide.Node> path) {
            for (int i = 0; i < walks.size(); i++) {
                List<Guide.Node> w = walks.get(i).steps;
                if (w.size() == path.size()) {
                    boolean same = true;
                    for (int s = 0; s < w.size() && same; s++) {
                        same = Guide.sameStep(w.get(s), path.get(s));
                    }
                    if (same) {
                        if (i == 0) {
                            return "núcleo";
                        }
                        List<String> when = new ArrayList<>();
                        walks.get(i).yes.forEach(c -> when.add(Guide.describe(c)));
                        return "ramo: " + String.join(" e ", when);
                    }
                }
            }
            return "caminho";
        }

        BuildData.Build of(List<Guide.Node> path) {
            String label = label(path);
            return byKey.computeIfAbsent(label, k -> {
                List<Long> order = new ArrayList<>();
                BuildData.RunePage page = null;
                for (Guide.Node n : path) {
                    if ("runas".equals(n.decision)) {
                        page = n.runePage;
                    } else {
                        for (Long id : guides.itemsOf(n, order)) {
                            if (!order.contains(id)) {
                                order.add(id);
                            }
                        }
                    }
                }
                BuildData.Build b = guides.withOrderPublic(base, order);
                if (page != null) {
                    b.runePage = page;
                }
                if (Guide.spellsOn(path) != null) {
                    b.spells = Guide.spellsOn(path);   // Rodada 38: a spells step of the tree
                }
                b.name = label;
                return b;
            });
        }

        BuildData.Build core() {
            if (g.saidas != null && !g.saidas.isEmpty()) {
                return exit(g.saidas.get(0).id);   // Rodada 34: the first exit stands for the core
            }
            return of(walks.isEmpty() ? List.of() : walks.get(0).steps);
        }

        /** Rodada 34: an exit's build (its order, page and spells), cached by its id. */
        BuildData.Build exit(String id) {
            Guide.Exit e = g.saidas.stream().filter(x -> x.id.equals(id)).findFirst().orElse(g.saidas.get(0));
            return byKey.computeIfAbsent("saída: " + e.id, k -> {
                BuildData.Build b = guides.withOrderPublic(base, e.itens);
                if (e.runePage != null) {
                    b.runePage = e.runePage;
                }
                if (e.feiticos != null && !e.feiticos.isEmpty()) {
                    b.spells = new ArrayList<>(e.feiticos);
                }
                b.name = "saída: " + e.nome;
                return b;
            });
        }

        /**
         * Rodada 28, part 6: a path's build with the pre-match line the case takes (its page and spells; null = the
         * build's own), cached by both; the line goes in the label ("· pré-partida: ...").
         */
        BuildData.Build of(List<Guide.Node> path, Guide.PreMatch pm) {
            BuildData.Build b = of(path);
            if (pm == null) {
                return b;
            }
            String label = b.name + " · pré-partida: " + (pm.cond == null ? "sempre" : Guide.describe(pm.cond));
            return byKey.computeIfAbsent(label, k -> {
                BuildData.Build x = guides.withOrderPublic(b, orderOf(b));
                if (pm.runePage != null) {
                    x.runePage = pm.runePage;
                }
                if (pm.spells != null && !pm.spells.isEmpty()) {
                    x.spells = new ArrayList<>(pm.spells);
                }
                x.name = label;
                return x;
            });
        }

        private List<Long> orderOf(BuildData.Build b) {
            List<Long> out = new ArrayList<>();
            b.steps.forEach(st -> out.add(st.itemId));
            return out;
        }
    }

    /** The guide's matrix on the real cases (see the class). With {@code coverage}, the core is fought on every case too. */
    public Matrix matrix(GuideService.View g, BuildData.Build base, String purpose, String lane, RealCaseModel.Budget budget,
                         long seed, boolean coverage, Job job) {
        long t0 = System.nanoTime();
        Matrix m = new Matrix();
        m.guide = g.name;
        String champion = cases.purposes().championOf(base.unitCode);
        String ln = lane != null ? lane : cases.laneOf(champion);
        Paths paths = new Paths(g, base);
        Map<String, Guide.Context> ctxs = new ConcurrentHashMap<>();
        if (job != null) {
            job.stage = "a guia";
        }
        RealCaseService.Report rep = cases.measure(k -> {
            Guide.Context ctx = ctxs.computeIfAbsent(k.key(), x -> {
                Guide.Context c = context(k, ln, g);
                c.purpose = purpose != null ? purpose : Guide.mainPurpose(g.nodes);
                return c;
            });
            // Rodada 34: a guide with exits plays the exit its reading gives first
            if (g.saidas != null && !g.saidas.isEmpty()) {
                List<Map<String, Object>> ex = guides.exitsIn(g, ctx);
                return paths.exit(ex.isEmpty() ? g.saidas.get(0).id : String.valueOf(ex.get(0).get("id")));
            }
            return paths.of(Guide.read(g.nodes, ctx), Guide.preMatch(g.prePartida, ctx));
        }, base, purpose, ln, budget, seed, null, null, (d, t) -> {
            if (job != null) {
                job.done = d;
                job.total = coverage ? 2 * t : t;
            }
        }, () -> job != null && job.stop);
        m.report = rep;
        m.note = rep.note;
        m.p20 = rep.p20;
        m.fights = rep.fights;
        Map<String, List<double[]>> byPath = new LinkedHashMap<>();
        for (RealCaseService.Cell c : rep.cells) {
            if (c.error == null) {
                byPath.computeIfAbsent(c.build, x -> new ArrayList<>()).add(new double[] {c.score, c.kase.weight});
            }
        }
        byPath.forEach((k, v) -> {
            m.byPath.put(k, RealCaseModel.weighted(v));
            m.casesByPath.put(k, v.size());
        });
        for (RealCaseService.Cell c : rep.worst) {
            String lowest = c.parts.entrySet().stream().min(Map.Entry.comparingByValue()).map(e -> e.getKey() + " " + Math.round(100 * e.getValue())).orElse("—");
            m.worst.add(String.format(Locale.ROOT, "%s, %s aos %.0f min (%s): %.0f — a medida mais baixa: %s", c.kase.opponent,
                    c.kase.type, c.kase.minute, c.build, 100 * c.score, lowest));
        }
        if (coverage && (job == null || !job.stop)) {
            if (job != null) {
                job.stage = "o núcleo nos mesmos casos";
            }
            BuildData.Build core = paths.core();
            final int done0 = job == null ? 0 : job.done;
            RealCaseService.Report coreRep = cases.measure(k -> core, base, purpose, ln, budget, seed, null, null, (d, t) -> {
                if (job != null) {
                    job.done = done0 + d;
                }
            }, () -> job != null && job.stop);
            m.coreNote = coreRep.note;
            Map<String, Double> coreScore = new LinkedHashMap<>();
            coreRep.cells.forEach(c -> coreScore.put(c.kase.key(), c.score));
            Map<String, Object> mass = map(rules.get("massa"));
            double bar = PurposeModel.num(mass.get("falta_ramo_abaixo"), 40) / 100;
            int minCells = (int) PurposeModel.num(mass.get("minimo_celulas"), 2);
            List<RealCaseService.Cell> missing = new ArrayList<>();
            List<RealCaseService.Cell> fine = new ArrayList<>();
            for (RealCaseService.Cell c : rep.cells) {
                if (c.error != null) {
                    continue;
                }
                if (!"núcleo".equals(c.build)) {
                    m.branchCases++;
                    Double cs = coreScore.get(c.kase.key());
                    if (cs != null && c.score > cs + 1e-9) {
                        m.branchBetter++;
                    }
                    fine.add(c);
                } else if (c.score < bar) {
                    missing.add(c);
                } else {
                    fine.add(c);
                }
            }
            m.missing = missing.size();
            m.suggestions.addAll(suggest(missing, fine, ln, minCells));
        }
        m.seconds = (System.nanoTime() - t0) / 1e9;
        return m;
    }

    /** "Falta um ramo aqui": the condition that best groups the core's weak cases and few of the others. */
    List<String> suggest(List<RealCaseService.Cell> missing, List<RealCaseService.Cell> fine, String lane, int minCells) {
        List<String> out = new ArrayList<>();
        if (missing.size() < minCells) {
            return out;
        }
        Map<String, Guide.Condition> conds = new LinkedHashMap<>();
        Map<String, Integer> inMissing = new LinkedHashMap<>();
        Map<String, Integer> inFine = new LinkedHashMap<>();
        for (RealCaseService.Cell c : missing) {
            for (Guide.Condition k : GuideAssembly.conditionsOf(context(c.kase, lane))) {
                String key = k.type + "|" + k.value + "|" + k.count;
                conds.putIfAbsent(key, k);
                inMissing.merge(key, 1, Integer::sum);
            }
        }
        for (RealCaseService.Cell c : fine) {
            for (Guide.Condition k : GuideAssembly.conditionsOf(context(c.kase, lane))) {
                inFine.merge(k.type + "|" + k.value + "|" + k.count, 1, Integer::sum);
            }
        }
        List<String> keys = new ArrayList<>(conds.keySet());
        keys.sort(Comparator.comparingInt((String k) -> -(inMissing.get(k) - inFine.getOrDefault(k, 0))).thenComparing(k -> k));
        for (String k : keys) {
            if (out.size() >= 3 || inMissing.get(k) < minCells || inMissing.get(k) <= inFine.getOrDefault(k, 0)) {
                continue;
            }
            out.add(String.format(Locale.ROOT, "Falta um ramo aqui: \"%s\" — o núcleo ficou abaixo da barra em %d casos com isso e passou em %d.",
                    Guide.describe(conds.get(k)), inMissing.get(k), inFine.getOrDefault(k, 0)));
        }
        return out;
    }

    /** Guides of a champion on the same cases and seeds: notes, robustness, where each wins and where they differ. */
    public Comparison compare(List<GuideService.View> gs, BuildData.Build base, RealCaseModel.Budget budget, long seed, Job job) {
        long t0 = System.nanoTime();
        Comparison c = new Comparison();
        Map<String, Map<String, Double>> scores = new LinkedHashMap<>();
        for (GuideService.View g : gs) {
            if (job != null && job.stop) {
                break;
            }
            Matrix m = matrix(g, base, null, null, budget, seed, true, job);
            c.matrices.add(m);
            Map<String, Double> s = new LinkedHashMap<>();
            m.report.cells.forEach(cell -> s.put(cell.kase.opponent + " · " + cell.kase.type + " · " + (int) cell.kase.minute + " min · "
                    + cell.kase.pace + " · " + cell.kase.seed, cell.score));
            scores.put(g.name, s);
        }
        if (scores.isEmpty()) {
            return c;
        }
        Set<String> keys = new LinkedHashSet<>(scores.values().iterator().next().keySet());
        List<Object[]> spread = new ArrayList<>();
        for (String k : keys) {
            String best = null;
            double top = -1;
            double low = 2;
            StringBuilder sb = new StringBuilder(k).append(": ");
            for (Map.Entry<String, Map<String, Double>> e : scores.entrySet()) {
                Double v = e.getValue().get(k);
                if (v == null) {
                    continue;
                }
                sb.append(e.getKey()).append(' ').append(Math.round(100 * v)).append("; ");
                if (v > top) {
                    top = v;
                    best = e.getKey();
                }
                low = Math.min(low, v);
            }
            if (best != null) {
                c.wins.merge(best, 1, Integer::sum);
                spread.add(new Object[] {top - low, sb.toString()});
            }
        }
        spread.sort((a, b) -> Double.compare((double) b[0], (double) a[0]));
        for (int i = 0; i < Math.min(8, spread.size()); i++) {
            if ((double) spread.get(i)[0] > 0.02) {
                c.differ.add((String) spread.get(i)[1]);
            }
        }
        c.seconds = (System.nanoTime() - t0) / 1e9;
        return c;
    }

    // ------------------------------------------------------------------ the report (part 5)

    public GuideReport report(GuideService.View g, BuildData.Build base, RealCaseModel.Budget budget, String budgetName, long seed, Job job) {
        long t0 = System.nanoTime();
        GuideReport out = new GuideReport();
        out.guide = g.name;
        Matrix m = matrix(g, base, null, null, budget, seed, true, job);
        out.matrix = m;
        RealCaseService.Report rep = m.report;
        out.champion = rep.champion;
        String fonte = String.format(Locale.ROOT, "casos reais: %d lutas, orçamento %s", rep.fights, budgetName);
        Map<String, Object> tpl = map(rules.get("modelos"));
        String ln = rep.lane;
        // 1. purpose and how to play
        Section s1 = new Section("Propósito e como jogar");
        List<RealCaseService.Cell> team = new ArrayList<>();
        rep.cells.forEach(c -> {
            if ("equipe".equals(c.kase.type) && c.error == null) {
                team.add(c);
            }
        });
        if (!team.isEmpty()) {
            double inicia = avg(team, c -> c.measures.getOrDefault("iniciou", 0.0));
            double segura = avg(team, c -> c.measures.getOrDefault("segura", 0.0) / Math.max(1e-6, c.measures.getOrDefault("duracao", 1.0)));
            double vivo = avg(team, c -> c.measures.getOrDefault("tempo_vivo", 0.0) / Math.max(1e-6, c.measures.getOrDefault("duracao", 1.0)));
            double ultPerS = avg(team, c -> c.measures.getOrDefault("ultimate", 0.0) / Math.max(1e-6, c.measures.getOrDefault("duracao", 1.0)));
            s1.sentences.add(fill(tpl.get("como_jogar"), Map.of("proposito", rep.purposeName == null ? "Sem propósito conhecido" : rep.purposeName,
                    "inicia", pct(inicia), "segura", n1(segura), "vivo", pct(vivo), "ult", ultPerS <= 1e-9 ? "—" : n0(1 / ultPerS))) + src(fonte));
        }
        out.sections.add(s1);
        // 2. good and bad matchups
        Section s2 = new Section("Matchups bons e ruins");
        Map<String, Double> parts = meanParts(rep.cells);
        List<Map.Entry<String, Double>> opps = new ArrayList<>(rep.byOpponent.entrySet());
        opps.sort(Map.Entry.comparingByValue());
        for (int i = opps.size() - 1; i >= Math.max(0, opps.size() - 3); i--) {
            s2.sentences.add(matchup(tpl.get("matchup_bom"), opps.get(i), rep, parts, true) + src(fonte));
        }
        for (int i = 0; i < Math.min(3, opps.size()); i++) {
            if (opps.size() > 3 || i < opps.size() - 3) {
                s2.sentences.add(matchup(tpl.get("matchup_ruim"), opps.get(i), rep, parts, false) + src(fonte));
            }
        }
        Map<String, List<double[]>> mechIn = new LinkedHashMap<>();
        Map<String, List<double[]>> mechOut = new LinkedHashMap<>();
        Set<String> allMech = new LinkedHashSet<>();
        Map<String, List<String>> mechOf = new LinkedHashMap<>();
        for (RealCaseService.Cell c : rep.cells) {
            if (c.error == null) {
                List<String> ms = mechOf.computeIfAbsent(c.kase.opponent, o -> guides.mechanics(o));
                allMech.addAll(ms);
            }
        }
        for (RealCaseService.Cell c : rep.cells) {
            if (c.error != null) {
                continue;
            }
            for (String mech : allMech) {
                (mechOf.get(c.kase.opponent).contains(mech) ? mechIn : mechOut).computeIfAbsent(mech, x -> new ArrayList<>())
                        .add(new double[] {c.score, c.kase.weight});
            }
        }
        List<Object[]> badMech = new ArrayList<>();
        for (String mech : allMech) {
            if (!mechIn.containsKey(mech) || !mechOut.containsKey(mech)) {
                continue;
            }
            double a = RealCaseModel.weighted(mechIn.get(mech));
            double b = RealCaseModel.weighted(mechOut.get(mech));
            if (a < b - 5) {
                badMech.add(new Object[] {a - b, mech, a, b, mechIn.get(mech).size()});
            }
        }
        badMech.sort((x, y) -> Double.compare((double) x[0], (double) y[0]));
        for (int i = 0; i < Math.min(2, badMech.size()); i++) {
            Object[] x = badMech.get(i);
            s2.sentences.add(fill(tpl.get("mecanica_ruim"), Map.of("mecanica", (String) x[1], "nota", n0((double) x[2]), "n",
                    String.valueOf(x[4]), "media", n0((double) x[3]))) + src(fonte));
        }
        out.sections.add(s2);
        // 3. items' weak points (the core's path)
        Section s3 = new Section("Pontos fracos de itens");
        BuildData.Build core = new Paths(g, base).core();
        List<Model.ItemDef> path = new ArrayList<>();
        core.steps.forEach(st -> {
            Model.ItemDef d = st.itemId == null ? null : planner.referenceData().items.get(st.itemId);
            if (d != null && ("aprimorado".equals(d.section) || d.boots())) {
                path.add(d);
            }
        });
        for (Object o : list(rules.get("cobertura"))) {
            Map<String, Object> rule = map(o);
            int at = -1;
            for (int i = 0; i < path.size() && at < 0; i++) {
                if (covers(path.get(i), rule)) {
                    at = i;
                }
            }
            String coisa = String.valueOf(rule.getOrDefault("nome", rule.get("chave")));
            if (at < 0) {
                s3.sentences.add(fill(tpl.get("falta_item"), Map.of("coisa", coisa, "quando", "no caminho principal (" + path.size() + " itens)")) + " (o núcleo da guia)");
            } else {
                s3.sentences.add(fill(tpl.get("tem_item"), Map.of("coisa", capital(coisa), "item", path.get(at).name, "posicao", String.valueOf(at + 1))) + " (o núcleo da guia)");
            }
        }
        out.sections.add(s3);
        // 4. constancy: long cooldown passives and runes, the items measured with and without
        Section s4 = new Section("Constância");
        double longCd = PurposeModel.num(rules.get("recarga_longa"), 20);
        RealCaseModel.Budget cb = copy(budget);
        cb.types = new ArrayList<>();
        list(rules.get("constancia_tipos")).forEach(x -> cb.types.add(String.valueOf(x)));
        cb.paces = List.of("padrao");
        Double withAll = null;
        for (Model.ItemDef d : path) {
            double cd = longestCooldown(d.name, null);
            if (cd < longCd || (job != null && job.stop)) {
                continue;
            }
            if (job != null) {
                job.stage = "constância: " + d.name;
            }
            if (withAll == null) {
                withAll = cases.measure(k -> core, base, null, ln, cb, seed, null, null, null, () -> job != null && job.stop).note;
            }
            double without = cases.measure(k -> core, base, null, ln, cb, seed, null, Set.of(d.id), null, () -> job != null && job.stop).note;
            s4.sentences.add(fill(tpl.get("constancia_item"), Map.of("fonte_passiva", d.name, "recarga", n0(cd), "com", n0(withAll),
                    "sem", n0(without), "delta", signed(withAll - without))) + src(String.format(Locale.ROOT, "casos reais de %s", String.join(" e ", cb.types))));
        }
        BuildData.RunePage page = core.runePage;
        if (page != null) {
            List<String> runes = new ArrayList<>();
            if (page.keystone != null) {
                runes.add(page.keystone);
            }
            if (page.primaryRunes != null) {
                runes.addAll(page.primaryRunes);
            }
            if (page.secondaryRune != null) {
                runes.add(page.secondaryRune);
            }
            for (String rune : runes) {
                double cd = longestCooldown(null, rune);
                if (cd >= longCd) {
                    s4.sentences.add(fill(tpl.get("constancia_runa"), Map.of("fonte_passiva", rune, "recarga", n0(cd))) + " (combate_7_3h.yml)");
                }
            }
        }
        if (s4.sentences.isEmpty()) {
            s4.sentences.add(String.valueOf(tpl.get("constancia_nada")));
        }
        out.sections.add(s4);
        // 5. pace
        Section s5 = new Section("Depende de ritmo");
        if (rep.byPace.containsKey("atras") && rep.byPace.containsKey("frente")) {
            double a = rep.byPace.get("atras");
            double p = rep.byPace.getOrDefault("padrao", rep.note);
            double f = rep.byPace.get("frente");
            String leitura = p - a >= 5 ? fill(tpl.get("ritmo_cai"), Map.of("queda", n0(p - a))) : String.valueOf(tpl.get("ritmo_estavel"));
            s5.sentences.add(fill(tpl.get("ritmo"), Map.of("atras", n0(a), "padrao", n0(p), "frente", n0(f), "leitura", leitura)) + src(fonte));
        } else {
            s5.sentences.add("O orçamento " + budgetName + " mede só o ritmo padrão: use o padrão ou o completo para ler atrás e à frente.");
        }
        out.sections.add(s5);
        // 6. against split
        Section s6 = new Section("Contra split");
        List<double[]> split = new ArrayList<>();
        for (RealCaseService.Cell c : rep.cells) {
            if (c.error == null && mechOf.getOrDefault(c.kase.opponent, List.of()).contains("split")) {
                split.add(new double[] {c.score, c.kase.weight});
            }
        }
        if (split.isEmpty()) {
            s6.sentences.add(String.valueOf(tpl.get("split_nenhum")));
        } else {
            s6.sentences.add(fill(tpl.get("split"), Map.of("nota", n0(RealCaseModel.weighted(split)), "n", String.valueOf(split.size()),
                    "media", n0(rep.note))) + src(fonte));
        }
        out.sections.add(s6);
        out.sections.add(branches(g, m, tpl, fonte));
        out.seconds = (System.nanoTime() - t0) / 1e9;
        return out;
    }

    /**
     * Rodada 28, part 6: each branch with the condition that sends to it, what it buys instead of the core and its note
     * on the cases that read it; a profile condition says where the profile comes from; the pre-match lines with their
     * reason (the recipe's measure, when the assembly put them there).
     */
    Section branches(GuideService.View g, Matrix m, Map<String, Object> tpl, String fonte) {
        Section s = new Section("Os ramos e o porquê");
        Map<Long, Model.ItemDef> items = planner.referenceData().items;
        java.util.function.Function<List<Guide.Node>, String> names = steps -> {
            List<String> out = new ArrayList<>();
            for (Guide.Node n : steps) {
                if ("runas".equals(n.decision)) {
                    out.add("runas " + (n.runePage == null ? "?" : n.runePage.keystone));
                } else if (n.itemId != null) {
                    Model.ItemDef d = items.get(n.itemId);
                    out.add(d == null ? "item " + n.itemId : d.name);
                } else if (n.decision != null) {
                    out.add(n.decision);
                }
            }
            return out.isEmpty() ? "nada" : String.join(", ", out);
        };
        GuideGraph.Shape shape = GuideGraph.shape(g.nodes);
        if (shape.branches.isEmpty()) {
            s.sentences.add(String.valueOf(tpl.get("ramos_nenhum")));
        }
        boolean profile = false;
        for (GuideGraph.Branch b : shape.branches) {
            String when = String.join(" e ", b.when);
            String label = "ramo: " + when;
            // the branch's cases, with any pre-match line ("ramo: X · pré-partida: Y" counts for "ramo: X")
            double sum = 0;
            int cnt = 0;
            for (Map.Entry<String, Double> e : m.byPath.entrySet()) {
                if (e.getKey().equals(label) || e.getKey().startsWith(label + " · pré-partida")) {
                    int k = m.casesByPath.getOrDefault(e.getKey(), 0);
                    sum += e.getValue() * k;
                    cnt += k;
                }
            }
            Double note = cnt == 0 ? null : sum / cnt;
            Integer n = cnt;
            Map<String, String> v = new LinkedHashMap<>();
            v.put("quando", when);
            v.put("passos", names.apply(b.steps));
            v.put("trocados", names.apply(b.replaced));
            if (note != null && n != null && n > 0) {
                v.put("nota", n0(note));
                v.put("n", String.valueOf(n));
                v.put("nucleo", m.coreNote == null ? "—" : n0(m.coreNote));
                s.sentences.add(fill(tpl.get("ramo"), v) + src(fonte));
            } else {
                s.sentences.add(fill(tpl.get("ramo_sem_casos"), v));
            }
            profile |= b.conditions.stream().anyMatch(c -> c.type != null && c.type.endsWith("_perfil"));
        }
        if (profile) {
            s.sentences.add(String.valueOf(tpl.get("ramo_perfil")));
        }
        for (Guide.PreMatch pm : g.prePartida == null ? List.<Guide.PreMatch>of() : g.prePartida) {
            Map<String, String> v = new LinkedHashMap<>();
            v.put("quando", pm.cond == null ? "sempre" : "quando " + Guide.describe(pm.cond));
            v.put("fundamental", pm.runePage == null || pm.runePage.keystone == null ? "a página da build" : pm.runePage.keystone);
            v.put("feiticos", pm.spells == null || pm.spells.isEmpty() ? "os da build" : String.join(" e ", pm.spells));
            v.put("porque", pm.note == null ? "" : " " + pm.note.substring(0, 1).toUpperCase(Locale.ROOT) + pm.note.substring(1) + ".");
            s.sentences.add(fill(tpl.get("pre_partida"), v));
        }
        return s;
    }

    /** Whether an item gives what a coverage rule asks (an effect type, or boots with a stat). */
    boolean covers(Model.ItemDef d, Map<String, Object> rule) {
        if (rule.get("efeito") != null) {
            String want = String.valueOf(rule.get("efeito"));
            if (combat.effects(d.name).stream().anyMatch(e -> want.equals(String.valueOf(e.get("tipo"))))) {
                return true;
            }
        }
        if (rule.get("bota_status") != null && d.boots()) {
            String want = String.valueOf(rule.get("bota_status"));
            return d.stats.stream().anyMatch(l -> want.equals(l.type) && l.value != null && l.value > 0);
        }
        if (rule.get("status") != null) {
            String want = String.valueOf(rule.get("status"));
            double min = PurposeModel.num(rule.get("minimo"), 1);
            return d.stats.stream().anyMatch(l -> want.equals(l.type) && l.value != null && l.value >= min);
        }
        return false;
    }

    /** The longest cooldown of an item's effects and triggers ("Item|Passive"), or of a rune's. */
    double longestCooldown(String item, String rune) {
        double best = 0;
        List<Map<String, Object>> effects = item != null ? combat.effects(item) : combat.runeEffects(rune);
        for (Map<String, Object> e : effects) {
            best = Math.max(best, PurposeModel.num(e.get("recarga"), 0));
        }
        for (Map.Entry<String, Map<String, Object>> t : combat.triggers().entrySet()) {
            String k = t.getKey();
            boolean mine = item != null ? k.startsWith(item + "|") : k.equals(rune);
            if (mine) {
                best = Math.max(best, PurposeModel.num(t.getValue().get("recarga"), 0));
            }
        }
        return best;
    }

    private String matchup(Object template, Map.Entry<String, Double> opp, RealCaseService.Report rep, Map<String, Double> mean, boolean good) {
        Map<String, Double> theirs = meanParts(rep.cells.stream().filter(c -> opp.getKey().equals(c.kase.opponent)).collect(java.util.stream.Collectors.toList()));
        String measure = "—";
        double v = 0;
        double avg = 0;
        double gap = good ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
        for (Map.Entry<String, Double> e : theirs.entrySet()) {
            double d = e.getValue() - mean.getOrDefault(e.getKey(), e.getValue());
            if (good ? d > gap : d < gap) {
                gap = d;
                measure = e.getKey();
                v = e.getValue();
                avg = mean.getOrDefault(e.getKey(), e.getValue());
            }
        }
        return fill(template, Map.of("campeao", opp.getKey(), "nota", n0(opp.getValue()), "media", n0(rep.note), "medida", measure,
                "valor", n0(100 * v), "valor_medio", n0(100 * avg)));
    }

    static Map<String, Double> meanParts(List<RealCaseService.Cell> cells) {
        Map<String, double[]> acc = new LinkedHashMap<>();
        for (RealCaseService.Cell c : cells) {
            if (c.error != null) {
                continue;
            }
            c.parts.forEach((k, v) -> {
                double[] a = acc.computeIfAbsent(k, x -> new double[2]);
                a[0] += v * c.kase.weight;
                a[1] += c.kase.weight;
            });
        }
        Map<String, Double> out = new LinkedHashMap<>();
        acc.forEach((k, a) -> out.put(k, a[1] <= 0 ? 0 : a[0] / a[1]));
        return out;
    }

    static double avg(List<RealCaseService.Cell> cells, java.util.function.ToDoubleFunction<RealCaseService.Cell> f) {
        return cells.stream().mapToDouble(f).average().orElse(0);
    }

    static RealCaseModel.Budget copy(RealCaseModel.Budget b) {
        RealCaseModel.Budget c = new RealCaseModel.Budget();
        c.opponents = b.opponents;
        c.compositions = b.compositions;
        c.minutes = new ArrayList<>(b.minutes);
        c.types = new ArrayList<>(b.types);
        c.paces = new ArrayList<>(b.paces);
        c.seeds = b.seeds;
        return c;
    }

    static String fill(Object template, Map<String, String> values) {
        String s = String.valueOf(template);
        for (Map.Entry<String, String> e : values.entrySet()) {
            s = s.replace("{" + e.getKey() + "}", e.getValue());
        }
        return s;
    }

    private static String src(String fonte) {
        return " (" + fonte + ")";
    }

    static String n0(double v) {
        return String.format(Locale.ROOT, "%.0f", v);
    }

    static String n1(double v) {
        return String.format(Locale.ROOT, "%.1f", v).replace('.', ',');
    }

    static String pct(double v) {
        return String.format(Locale.ROOT, "%.0f", 100 * v);
    }

    static String signed(double v) {
        return (v >= 0 ? "+" : "") + String.format(Locale.ROOT, "%.0f", v);
    }

    static String capital(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    @SuppressWarnings("unchecked")
    static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : List.of();
    }

    /** A guide by id, or a saved build as a guide with only a core (to read a linear build the same way). */
    public GuideService.View guideOrBuild(Long guideId, Long buildId) {
        if (guideId != null) {
            return guides.get(guideId);
        }
        BuildData.Build b = builds.findBuild(buildId).orElseThrow(() -> new IllegalArgumentException("Build " + buildId + " não existe."));
        GuideService.View v = new GuideService.View();
        v.unitCode = b.unitCode;
        v.name = b.name;
        List<Long> order = new ArrayList<>();
        b.steps.forEach(st -> {
            if (st.itemId != null && !st.sell() && !order.contains(st.itemId)) {
                order.add(st.itemId);
            }
        });
        GuideAssembly.Candidate c = new GuideAssembly.Candidate();
        c.order = order;
        Set<Long> boots = new LinkedHashSet<>();
        planner.referenceData().items.values().forEach(d -> {
            if (d.boots()) {
                boots.add(d.id);
            }
        });
        c.boots = boots;
        v.nodes = GuideAssembly.decisions(c);
        return v;
    }
}
