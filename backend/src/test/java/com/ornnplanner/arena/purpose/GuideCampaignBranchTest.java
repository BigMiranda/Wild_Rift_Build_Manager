package com.ornnplanner.arena.purpose;

import com.ornnplanner.arena.guide.ExitQualities;
import com.ornnplanner.arena.guide.Guide;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.engine.Model;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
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
        double[] base = {50, 52, 48, 51, 49, 50, 53, 47, 50, 51, 50, 52, 48, 51, 49, 50, 53, 47};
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
        double[] base = {50, 52, 48, 51, 49, 50, 53, 47, 50, 51, 50, 52, 48, 51, 49, 50, 53, 47};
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

    /** A question on the enemy team: the fights are told apart by their own key, and the count goes into the condition. */
    @Test
    void aBranchCanAskAboutTheEnemyTeam() {
        GuideCampaignService.Candidate main = candidate("m", "Principal", new double[0], new double[0]);
        GuideCampaignService.Candidate other = candidate("o", "Com resistência mágica", new double[0], new double[0]);
        for (int i = 0; i < 40; i++) {
            boolean magic = i % 2 == 0;
            for (GuideCampaignService.Candidate c : List.of(main, other)) {
                ExitQualities.Fight f = ExitQualities.Fight.of("A", "rota", 12, 50 + i % 5 + (c == other && magic ? 8 + i % 3 : 0), true, 100);
                f.key = "1|" + i;
                f.enemies.addAll(magic ? List.of("M1", "M2", "M3") : List.of("F1"));
                c.fights.add(f);
            }
        }
        List<GuideCampaignService.Candidate> kept = List.of(main, other);
        List<GuideCampaignService.Branch> bs = GuideCampaignService.branchesBy(kept,
                f -> f.enemies.size() >= 3 ? List.of("inimigos_dano:magico:3") : List.of(), new GuideCampaignService.Rules());
        assertEquals(1, bs.size());
        assertEquals(20, bs.get(0).n, "each fight counts once, though all have the same opponent, type and minute");
        Guide.Node q = GuideCampaignService.tree(bs, kept).get(0);
        assertEquals("inimigos_dano", q.cond.type);
        assertEquals("magico", q.cond.value);
        assertEquals(3, q.cond.count);
    }

    /** Only what real players of the champion hold is tried; with none of them seen, what the archetype's players hold. */
    @Test
    void anItemNobodyBuysOnTheChampionIsNotTried() {
        GuideCampaignService.Rules r = new GuideCampaignService.Rules();
        com.ornnplanner.arena.track.TrackModel.Lane l = new com.ornnplanner.arena.track.TrackModel.Lane();
        com.ornnplanner.arena.track.TrackModel.ItemShare item = new com.ornnplanner.arena.track.TrackModel.ItemShare();
        item.share = 0.5;
        l.ownBuilds = 3;
        assertEquals(false, GuideCampaignService.held(l, item, r), "popular in the archetype, never on the champion");
        item.own = 1;
        assertTrue(GuideCampaignService.held(l, item, r));
        l.ownBuilds = 10;
        assertEquals(false, GuideCampaignService.held(l, item, r), "one build in ten is not a habit");
        l.ownBuilds = 0;
        item.own = 0;
        assertTrue(GuideCampaignService.held(l, item, r));
    }

    /** Another archetype's trunk filled with items nobody bought on the champion is not a candidate. */
    @Test
    void anArchetypeWithItemsNobodyBuysOnTheChampionIsNotTried() {
        com.ornnplanner.arena.track.TrackModel.Lane l = new com.ornnplanner.arena.track.TrackModel.Lane();
        l.archetype = "mago_continuo";
        l.ownBuilds = 2;
        for (int own = 0; own < 2; own++) {
            com.ornnplanner.arena.track.TrackModel.ItemShare i = new com.ornnplanner.arena.track.TrackModel.ItemShare();
            i.name = own == 0 ? "Peers" : "Own";
            i.own = own;
            l.items.add(i);
        }
        com.ornnplanner.arena.track.TrackModel.Track t = new com.ornnplanner.arena.track.TrackModel.Track();
        t.lanes.add(l);
        assertTrue(GuideCampaignService.played(t, "mago_continuo", java.util.List.of("Own")));
        assertEquals(false, GuideCampaignService.played(t, "mago_continuo", java.util.List.of("Own", "Peers")));
        l.ownBuilds = 1;
        assertEquals(false, GuideCampaignService.played(t, "mago_continuo", java.util.List.of("Own")));
    }

    /** Each way shows its runes, spells and purchases; what both start with comes before the question. */
    @Test
    void theTreeShowsWhatEachWayBuys() {
        java.util.List<com.ornnplanner.arena.guide.Guide.Exit> exits = new java.util.ArrayList<>();
        for (int k = 0; k < 2; k++) {
            com.ornnplanner.arena.guide.Guide.Exit e = new com.ornnplanner.arena.guide.Guide.Exit();
            e.id = "e" + k;
            e.itens = new java.util.ArrayList<>(java.util.List.of(1L, 2L, 10L + k));
            e.runePage = new com.ornnplanner.engine.BuildData.RunePage();
            e.runePage.keystone = "Conquistador";
            e.feiticos = new java.util.ArrayList<>(java.util.List.of("Flash", "Incendiar"));
            exits.add(e);
        }
        com.ornnplanner.arena.guide.Guide.Node[] leaves = new com.ornnplanner.arena.guide.Guide.Node[2];
        for (int k = 0; k < 2; k++) {
            leaves[k] = new com.ornnplanner.arena.guide.Guide.Node();
            leaves[k].id = "ia-e" + k;
            leaves[k].decision = "saida";
            leaves[k].exit = "e" + k;
        }
        com.ornnplanner.arena.guide.Guide.Node q = new com.ornnplanner.arena.guide.Guide.Node();
        q.id = "q";
        q.kind = "condicao";
        q.cond = new com.ornnplanner.arena.guide.Guide.Condition();
        q.cond.type = "inimigos_dano";
        q.cond.value = "magico";
        q.then = new java.util.ArrayList<>(java.util.List.of(leaves[1]));
        q.otherwise = new java.util.ArrayList<>(java.util.List.of(leaves[0]));
        java.util.List<com.ornnplanner.arena.guide.Guide.Node> tree = GuideCampaignService.withSteps(java.util.List.of(q), exits, id -> id == 2L);
        assertEquals(java.util.List.of("runas", "feiticos", "item", "bota"),
                tree.subList(0, 4).stream().map(n -> n.decision).collect(java.util.stream.Collectors.toList()));
        assertEquals(5, tree.size());
        assertEquals(java.util.List.of(11L), java.util.List.of(tree.get(4).then.get(0).itemId));
        assertEquals("e1", tree.get(4).then.get(1).exit);
        assertEquals(10L, tree.get(4).otherwise.get(0).itemId);
    }

    @Test
    void theGainIsReadOnTheCasesBothFought() {
        GuideCampaignService.Candidate a = candidate("a", "a", new double[] {60, 62}, new double[0]);
        GuideCampaignService.Candidate b = candidate("b", "b", new double[] {50, 50, 90}, new double[0]);
        double[] g = GuideCampaignService.paired(a.fights, b.fights);
        assertEquals(11, g[0], 1e-9);
        assertEquals(1, g[1], 1e-9);
        assertEquals(2, g[2], 1e-9);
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

    private static Guide.Node step(long item) {
        Guide.Node n = new Guide.Node();
        n.kind = "decisao";
        n.decision = "item";
        n.itemId = item;
        return n;
    }

    /** Ao vivo's plans are tried beside the most used build: whole, without repeating, and never the AI's own guides. */
    @Test
    void theUsersPlansAreCandidates() {
        Map<Long, Model.ItemDef> byId = new HashMap<>();
        for (long id = 1; id <= 9; id++) {
            Model.ItemDef d = new Model.ItemDef();
            d.id = id;
            d.name = "i" + id;
            d.section = id == 9 ? "basico" : "aprimorado";
            d.tabs = id >= 7 && id <= 8 ? List.of("Botas") : List.of();
            byId.put(id, d);
        }
        Guide.Node ahead = new Guide.Node();
        ahead.kind = "condicao";
        ahead.cond = new Guide.Condition();
        ahead.cond.type = "ouro";
        ahead.cond.value = "frente";
        ahead.then = List.of(step(4), step(5), step(9));      // a component is no part of a build
        ahead.otherwise = List.of(step(3));                   // two finished items say too little
        GuideService.View mine = new GuideService.View();
        mine.name = "Meus planos";
        mine.nodes = List.of(step(1), step(8), ahead);
        GuideService.View ai = new GuideService.View();
        ai.origem = "ia";
        ai.nodes = List.of(step(1), step(2), step(3), step(4));
        List<GuideCampaignService.Own> got = GuideCampaignService.ownBuilds(List.of(ai, mine), List.of(1L, 7L, 2L, 3L, 6L), byId, 4);
        assertEquals(1, got.size());
        assertEquals(List.of(1L, 8L, 4L, 5L, 2L), got.get(0).items, "completed by the most used build, with its own boots only");
        assertEquals(0, GuideCampaignService.ownBuilds(List.of(mine), List.of(1L), byId, 0).size());
        // a loose proposal, with no place in the tree, is tried too, after the tree's own
        GuideService.Loose idea = new GuideService.Loose();
        idea.nome = "Hipótese 1";
        idea.nodes = List.of(step(6), step(5), step(3));
        mine.hipoteses = List.of(idea);
        got = GuideCampaignService.ownBuilds(List.of(ai, mine), List.of(1L, 7L, 2L, 3L, 6L), byId, 4);
        assertEquals(2, got.size());
        assertEquals(List.of(6L, 5L, 3L), got.get(1).items.subList(0, 3));
    }
}
