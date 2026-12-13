package com.ornnplanner.api;

import com.ornnplanner.arena.style.ThreatProfileService;
import com.ornnplanner.publico.PublicMode;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Rodada 28, part 2: the threat profiles of the game styles (local only). */
@RestController
@RequestMapping("/api/perfis-ameaca")
@Profile("!" + PublicMode.PROFILE)
public class ThreatProfileController {

    private final ThreatProfileService threats;

    public ThreatProfileController(ThreatProfileService threats) {
        this.threats = threats;
    }

    /** A champion's profiles: per style and phase, read from the fights kept; the real matches' damage type. */
    @GetMapping
    public ThreatProfileService.ChampionThreat of(@RequestParam String campeao) {
        try {
            return threats.profile(campeao);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** The seed's labels, phases and thresholds (all EST). */
    @GetMapping("/seed")
    public Map<String, Object> seed() {
        return threats.seed();
    }

    /** How many fights a batch has to run and how long it would take. */
    @GetMapping("/estimativa")
    public Map<String, Object> estimate(@RequestParam(required = false) List<String> campeoes,
                                        @RequestParam(defaultValue = "rapido") String orcamento,
                                        @RequestParam(defaultValue = "false") boolean soProvavel) {
        try {
            return threats.estimate(champions(campeoes), budget(orcamento), soProvavel);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** Starts a batch: {campeoes, orcamento: rapido | completo, so_provavel}. Fights already kept are skipped. */
    @PostMapping("/rodar")
    @SuppressWarnings("unchecked")
    public ThreatProfileService.Job run(@RequestBody Map<String, Object> body) {
        List<String> names = new ArrayList<>();
        if (body.get("campeoes") instanceof List) {
            ((List<Object>) body.get("campeoes")).forEach(o -> names.add(String.valueOf(o)));
        }
        try {
            return threats.start(champions(names), budget(String.valueOf(body.getOrDefault("orcamento", "rapido"))),
                    Boolean.TRUE.equals(body.get("so_provavel")));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @GetMapping("/lotes")
    public List<ThreatProfileService.Job> jobs() {
        return threats.jobs();
    }

    @GetMapping("/lotes/{id}")
    public ThreatProfileService.Job job(@PathVariable long id) {
        ThreatProfileService.Job j = threats.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote desconhecido.");
        }
        return j;
    }

    @PostMapping("/lotes/{id}/parar")
    public void stop(@PathVariable long id) {
        threats.stop(id);
    }

    /** The expected profiles of the seed against the measured ones (agree / disagree). */
    @GetMapping("/esperados")
    public List<Map<String, Object>> expected() {
        return threats.expected();
    }

    private List<String> champions(List<String> names) {
        return names == null || names.isEmpty() ? threats.expectedChampions() : names;
    }

    private static String budget(String b) {
        if (!"rapido".equals(b) && !"completo".equals(b)) {
            throw new IllegalArgumentException("Orçamento desconhecido: " + b + " (rapido ou completo).");
        }
        return b;
    }
}
