package com.ornnplanner.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.ornnplanner.inbox.InboxService;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Admin › Recebidos: the guides and reports the site's visitors sent (local only; the public version answers 404). */
@RestController
@Profile("!" + com.ornnplanner.publico.PublicMode.PROFILE)
@RequestMapping("/api/recebidos")
public class InboxController {

    private final InboxService inbox;

    public InboxController(InboxService inbox) {
        this.inbox = inbox;
    }

    @GetMapping("/estado")
    public Map<String, Object> state() {
        return inbox.state();
    }

    @GetMapping
    public JsonNode list(@RequestParam(required = false) String estado) {
        return inbox.list(estado);
    }

    @GetMapping("/{id}")
    public Map<String, Object> open(@PathVariable String id) {
        return inbox.open(id);
    }

    /** A recommended guide becomes a private guide of this app; a report is only marked. */
    @PostMapping("/{id}/aprovar")
    public Map<String, Object> approve(@PathVariable String id) {
        return inbox.approve(id);
    }

    /** A guide's file chosen by the user: a new private guide. It asks nothing of the script, nor its key. */
    @PostMapping("/arquivo")
    public com.ornnplanner.arena.guide.GuideService.View importFile(@org.springframework.web.bind.annotation.RequestBody JsonNode file) {
        return inbox.importFile(file);
    }

    @PostMapping("/{id}/estado")
    public void mark(@PathVariable String id, @RequestParam String estado) {
        inbox.mark(id, estado);
    }
}
