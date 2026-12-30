package com.ornnplanner.api;

import com.ornnplanner.arena.signature.SignatureCatalog;
import com.ornnplanner.arena.signature.RealSignatureService;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.seed.ChampionCatalog;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/** Rodada 40: how each champion deals damage and stays alive. The site reads both exported (tools/caixa_api.py). */
@RestController
@RequestMapping("/api/assinaturas")
@Profile("!" + PublicMode.PROFILE)
public class SignatureController {

    private final SignatureCatalog signatures;
    private final RealSignatureService real;
    private final ChampionCatalog champions;

    public SignatureController(SignatureCatalog signatures, RealSignatureService real, ChampionCatalog champions) {
        this.signatures = signatures;
        this.real = real;
        this.champions = champions;
    }

    /** What the stacking items gave in the real matches. */
    @GetMapping("/acumulos")
    public Map<String, Object> stacks() {
        return real.stacks();
    }

    @GetMapping("/{code}")
    public Map<String, Object> of(@PathVariable String code) {
        for (Map<String, Object> c : champions.summaries()) {
            if (code.equals(c.get("code"))) {
                Map<String, Object> s = signatures.of(String.valueOf(c.get("nome")));
                if (s != null) {
                    s.put("real", real.types().get(String.valueOf(c.get("nome"))));   // null = too few matches
                    return s;
                }
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "sem assinatura medida: " + code);
    }
}
