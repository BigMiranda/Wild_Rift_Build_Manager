package com.ornnplanner.api;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.purpose.GuideMeasureService;
import com.ornnplanner.arena.purpose.RealCaseService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Rodada 22, parts 5 and 7: a guide's report, its note on the real cases and guides compared (local only: they fight). */
@RestController
@RequestMapping("/api/guias")
@Profile("!" + PublicMode.PROFILE)
public class GuideMeasureController {

    private final GuideMeasureService measure;
    private final RealCaseService cases;
    private final BuildRepository builds;
    private final com.ornnplanner.arena.purpose.ExitMeasureService exits;

    public GuideMeasureController(GuideMeasureService measure, RealCaseService cases, BuildRepository builds,
                                  com.ornnplanner.arena.purpose.ExitMeasureService exits) {
        this.exits = exits;
        this.measure = measure;
        this.cases = cases;
        this.builds = builds;
    }

    public static class Request {
        /** The guide: one being edited, a saved one, or a saved build read as a guide with only a core. */
        public GuideService.View guide;
        public Long guideId;
        public Long buildIdAsGuide;
        /** More guides to compare (ids, or builds read as guides). */
        public List<Long> guideIds = new ArrayList<>();
        public List<Long> buildIdsAsGuides = new ArrayList<>();
        /** The build that gives the pace, runes and spells (null = the guide's champion's first saved build). */
        public Long baseBuildId;
        public BuildData.Build base;
        public String orcamento = "rapido";
        public long semente = 1;
    }

    private GuideService.View guide(Request r) {
        if (r.guide != null) {
            return r.guide;
        }
        return measure.guideOrBuild(r.guideId, r.buildIdAsGuide);
    }

    private BuildData.Build base(Request r, GuideService.View g) {
        if (r.base != null) {
            return r.base;
        }
        Long id = r.baseBuildId != null ? r.baseBuildId : r.buildIdAsGuide;
        if (id == null) {
            for (BuildData.Build s : builds.findBuildSummaries()) {
                if (g.unitCode != null && g.unitCode.equals(s.unitCode)) {
                    id = s.id;
                    break;
                }
            }
        }
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Precisa de uma build do campeão (o ritmo, as runas e os feitiços).");
        }
        return builds.findBuild(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Build não existe."));
    }

    @PostMapping("/relatorio")
    public GuideMeasureService.Job report(@RequestBody Request r) {
        GuideService.View g = guide(r);
        BuildData.Build b = base(r, g);
        return measure.start(j -> measure.report(g, b, cases.budget(r.orcamento), r.orcamento, r.semente, j));
    }

    @PostMapping("/nota")
    public GuideMeasureService.Job note(@RequestBody Request r) {
        GuideService.View g = guide(r);
        BuildData.Build b = base(r, g);
        return measure.start(j -> measure.matrix(g, b, null, null, cases.budget(r.orcamento), r.semente, true, j));
    }

    /** Rodada 34, part 4: every exit of a guide measured into its qualities, note and name (saved with the guide). */
    @PostMapping("/saidas/medir")
    public GuideMeasureService.Job measureExits(@RequestBody Request r) {
        GuideService.View g = guide(r);
        BuildData.Build b = base(r, g);
        String asked = r.orcamento == null || "rapido".equals(r.orcamento) ? null : r.orcamento;
        return measure.start(j -> exits.measureGuide(g, b, exits.budget(asked), r.semente, j));
    }

    @PostMapping("/comparar")
    public GuideMeasureService.Job compare(@RequestBody Request r) {
        List<GuideService.View> gs = new ArrayList<>();
        if (r.guide != null || r.guideId != null || r.buildIdAsGuide != null) {
            gs.add(guide(r));
        }
        r.guideIds.forEach(id -> gs.add(measure.guideOrBuild(id, null)));
        r.buildIdsAsGuides.forEach(id -> gs.add(measure.guideOrBuild(null, id)));
        if (gs.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha ao menos duas guias.");
        }
        BuildData.Build b = base(r, gs.get(0));
        return measure.start(j -> measure.compare(gs, b, cases.budget(r.orcamento), r.semente, j));
    }

    @GetMapping("/medida/{id}")
    public GuideMeasureService.Job job(@PathVariable long id) {
        GuideMeasureService.Job j = measure.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return j;
    }

    @PostMapping("/medida/{id}/parar")
    public void stop(@PathVariable long id) {
        measure.stop(id);
    }

    /** Forgets the cached real-case fights (after a change in the Arena, the sheets or the AIs). */
    @DeleteMapping("/cache")
    public Map<String, Object> clear() {
        return Map.of("apagadas", cases.clearCache());
    }
}
