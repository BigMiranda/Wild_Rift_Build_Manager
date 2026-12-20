package com.ornnplanner.api;

import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The archetype's track (Rodada 33): every champion's, one's, the user's correction and the lock of a build. Local only. */
@RestController
@RequestMapping("/api/trilho")
public class TrackController {

    public static class Correction {
        public List<String> arquetipos = new ArrayList<>();
    }

    public static class CheckRequest {
        public String campeao;
        public List<String> itens = new ArrayList<>();
        public String arquetipo;
    }

    private final TrackService tracks;

    public TrackController(TrackService tracks) {
        this.tracks = tracks;
    }

    @GetMapping
    public Map<String, Object> all() {
        return tracks.view();
    }

    @GetMapping("/{champion}")
    public TrackModel.Track one(@PathVariable String champion) {
        TrackModel.Track t = tracks.track(champion);
        if (t == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "campeão desconhecido: " + champion);
        }
        return t;
    }

    @PutMapping("/{champion}")
    public TrackModel.Track correct(@PathVariable String champion, @RequestBody Correction body) {
        TrackModel.Track t = tracks.track(champion);
        if (t == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "campeão desconhecido: " + champion);
        }
        Map<String, String> names = tracks.archetypeNames();
        for (String a : body.arquetipos) {
            if (!names.containsKey(a)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "arquétipo desconhecido: " + a);
            }
        }
        if (body.arquetipos.size() > tracks.settings().maxArchetypes) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no máximo " + tracks.settings().maxArchetypes + " arquétipos");
        }
        tracks.correct(t.champion, body.arquetipos);
        return tracks.track(t.champion);
    }

    @PostMapping("/conferir")
    public TrackModel.Check check(@RequestBody CheckRequest body) {
        return tracks.check(body.campeao, body.itens, body.arquetipo);
    }
}
