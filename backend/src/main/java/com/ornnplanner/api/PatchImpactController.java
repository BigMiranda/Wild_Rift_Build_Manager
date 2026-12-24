package com.ornnplanner.api;

import com.ornnplanner.arena.impact.ImpactModel;
import com.ornnplanner.arena.impact.PatchImpactService;
import com.ornnplanner.arena.impact.PatchNotes;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Admin › Patches › Impacto: what a patch changes, and for whom (local only; the public version answers 404). */
@RestController
@RequestMapping("/api/impacto-patch")
public class PatchImpactController {

    private final PatchImpactService impact;
    private final PatchNotes notes;

    public PatchImpactController(PatchImpactService impact, PatchNotes notes) {
        this.impact = impact;
        this.notes = notes;
    }

    /** Each patch in words, with what the newest complete run measured (the site exports this one). */
    @GetMapping("/notas")
    public List<Map<String, Object>> notes() {
        return notes.list();
    }

    /** The patches, the default pair, the budgets, the job's state and the saved runs. */
    @GetMapping
    public Map<String, Object> info() {
        return impact.info();
    }

    /** The changes, who they reach and the estimated time, before any fight. */
    @GetMapping("/estimativa")
    public PatchImpactService.Estimate estimate(@RequestParam String de, @RequestParam String para,
                                                @RequestParam(defaultValue = "completo") String orcamento,
                                                @RequestParam(required = false) List<String> extra) {
        ImpactModel.Request r = new ImpactModel.Request();
        r.from = de;
        r.to = para;
        r.budget = orcamento;
        r.extra = extra == null ? new ArrayList<>() : extra;
        return impact.estimate(r);
    }

    @PostMapping("/rodar")
    public PatchImpactService.Status run(@RequestBody ImpactModel.Request r) {
        return impact.start(r);
    }

    @GetMapping("/estado")
    public PatchImpactService.Status status() {
        return impact.status();
    }

    @GetMapping("/execucoes")
    public List<Map<String, Object>> runs() {
        return impact.runs();
    }

    @GetMapping("/execucoes/{id}")
    public Map<String, Object> run(@PathVariable long id) {
        return impact.run(id);
    }

    /** Predicted x real, once the meta of the new patch is imported. */
    @GetMapping("/execucoes/{id}/conferencia")
    public Map<String, Object> check(@PathVariable long id) {
        return impact.check(id);
    }
}
