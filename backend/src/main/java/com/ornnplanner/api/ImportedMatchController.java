package com.ornnplanner.api;

import com.ornnplanner.arena.draft.ImportedMatchService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rodada 23, part 4: Draft e partida › Fim da partida (local only: it runs the reader and, when asked, the collector). */
@RestController
@RequestMapping("/api/partidas-importadas")
@Profile("!" + PublicMode.PROFILE)
public class ImportedMatchController {

    private final ImportedMatchService matches;

    public ImportedMatchController(ImportedMatchService matches) {
        this.matches = matches;
    }

    private static ResponseStatusException bad(Exception e) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @GetMapping("/pastas")
    public List<Map<String, Object>> folders() {
        try {
            return matches.folders();
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PostMapping("/ler")
    public Map<String, Object> read(@RequestBody Map<String, Object> body) {
        try {
            return matches.read(String.valueOf(body.get("pasta")), Boolean.TRUE.equals(body.get("deNovo")));
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PostMapping("/enviar")
    public Map<String, Object> send(@RequestParam("arquivos") List<MultipartFile> files) {
        try {
            Map<String, byte[]> in = new LinkedHashMap<>();
            for (MultipartFile f : files) {
                in.put(f.getOriginalFilename() == null ? "print.png" : f.getOriginalFilename(), f.getBytes());
            }
            return matches.receive(in);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PostMapping
    public Map<String, Object> save(@RequestBody ImportedMatchService.Save s) {
        try {
            return Map.of("id", matches.save(s));
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @GetMapping
    public List<Map<String, Object>> imported(@RequestParam(required = false) String campeao, @RequestParam(required = false) String resultado,
                                              @RequestParam(required = false) String tipo) {
        return matches.imported(campeao, resultado, tipo);
    }

    @GetMapping("/{id}")
    public Map<String, Object> match(@PathVariable long id) {
        return matches.match(id);
    }

    @GetMapping("/coletor/verificar")
    public Map<String, Object> check() {
        try {
            return matches.check();
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PostMapping("/coletor")
    public ImportedMatchService.Job collect(@RequestBody Map<String, Object> body) {
        if (!Boolean.TRUE.equals(body.get("entendoOsRiscos"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Marque que entende os riscos antes de coletar.");
        }
        int limit = body.get("limite") instanceof Number ? ((Number) body.get("limite")).intValue() : 5;
        return matches.collect(limit, Boolean.TRUE.equals(body.get("historico")));
    }

    @GetMapping("/coletor/{id}")
    public ImportedMatchService.Job job(@PathVariable long id) {
        ImportedMatchService.Job j = matches.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return j;
    }

    @PostMapping("/coletor/{id}/parar")
    public void stop(@PathVariable long id) {
        matches.stop(id);
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        try {
            return matches.readConfig();
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PutMapping("/config")
    public Map<String, Object> writeConfig(@RequestBody Map<String, Object> body) {
        try {
            Integer ret = body.get("retencao_dias") instanceof Number ? ((Number) body.get("retencao_dias")).intValue() : null;
            return matches.writeConfig((String) body.get("link_perfil"), ret, (String) body.get("serial"));
        } catch (Exception e) {
            throw bad(e);
        }
    }
}
