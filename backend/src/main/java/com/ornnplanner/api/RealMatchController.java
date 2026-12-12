package com.ornnplanner.api;

import com.ornnplanner.arena.draft.RealMatchScreenService;
import com.ornnplanner.arena.draft.UserPathService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
    private final UserPathService paths;

    public RealMatchController(RealMatchScreenService screen, UserPathService paths) {
        this.screen = screen;
        this.paths = paths;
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

    // ------------------------------------------------------------------ part 2: the details given by the user

    /** The first draft of a player's path (the progression's order, the gold clock's minutes), all an estimate. */
    @GetMapping("/{id}/caminho/{jogador}/sugestao")
    public Map<String, Object> suggestPath(@PathVariable long id, @PathVariable String jogador) {
        try {
            return paths.suggest(id, jogador);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/{id}/caminho/{jogador}")
    public Map<String, Object> path(@PathVariable long id, @PathVariable String jogador) {
        Map<String, Object> p = paths.find(id, jogador);
        if (p == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sem caminho dado para " + jogador + ".");
        }
        return p;
    }

    /** Saves a path: refused (400, with what differs) unless it ends in the build read or corrected. */
    @PutMapping("/{id}/caminho/{jogador}")
    public Map<String, Object> savePath(@PathVariable long id, @PathVariable String jogador, @RequestBody Map<String, Object> path) {
        try {
            return paths.save(id, jogador, path);
        } catch (IllegalArgumentException | java.io.IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @DeleteMapping("/{id}/caminho/{jogador}")
    public void deletePath(@PathVariable long id, @PathVariable String jogador) {
        paths.delete(id, jogador);
    }
}
