package com.ornnplanner.arena.guide;

import com.ornnplanner.arena.draft.CounterMechanics;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.page.ChampionPageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The user's word on what a champion is taken for: where it reaches, that it can be taken back and that it is kept. */
@SpringBootTest(properties = {"server.port=0"})
class ClassificationServiceTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path root = Files.createTempDirectory("classificacoes");
        String db = root.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
        r.add("planner.project-root", () -> root.toString());
    }

    @Autowired
    ClassificationService service;
    @Autowired
    ChampionExamples examples;
    @Autowired
    GuideService guides;
    @Autowired
    ChampionPageService pages;
    @Autowired
    CounterMechanics mechanics;
    @Autowired
    ChampionProfiles profiles;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ObjectProvider<CounterMechanics> counter;

    private ClassificationService.Correction ask(String champion, String campo, String valor, String acao) {
        ClassificationService.Change c = new ClassificationService.Change();
        c.campo = campo;
        c.valor = valor;
        c.acao = acao;
        return service.change(champion, c);
    }

    private ChampionExamples.Example example(String champion) {
        return examples.all().stream().filter(x -> x.campeao.equals(champion)).findFirst().orElseThrow();
    }

    @Test
    void aTraitTakenOutOrPutInReachesTheGuidesThePageAndTheDraftAndComesBack() {
        assertTrue(example("Vayne").tem.contains("dano_verdadeiro"));
        assertFalse(example("Vayne").tem.contains("cura"));
        ask("Vayne", "tem", "dano_verdadeiro", "tirar");
        ask("Vayne", "tem", "cura", "por");
        ChampionExamples.Example x = example("Vayne");
        assertFalse(x.tem.contains("dano_verdadeiro"));
        assertTrue(x.tem.contains("cura"));
        assertEquals("correcao", x.motivos.get("cura").get(0).onde);
        assertNull(x.motivos.get("dano_verdadeiro"));
        assertEquals(List.of("tem.cura", "tem.dano_verdadeiro"), x.corrigido);
        assertFalse(guides.enemyOfChampion("Vayne").mechanics.contains("dano_verdadeiro"));
        assertTrue(mechanics.traits().get("Vayne").vulnerabilities.contains("cura"), "the draft punishes it now");
        assertFalse(mechanics.attributesWith("Vayne", List.of()).contains("dano_verdadeiro"), "with a build of its own too");
        assertTrue(pages.page("VAYNE").tem.contains("cura"));
        assertTrue(example("Kog'Maw").corrigido.isEmpty(), "nobody else changes");
        // kept: another instance reads it from the database
        assertEquals(Boolean.TRUE, new ClassificationService(jdbc, profiles, counter).of("Vayne").tem.get("cura"));

        ask("Vayne", "tem", "dano_verdadeiro", "voltar");
        ask("Vayne", "tem", "cura", "voltar");
        assertNull(service.of("Vayne"), "nothing corrected leaves nothing kept");
        assertTrue(example("Vayne").tem.contains("dano_verdadeiro"));
        assertFalse(example("Vayne").tem.contains("cura"));
    }

    @Test
    void theClassTheKindAndTheDamageChangeWhatFollowsThemButNotTheOfficialProfile() {
        assertFalse(guides.mechanics("Lux").contains("linha_de_frente"));
        ask("Lux", "classe", "Tanque", "trocar");
        ask("Lux", "dano", "fisico", "trocar");
        List<String> kinds = List.copyOf(profiles.subclassesOf("Lux"));
        ask("Lux", "subclasse", "Vanguarda", "por");
        Guide.Enemy e = guides.enemyOfChampion("Lux");
        assertEquals("Tanque", e.championClass);
        assertEquals("fisico", e.damage);
        assertTrue(e.subclasses.contains("Vanguarda") && e.subclasses.containsAll(kinds));
        assertTrue(e.mechanics.contains("linha_de_frente"), "a tank stands in front");
        ask("Lux", "tem", "linha_de_frente", "tirar");
        assertFalse(guides.mechanics("Lux").contains("linha_de_frente"), "the word on the trait itself wins");
        assertEquals(kinds, profiles.subclassesOf("Lux"), "the fights and the AIs keep the official one");
        assertFalse(profiles.classesOf("Lux").contains("Tanque"));
        for (String f : List.of("classe", "dano", "subclasse")) {
            ask("Lux", f, null, "voltar");
        }
        ask("Lux", "tem", "linha_de_frente", "voltar");
        assertNull(service.of("Lux"));
        assertNotNull(guides.enemyOfChampion("Lux").championClass);
    }

    @Test
    void whatIsNotKnownIsRefused() {
        assertThrows(ResponseStatusException.class, () -> ask("Ninguém", "tem", "cura", "por"));
        assertThrows(ResponseStatusException.class, () -> ask("Lux", "tem", "<b>x</b>", "por"));
        assertThrows(ResponseStatusException.class, () -> ask("Lux", "classe", "Rei", "trocar"));
        assertThrows(ResponseStatusException.class, () -> ask("Lux", "tem", "cura", "trocar"));
        assertThrows(ResponseStatusException.class, () -> ask("Lux", "perfil", "x", "por"));
        assertNull(service.of("Lux"));
    }
}
