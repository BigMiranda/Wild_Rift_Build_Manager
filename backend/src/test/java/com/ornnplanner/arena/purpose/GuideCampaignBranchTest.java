package com.ornnplanner.arena.purpose;

import com.ornnplanner.arena.guide.ExitQualities;
import com.ornnplanner.arena.guide.Guide;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 34, part 5: a branch is born only when another exit beats the main one on the same fights of a label by more
 * than luck explains; the tree asks about the lane opponent's label and sends each answer to its exit.
 */
class GuideCampaignBranchTest {

    static GuideCampaignService.Candidate candidate(String id, String name, double[] contact, double[] range) {
        GuideCampaignService.Candidate c = new GuideCampaignService.Candidate();
        c.exit = new Guide.Exit();
        c.exit.id = id;
        c.exit.nome = name;
        c.fights = new ArrayList<>();
        String[] contactFoes = {"A", "B"};
        String[] rangeFoes = {"C", "D"};
        for (int i = 0; i < contact.length; i++) {
            c.fights.add(ExitQualities.Fight.of(contactFoes[i % 2], "rota", 10 + i, contact[i], true, 100));
        }
        for (int i = 0; i < range.length; i++) {
            c.fights.add(ExitQualities.Fight.of(rangeFoes[i % 2], "rota", 10 + i, range[i], true, 100));
        }
        return c;
    }

    static List<String> labels(String champion) {
        return champion.equals("A") || champion.equals("B") ? List.of("contato") : List.of("distancia");
    }

    @Test
    void aBranchNeedsMoreThanLuck() {
        double[] base = {50, 52, 48, 51, 49, 50, 53, 47, 50, 51};
        double[] better = new double[base.length];
        double[] noisy = new double[base.length];
        for (int i = 0; i < base.length; i++) {
            better[i] = base[i] + 10 + (i % 3);
            noisy[i] = base[i] + (i % 2 == 0 ? 9 : -8);   // a mean of +0.5 with a large spread: luck
        }
        GuideCampaignService.Candidate main = candidate("m", "Principal", base, base);
        GuideCampaignService.Candidate other = candidate("o", "Contra contato", better, noisy);
        GuideCampaignService.Rules r = new GuideCampaignService.Rules();
        List<GuideCampaignService.Branch> bs = GuideCampaignService.branches(List.of(main, other),
                GuideCampaignBranchTest::labels, r);
        assertEquals(1, bs.size(), "only the label where it really wins");
        assertEquals("contato", bs.get(0).label);
        assertEquals(1, bs.get(0).to);
        assertTrue(bs.get(0).gain > 10 && bs.get(0).z >= r.z);
    }

    @Test
    void theTreeSendsEachAnswerToItsExit() {
        double[] base = {50, 52, 48, 51, 49, 50, 53, 47, 50, 51};
        double[] better = base.clone();
        for (int i = 0; i < better.length; i++) {
            better[i] += 12;
        }
        GuideCampaignService.Candidate main = candidate("m", "Principal", base, base);
        GuideCampaignService.Candidate other = candidate("o", "Contra contato", better, base);
        List<GuideCampaignService.Candidate> kept = List.of(main, other);
        List<Guide.Node> tree = GuideCampaignService.tree(GuideCampaignService.branches(kept,
                GuideCampaignBranchTest::labels, new GuideCampaignService.Rules()), kept);
        assertEquals("condicao", tree.get(0).kind);
        assertTrue(tree.get(0).note.contains("Contra contato"), tree.get(0).note);
        List<Guide.Exit> exits = List.of(main.exit, other.exit);
        assertEquals("o", Guide.exitsOn(tree, exits, ctx("A")).get(0).id);
        assertEquals("m", Guide.exitsOn(tree, exits, ctx("C")).get(0).id);
    }

    static Guide.Context ctx(String opponent) {
        Guide.Context c = new Guide.Context();
        c.laneOpponent = new Guide.Enemy();
        c.laneOpponent.champion = opponent;
        c.laneOpponent.profile = labels(opponent);
        c.enemies.add(c.laneOpponent);
        c.profiles = GuideCampaignBranchTest::labels;
        return c;
    }

    @SuppressWarnings("unused")
    private static Map<String, Object> none() {
        return Map.of();
    }
}
