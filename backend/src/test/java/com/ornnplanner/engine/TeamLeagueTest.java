package com.ornnplanner.engine;

import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.Gym;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.league.LeagueTrainer;
import com.ornnplanner.arena.league.TeamReward;
import com.ornnplanner.arena.ArenaSetup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 30: the team bank (liga_time), its fights and its reward, beside the lane bank that does not change. */
@SpringBootTest(properties = {"server.port=0"})
class TeamLeagueTest {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("team-league").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    LeagueService league;
    @Autowired
    LeagueTrainer trainer;

    /** 7 classes x 2 adversaries x 2 types x 2 minutes x 2 seeds, whole teams, nobody twice in a fight. */
    @Test
    void theTeamBankHasWholeTeamsWithTheDominantClassTwice() {
        List<LeagueModel.Bout> bank = league.teamBank(List.of("Ornn"));
        assertEquals(7 * 2 * 2 * 2 * 2, bank.size());
        Map<String, Integer> cells = new LinkedHashMap<>();
        for (LeagueModel.Bout b : bank) {
            cells.merge(b.opponentClass + "|" + b.type, 1, Integer::sum);
            int size = "time5".equals(b.type) ? 5 : 3;
            assertEquals(size - 1, b.myAllies.size(), b.toString());
            assertEquals(size - 1, b.theirAllies.size(), b.toString());
            Set<String> all = new HashSet<>(b.myAllies);
            all.addAll(b.theirAllies);
            all.add(b.player);
            all.add(b.opponent);
            assertEquals(2 * size, all.size(), "nobody twice: " + b.key());
            long dominant = b.theirAllies.stream().filter(c -> b.opponentClass.equals(league.mainClass(c))).count() + 1;
            assertTrue(dominant >= 2, "two of " + b.opponentClass + " in " + b.key());
        }
        assertEquals(14, cells.size());
        cells.values().forEach(n -> assertEquals(8, n));
        // deterministic
        List<LeagueModel.Bout> again = league.teamBank(List.of("Ornn"));
        for (int i = 0; i < bank.size(); i++) {
            assertEquals(bank.get(i).key(), again.get(i).key());
        }
        // the lane bank is untouched: 504 fights, no team in them, the same keys as before
        List<LeagueModel.Bout> lane = league.bank(List.of("Ornn"));
        assertEquals(504, lane.size());
        lane.forEach(b -> assertNull(b.myAllies));
        assertTrue(lane.get(0).key().split("\\|").length == 14, "a lane key keeps its 14 parts");
    }

    /** A team bout is a 5 x 5 (or 3 x 3) scenario, the player at 0, the opponent at 1, the sides facing each other. */
    @Test
    void aTeamBoutIsAWholeFight() {
        LeagueModel.Bout b = league.teamBank(List.of("Ornn")).stream().filter(x -> "time5".equals(x.type)).findFirst().orElseThrow();
        ArenaSetup.Scenario sc = league.scenario(b, LeagueService.TACTICAL);
        assertEquals(10, sc.fighters.size());
        assertEquals(0, sc.fighters.get(0).team);
        assertEquals(1, sc.fighters.get(1).team);
        assertEquals(5, sc.fighters.stream().filter(s -> s.team == 0).count());
        for (ArenaSetup.Slot s : sc.fighters) {
            assertTrue(s.team == 0 ? s.x < 5000 : s.x > 5000, "each side on its half");
        }
        Gym.Episode e = league.episode(b, LeagueService.TACTICAL);
        ArenaModel.Result r = league.gym().play(e, null);
        assertEquals(10, r.fighters.size());
        assertEquals(r.winner == 0, LeagueModel.success(r, b), "success = the team wins");
    }

    /** The matrix of a few team bouts is the same with 1 thread and with several. */
    @Test
    void theTeamMatrixIsDeterministicAcrossThreads() {
        List<LeagueModel.Bout> few = new ArrayList<>();
        for (LeagueModel.Bout b : league.teamBank(List.of("Ornn"))) {
            if (b.seed == 0 && few.size() < 8 && (few.size() % 2 == 0 ? "time5" : "time3").equals(b.type)) {
                few.add(b);
            }
        }
        LeagueModel.Matrix one = league.validate(LeagueService.TACTICAL, few, 1, null);
        LeagueModel.Matrix many = league.validate(LeagueService.TACTICAL, few, 4, null);
        assertArrayEquals(one.wins, many.wins);
        assertEquals(one.mean, many.mean, 1e-12);
    }

    /** The team reward: the win, alive, and the part by role (the support's care on allies, the carry alive). */
    @Test
    void theTeamRewardWeighsTheRole() {
        ArenaModel.Result r = new ArenaModel.Result();
        r.duration = 30;
        r.winner = 0;
        r.fighters = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ArenaModel.FighterStats f = new ArenaModel.FighterStats();
            f.team = i < 2 ? 0 : 1;
            f.taken = 100;
            f.dealt = 100;
            r.fighters.add(f);
        }
        r.fighters.get(0).care.shieldGivenAllies = 300;   // the support
        r.fighters.get(1).startStats.put("Attack Damage", 200.0);   // the carry
        Map<String, Double> t = TeamReward.terms(r, 0, 30);
        assertEquals(1.0, t.get("vitoria"));
        assertEquals(1.0, t.get("cuidado"), 1e-9);
        assertEquals(1.0, t.get("carregador_vivo"));
        assertEquals(0.5, t.get("absorvido"), 1e-9);
        r.fighters.get(1).deathTime = 10.0;
        assertEquals(0.0, TeamReward.terms(r, 0, 30).get("carregador_vivo"));
        // the seed's weights by role, and a role for every class
        LeagueTrainer.Settings s = trainer.teamSettings();
        assertTrue(s.teamRewards.keySet().containsAll(List.of("linha_de_frente", "dano", "suporte")));
        assertEquals("suporte", s.roleOfClass.get("Controlador"));
        assertEquals(Map.of("time5", 0.5, "time3", 0.5), s.typesStart);
    }
}
