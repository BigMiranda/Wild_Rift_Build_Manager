package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 25/12/2026: a match whose fight failed was kept as done and never fought again; now it stays missing. */
@SpringBootTest(properties = {"server.port=0"})
class RealItemSimRetryTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("itens-de-novo").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    RealItemSimService sims;

    @Test
    void aMatchThatFailedIsFoughtAgain() throws Exception {
        // charts of the wrong shape: preparing the match throws
        jdbc.update("INSERT INTO partida_importada (id, pasta, data_hora, resultado, graficos, created_at, estado) "
                + "VALUES (1, 'p1', '2026-12-20T10:00', 'vitoria', '{\"ouro\": \"x\"}', 'x', 'confirmada')");
        // the error an older version wrote as if it were the result
        jdbc.update("INSERT INTO partida_item_simulado (partida_id, regras, resultado, criado_em) VALUES (1, ?, '{\"erro\": \"x\"}', 'x')",
                sims.rules());
        assertEquals(List.of(1L), sims.missing());
        assertEquals(0, sims.report().get("fora"));
        jdbc.update("DELETE FROM partida_item_simulado");

        for (int i = 0; i < RealItemSimService.TRIES; i++) {
            RealItemSimService.State s = sims.start(false);
            assertEquals(1, s.total, "try " + (i + 1));
            assertNull(s.error);
            waitForIt();
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM partida_item_simulado", Integer.class), "nothing kept");
        }
        // it does not go round for ever: this start says what is wrong, and the next one tries again
        RealItemSimService.State s = sims.start(false);
        assertEquals(0, s.total);
        assertTrue(s.error.contains("[1]"), s.error);
        waitForIt();
        assertEquals(1, sims.start(false).total);
        waitForIt();
    }

    private void waitForIt() throws InterruptedException {
        for (int i = 0; i < 400 && sims.state().running; i++) {
            Thread.sleep(25);
        }
        assertFalse(sims.state().running);
    }
}
