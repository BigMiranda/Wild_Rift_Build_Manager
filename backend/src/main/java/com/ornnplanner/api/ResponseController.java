package com.ornnplanner.api;

import com.ornnplanner.arena.style.ResponseModel;
import com.ornnplanner.arena.style.ResponseService;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 28, part 4: the measured responses to each threat profile (local only). */
@RestController
@RequestMapping("/api/respostas")
@Profile("!" + PublicMode.PROFILE)
public class ResponseController {

    private final ResponseService responses;

    public ResponseController(ResponseService responses) {
        this.responses = responses;
    }

    /** The candidates, the experiment and the recipe's criteria (EST). */
    @GetMapping("/seed")
    public Map<String, Object> seed() {
        return responses.seed();
    }

    @GetMapping("/estimativa")
    public Map<String, Object> estimate(@RequestParam(defaultValue = "rapido") String orcamento) {
        return responses.estimate(budget(orcamento));
    }

    /** Starts a batch {orcamento}: the opponents' profiles first, then the missing response fights, then the recipe file. */
    @PostMapping("/rodar")
    public ResponseService.Job run(@RequestBody(required = false) Map<String, Object> body) {
        Object b = body == null ? null : body.get("orcamento");
        return responses.start(budget(b == null ? "rapido" : String.valueOf(b)));
    }

    @GetMapping("/lotes")
    public List<ResponseService.Job> jobs() {
        return responses.jobs();
    }

    @GetMapping("/lotes/{id}")
    public ResponseService.Job job(@PathVariable long id) {
        ResponseService.Job j = responses.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lote não encontrado.");
        }
        return j;
    }

    @PostMapping("/lotes/{id}/parar")
    public void stop(@PathVariable long id) {
        responses.stop(id);
    }

    /** Every (profile, group, response) of the kept fights, with its verdict (entra | ruim | neutra | poucos). */
    @GetMapping("/receita")
    public List<ResponseModel.Entry> recipe(@RequestParam(defaultValue = "rapido") String orcamento) {
        return responses.recipe(budget(orcamento));
    }

    /** Rewrites the generated recipe file (the hand-written part stays). */
    @PostMapping("/gravar")
    public Map<String, Object> write(@RequestParam(defaultValue = "rapido") String orcamento) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("arquivo", responses.writeRecipe(budget(orcamento)));
        return out;
    }

    /** The user's case: the combination and each of its parts, over all pairs and over the case's opponent profile. */
    @GetMapping("/caso-usuario")
    public Map<String, Object> userCase(@RequestParam(defaultValue = "rapido") String orcamento) {
        return responses.userCase(budget(orcamento));
    }

    private static String budget(String b) {
        if (!"rapido".equals(b) && !"completo".equals(b)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Orçamento: rapido ou completo.");
        }
        return b;
    }
}
