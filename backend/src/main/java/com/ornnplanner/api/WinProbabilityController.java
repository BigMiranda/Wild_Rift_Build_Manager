package com.ornnplanner.api;

import com.ornnplanner.arena.winprob.WinProbabilityService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

    public WinProbabilityController(WinProbabilityService service) {
        this.service = service;
    }

    /** The data, the generation job and the last fit (its evaluation and the real calibration). */
    @GetMapping
    public Map<String, Object> get() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dados", service.data());
        out.put("geracao", service.status());
        out.put("ajuste", service.current());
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
