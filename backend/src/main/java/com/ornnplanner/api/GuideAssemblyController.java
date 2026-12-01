package com.ornnplanner.api;

import com.ornnplanner.arena.purpose.GuideAssemblyService;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Rodada 22, part 4: a guide assembled from real cases, delivered bit by bit (local only: it fights). */
@RestController
@RequestMapping("/api/guias/montar")
@Profile("!" + PublicMode.PROFILE)
public class GuideAssemblyController {

    private final GuideAssemblyService assembly;

    public GuideAssemblyController(GuideAssemblyService assembly) {
        this.assembly = assembly;
    }

    @PostMapping
    public GuideAssemblyService.Job start(@RequestBody GuideAssemblyService.Request r) {
        return assembly.start(r);
    }

    @GetMapping("/{id}")
    public GuideAssemblyService.Job job(@PathVariable long id) {
        GuideAssemblyService.Job j = assembly.job(id);
        if (j == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return j;
    }

    @PostMapping("/{id}/parar")
    public void stop(@PathVariable long id) {
        assembly.stop(id);
    }
}
