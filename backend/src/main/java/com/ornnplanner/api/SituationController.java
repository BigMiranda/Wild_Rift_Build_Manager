package com.ornnplanner.api;

import com.ornnplanner.arena.draft.SituationService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Rodada 23, part 2: "Qual a melhor forma de jogar agora?" for an ally of the live game (local only: it fights). */
@RestController
@RequestMapping("/api/draft/situacao")
@Profile("!" + PublicMode.PROFILE)
public class SituationController {

    private final SituationService situations;

    public SituationController(SituationService situations) {
        this.situations = situations;
    }

    @PostMapping
    public SituationService.Answer evaluate(@RequestBody SituationService.Request r) {
        try {
            return situations.evaluate(r);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
