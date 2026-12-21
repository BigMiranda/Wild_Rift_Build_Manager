package com.ornnplanner.api;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.purpose.RealCaseModel;
import com.ornnplanner.arena.purpose.RealCaseService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 22, part 2: a build against its real cases (local only: it fights). */
@RestController
@RequestMapping("/api/casos-reais")
@Profile("!" + PublicMode.PROFILE)
public class RealCaseController {

    private final RealCaseService cases;
    private final BuildRepository builds;
    private final com.ornnplanner.arena.purpose.PurposeService purposes;

    public RealCaseController(RealCaseService cases, BuildRepository builds, com.ornnplanner.arena.purpose.PurposeService purposes) {
        this.cases = cases;
        this.builds = builds;
        this.purposes = purposes;
    }

    public static class Start {
        public Long buildId;
        public BuildData.Build build;
        public String proposito;
        public String rota;
        public String orcamento = "rapido";
        public long semente = 1;
    }

    @PostMapping
    public RealCaseService.Job start(@RequestBody Start s) {
        BuildData.Build b = s.build != null ? s.build : s.buildId == null ? null : builds.findBuild(s.buildId).orElse(null);
        if (b == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha uma build.");
        }
        return cases.start(b, s.proposito, s.rota, s.orcamento, s.semente);
    }

    @GetMapping("/{id}")
    public RealCaseService.Job job(@PathVariable long id) {
        RealCaseService.Job j = cases.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return j;
    }

    @PostMapping("/{id}/parar")
    public void stop(@PathVariable long id) {
        cases.stop(id);
    }

    /** The cases a champion would be tested in (no fight): the lane opponents and their weights, the budget's size. */
    @GetMapping("/previa")
    public Map<String, Object> preview(@RequestParam String campeao, @RequestParam(required = false) String rota,
                                       @RequestParam(defaultValue = "rapido") String orcamento) {
        // a champion's name or a build's unit code
        if (purposes.champion(campeao) == null && purposes.championOf(campeao) != null) {
            campeao = purposes.championOf(campeao);
        }
        String lane = rota == null ? cases.laneOf(campeao) : rota;
        List<RealCaseModel.Case> list = RealCaseModel.cases(campeao, lane, cases.presence(), cases.budget(orcamento), 1);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rota", lane);
        out.put("lutas", list.size());
        out.put("adversarios", cases.laneOpponents(campeao, lane, cases.budget(orcamento).opponents));
        return out;
    }
}
