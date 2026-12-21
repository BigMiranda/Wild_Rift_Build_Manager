package com.ornnplanner.api;

import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideGroupService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Rodada 34, part 2: the library of champion groups the guides' conditions point to. */
@RestController
@RequestMapping("/api/guides/grupos")
public class GuideGroupController {

    private final GuideGroupService groups;

    public GuideGroupController(GuideGroupService groups) {
        this.groups = groups;
    }

    @GetMapping
    public List<Guide.Group> list() {
        return groups.list();
    }

    @PostMapping
    public Guide.Group create(@RequestBody Guide.Group g) {
        g.id = null;
        return groups.save(g);
    }

    @PutMapping("/{id}")
    public Guide.Group update(@PathVariable long id, @RequestBody Guide.Group g) {
        g.id = id;
        return groups.save(g);
    }

    @DeleteMapping("/{id}")
    public void delete(@PathVariable long id) {
        groups.delete(id);
    }

    /** The AI's groups made again from the threat profiles (the user's stay). */
    @PostMapping("/gerar")
    public List<Guide.Group> generate() {
        return groups.generate();
    }
}
