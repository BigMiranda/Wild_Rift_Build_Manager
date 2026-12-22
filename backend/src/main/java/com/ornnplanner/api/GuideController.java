package com.ornnplanner.api;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.repo.BuildRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** The guides (Rodada 9, part 7): saved trees of decisions, read against a match, evaluated and suggested. */
@RestController
@RequestMapping("/api/guides")
public class GuideController {

    private final GuideService guides;
    private final BuildRepository builds;
    private final com.ornnplanner.arena.guide.ChampionExamples examples;

    public GuideController(GuideService guides, BuildRepository builds, com.ornnplanner.arena.guide.ChampionExamples examples) {
        this.guides = guides;
        this.builds = builds;
        this.examples = examples;
    }

    /**
     * Rodada 39: every champion as the guides' conditions read it, with where each trait comes from and a preview of a
     * common build (what a condition's explanation shows). Exported to the box as it is: only counts of real matches.
     */
    @GetMapping("/exemplos")
    public List<com.ornnplanner.arena.guide.ChampionExamples.Example> examples() {
        return examples.all();
    }

    @GetMapping
    public List<GuideService.View> list(@RequestParam(required = false) String unit) {
        return guides.list(unit);
    }

    @GetMapping("/{id}")
    public GuideService.View get(@PathVariable long id) {
        return guides.get(id);
    }

    @PostMapping
    public GuideService.View create(@RequestBody GuideService.View v) {
        v.id = null;
        return guides.save(v);
    }

    @PutMapping("/{id}")
    public GuideService.View update(@PathVariable long id, @RequestBody GuideService.View v) {
        v.id = id;
        return guides.save(v);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        guides.delete(id);
    }

    /** A guide (saved, or the one being edited in the body's {@code guide}) read against a match. */
    public static class Resolve {
        public GuideService.View guide;
        public GuideService.Match match = new GuideService.Match();
    }

    @PostMapping("/resolve")
    public GuideService.Reading resolve(@RequestBody Resolve r) {
        return guides.resolve(r.guide, r.match);
    }

    public static class Evaluate {
        public GuideService.View guide;
        public Long buildId;
        public BuildData.Build build;
    }

    @PostMapping("/evaluate")
    public GuideService.Evaluation evaluate(@RequestBody Evaluate e) {
        BuildData.Build b = e.build != null ? e.build : builds.findBuild(e.buildId == null ? -1 : e.buildId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha uma build."));
        return guides.evaluate(e.guide, b);
    }

    @PostMapping("/suggest")
    public GuideService.View suggest(@RequestBody GuideService.Suggest s) {
        return guides.suggest(s);
    }

    public static class Reduce {
        public GuideService.View guide;
        public Long guideId;
        public GuideService.DraftContext draft = new GuideService.DraftContext();
    }

    /**
     * Rodada 22, part 4: a guide (given or saved) reduced to the branches of a match whose draft is known, with its core
     * and branches, and its reading now (the purchases in order).
     */
    @PostMapping("/reduzir")
    public java.util.Map<String, Object> reduce(@RequestBody Reduce r) {
        GuideService.View g = r.guide != null ? r.guide : guides.get(r.guideId == null ? -1 : r.guideId);
        GuideService.View reduced = guides.reduce(g, r.draft);
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("guia", reduced);
        out.put("forma", guides.shape(reduced));
        out.put("caminhos", guides.linear(reduced, null));
        return out;
    }

    /** The guide tree: what each condition of the guide answers in a match (node id -> yes / no), to light its path up. */
    @PostMapping("/respostas")
    public java.util.Map<String, Boolean> answers(@RequestBody Reduce r) {
        return guides.answers(r.guide != null ? r.guide : guides.get(r.guideId == null ? -1 : r.guideId), r.draft);
    }

    /** Rodada 22: the guide as a core and its branches (only the piece that changes), and the graph. */
    @PostMapping("/forma")
    public com.ornnplanner.arena.guide.GuideGraph.Shape shape(@RequestBody Evaluate e) {
        return guides.shape(e.guide);
    }

    /** Rodada 22: one linear build per path of the guide (on the given build, when there is one), to compare or save. */
    @PostMapping("/caminhos")
    public java.util.List<java.util.Map<String, Object>> linear(@RequestBody Evaluate e) {
        BuildData.Build b = e.build != null ? e.build : e.buildId == null ? null : builds.findBuild(e.buildId).orElse(null);
        return guides.linear(e.guide, b);
    }
}
