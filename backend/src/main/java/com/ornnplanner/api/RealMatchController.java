package com.ornnplanner.api;

import com.ornnplanner.arena.draft.RealMatchScreenService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Rodada 29: the real match on a screen of its own (Partidas › Lista / Partida). Local only: the user's matches, details,
 * simulations and applications never reach the public version.
 */
@RestController
@RequestMapping("/api/partidas-reais")
@Profile("!" + PublicMode.PROFILE)
public class RealMatchController {

    private final RealMatchScreenService screen;

    public RealMatchController(RealMatchScreenService screen) {
        this.screen = screen;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return screen.list();
    }

    /** What the database can keep of a match: tables, columns and the keys of their JSON (part 1's inventory). */
    @GetMapping("/inventario")
    public List<Map<String, Object>> inventory() {
        return screen.inventory();
    }

    @GetMapping("/{id}")
    public Map<String, Object> match(@PathVariable long id) {
        try {
            return screen.screen(id);
        } catch (IllegalArgumentException | org.springframework.dao.EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }
}
