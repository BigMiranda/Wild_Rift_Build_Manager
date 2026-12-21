package com.ornnplanner.api;

import com.ornnplanner.arena.track.TrackModel;
import com.ornnplanner.arena.track.TrackService;
import com.ornnplanner.arena.track.TrunkService;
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

    public static class TrunkRequest {
        public List<String> campeoes = new ArrayList<>();
        /** Measure the simulator's suggestion beside each trunk (slow: about a minute per champion). */
        public boolean sugestao = true;
        /** Redo the champions whose track did not change. */
        public boolean forcar;
    }

    private final TrackService tracks;
    private final TrunkService trunks;

    public TrackController(TrackService tracks, TrunkService trunks) {
        this.tracks = tracks;
        this.trunks = trunks;
    }

    /** "Troncos pelo trilho": the job and every champion's trunks. */
    @GetMapping("/troncos")
    public Map<String, Object> trunks() {
        return trunks.view();
    }

    @PostMapping("/troncos")
    public TrunkService.Job startTrunks(@RequestBody(required = false) TrunkRequest body) {
        TrunkRequest r = body == null ? new TrunkRequest() : body;
        return trunks.start(r.campeoes, r.sugestao, r.forcar);
    }

    @PostMapping("/troncos/parar")
    public TrunkService.Job stopTrunks() {
        trunks.cancel();
        return trunks.job();
    }

    /** The hash of every track's aggregates (the daily routine redoes the trunks when it changes). */
    @GetMapping("/troncos/hash")
    public Map<String, Object> trunkHash() {
        return Map.of("hash", trunks.allHash(), "tarefa", trunks.job());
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
