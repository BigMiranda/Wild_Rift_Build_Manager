package com.ornnplanner.api;

import com.ornnplanner.arena.guide.ClassificationService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the app takes a champion for, corrected by the user (the champion's page and Recebidos). Local only. */
@RestController
@RequestMapping("/api/classificacoes")
public class ClassificationController {

    private final ClassificationService classifications;

    public ClassificationController(ClassificationService classifications) {
        this.classifications = classifications;
    }

    @PutMapping("/{champion}")
    public ClassificationService.Correction change(@PathVariable String champion, @RequestBody ClassificationService.Change change) {
        return classifications.change(champion, change);
    }
}
