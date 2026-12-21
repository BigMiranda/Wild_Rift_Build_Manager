package com.ornnplanner.api;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.BuildSourceService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.repo.BuildRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * The Arena's "Build de…": a champion's builds from the real matches, the Discovery and the natural progression, as builds
 * that are not saved. Local only (the user's matches never reach the public version).
 */
@RestController
@RequestMapping("/api/arena/fontes-build")
@Profile("!" + PublicMode.PROFILE)
public class BuildSourceController {

    private final BuildSourceService sources;

    public BuildSourceController(BuildSourceService sources) {
        this.sources = sources;
    }

    @GetMapping
    public Map<String, Object> options(@RequestParam String campeao) {
        return sources.options(campeao);
    }

    /** fonte=partida (partida, jogador), descoberta (id: padrao, ranqueada:i, nicho:...) or progressao (id: 0..2). */
    @GetMapping("/build")
    public BuildData.Build build(@RequestParam String campeao, @RequestParam String fonte,
                                       @RequestParam(required = false) Long partida,
                                       @RequestParam(required = false) String jogador,
                                       @RequestParam(required = false) String id) {
        try {
            return sources.build(campeao, fonte, partida, jogador, id);
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
