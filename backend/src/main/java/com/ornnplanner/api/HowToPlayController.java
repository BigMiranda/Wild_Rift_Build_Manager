package com.ornnplanner.api;

import com.ornnplanner.arena.style.HowToPlayModel;
import com.ornnplanner.arena.style.HowToPlayService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Rodada 28, part 5: the "Como jogar" card (local only). */
@RestController
@RequestMapping("/api/como-jogar")
@Profile("!" + PublicMode.PROFILE)
public class HowToPlayController {

    private final HowToPlayService service;

    public HowToPlayController(HowToPlayService service) {
        this.service = service;
    }

    /** The card of a champion: by a style key, else by the build's keystone, else the likeliest; against a lane opponent. */
    @GetMapping
    public HowToPlayModel.Card card(@RequestParam String campeao, @RequestParam(required = false) String estilo,
                                    @RequestParam(required = false) String essencial, @RequestParam(required = false) String oponente) {
        try {
            return service.card(campeao, estilo, essencial, oponente);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
