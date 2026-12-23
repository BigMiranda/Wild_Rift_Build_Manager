package com.ornnplanner.api;

import com.ornnplanner.arena.draft.ImportedMatchService;
import com.ornnplanner.arena.draft.RealCalibrationService;
import com.ornnplanner.arena.draft.WinFactorsService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
    private final WinFactorsService winFactors;
    private final RealCalibrationService calibration;

    public ImportedMatchController(ImportedMatchService matches, WinFactorsService winFactors, RealCalibrationService calibration) {
        this.matches = matches;
        this.winFactors = winFactors;
        this.calibration = calibration;
    }

    /** Rodada 24, part 3: the last calibration of the simulation against the real matches. */
    @GetMapping("/calibracao")
    public Map<String, Object> calibration() {
        try {
            return calibration.latest();
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /**
     * Fights the confirmed matches of a set again (a job, polled at /calibracao/tarefa/{id}). Rodada 25: `conjunto` is
     * ajuste (the default: the diagnosis), teste (fought once, at the end) or todas; `ruido` fights a second set of
     * seeds, the simulator against itself.
     */
    @PostMapping("/calibracao")
    public ImportedMatchService.Job calibrate(@RequestBody(required = false) Map<String, Object> body) {
        Object seeds = body == null ? null : body.get("sementes");
        Object set = body == null ? null : body.get("conjunto");
        return calibration.start(seeds instanceof Number ? ((Number) seeds).intValue() : 3, set == null ? "ajuste" : String.valueOf(set),
                body != null && Boolean.TRUE.equals(body.get("ruido")));
    }

    @GetMapping("/calibracao/tarefa/{id}")
    public ImportedMatchService.Job calibrationJob(@PathVariable long id) {
        ImportedMatchService.Job j = calibration.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return j;
    }

    /** Each item of one player of one real match: the same team fight without it. */
    @PostMapping("/calibracao/impacto")
    public Map<String, Object> itemImpact(@RequestBody Map<String, Object> body) {
        try {
            return calibration.impact(((Number) body.get("partida")).longValue(), String.valueOf(body.get("jogador")),
                    body.get("sementes") instanceof Number ? ((Number) body.get("sementes")).intValue() : 3);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** Rodada 24, part 2: the last training of what weighs on the win (of a type and patch, or all), and its history. */
    @GetMapping("/vitoria")
    public Map<String, Object> winFactors(@RequestParam(required = false) String tipo, @RequestParam(required = false) String patch) {
        try {
            return winFactors.latest(tipo, patch);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PostMapping("/vitoria/treinar")
    public Map<String, Object> trainWinFactors(@RequestBody Map<String, Object> body) {
        try {
            return winFactors.train((String) body.get("tipo"), (String) body.get("patch"));
        } catch (Exception e) {
            throw bad(e);
        }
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

    /** Rodada 24: the imported matches and the followed ones marked real. */
    @GetMapping("/reais")
    public List<Map<String, Object>> real(@RequestParam(required = false) String campeao, @RequestParam(required = false) String resultado,
                                          @RequestParam(required = false) String tipo, @RequestParam(required = false) String patch) {
        return matches.real(campeao, resultado, tipo, patch);
    }

    /** Rodada 24: every read folder not in the database yet, with the reader's suggestions (a job, like the collector). */
    @PostMapping("/importar-tudo")
    public ImportedMatchService.Job importAll(@RequestBody(required = false) Map<String, Object> body) {
        return matches.importAll(body != null && Boolean.TRUE.equals(body.get("deNovo")));
    }

    @GetMapping("/{id}/retratos/{key}")
    public ResponseEntity<Resource> portrait(@PathVariable long id, @PathVariable String key) {
        try {
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(new FileSystemResource(matches.portrait(id, key)));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @GetMapping("/{id}/print/{name}")
    public ResponseEntity<Resource> screenshot(@PathVariable long id, @PathVariable String name) {
        try {
            return ResponseEntity.ok().contentType(MediaType.parseMediaType("image/webp")).body(new FileSystemResource(matches.screenshot(id, name)));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
        }
    }

    @PutMapping("/{id}/anotacao")
    public Map<String, Object> annotate(@PathVariable long id, @RequestBody Map<String, Object> form) {
        try {
            return matches.saveAnnotation(id, form);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** A misreading reported by the user (a K / D / A, a Dados cell, an item's or rune's numbers), with its prints kept. */
    @PostMapping("/{id}/denuncia")
    public Map<String, Object> report(@PathVariable long id, @RequestBody Map<String, Object> body) {
        try {
            return matches.report(id, body);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** Rodada 24 (review): the unconfirmed players in groups of the same portrait, across every match. */
    @GetMapping("/retratos/grupos")
    public Map<String, Object> portraitGroups() {
        try {
            return matches.portraitGroups();
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** One champion for players of several matches: {campeao, membros: [{partida, jogador}]}. */
    @PostMapping("/retratos/confirmar")
    @SuppressWarnings("unchecked")
    public Map<String, Object> confirmPortraits(@RequestBody Map<String, Object> body) {
        try {
            List<Map<String, Object>> members = (List<Map<String, Object>>) body.getOrDefault("membros", List.of());
            return Map.of("partidas", matches.confirmPlayers((String) body.get("campeao"), members));
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** One player's champion, from the scoreboard: {campeao}. */
    @PutMapping("/{id}/jogador/{key}")
    public Map<String, Object> setChampion(@PathVariable long id, @PathVariable String key, @RequestBody Map<String, Object> body) {
        try {
            matches.confirmPlayers((String) body.get("campeao"), List.of(Map.of("partida", id, "jogador", key)));
            return matches.match(id);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /**
     * The general confirmation: every match sent (or every one not confirmed yet) with all ten champions filled is
     * confirmed as it is read, with the fixes already made; the ones still missing a champion are returned apart.
     */
    @PostMapping("/confirmar-todas")
    public Map<String, Object> confirmAll(@RequestBody(required = false) Map<String, Object> body) {
        try {
            List<Long> ids = new java.util.ArrayList<>();
            Object sent = body == null ? null : body.get("ids");
            if (sent instanceof List) {
                for (Object o : (List<?>) sent) {
                    ids.add(((Number) o).longValue());
                }
            }
            return matches.confirmAll(ids.isEmpty() ? null : ids);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** The match's filled champions confirmed as they are. */
    @PostMapping("/{id}/confirmar-campeoes")
    public Map<String, Object> confirmMatch(@PathVariable long id) {
        try {
            matches.confirmMatch(id);
            return matches.match(id);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** The scoreboard's header: {resultado?, meu?, patch?, nota?} (only the keys sent change). */
    @PutMapping("/{id}/resumo")
    public Map<String, Object> summary(@PathVariable long id, @RequestBody Map<String, Object> body) {
        try {
            matches.updateSummary(id, body);
            return matches.match(id);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    @PutMapping("/{id}/vinculo")
    public void link(@PathVariable long id, @RequestBody Map<String, Object> body) {
        Object g = body.get("liveGameId");
        matches.link(id, g instanceof Number ? ((Number) g).longValue() : null);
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
        ImportedMatchService.Collect c = new ImportedMatchService.Collect();
        c.limit = body.get("limite") instanceof Number ? ((Number) body.get("limite")).intValue() : 5;
        c.history = Boolean.TRUE.equals(body.get("historico"));
        c.oldest = Boolean.TRUE.equals(body.get("maisAntigas"));
        c.tips = body.get("dicas") == null ? null : String.valueOf(body.get("dicas"));
        c.everyType = Boolean.TRUE.equals(body.get("todosOsTipos"));
        if (body.get("contas") instanceof List) {
            ((List<?>) body.get("contas")).forEach(a -> c.accounts.add(String.valueOf(a)));
        } else if (body.get("conta") != null) {
            c.accounts.add(String.valueOf(body.get("conta")));
        }
        return matches.collect(c);
    }

    /** The colleagues who gave permission: the configured ones and the ones with matches here. */
    @GetMapping("/colegas")
    public List<Map<String, Object>> friends() {
        try {
            return matches.friends();
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** Everything collected from a colleague, erased (the permission was taken back). */
    @PostMapping("/colegas/esquecer")
    public Map<String, Object> forget(@RequestBody Map<String, Object> body) {
        try {
            return Map.of("partidas", matches.forgetFriend(body.get("nome") == null ? null : String.valueOf(body.get("nome"))));
        } catch (Exception e) {
            throw bad(e);
        }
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

    /** {name: link} as sent; null when not sent (the file's stay). */
    private static Map<String, String> names(Object section) {
        if (!(section instanceof Map)) {
            return null;
        }
        Map<String, String> out = new java.util.LinkedHashMap<>();
        ((Map<?, ?>) section).forEach((k, v) -> out.put(String.valueOf(k), v == null ? null : String.valueOf(v instanceof Map ? ((Map<?, ?>) v).get("link_perfil") : v)));
        return out;
    }

    @PutMapping("/config")
    public Map<String, Object> writeConfig(@RequestBody Map<String, Object> body) {
        try {
            Integer ret = body.get("retencao_dias") instanceof Number ? ((Number) body.get("retencao_dias")).intValue() : null;
            return matches.writeConfig((String) body.get("link_perfil"), ret, (String) body.get("serial"), names(body.get("contas")), names(body.get("colegas")));
        } catch (Exception e) {
            throw bad(e);
        }
    }
}
