package com.ornnplanner.api;

import com.ornnplanner.arena.purpose.GuideCampaignService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 34, parts 5 and 6: the guide campaign and its proof (Admin › Campanhas; local only: they fight). */
@RestController
@RequestMapping("/api/guias/campanha")
@Profile("!" + PublicMode.PROFILE)
public class GuideCampaignController {

    private final GuideCampaignService campaign;

    public GuideCampaignController(GuideCampaignService campaign) {
        this.campaign = campaign;
    }

    public static class Request {
        /** prova | campanha */
        public String tipo = "campanha";
        public List<String> campeoes = new ArrayList<>();
        /** Runs the campaign even without a passed proof. */
        public boolean forcar;
    }

    @GetMapping
    public Map<String, Object> view() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("job", campaign.job());
        out.put("provas", campaign.proofs());
        out.put("prova_passou", campaign.proofPassed());
        out.put("prova_campeao", campaign.proofChampion());
        return out;
    }

    @PostMapping
    public GuideCampaignService.Job start(@RequestBody Request r) {
        if (r.campeoes == null || r.campeoes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Escolha ao menos um campeão.");
        }
        try {
            return campaign.start("prova".equals(r.tipo) ? "prova" : "campanha", r.campeoes, r.forcar);
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
    }

    @PostMapping("/parar")
    public void stop() {
        campaign.cancel();
    }
}
