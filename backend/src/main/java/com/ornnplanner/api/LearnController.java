package com.ornnplanner.api;

import com.ornnplanner.learn.LearnService;
import com.ornnplanner.learn.SampleStore;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 21.b: Admin › O que o sistema aprendeu (local only; the public version has no data set). */
@RestController
@RequestMapping("/api/aprendizado")
@Profile("!" + PublicMode.PROFILE)
public class LearnController {

    private final LearnService learn;
    private final SampleStore samples;

    public LearnController(LearnService learn, SampleStore samples) {
        this.learn = learn;
        this.samples = samples;
    }

    /** Everything learned, the calibration over time and the data set's size. */
    @GetMapping
    public Map<String, Object> state() {
        Map<String, Object> out = new LinkedHashMap<>(learn.state());
        out.put("amostras", samples.status());
        return out;
    }

    /** Learns again from the data set (the screen's "reaprender"). */
    @PostMapping("/reaprender")
    public Map<String, Object> relearn() {
        Map<String, Object> out = new LinkedHashMap<>(learn.relearn());
        out.put("amostras", samples.status());
        return out;
    }

    /** The user's names for the style groups. */
    @PutMapping("/estilos/nomes")
    public Map<String, Object> rename(@RequestBody Map<String, String> names) {
        learn.renameStyles(names);
        return state();
    }

    /** The weights in use for a role (learned when they validated better, else the seed's). */
    @GetMapping("/pesos")
    public Map<String, Double> weights(@RequestParam String funcao) {
        return learn.weights(funcao);
    }

    /** The calibration's suspicions (Admin › Fichas shows them on the champions). */
    @GetMapping("/suspeitas")
    public List<Map<String, Object>> suspicions() {
        return learn.suspicions();
    }

    /** The best requested style for a context (null = none learned yet): the Draft's first answer. */
    @GetMapping("/melhor-estilo")
    public Map<String, Object> bestStyle(@RequestParam double minuto, @RequestParam int nivel, @RequestParam double ouro) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("estilo", learn.bestStyle(minuto, nivel, ouro));
        return out;
    }
}
