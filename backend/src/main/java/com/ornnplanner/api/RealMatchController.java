package com.ornnplanner.api;

import com.ornnplanner.arena.draft.ApplicationService;
import com.ornnplanner.arena.draft.ProposalService;
import com.ornnplanner.arena.draft.RealMatchOpenService;
import com.ornnplanner.arena.draft.RealMatchScreenService;
import com.ornnplanner.arena.draft.UserPathService;
import com.ornnplanner.arena.draft.WhatIfService;
import org.springframework.web.bind.annotation.PostMapping;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
    private final RealMatchOpenService open;
    private final WhatIfService whatIf;
    private final ProposalService proposals;
    private final ApplicationService applications;
    private final com.ornnplanner.arena.draft.RealItemValueService itemValues;
    private final com.ornnplanner.arena.draft.RealMatchReportService reports;
    private final com.ornnplanner.arena.draft.RealItemSimService itemSims;

    public RealMatchController(RealMatchScreenService screen, UserPathService paths, RealMatchOpenService open, WhatIfService whatIf,
                               ProposalService proposals, ApplicationService applications,
                               com.ornnplanner.arena.draft.RealItemValueService itemValues,
                               com.ornnplanner.arena.draft.RealMatchReportService reports,
                               com.ornnplanner.arena.draft.RealItemSimService itemSims) {
        this.itemValues = itemValues;
        this.reports = reports;
        this.itemSims = itemSims;
        this.screen = screen;
        this.paths = paths;
        this.open = open;
        this.whatIf = whatIf;
        this.proposals = proposals;
        this.applications = applications;
    }

    private com.ornnplanner.arena.draft.AccountRankService ranks;

    @org.springframework.beans.factory.annotation.Autowired
    void setRanks(com.ornnplanner.arena.draft.AccountRankService ranks) {
        this.ranks = ranks;
    }

    /** The elo of each account: every capture (the collector's, at the start of each collection) and the latest. */
    @GetMapping("/elo")
    public Map<String, Object> rank() {
        try {
            ranks.importCaptures();
        } catch (Exception e) {
            throw bad(e);
        }
        return ranks.history();
    }

    /** Names a tier or season label read for the first time ("elo-3" → "Grão-Mestre"). */
    @PostMapping("/elo/nomear")
    public Map<String, Object> rankName(@RequestBody Map<String, String> body) {
        try {
            return ranks.rename(body.get("de"), body.get("para"));
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** The image of a label still to name. */
    @GetMapping("/elo/rotulo/{nome}")
    public org.springframework.http.ResponseEntity<byte[]> rankLabel(@PathVariable String nome) throws java.io.IOException {
        java.nio.file.Path p = ranks.labelImage(nome);
        if (p == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return org.springframework.http.ResponseEntity.ok().contentType(org.springframework.http.MediaType.IMAGE_PNG)
                .body(java.nio.file.Files.readAllBytes(p));
    }

    private static ResponseStatusException bad(Exception e) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /**
     * Partidas › Relatórios: the matches read together (who weighed against whom, builds against compositions); the
     * confirmed ones, or all with {@code todas=true}.
     */
    @GetMapping("/relatorios")
    public Map<String, Object> reports(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean todas,
                                       @org.springframework.web.bind.annotation.RequestParam(required = false) String conta) {
        return reports.report(todas, conta);
    }

    /**
     * One item over the report's matches (its sheet in Partidas › Relatórios): each holder's stats gold, efficiency and
     * damage estimates as the match screen reads them, and their means.
     */
    /** What each number of the game's Item and Rune tabs is (seed estatisticas_partida.yml). */
    @GetMapping("/estatisticas/rotulos")
    public Map<String, Map<String, List<com.ornnplanner.arena.draft.CountedStats.Label>>> countedLabels() {
        return com.ornnplanner.arena.draft.CountedStats.load().all();
    }

    /**
     * The stacking effects' rates over the real matches that read their stacks over the item's icon (Coração de Aço's
     * strikes per minute): the planner's hint beside its rate input.
     */
    @GetMapping("/acumulos/taxas")
    public Map<String, Map<String, Object>> stackRates() {
        return open.stackRatesOfMatches();
    }

    @GetMapping("/relatorios/item")
    public Map<String, Object> reportItem(@org.springframework.web.bind.annotation.RequestParam String nome,
                                          @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean todas,
                                          @org.springframework.web.bind.annotation.RequestParam(required = false) String conta) {
        try {
            return itemValues.across(nome, reports.holders(nome, todas, conta));
        } catch (Exception e) {
            throw bad(e);
        }
    }

    /** The items' impact by simulation: the job's state and what is done so far, read in the history's situations. */
    @GetMapping("/relatorios/itens-simulados")
    public Map<String, Object> itemSims(@org.springframework.web.bind.annotation.RequestParam(required = false) String conta) {
        return itemSims.report(conta);
    }

    /** Starts or resumes the simulation of the items (refazer = forget every match's result first). */
    @PostMapping("/relatorios/itens-simulados")
    public com.ornnplanner.arena.draft.RealItemSimService.State startItemSims(
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean refazer) {
        return itemSims.start(refazer);
    }

    /** Stops the simulation of the items after the match on the way. */
    @PostMapping("/relatorios/itens-simulados/parar")
    public com.ornnplanner.arena.draft.RealItemSimService.State stopItemSims() {
        return itemSims.stop();
    }

    /** The match screen's item detail: one player's final items, their end stats and what they did in the match (EST). */
    @GetMapping("/{id}/itens/{jogador}")
    public Map<String, Object> items(@PathVariable long id, @PathVariable String jogador) {
        try {
            return itemValues.items(id, jogador);
        } catch (Exception e) {
            throw bad(e);
        }
    }

    // ------------------------------------------------------------------ part 4: "e se"

    /** What a simulation costs before it runs: the simulations and the time. */
    @PostMapping("/{id}/e-se/estimativa")
    public Map<String, Object> whatIfEstimate(@PathVariable long id, @RequestBody WhatIfService.Request q) {
        try {
            return whatIf.estimate(id, q);
        } catch (IllegalArgumentException e) {
            throw bad(e);
        }
    }

    /** Starts a simulation as a job (the bell follows it; a lost one resumes). */
    @PostMapping("/{id}/e-se")
    public Map<String, Object> whatIfStart(@PathVariable long id, @RequestBody WhatIfService.Request q) {
        try {
            return whatIf.start(id, q);
        } catch (IllegalArgumentException | java.io.IOException e) {
            throw bad(e);
        }
    }

    /** Rodada 34, part 7: what each player's champion guide gives in this match. */
    @GetMapping("/{id}/guias")
    public List<Map<String, Object>> guides(@PathVariable long id) {
        try {
            return whatIf.guideReadings(id);
        } catch (IllegalArgumentException e) {
            throw bad(e);
        }
    }

    @GetMapping("/{id}/e-se")
    public List<Map<String, Object>> whatIfList(@PathVariable long id) {
        return whatIf.list(id);
    }

    @GetMapping("/e-se/{sid}")
    public Map<String, Object> whatIfGet(@PathVariable long sid) {
        try {
            return whatIf.row(sid);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Simulação " + sid + " não existe.");
        }
    }

    @PostMapping("/e-se/{sid}/cancelar")
    public Map<String, Object> whatIfCancel(@PathVariable long sid) {
        return whatIf.cancel(sid);
    }

    @PostMapping("/e-se/{sid}/retomar")
    public Map<String, Object> whatIfResume(@PathVariable long sid) {
        return whatIf.resume(sid);
    }

    /** Keeps the simulation by a name (or forgets the name). */
    @PutMapping("/e-se/{sid}/nome")
    public Map<String, Object> whatIfName(@PathVariable long sid, @RequestBody Map<String, String> body) {
        return whatIf.rename(sid, body.get("nome"));
    }

    @DeleteMapping("/e-se/{sid}")
    public void whatIfDelete(@PathVariable long sid) {
        whatIf.delete(sid);
    }

    /** A player's order-only variant as the user's details of the match. */
    @PostMapping("/e-se/{sid}/caminho/{jogador}")
    public Map<String, Object> whatIfAsPath(@PathVariable long sid, @PathVariable String jogador) {
        try {
            return whatIf.asPath(sid, jogador);
        } catch (IllegalArgumentException | java.io.IOException e) {
            throw bad(e);
        }
    }

    // ------------------------------------------------------------------ part 5: proposals

    /** A player's candidates and what fighting them costs. */
    @PostMapping("/{id}/propostas/estimativa")
    public Map<String, Object> proposalEstimate(@PathVariable long id, @RequestBody ProposalService.Request q) {
        try {
            return proposals.estimate(id, q);
        } catch (IllegalArgumentException e) {
            throw bad(e);
        }
    }

    @PostMapping("/{id}/propostas")
    public Map<String, Object> proposalStart(@PathVariable long id, @RequestBody ProposalService.Request q) {
        try {
            return proposals.start(id, q);
        } catch (IllegalArgumentException | java.io.IOException e) {
            throw bad(e);
        }
    }

    @GetMapping("/{id}/propostas")
    public List<Map<String, Object>> proposalList(@PathVariable long id) {
        return proposals.list(id);
    }

    @GetMapping("/propostas/{pid}")
    public Map<String, Object> proposalGet(@PathVariable long pid) {
        try {
            return proposals.row(pid);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposta " + pid + " não existe.");
        }
    }

    @PostMapping("/propostas/{pid}/cancelar")
    public Map<String, Object> proposalCancel(@PathVariable long pid) {
        return proposals.cancel(pid);
    }

    @PostMapping("/propostas/{pid}/retomar")
    public Map<String, Object> proposalResume(@PathVariable long pid) {
        return proposals.resume(pid);
    }

    @DeleteMapping("/propostas/{pid}")
    public void proposalDelete(@PathVariable long pid) {
        proposals.delete(pid);
    }

    // ------------------------------------------------------------------ part 6: a build or guide applied to my real matches

    /** The user's confirmed matches with the build's (or guide's) champion. */
    @GetMapping("/aplicacoes/partidas")
    public List<Map<String, Object>> applicationMatches(@RequestParam(required = false) Long build, @RequestParam(required = false) Long guia) {
        ApplicationService.Request q = new ApplicationService.Request();
        q.build = build;
        q.guia = guia;
        try {
            return applications.matches(q);
        } catch (IllegalArgumentException e) {
            throw bad(e);
        }
    }

    @PostMapping("/aplicacoes/estimativa")
    public Map<String, Object> applicationEstimate(@RequestBody ApplicationService.Request q) {
        try {
            return applications.estimate(q);
        } catch (IllegalArgumentException e) {
            throw bad(e);
        }
    }

    @PostMapping("/aplicacoes")
    public Map<String, Object> applicationStart(@RequestBody ApplicationService.Request q) {
        try {
            return applications.start(q);
        } catch (IllegalArgumentException | java.io.IOException e) {
            throw bad(e);
        }
    }

    /** A build's (?build=) or a guide's (?guia=) applications, with their summaries. */
    @GetMapping("/aplicacoes")
    public List<Map<String, Object>> applicationList(@RequestParam(required = false) Long build, @RequestParam(required = false) Long guia) {
        if ((build == null) == (guia == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe build ou guia.");
        }
        return build != null ? applications.list("build", build) : applications.list("guia", guia);
    }

    @GetMapping("/aplicacoes/{aid}")
    public Map<String, Object> applicationGet(@PathVariable long aid) {
        try {
            return applications.row(aid);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Aplicação " + aid + " não existe.");
        }
    }

    @PostMapping("/aplicacoes/{aid}/cancelar")
    public Map<String, Object> applicationCancel(@PathVariable long aid) {
        return applications.cancel(aid);
    }

    @PostMapping("/aplicacoes/{aid}/retomar")
    public Map<String, Object> applicationResume(@PathVariable long aid) {
        return applications.resume(aid);
    }

    @DeleteMapping("/aplicacoes/{aid}")
    public void applicationDelete(@PathVariable long aid) {
        applications.delete(aid);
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

    // ------------------------------------------------------------------ part 3: "abrir em..."

    /** A player's build, not saved (the planner's draft; "salvar como build" keeps it). */
    @GetMapping("/{id}/build/{jogador}")
    public Map<String, Object> build(@PathVariable long id, @PathVariable String jogador) {
        try {
            return open.build(id, jogador);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** The Arena's scenario of a player: modo=time (the calibration's 5 x 5) or duelo (against its lane opponent). */
    @GetMapping("/{id}/arena/{jogador}")
    public Map<String, Object> arena(@PathVariable long id, @PathVariable String jogador, @RequestParam(defaultValue = "time") String modo) {
        try {
            return open.arenaForScreen(id, jogador, modo);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    /** The simulated match's ten seats with the match's builds. */
    @GetMapping("/{id}/simulada")
    public Map<String, Object> simulated(@PathVariable long id) {
        try {
            return open.match(id);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
