package com.ornnplanner.api;

import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.ArenaSetup;
import com.ornnplanner.arena.SkillLevels;
import com.ornnplanner.arena.Arena;
import com.ornnplanner.nucleo.FightCodec;
import com.ornnplanner.nucleo.Json;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the box's export reads (Rodada 37, tools/exportar_caixa.py): the fight core's seeds and a scenario's champions
 * already prepared (build, level, items, runes and the brain the app would pick, the AI weights inside), in the core's
 * own JSON, so the browser fights them with nucleo.wasm. Local only.
 */
@RestController
@RequestMapping("/api/caixa")
@Profile("!" + PublicMode.PROFILE)
public class CaixaController {

    private final ArenaService arena;
    private final SkillLevels levels;

    public CaixaController(ArenaService arena, SkillLevels levels) {
        this.arena = arena;
        this.levels = levels;
    }

    /** {catalogo, mapa} (what nucleoSementes takes) and {niveis}: the players' levels, each as the core reads it. */
    @GetMapping(value = "/sementes", produces = MediaType.APPLICATION_JSON_VALUE)
    public String seeds() {
        Map<String, Object> out = new LinkedHashMap<>(arena.coreSeeds());
        Map<String, Object> byKey = new LinkedHashMap<>();
        for (String k : levels.keys()) {
            byKey.put(k, FightCodec.encSkillLevel(levels.get(k)));
        }
        out.put("niveis", byKey);
        return Json.write(out, true);
    }

    @PostMapping(value = "/entradas", produces = MediaType.APPLICATION_JSON_VALUE)
    public String inputs(@RequestBody ArenaSetup.Scenario scenario) {
        List<Object> out = new ArrayList<>();
        for (Arena.Input in : arena.prepareSlots(scenario)) {
            out.add(FightCodec.encArenaInput(in));
        }
        return Json.write(out, true);
    }
}
