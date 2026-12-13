package com.ornnplanner.api;

import com.ornnplanner.arena.style.StyleService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/** Rodada 28: the game plans and a champion's game styles (candidates and the user's), local only. */
@RestController
@RequestMapping("/api/estilos")
@Profile("!" + PublicMode.PROFILE)
public class StyleController {

    private final StyleService styles;

    public StyleController(StyleService styles) {
        this.styles = styles;
    }

    /** The game plans of the seed (all EST). */
    @GetMapping("/planos")
    public List<Map<String, Object>> plans() {
        return styles.plans().list();
    }

    /** A champion's styles: the candidates, likeliest first, then the user's. */
    @GetMapping
    public List<StyleService.Style> of(@RequestParam String campeao) {
        return styles.styles(campeao);
    }

    /** A style made by hand: {rota, proposito, postura, essencial, secundaria, plano, nome}. */
    @PostMapping
    public StyleService.Style save(@RequestParam String campeao, @RequestBody Map<String, Object> data) {
        try {
            return styles.saveUserStyle(campeao, data);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        styles.deleteUserStyle(id);
    }
}
