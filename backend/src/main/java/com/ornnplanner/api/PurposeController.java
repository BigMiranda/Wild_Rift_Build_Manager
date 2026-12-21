package com.ornnplanner.api;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.arena.purpose.PurposeModel;
import com.ornnplanner.arena.purpose.PurposeService;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Rodada 22, part 1: a champion's purposes and a build's coherence with them (local only). */
@RestController
@RequestMapping("/api/propositos")
@Profile("!" + PublicMode.PROFILE)
public class PurposeController {

    private final PurposeService purposes;
    private final BuildRepository builds;

    public PurposeController(PurposeService purposes, BuildRepository builds) {
        this.purposes = purposes;
        this.builds = builds;
    }

    /** The champion's purposes (rule, archetype of its builds, the data's), with the victory measures and the pace. */
    @GetMapping
    public List<PurposeModel.Fit> of(@RequestParam String campeao) {
        return purposes.purposesOf(campeao);
    }

    public static class CoherenceRequest {
        public Long buildId;
        public BuildData.Build build;
        /** null = the champion's purpose the build serves best. */
        public String proposito;
        /** Response groups the match asks for (vida, armadura, rm, resposta...). */
        public List<String> contexto;
        /** Measure each item's gold in the other items and runes (one timeline per item). */
        public boolean sinergia = true;
    }

    @PostMapping("/coerencia")
    public Map<String, Object> coherence(@RequestBody CoherenceRequest r) {
        BuildData.Build b = r.build != null ? r.build
                : r.buildId == null ? null : builds.findBuild(r.buildId).orElse(null);
        if (b == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha uma build.");
        }
        Set<String> ctx = r.contexto == null ? Set.of() : new LinkedHashSet<>(r.contexto);
        Map<String, Object> out = new LinkedHashMap<>();
        String champion = purposes.championOf(b.unitCode);
        out.put("campeao", champion);
        out.put("propositos", purposes.purposesOf(champion));
        out.put("coerencia", purposes.coherence(b, r.proposito, ctx, r.sinergia));
        out.put("limiar", purposes.model().threshold());
        return out;
    }
}
