package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.draft.LiveReading.Card;
import com.ornnplanner.arena.draft.LiveReading.Reading;
import com.ornnplanner.arena.draft.LiveReading.Team;
import com.ornnplanner.seed.RuneBook;
import com.ornnplanner.seed.RuneCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The phone's readings into the followed match: only what changed, the user's corrections kept, neither side losing the other's. */
@SpringBootTest(properties = {"server.port=0"})
class LiveReadingTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("leitor").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    LiveReaderService reader;
    @Autowired
    LiveGameRepository games;
    @Autowired
    RuneCatalog runes;

    static Reading reading(int n, String stage) {
        Reading r = new Reading();
        r.n = n;
        r.etapa = stage;
        for (String t : List.of("nos", "eles")) {
            Team x = new Team();
            x.bans = LiveReading.open();
            x.picks = LiveReading.open();
            x.rotas = LiveReading.open();
            r.times.put(t, x);
        }
        r.previas = LiveReading.open();
        return r;
    }

    static Reading next(Reading r) {
        ObjectMapper m = new ObjectMapper();
        return m.convertValue(m.valueToTree(r), Reading.class);
    }

    static Card card(String champion, String lane, String... page) {
        Card c = new Card();
        c.campeao = champion;
        c.rota = lane;
        c.feiticos = Arrays.asList("Incendiar", "Flash");
        c.fundamental = page.length == 0 ? null : page[0];
        c.runas = page.length == 5 ? Arrays.asList(page) : new ArrayList<>();
        return c;
    }

    @Test
    void theDraftGoesInOnlyWhereItChangedAndTheUsersCorrectionStays() {
        RuneBook book = runes;
        LiveGameModel.Game g = new LiveGameModel.Game();
        Reading a = reading(1, "draft");
        a.primeira = "eles";
        a.eu = 2;
        a.times.get("nos").rotas.set(2, "Dragão");
        a.times.get("eles").bans.set(1, "Zed");
        assertTrue(LiveReading.apply(g, null, a, book));
        assertEquals(LiveGameModel.RED, g.allySide, "o oponente escolhe primeiro: o azul é dele");
        assertEquals("Zed", g.blue.bans.get(1));
        assertEquals(2, g.plan.get("me"));
        assertEquals(List.of("Dragão"), g.red.players.get(2).lanes);
        assertEquals(Map.of("side", "azul", "kind", "ban", "champion", "Zed"), g.lastPick);
        assertFalse(LiveReading.apply(g, a, next(a), book), "a mesma leitura não muda nada");

        g.blue.bans.set(1, "Yasuo");       // the user corrects by hand
        Reading b = next(a);
        b.times.get("eles").picks.set(0, "Katarina");
        assertTrue(LiveReading.apply(g, a, b, book));
        assertEquals("Yasuo", g.blue.bans.get(1));
        assertEquals("Katarina", g.blue.players.get(0).champion);
        assertEquals("pick", g.lastPick.get("kind"));

        Reading c = next(b);               // two players trade champions
        c.times.get("nos").picks.set(0, "Annie");
        c.times.get("nos").picks.set(1, "Darius");
        LiveReading.apply(g, b, c, book);
        Reading d = next(c);
        d.times.get("nos").picks.set(0, "Darius");
        d.times.get("nos").picks.set(1, "Annie");
        LiveReading.apply(g, c, d, book);
        assertEquals("Darius", g.red.players.get(0).champion);
        assertEquals("Annie", g.red.players.get(1).champion);
    }

    @Test
    void theLoadingScreenGivesLanesSpellsAndTheWholeRunePage() {
        LiveGameModel.Game g = new LiveGameModel.Game();
        Reading a = reading(1, "draft");
        a.primeira = "nos";
        a.eu = 0;
        a.times.get("nos").picks = Arrays.asList("Annie", "Darius", "Samira", "Milio", null);
        LiveReading.apply(g, null, a, runes);
        Reading b = next(a);
        b.etapa = "carregamento";
        b.rota = "Dragão";
        b.cartas = Map.of("nos", List.of(card("Darius", "Barão", "Conquistador"), card("Evelynn", "Selva"), card("Annie", "Meio"),
                card("Samira", "Dragão"), card("Milio", "Suporte")), "eles", List.of());
        LiveReading.apply(g, a, b, runes);
        assertEquals("carregamento", g.stage);
        assertEquals("Evelynn", g.blue.players.get(4).champion, "a escolha que o draft não mostrou entra no lugar vazio");
        assertEquals("Barão", g.blue.players.get(1).lane);
        assertEquals(List.of("Incendiar", "Flash"), g.blue.players.get(1).spells);
        assertEquals("Conquistador", g.blue.players.get(1).runes.keystone);
        assertEquals(2, g.plan.get("me"), "a tela de carregamento diz com quem o usuário ficou");

        Reading c = next(b);
        c.cartas = Map.of("nos", List.of(card("Darius", "Barão", "Conquistador", "Brutal", "Até a Morte", "Lenda: Linhagem", "Osso Revestido"),
                card("Evelynn", "Selva"), card("Annie", "Meio"), card("Samira", "Dragão"), card("Milio", "Suporte")), "eles", List.of());
        assertTrue(LiveReading.apply(g, b, c, runes));
        LiveGameModel.Runes r = g.blue.players.get(1).runes;
        assertEquals(List.of("Brutal", "Até a Morte", "Lenda: Linhagem"), r.primaryRunes);
        assertEquals("Osso Revestido", r.secondaryRune);
        assertEquals(runes.find("Brutal").get().tree, r.primary);
        assertNotEquals(r.primary, r.secondary);

        Reading d = next(c);
        d.etapa = "partida";
        d.relogio = new LiveReading.Clock();
        d.relogio.seconds = 12;
        d.relogio.at = 1000;
        LiveReading.apply(g, c, d, runes);
        assertEquals("partida", g.stage);
        assertEquals(12, g.clock.seconds);
        assertFalse(g.clock.paused);
        Reading e = next(d);
        e.etapa = "fora";
        assertFalse(LiveReading.apply(g, d, e, runes), "sair da partida não mexe nela");
    }

    @Test
    void eachDraftIsAMatchAndNeitherSideLosesTheOthersChanges() {
        LiveGameModel.Game old = new LiveGameModel.Game();
        old.version = LiveGameModel.VERSION;
        old.blue.players.get(0).champion = "Ornn";
        games.save(old);
        Reading a = reading(1, "draft");
        a.times.get("nos").picks.set(0, "Lux");
        a.previas.set(3, "Nami");
        a.nossas = new ArrayList<>(java.util.Arrays.asList(null, "Ahri", null, null, null));
        reader.read(a);
        long id = reader.state().jogo;
        assertNotEquals(old.id, id, "a partida aberta tem outros campeões: fica como está");
        assertEquals("Nami", reader.state().previas.get(3));
        assertEquals("Ahri", reader.state().nossas.get(1), "a que os inimigos também veem");
        assertNull(games.find(id).get().blue.players.get(1).champion);
        assertNull(games.find(id).get().red.players.get(3).champion, "a prévia nunca entra na partida");

        LiveGameModel.Game page = games.find(id).get();     // what the screen has open
        Reading b = next(a);
        b.times.get("eles").picks.set(3, "Nami");
        reader.read(b);
        page.blue.name = "Meu time";                        // a change made over the older version
        reader.rebase(page);
        games.save(page);
        LiveGameModel.Game both = games.find(id).get();
        assertEquals("Meu time", both.blue.name);
        assertEquals("Nami", both.red.players.get(3).champion);

        reader.read(reading(2, "draft"));                   // it fell before the match: the same record starts over
        assertEquals(id, reader.state().jogo);
        assertTrue(games.find(id).get().blue.champions().isEmpty());
        Reading play = reading(2, "carregamento");
        reader.read(play);
        reader.read(reading(2, "fora"));
        assertEquals("fora", reader.state().etapa);
        assertEquals("carregamento", games.find(id).get().stage);
        reader.read(reading(3, "draft"));
        assertNotEquals(id, reader.state().jogo, "depois de uma partida, o próximo draft é outra");
    }
}
