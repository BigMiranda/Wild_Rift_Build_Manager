package com.ornnplanner.arena.track;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 33, part 2: the track and its lock (the fixed test the prompt asks for). Synthetic names only. */
class TrackModelTest {

    static final Set<String> BOOTS = Set.of("botas");

    static TrackModel.RealBuild b(String champion, String cls, String sub, String archetype, String... items) {
        TrackModel.RealBuild r = new TrackModel.RealBuild();
        r.champion = champion;
        r.cls = cls;
        r.subclass = sub;
        r.archetype = archetype;
        r.items = new ArrayList<>(Arrays.asList(items));
        return r;
    }

    static TrackModel.Champion c(String name, String cls, String sub) {
        TrackModel.Champion c = new TrackModel.Champion();
        c.name = name;
        c.cls = cls;
        c.subclass = sub;
        return c;
    }

    static TrackModel.Settings settings() {
        TrackModel.Settings s = new TrackModel.Settings();
        s.minBuilds = 4;
        s.minSubclass = 4;
        return s;
    }

    static List<TrackModel.RealBuild> pool() {
        List<TrackModel.RealBuild> all = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            all.add(b("A", "Atirador", "Atirador", "critico", "gume", "furacao", "lembrete", "botas"));
        }
        all.add(b("A", "Atirador", "Atirador", "critico", "gume", "anjo", "lembrete", "botas"));
        all.add(b("A", "Atirador", "Atirador", "ao_acertar", "lamina", "furacao", "raiva", "botas"));
        all.add(b("A", "Atirador", "Atirador", "ao_acertar", "lamina", "raiva", "furacao", "botas"));
        for (int i = 0; i < 4; i++) {
            all.add(b("B", "Atirador", "Atirador", "critico", "gume", "coletora", "lembrete", "botas"));
        }
        return all;
    }

    @Test
    void theTrackIsTheRealBuildsArchetypesAndTheCoreTheMostFrequent() {
        Map<String, TrackModel.Track> t = TrackModel.tracks(pool(), List.of(c("A", "Atirador", "Atirador")), Map.of(), BOOTS, Set.of(), settings());
        TrackModel.Track a = t.get("A");
        assertEquals(TrackModel.FROM_REAL, a.origin);
        assertEquals(8, a.builds);
        assertEquals(List.of("critico", "ao_acertar"), a.lanes.stream().map(l -> l.archetype).collect(java.util.stream.Collectors.toList()));
        TrackModel.Lane crit = a.lanes.get(0);
        assertEquals(List.of("gume", "lembrete"), crit.core, "the 2 most frequent, never the boots");
        assertEquals("botas", crit.boots);
        assertTrue(crit.items.stream().anyMatch(i -> i.name.equals("coletora")), "another champion's item of the archetype is on the track");
    }

    @Test
    void withFewBuildsTheSubclassGivesTheArchetypesAndTheUserCorrectionWins() {
        Map<String, TrackModel.Track> t = TrackModel.tracks(pool(), List.of(c("C", "Atirador", "Atirador")), Map.of(), BOOTS, Set.of(), settings());
        assertEquals(TrackModel.FROM_SUBCLASS, t.get("C").origin);
        assertEquals("critico", t.get("C").lanes.get(0).archetype);
        assertEquals(0, t.get("C").lanes.get(0).ownBuilds);

        t = TrackModel.tracks(pool(), List.of(c("A", "Atirador", "Atirador")), Map.of("A", List.of("ao_acertar")), BOOTS, Set.of(), settings());
        assertEquals(TrackModel.FROM_USER, t.get("A").origin);
        assertEquals(1, t.get("A").lanes.size());

        t = TrackModel.tracks(pool(), List.of(c("D", "Tanque", "Vanguarda")), Map.of(), BOOTS, Set.of(), settings());
        assertEquals(TrackModel.NONE, t.get("D").origin);
        assertTrue(t.get("D").lanes.isEmpty());
    }

    @Test
    void theLockRefusesAnotherArchetypeAndABuildUnderSeventyPercentOnTheTrack() {
        TrackModel.Settings s = settings();
        TrackModel.Track a = TrackModel.tracks(pool(), List.of(c("A", "Atirador", "Atirador")), Map.of(), BOOTS, Set.of(), s).get("A");
        assertTrue(TrackModel.check(a, "critico", List.of("gume", "furacao", "lembrete", "anjo", "botas"), s).ok);
        TrackModel.Check tank = TrackModel.check(a, "tanque", List.of("gume", "furacao", "lembrete", "botas"), s);
        assertFalse(tank.ok);
        assertFalse(tank.archetypeOnTrack);
        TrackModel.Check exotic = TrackModel.check(a, "critico", List.of("gume", "furacao", "placa", "malha", "botas"), s);
        assertFalse(exotic.ok, "3 of 5 on the track is 60%, under 70%");
        assertEquals(List.of("placa", "malha"), exotic.offTrack);
        assertFalse(TrackModel.check(null, "critico", List.of("gume"), s).ok, "no track, nothing published");
    }

    @Test
    void theSeedKeepsTheLockAtSeventyPercent() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/seed/trilho_7_3h.yml")) {
            @SuppressWarnings("unchecked")
            TrackModel.Settings s = TrackModel.Settings.of((Map<String, Object>) new Yaml().load(in));
            assertEquals(0.70, s.lock, 1e-9);
            assertEquals(8, s.minBuilds);
            assertEquals(2, s.core);
            assertEquals(2, s.stackingBy);
            assertEquals(4, s.orderShrink, 1e-9);
            assertTrue(s.maxArchetypes >= 1 && s.maxArchetypes <= 3);
        }
    }

    @Test
    void theTrunkIsTheCoreThenTheLaneByShareInTheOrderBoughtWithTheBootsAfterTwo() {
        TrackModel.Settings s = settings();
        TrackModel.Track a = TrackModel.tracks(pool(), List.of(c("A", "Atirador", "Atirador")), Map.of(), BOOTS, Set.of(), s).get("A");
        TrackModel.Lane crit = a.lanes.get(0);
        List<String> trunk = TrackModel.trunk(crit, BOOTS, Set.of(), Map.of(), s);
        assertEquals(List.of("gume", "furacao", "botas", "anjo", "coletora", "lembrete"), trunk,
                "lembrete is in the core for being frequent, and last for being bought after the others");
        assertTrue(TrackModel.check(a, "critico", trunk, s).ok, "a trunk always passes its own lock");
        // the shop's exclusive groups: never two of one
        List<String> grouped = TrackModel.trunk(crit, BOOTS, Set.of(), Map.of("furacao", List.of("g"), "coletora", List.of("g")), s);
        assertFalse(grouped.contains("furacao") && grouped.contains("coletora"));
        // the simulator's candidates for a slot outside the core: the lane's next items that fit
        assertEquals(List.of(), TrackModel.candidates(crit, trunk, 4, BOOTS, Set.of(), Map.of(), s), "no item of the lane is left out");
    }

    @Test
    void anotherLanesItemStaysOffTheTrackUnlessTheChampionHoldsIt() {
        TrackModel.Champion a = c("A", "Atirador", "Atirador");
        a.barred = Set.of("lembrete", "coletora");
        TrackModel.Lane l = TrackModel.tracks(pool(), List.of(a), Map.of(), BOOTS, Set.of(), settings()).get("A").lanes.get(0);
        assertTrue(l.items.stream().anyMatch(i -> i.name.equals("lembrete")), "all of its own builds have it");
        assertFalse(l.items.stream().anyMatch(i -> i.name.equals("coletora")), "only the other champion's have it");
    }

    @Test
    void withEnoughOwnBuildsTheTrunkFollowsTheChampionAndNotTheArchetype() {
        List<TrackModel.RealBuild> all = pool();
        for (int i = 0; i < 40; i++) {
            all.add(b("B", "Atirador", "Atirador", "critico", "relicario", "gume", "lembrete", "botas"));   // another lane's item
        }
        TrackModel.Settings s = settings();
        s.trunkItems = 3;
        TrackModel.Lane own = TrackModel.tracks(all, List.of(c("A", "Atirador", "Atirador")), Map.of(), BOOTS, Set.of(), s).get("A").lanes.get(0);
        assertEquals(Set.of("gume", "lembrete", "furacao", "botas"), Set.copyOf(TrackModel.trunk(own, BOOTS, Set.of(), Map.of(), s)),
                "furacao is in 5 of its 6 builds, relicario in none");
        s.minBuilds = 7;   // not enough of its own: the archetype picks
        assertTrue(TrackModel.trunk(own, BOOTS, Set.of(), Map.of(), s).contains("relicario"));
    }

    /** Most of the builds hold "comum", bought second; few hold "raro", and always first. */
    static List<TrackModel.RealBuild> orderPool() {
        List<TrackModel.RealBuild> all = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            all.add(b("A", "Tanque", "Vanguarda", "tanque", "comum", "outro", "fim", "botas"));
        }
        for (int i = 0; i < 4; i++) {
            all.add(b("A", "Tanque", "Vanguarda", "tanque", "raro", "comum", "outro", "botas"));
        }
        return all;
    }

    static List<String> orderTrunk(List<TrackModel.RealBuild> all, TrackModel.Settings s) {
        return TrackModel.trunk(TrackModel.tracks(all, List.of(c("A", "Tanque", "Vanguarda")), Map.of(), BOOTS, Set.of(), s)
                .get("A").lanes.get(0), BOOTS, Set.of(), Map.of(), s);
    }

    @Test
    void theOrderIsTheOrderBoughtAndNotTheFrequency() {
        assertEquals(List.of("raro", "comum", "botas", "outro", "fim"), orderTrunk(orderPool(), settings()),
                "raro is the least frequent of the three it was bought with, and was always bought first");
    }

    @Test
    void theChampionsOwnOrderWinsOverEverybodysWhenItHasEnoughPairs() {
        List<TrackModel.RealBuild> all = orderPool();
        for (int i = 0; i < 60; i++) {
            all.add(b("B", "Tanque", "Vanguarda", "tanque", "fim", "outro", "comum", "botas"));
        }
        List<String> trunk = orderTrunk(all, settings());
        assertTrue(trunk.indexOf("comum") < trunk.indexOf("fim"), "9 of its own builds against 60 of another's: " + trunk);
    }

    @Test
    void aStackingItemIsNeverLaterThanTheSeedsPlace() {
        TrackModel.Settings s = settings();
        s.stacking = Set.of("fim");
        assertEquals(List.of("raro", "fim", "botas", "comum", "outro"), orderTrunk(orderPool(), s), "bought third, moved to the second place");
        s.stacking = Set.of("raro");
        assertEquals("raro", orderTrunk(orderPool(), s).get(0), "one already early stays where it is");
        s.stacking = Set.of("outro", "fim");
        assertEquals(List.of("raro", "outro", "botas", "fim", "comum"), orderTrunk(orderPool(), s), "two of them take the second and third places");
    }

    @Test
    void thePathTheUserWroteDownOrdersTheItemsRead() {
        assertEquals(List.of("c", "a", "b"), TrackService.asBought(List.of("a", "b", "c"), List.of("c", "a")));
        assertEquals(List.of("a", "b"), TrackService.asBought(List.of("a", "b"), null));
    }
}
