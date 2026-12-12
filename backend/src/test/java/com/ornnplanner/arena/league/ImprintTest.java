package com.ornnplanner.arena.league;

import com.ornnplanner.arena.ai.ActionSpace;
import com.ornnplanner.arena.ai.Network;
import com.ornnplanner.arena.ai.NeuralPolicy;
import com.ornnplanner.arena.ai.Observation;
import com.ornnplanner.arena.ai.PolicyRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * "Depois: só o que mudou" (docs/rodada-21.md): a new patch only invalidates the AI of what changed. The imprint's rule
 * on made-up catalogs, and the campaign's {@code needs} on saved AIs.
 */
@SpringBootTest(properties = {"server.port=0"})
class ImprintTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Path dir = Files.createTempDirectory("impressao-teste");
        String db = dir.resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    AiCampaignService campaign;
    @Autowired
    ImprintService imprints;
    @Autowired
    LeagueService league;
    @Autowired
    PolicyRepository policies;

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    /** A catalog of two champions (A holds the sword, B does not) and one item, with A's base damage and the sword's. */
    private static Imprint.Catalog catalog(String patch, int damageA, double swordDamage, String note) {
        Imprint.Catalog c = new Imprint.Catalog();
        c.patch = patch;
        c.sheets = map("A", map("alcance", 175, "habilidades", map("1", map("dano", map("base", 80)))),
                "B", map("alcance", 550));
        Map<String, Object> a = map("status", map("nv1", map("DdA", damageA, "Vida", 600), "nv15", map("DdA", 120)),
                "alcance_ataque", 175);
        if (note != null) {
            a.put("fonte_" + patch.replace('.', '_'), note);
        }
        c.champions = map("A", a, "B", map("status", map("nv1", map("DdA", 55, "Vida", 580)), "alcance_ataque", 550));
        c.shop = map("Espada", map("custo", 3100, "status", List.of(map("tipo", "Dano de Ataque", "valor", 40))));
        c.combatItems = map("Espada", List.of(map("vida_atual_alvo", swordDamage)));
        c.combatSpells = map("Incendiar", map("dano", 72));
        return c;
    }

    private static Imprint.Loadout loadout(String... items) {
        Imprint.Loadout l = new Imprint.Loadout();
        l.items.addAll(List.of(items));
        l.spells.add("Incendiar");
        l.spells.add("Teleporte");   // not in the fights' spells: not in the imprint
        return l;
    }

    @Test
    void aNewPatchAloneInvalidatesNothing() {
        Imprint.Catalog a = catalog("7.3g", 60, 0.08, null);
        Imprint.Catalog b = catalog("7.3h", 60, 0.08, "nota de patch");   // only the patch and a source mark
        for (String c : List.of("A", "B")) {
            Imprint.Loadout l = "A".equals(c) ? loadout("Espada") : loadout();
            assertNull(Imprint.diff(Imprint.of(c, a, l), Imprint.of(c, b, l)), c);
        }
        assertEquals(List.of("Incendiar"), List.copyOf(Imprint.of("A", a, loadout()).spells.keySet()));
    }

    @Test
    void aBaseStatChangeInvalidatesOnlyItsChampion() {
        Imprint.Catalog a = catalog("7.3g", 60, 0.08, null);
        Imprint.Catalog b = catalog("7.3h", 64, 0.08, null);
        String why = Imprint.diff(Imprint.of("A", a, loadout("Espada")), Imprint.of("A", b, loadout("Espada")));
        assertEquals("status mudou (DdA nv1 60 → 64)", why);
        assertNull(Imprint.diff(Imprint.of("B", a, loadout()), Imprint.of("B", b, loadout())));
    }

    @Test
    void anItemNumberInvalidatesWhoHoldsItInItsLeague() {
        Imprint.Catalog a = catalog("7.3g", 60, 0.08, null);
        Imprint.Catalog b = catalog("7.3h", 60, 0.09, null);
        assertEquals("item da build mudou (Espada)",
                Imprint.diff(Imprint.of("A", a, loadout("Espada")), Imprint.of("A", b, loadout("Espada"))));
        assertNull(Imprint.diff(Imprint.of("B", a, loadout()), Imprint.of("B", b, loadout())), "B does not hold it");
        // the cost does not enter the fight
        Imprint.Catalog c = catalog("7.3h", 60, 0.08, null);
        ((Map<String, Object>) c.shop.get("Espada")).put("custo", 2900);
        assertNull(Imprint.diff(Imprint.of("A", a, loadout("Espada")), Imprint.of("A", c, loadout("Espada"))));
    }

    @Test
    void aClassInvalidatesPastItsShareOrByAMemberItIsValidatedOn() {
        Imprint.Catalog a = catalog("7.3g", 60, 0.08, null);
        Imprint.Catalog b = catalog("7.3h", 64, 0.08, null);
        Map<String, Imprint> then = new LinkedHashMap<>();
        Map<String, Imprint> same = new LinkedHashMap<>();
        Map<String, Imprint> oneChanged = new LinkedHashMap<>();
        Map<String, Imprint> twoChanged = new LinkedHashMap<>();
        for (int i = 0; i < 5; i++) {
            String name = "M" + i;
            Imprint x = Imprint.of("B", a, loadout());
            then.put(name, x);
            same.put(name, x);
            oneChanged.put(name, i == 0 ? Imprint.of("A", b, loadout()) : x);
            twoChanged.put(name, i < 2 ? Imprint.of("A", b, loadout()) : x);
        }
        // the members' "then" are B's; a changed member reads as A's (another sheet and stats)
        Imprint cls = Imprint.ofClass(then, "7.3g");
        assertNull(Imprint.classDiff(cls, same, 0.20, List.of("M0")));
        assertNull(Imprint.classDiff(cls, oneChanged, 0.20, List.of("M4")), "1 of 5 = 20%: not above the share");
        String heavy = Imprint.classDiff(cls, oneChanged, 0.20, List.of("M0"));
        assertNotNull(heavy);
        assertTrue(heavy.startsWith("membro da validação mudou (M0)"), heavy);
        String share = Imprint.classDiff(cls, twoChanged, 0.20, List.of());
        assertNotNull(share);
        assertTrue(share.startsWith("2 de 5 membros mudaram"), share);
    }

    // ------------------------------------------------------------------ the campaign on saved AIs

    private PolicyRepository.Record saveAi(String champion, String patch, Imprint imprint) {
        PolicyRepository.Record r = new PolicyRepository.Record();
        r.champion = champion;
        r.objective = "liga";
        r.accepted = true;
        r.obsSchema = Observation.SCHEMA_VERSION;
        r.actions = ActionSpace.SIZE;
        r.weights = PolicyRepository.Weights.trained(Network.league(), NeuralPolicy.BASE_BONUS);
        r.weights.interval = 0.0;
        r.gamePatch = patch;
        r.scenario = "teste";
        PolicyRepository.Record saved = policies.insert(r);
        LeagueModel.Matrix m = new LeagueModel.Matrix();
        league.save(saved.id, champion, champion, "teste", m, 0, imprint);
        return saved;
    }

    @Test
    void anAiOfAnotherPatchWhoseImprintDidNotChangeIsStillValid() {
        String champion = league.withSheet().get(0);
        Imprint now = imprints.current(champion);
        assertNotNull(now);
        now.patch = "7.3g";
        saveAi(champion, "7.3g", now);
        assertNull(campaign.needs(champion), "the patch alone does not send it to training");
        AiCampaignService.ChampionAi row = campaign.table().stream().filter(c -> c.champion.equals(champion)).findFirst().orElseThrow();
        assertEquals("7.3g", row.trainedPatch);
        assertNull(row.stale);
        // a number of its own changes: it does
        now.stats.put("status.nv1.DdA", "1");
        saveAi(champion, "7.3g", now);
        String why = campaign.needs(champion);
        assertNotNull(why);
        assertTrue(why.startsWith("status mudou (DdA nv1 1 → "), why);
    }

    @Test
    void anOldAiWithoutAnImprintInTheCurrentPatchIsStillValid() {
        String champion = league.withSheet().get(1);
        saveAi(champion, policies.gamePatch(), null);
        assertNull(campaign.needs(champion));
    }
}
