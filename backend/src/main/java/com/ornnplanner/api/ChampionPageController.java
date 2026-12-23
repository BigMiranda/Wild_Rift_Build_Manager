package com.ornnplanner.api;

import com.ornnplanner.arena.page.ChampionPageService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** The champion's page and the grid that opens it (docs/reconstrucao.md). The site reads both exported (tools/caixa_api.py). */
@RestController
@RequestMapping("/api/campeoes")
@Profile("!" + PublicMode.PROFILE)
public class ChampionPageController {

    private final ChampionPageService pages;

    public ChampionPageController(ChampionPageService pages) {
        this.pages = pages;
    }

    @GetMapping
    public Map<String, Object> index() {
        return pages.index();
    }

    @GetMapping("/{code}")
    public ChampionPageService.Page page(@PathVariable String code) {
        ChampionPageService.Page p = pages.page(code);
        if (p == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "campeão desconhecido: " + code);
        }
        return p;
    }
}
