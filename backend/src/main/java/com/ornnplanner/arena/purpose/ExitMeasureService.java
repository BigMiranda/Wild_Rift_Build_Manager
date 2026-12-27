package com.ornnplanner.arena.purpose;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.guide.ExitQualities;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.guide.GuideSettings;
import com.ornnplanner.repo.BuildRepository;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 34, part 4: each exit of a guide measured on the real cases (its build, its page and spells, its purpose), into
 * its qualities, the AI's note with the confidence beside it, the note by the opponents' profile and, unless the user
 * renamed it, its name (`ExitQualities`, rules in `qualidades` of guias_<patch>.yml). A guide with exits of its own keeps
 * the measures; an old guide's derived exits are only reported (they have nowhere to be kept).
 */
@Service
public class ExitMeasureService {

    private final GuideService guides;
    private final RealCaseService cases;
    private final GuideSettings settings;

    public ExitMeasureService(@Lazy GuideService guides, RealCaseService cases, GuideSettings settings) {
        this.guides = guides;
        this.cases = cases;
        this.settings = settings;
    }

    public ExitQualities.Rules rules() {
        return ExitQualities.Rules.of(settings.block("qualidades"));
    }

    /** The budget of the seed's `qualidades.orcamento` (rapido by default). */
    public RealCaseModel.Budget budget(String asked) {
        Object b = settings.block("qualidades").get("orcamento");
        return cases.budget(asked != null ? asked : b == null ? "rapido" : String.valueOf(b));
    }

    /** An exit's build: the base with the exit's order, page and spells. */
    public BuildData.Build buildOf(BuildData.Build base, Guide.Exit e) {
        BuildData.Build b = e.itens == null || e.itens.isEmpty() ? guides.withOrderPublic(base, orderOf(base))
                : guides.withOrderPublic(base, e.itens);
        if (e.runePage != null) {
            b.runePage = e.runePage;
        }
        if (e.feiticos != null && !e.feiticos.isEmpty()) {
            b.spells = new ArrayList<>(e.feiticos);
        }
        b.name = base.name + " · " + e.nome;
        // Rodada 34: the fights play the exit's plan (its rule at the lane's minutes, else its own)
        String byRule = Guide.planAt(e.regras, 10);
        return cases.withPlan(b, byRule != null ? byRule : e.plano);
    }

    private static List<Long> orderOf(BuildData.Build b) {
        List<Long> out = new ArrayList<>();
        b.steps.forEach(s -> {
            if (s.itemId != null && !s.sell() && !out.contains(s.itemId)) {
                out.add(s.itemId);
            }
        });
        return out;
    }

    /** One exit's qualities from its fights (no saving). */
    public Map<String, Object> measure(Guide.Exit e, BuildData.Build base, RealCaseModel.Budget budget, long seed,
                                       RealCaseService.Progress progress, java.util.function.BooleanSupplier stop) {
        RealCaseService.Report r = cases.measure(buildOf(base, e), e.proposito, null, budget, seed, progress, stop);
        Map<String, Object> q = ExitQualities.of(fights(r), guides.profileReader(), rules());
        q.put("proposito", r.purpose);
        q.put("lutas", r.fights);
        return q;
    }

    /** The fights of a report as the qualities read them (cells with an error are left out; scores 0-100). */
    public static List<ExitQualities.Fight> fights(RealCaseService.Report r) {
        List<ExitQualities.Fight> out = new ArrayList<>();
        for (RealCaseService.Cell c : r.cells) {
            if (c.error != null || c.kase == null) {
                continue;
            }
            Double dealt = c.measures.get("dano_causado");
            Double length = c.measures.get("duracao");
            double dps = dealt != null && length != null && length > 0 ? dealt / length : Double.NaN;
            // a case's score is 0-1; the qualities read 0-100
            ExitQualities.Fight f = ExitQualities.Fight.of(c.kase.opponent, c.kase.type, c.kase.minute, 100 * c.score, c.survived, dps);
            f.key = r.seed + "|" + c.kase.key();
            f.enemies.addAll(c.kase.enemies);
            f.enemies.add(c.kase.opponent);
            out.add(f);
        }
        return out;
    }

    /** Applies measured qualities to an exit: note, confidence and (unless renamed) the name. */
    public void apply(Guide.Exit e, Map<String, Object> q) {
        Map<String, Object> kept = new LinkedHashMap<>(q);
        Object stars = kept.remove("nota_ia");
        Object confidence = kept.remove("confianca");
        e.qualidades = kept;
        e.notaIa = stars instanceof Number ? ((Number) stars).doubleValue() : null;
        e.confianca = confidence instanceof Map ? castMap(confidence) : null;
        if (!e.nomeManual) {
            e.nome = ExitQualities.name(kept, rules());
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object o) {
        return (Map<String, Object>) o;
    }

    /**
     * Every exit of a guide measured, in order; the guide is saved with them when it has exits of its own. The job
     * shows the exit being measured and the fights done.
     */
    public Map<String, Object> measureGuide(GuideService.View g, BuildData.Build base, RealCaseModel.Budget budget, long seed,
                                            GuideMeasureService.Job j) {
        long t0 = System.nanoTime();
        boolean own = g.saidas != null && !g.saidas.isEmpty();
        List<Guide.Exit> exits = own ? g.saidas : Guide.derivedExits(g.nodes);
        List<Map<String, Object>> rows = new ArrayList<>();
        int fights = 0;
        j.total = exits.size();
        for (int i = 0; i < exits.size() && !j.stop; i++) {
            Guide.Exit e = exits.get(i);
            j.stage = "saída " + (i + 1) + " de " + exits.size() + ": " + e.nome;
            Map<String, Object> q = measure(e, base, budget, seed, (d, t) -> { }, () -> j.stop);
            fights += q.get("lutas") instanceof Number ? ((Number) q.get("lutas")).intValue() : 0;
            apply(e, q);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", e.id);
            row.put("nome", e.nome);
            row.put("nota_ia", e.notaIa);
            row.put("confianca", e.confianca);
            row.put("qualidades", e.qualidades);
            rows.add(row);
            j.done = i + 1;
        }
        boolean saved = false;
        if (own && !j.stop && g.id != null) {
            guides.save(g);
            saved = true;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("guia", g.name);
        out.put("saidas", rows);
        out.put("guardou", saved);
        out.put("aviso", own ? null : "A guia não tem saídas próprias: as medidas dos caminhos não ficam guardadas.");
        out.put("lutas", fights);
        out.put("segundos", Math.round((System.nanoTime() - t0) / 1e8) / 10.0);
        return out;
    }
}
