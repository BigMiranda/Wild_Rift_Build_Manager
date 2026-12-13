package com.ornnplanner.api;

import com.ornnplanner.arena.winprob.ForkService;
import com.ornnplanner.arena.winprob.WinProbabilityService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Rodada 27: the win probability w(x) (Relatórios › Probabilidade de vitória). Local only. */
@RestController
@RequestMapping("/api/vitoria")
@Profile("!" + PublicMode.PROFILE)
public class WinProbabilityController {

    private final WinProbabilityService service;
    private final ForkService forks;

    public WinProbabilityController(WinProbabilityService service, ForkService forks) {
        this.service = service;
        this.forks = forks;
    }

    /** The data, the generation job and the last fit (its evaluation and the real calibration). */
    @GetMapping
    public Map<String, Object> get() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dados", service.data());
        out.put("geracao", service.status());
        out.put("ajuste", service.current());
        out.put("tese", forks.status());
        out.put("tese_campeoes", forks.thesisChampions());
        out.put("tese_resultados", forks.thesisResults());
        return out;
    }

    /** Part 3: the thesis case of a champion (the seed's first when none), in the background. */
    @PostMapping("/tese")
    public ForkService.Status thesis(@RequestParam(required = false) String campeao) {
        return forks.startThesis(campeao);
    }

    /** Part 2: one fork, as asked (the match, the seat, when, the options). */
    @PostMapping("/bifurcar")
    public ForkService.ExperimentResult fork(@RequestBody ForkService.Experiment e) {
        return forks.run(e);
    }

    /** Part 2 in a guide: its branches measured by forks (background), and the last measure. */
    @PostMapping("/guia/{id}")
    public ForkService.Status guide(@org.springframework.web.bind.annotation.PathVariable long id) {
        return forks.startGuide(id);
    }

    @GetMapping("/guia/{id}")
    public Map<String, Object> guideResult(@org.springframework.web.bind.annotation.PathVariable long id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("job", forks.status());
        out.put("resultado", forks.guideResult(id));
        return out;
    }

    @PostMapping("/gerar")
    public WinProbabilityService.Status generate(@RequestParam(required = false) Integer partidas) {
        return service.generate(partidas);
    }

    @PostMapping("/ajustar")
    public Map<String, Object> fit() {
        return service.fit();
    }
}
