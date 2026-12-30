package com.ornnplanner.arena.draft;

import com.ornnplanner.arena.page.ChampionPageService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The OBS page asks every second: what the championship draft says of the champions never makes it wait. */
class DraftFactsTest {

    @Test
    void thePagesAreReadAsideAndTheVersionChangesOnlyWithWhatTheySay() throws Exception {
        ChampionPageService pages = Mockito.mock(ChampionPageService.class);
        CountDownLatch slow = new CountDownLatch(1);
        ChampionPageService.All all = all("Ornn", 17);
        Mockito.when(pages.all()).thenAnswer(x -> {
            slow.await(20, TimeUnit.SECONDS);
            return all;
        });
        DraftFacts facts = new DraftFacts(pages);
        int before = facts.version();
        assertEquals(Map.of(), facts.of(List.of("Ornn")).get("campeoes"), "as páginas ainda estão sendo lidas");
        slow.countDown();
        for (int i = 0; i < 500 && facts.version() == before; i++) {
            Thread.sleep(10);
        }
        int after = facts.version();
        assertTrue(after > before);
        Map<?, ?> known = (Map<?, ?>) facts.of(List.of("Ornn", "Norra")).get("campeoes");
        assertEquals(List.of("Ornn"), List.copyOf(known.keySet()));
        assertEquals(17, ((DraftFacts.Fact) known.get("Ornn")).itens.get(0).id);
        facts.read();
        assertEquals(after, facts.version(), "nada mudou");
        Mockito.when(pages.all()).thenThrow(new IllegalStateException("banco ocupado"));
        facts.read();
        assertEquals(1, ((Map<?, ?>) facts.of(List.of("Ornn")).get("campeoes")).size(), "a última leitura continua");
    }

    private static ChampionPageService.All all(String name, long item) {
        ChampionPageService.Item i = new ChampionPageService.Item();
        i.id = item;
        ChampionPageService.Path path = new ChampionPageService.Path();
        path.itens.add(i);
        ChampionPageService.Page p = new ChampionPageService.Page();
        p.nome = name;
        p.caminhos.add(path);
        ChampionPageService.All a = new ChampionPageService.All();
        a.pages = List.of(p);
        a.rules = List.of(new ChampionPageService.Rule());
        return a;
    }
}
