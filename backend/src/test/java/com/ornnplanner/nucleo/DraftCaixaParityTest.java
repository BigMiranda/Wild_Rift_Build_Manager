package com.ornnplanner.nucleo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.api.CaixaController;
import com.ornnplanner.arena.draft.DraftModel;
import com.ornnplanner.arena.draft.DraftService;
import com.ornnplanner.arena.draft.LiveGameModel;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.seed.NucleoJson;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 38, step 5: the draft's lists computed by the core's {@link DraftCaixa} (what the box runs, from the file the
 * app exports) are the app's {@code DraftService.suggest}, value for value, for games of every shape: empty, half
 * picked, with predictions and fixed lanes, a Fearless series, and a branch of hypothetical picks.
 */
@SpringBootTest(properties = {"server.port=0"})
class DraftCaixaParityTest {

    static final ObjectMapper JSON = NucleoJson.mapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("draft-caixa");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    DraftService draft;

    @Autowired
    CaixaController caixa;

    @Autowired
    ChampionProfiles profiles;

    @Test
    @SuppressWarnings("unchecked")
    void theBoxsDraftIsTheApps() throws Exception {
        draft.mechanicsInfo();   // the mechanics are computed now, not in the middle of the comparison
        List<String> names = new ArrayList<>();
        profiles.all().forEach(p -> names.add(p.name));
        assertTrue(names.size() >= 20, "champions: " + names.size());
        int compared = 0;
        for (Object[] c : cases(names)) {
            LiveGameModel.Game g = (LiveGameModel.Game) c[0];
            List<DraftModel.Pick> path = (List<DraftModel.Pick>) c[1];
            String label = (String) c[2];
            for (int attempt = 0; ; attempt++) {
                // the background readings (profiles' labels, mechanics) may land between two reads: read again then
                String before = caixa.draftData();
                String app = JSON.writeValueAsString(draft.suggest(copy(g), path));
                String after = caixa.draftData();
                if (!before.equals(after) && attempt < 3) {
                    continue;
                }
                DraftCaixa box = DraftCaixa.of(Json.parse(after));
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("acao", "sugestoes");
                q.put("game", Json.parse(JSON.writeValueAsString(g)));
                q.put("path", Json.parse(JSON.writeValueAsString(path)));
                Object core = box.handle(q);
                List<String> diff = new ArrayList<>();
                PlannerParityTest.sameShape("", Json.parse(app), Json.parse(Json.write(core, true)), diff);
                assertEquals(List.of(), diff, "the app's lists against the core's: " + label);
                compared++;
                break;
            }
        }
        assertTrue(compared >= 5, "compared: " + compared);
    }

    private static LiveGameModel.Game copy(LiveGameModel.Game g) throws IOException {
        return JSON.readValue(JSON.writeValueAsString(g), LiveGameModel.Game.class);
    }

    private static List<Object[]> cases(List<String> names) {
        List<Object[]> out = new ArrayList<>();
        LiveGameModel.Game empty = new LiveGameModel.Game();
        empty.version = LiveGameModel.VERSION;
        out.add(new Object[] {empty, new ArrayList<DraftModel.Pick>(), "vazio"});

        LiveGameModel.Game half = new LiveGameModel.Game();
        half.version = LiveGameModel.VERSION;
        half.blue.bans.add(names.get(10));
        half.red.bans.add(names.get(11));
        half.blue.players.get(0).champion = names.get(0);
        half.red.players.get(0).champion = names.get(1);
        half.red.players.get(1).champion = names.get(2);
        half.blue.players.get(1).champion = names.get(3);
        half.blue.players.get(1).lane = "Meio";
        out.add(new Object[] {half, new ArrayList<DraftModel.Pick>(), "metade"});

        LiveGameModel.Game predicted = new LiveGameModel.Game();
        predicted.version = LiveGameModel.VERSION;
        predicted.allySide = LiveGameModel.RED;
        predicted.blue.players.get(0).champion = names.get(4);
        predicted.predictions.put("vermelho:0", names.get(5));
        predicted.predictions.put("azul:1", names.get(6));
        out.add(new Object[] {predicted, new ArrayList<DraftModel.Pick>(), "previsões, lado vermelho"});

        List<DraftModel.Pick> branch = new ArrayList<>();
        branch.add(new DraftModel.Pick(LiveGameModel.RED, names.get(7), null, false));
        branch.add(new DraftModel.Pick(LiveGameModel.RED, names.get(8), null, false));
        out.add(new Object[] {half, branch, "metade com um ramo"});

        LiveGameModel.Game series = new LiveGameModel.Game();
        series.version = LiveGameModel.VERSION;
        series.mode = "campeonato_fearless";
        LiveGameModel.SeriesGame first = new LiveGameModel.SeriesGame();
        for (int i = 0; i < 5; i++) {
            first.blue.add(names.get(12 + i));
            first.red.add(names.get(17 + i % 3));
        }
        series.series.add(first);
        series.blue.players.get(0).champion = names.get(9);
        out.add(new Object[] {series, new ArrayList<DraftModel.Pick>(), "série Fearless"});

        LiveGameModel.Game full = new LiveGameModel.Game();
        full.version = LiveGameModel.VERSION;
        for (int i = 0; i < 5; i++) {
            full.blue.players.get(i).champion = names.get(i * 2);
            full.red.players.get(i).champion = names.get(i * 2 + 1);
        }
        out.add(new Object[] {full, new ArrayList<DraftModel.Pick>(), "completo"});
        return out;
    }
}
