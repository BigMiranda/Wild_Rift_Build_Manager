package com.ornnplanner.live;

import com.ornnplanner.arena.draft.LiveGameModel;
import com.ornnplanner.arena.draft.LiveGameRepository;
import com.ornnplanner.arena.draft.LiveReaderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The recordings against a stand-in OBS: a file appears in the folder when it is told to record. */
class RecordingServiceTest {

    @TempDir
    Path dir;
    private final List<String> orders = new ArrayList<>();
    private final ObsLinkService.State obs = new ObsLinkService.State();
    private final LiveReaderService.State phone = new LiveReaderService.State();
    private Boolean won;
    private RecordingService s;
    private long now = System.currentTimeMillis();

    @BeforeEach
    void begin() {
        obs.ligado = true;
        obs.controla = true;
        ObsLinkService link = new ObsLinkService(null) {
            @Override
            public State state() {
                return obs;
            }

            @Override
            public boolean order(String what) {
                orders.add(what);
                return true;
            }
        };
        LiveGameRepository games = new LiveGameRepository(null) {
            @Override
            public Optional<LiveGameModel.Game> find(long id) {
                return Optional.of(new LiveGameModel.Game());
            }
        };
        s = new RecordingService(ChatServiceTest.settings(), link, () -> phone, games, g -> "Kai'Sa x Shen", id -> won, () -> null);
        s.change(Map.of("ligado", true, "pasta", dir.toString()));
    }

    private void tick(long ms) {
        now += ms;
        s.tick(now);
    }

    private void playing(long game, String stage) {
        phone.jogo = game;
        phone.etapa = stage;
    }

    private Path record() throws Exception {
        obs.gravando = true;
        obs.desde = now;
        return Files.writeString(dir.resolve("2026-12-30 14-05-00.mp4"), "video");
    }

    @Test
    void aMatchIsRecordedFromItsLoadingToALittleAfterItsEndAndNamed() throws Exception {
        playing(7, "draft");
        tick(1000);
        assertEquals(List.of(), orders, "o draft não é gravado");
        playing(7, "carregamento");
        tick(1000);
        assertEquals(List.of("gravar"), orders);
        record();
        long from = now;
        tick(1000);
        playing(7, "partida");
        phone.zero = from + 30_000;
        tick(600_000);
        assertTrue(s.state().gravando);
        phone.etapa = "fora";
        tick(1000);
        assertEquals(1, orders.size(), "a cena final ainda entra no vídeo");
        tick(RecordingService.TAIL);
        assertEquals(List.of("gravar", "parar"), orders);
        obs.gravando = false;
        tick(1000);
        RecordingService.State st = s.state();
        assertNull(st.aviso);
        assertFalse(st.gravando);
        Map<String, Object> v = st.videos.get(0);
        assertTrue(String.valueOf(v.get("nome")).endsWith(" Kai'Sa x Shen"), String.valueOf(v));
        assertEquals(30.0, v.get("zero"));
        assertNotNull(s.video(((Number) v.get("id")).longValue()));
        won = true;
        assertTrue(String.valueOf(s.state().videos.get(0).get("nome")).endsWith(" Kai'Sa x Shen (vitória)"), "o resultado entra quando é conhecido");
        assertEquals(1, Files.list(dir).count(), "o vídeo só muda de nome");
        tick(1000);
        assertEquals(2, orders.size());
    }

    @Test
    void theUsersOwnRecordingIsNeverTouched() throws Exception {
        record();
        playing(7, "partida");
        tick(1000);
        phone.etapa = "fora";
        tick(60_000);
        assertEquals(List.of(), orders);
        assertTrue(Files.exists(dir.resolve("2026-12-30 14-05-00.mp4")));
    }

    @Test
    void oneStoppedByTheUserIsNamedAndNotStartedAgain() throws Exception {
        playing(7, "partida");
        tick(1000);
        record();
        tick(1000);
        obs.gravando = false;
        tick(1000);
        tick(1000);
        assertEquals(List.of("gravar"), orders);
        assertEquals(1, s.state().videos.size());
        playing(8, "carregamento");
        tick(1000);
        assertEquals(List.of("gravar", "gravar"), orders, "a partida seguinte é gravada");
    }

    @Test
    void anObsThatDoesNotObeyIsSaidOnce() {
        playing(7, "partida");
        tick(1000);
        tick(RecordingService.ANSWER + 1);
        assertNotNull(s.state().aviso);
        tick(1000);
        assertEquals(1, orders.size());
    }
}
