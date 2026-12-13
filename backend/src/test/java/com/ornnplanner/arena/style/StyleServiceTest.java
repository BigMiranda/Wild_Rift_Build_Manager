package com.ornnplanner.arena.style;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 28, part 1: a champion's candidate styles. Malphite (a passive shield and a long-range ability in its sheet)
 * gets both of the user's ways to play: trading with Grasp and backing off, and poking with Comet in the window. At most
 * six candidates; a hand-made style comes after them.
 */
@SpringBootTest(properties = {"server.port=0"})
class StyleServiceTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("estilos");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    StyleService styles;

    @Test
    void malphiteTradesWithGraspAndPokesWithComet() {
        List<StyleService.Style> c = styles.candidates("Malphite");
        assertTrue(!c.isEmpty() && c.size() <= StyleService.MAX, c.size() + " candidates");
        assertTrue(c.stream().anyMatch(s -> "trocar_recuar".equals(s.plan) && "Aperto dos Mortos-Vivos".equals(s.keystone)),
                "trade and back off with Grasp");
        assertTrue(c.stream().anyMatch(s -> "cutucar_janela".equals(s.plan) && "Cometa Arcano".equals(s.keystone)),
                "poke with Comet");
        double sum = c.stream().mapToDouble(s -> s.prior).sum();
        assertEquals(1, sum, 0.01);
        GamePlan trade = styles.plans().resolve("trocar_recuar", null, "Aperto dos Mortos-Vivos");
        assertEquals(GamePlan.FROM_RUNE, trade.tradeSource, "with no sheet resource, the trade rune is the resource");
    }

    @Test
    void aHandMadeStyleComesAfterTheCandidates() {
        StyleService.Style s = styles.saveUserStyle("Garen", Map.of("rota", "Barão", "plano", "trocar_recuar",
                "essencial", "Aperto dos Mortos-Vivos", "nome", "Garen de troca"));
        assertNotNull(s);
        List<StyleService.Style> all = styles.styles("Garen");
        assertEquals("usuario", all.get(all.size() - 1).origin);
        assertEquals("Garen de troca", all.get(all.size() - 1).name);
        styles.deleteUserStyle(Long.parseLong(s.key.substring("usuario:".length())));
        assertTrue(styles.userStyles("Garen").isEmpty());
    }
}
