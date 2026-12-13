package com.ornnplanner.engine;

import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueModel.Bout;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rodada 21: the validation bank, the matrix and the acceptance rule (pure, no fights). */
class LeagueModelTest {

    static LeagueModel.BankSettings settings() {
        LeagueModel.BankSettings s = new LeagueModel.BankSettings();
        s.classes = List.of("Tanque", "Lutador", "Assassino", "Mago", "Atirador", "Controlador", "Especialista");
        s.minutes = List.of(6.0, 12.0, 20.0);
        s.seeds = 3;
        s.style.put("fuga", "fugir");
        return s;
    }

    static Map<String, List<String>> adversaries() {
        Map<String, List<String>> m = new LinkedHashMap<>();
        for (String c : settings().classes) {
            m.put(c, List.of(c + "A", c + "B"));
        }
        return m;
    }

    @Test
    void bankHas504FightsOf18PerCell() {
        List<Bout> bank = LeagueModel.bank(settings(), adversaries(), List.of("Eu1", "Eu2"));
        assertEquals(7 * 2 * 3 * 4 * 3, bank.size());
        Map<String, Integer> cells = new LinkedHashMap<>();
        for (Bout b : bank) {
            cells.merge(b.opponentClass + "|" + b.type, 1, Integer::sum);
            assertEquals("fuga".equals(b.type) ? "fugir" : "padrao", b.style);
            if ("dupla".equals(b.type)) {
                assertNotNull(b.myAlly);
                assertNotNull(b.theirAlly);
                assertNotEquals(b.opponent, b.myAlly);
            }
        }
        assertEquals(28, cells.size());
        cells.values().forEach(n -> assertEquals(18, n));
        // the class AI's players take turns
        assertTrue(bank.stream().anyMatch(b -> b.player.equals("Eu1")));
        assertTrue(bank.stream().anyMatch(b -> b.player.equals("Eu2")));
    }

    @Test
    void theChaserIsAskedItsOwnStyle() {
        LeagueModel.BankSettings s = settings();
        s.chaserStyle = "padrao";
        List<Bout> bank = LeagueModel.bank(s, adversaries(), List.of("Eu"));
        List<Bout> before = LeagueModel.bank(settings(), adversaries(), List.of("Eu"));
        int chases = 0;
        for (int i = 0; i < bank.size(); i++) {
            Bout b = bank.get(i);
            boolean chase = "fuga".equals(b.type) && !b.playerFlees;
            chases += chase ? 1 : 0;
            assertEquals(chase ? "padrao" : before.get(i).style, b.style);
            // only the style changes: the same fight otherwise
            assertEquals(before.get(i).sample, b.sample);
            assertEquals(before.get(i).playerFlees, b.playerFlees);
        }
        assertEquals(7 * 2 * 3 * 1, chases);   // the odd seed of three in every fuga
    }

    @Test
    void aGenerationIsChosenOnlyByAMarginOverTheStart() {
        boolean[] start = new boolean[100];
        boolean[] gen = new boolean[100];
        // 6 fights more and 2 fewer: +4 over 8 discordant ones, sqrt(8) = 2.83
        for (int i = 0; i < 6; i++) {
            gen[i] = true;
        }
        start[50] = true;
        start[51] = true;
        assertTrue(com.ornnplanner.arena.league.LeagueTrainer.eligible(gen, start, 0));
        assertTrue(com.ornnplanner.arena.league.LeagueTrainer.eligible(gen, start, 1.0));
        assertFalse(com.ornnplanner.arena.league.LeagueTrainer.eligible(gen, start, 1.5));
        assertFalse(com.ornnplanner.arena.league.LeagueTrainer.eligible(start, start, 0.5));
    }

    @Test
    void aCellRefusesOnlyBeyondItsNoise() {
        LeagueModel.BankSettings s = settings();
        List<Bout> bank = LeagueModel.bank(s, adversaries(), List.of("Eu"));
        boolean[] tactical = new boolean[bank.size()];
        boolean[] noisy = new boolean[bank.size()];
        boolean[] broken = new boolean[bank.size()];
        String cell = null;
        int seen = 0;
        for (int i = 0; i < bank.size(); i++) {
            Bout b = bank.get(i);
            tactical[i] = i % 2 == 0;
            noisy[i] = tactical[i];
            broken[i] = tactical[i];
            if (cell == null) {
                cell = b.opponentClass + "|" + b.type;
            }
            if (cell.equals(b.opponentClass + "|" + b.type)) {
                // one cell: 3 fights lost and 0 won by noise (-16.7 points); 10 lost and none won when broken (-55.6)
                if (tactical[i] && seen < 10) {
                    broken[i] = false;
                    noisy[i] = seen >= 3;
                    seen++;
                }
            }
        }
        LeagueModel.Matrix n = LeagueModel.matrix(bank, noisy, tactical);
        LeagueModel.Matrix k = LeagueModel.matrix(bank, broken, tactical);
        // the limit alone refuses both
        assertFalse(LeagueModel.accept(n, null, -5, 15).accepted);
        assertFalse(LeagueModel.accept(k, null, -5, 15).accepted);
        // with the paired test, -3 of 3 discordant fights is within 3 standard errors (sqrt 3 x 3 = 5.2): accepted
        assertTrue(LeagueModel.accept(n, null, -5, 15, 3).accepted);
        // -10 of 10 is beyond them (10 > 3 x sqrt 10 = 9.5)
        LeagueModel.Acceptance a = LeagueModel.accept(k, null, -5, 15, 3);
        assertFalse(a.accepted);
        assertTrue(a.reason.contains("erros-padrão"), a.reason);
    }

    @Test
    void aMeanWithinItsNoiseIsRefused() {
        LeagueModel.BankSettings s = settings();
        List<Bout> bank = LeagueModel.bank(s, adversaries(), List.of("Eu"));
        boolean[] tactical = new boolean[bank.size()];
        for (int i = 0; i < tactical.length; i++) {
            tactical[i] = i % 2 == 0;
        }
        // +6 won and -4 lost, spread over the bank: +2 of 10 discordant fights, 0.6 standard errors
        boolean[] luck = flip(tactical, 6, 4);
        // +12 won and -2 lost: +10 of 14, 2.7 standard errors
        boolean[] real = flip(tactical, 12, 2);
        LeagueModel.Matrix l = LeagueModel.matrix(bank, luck, tactical);
        LeagueModel.Matrix r = LeagueModel.matrix(bank, real, tactical);
        assertTrue(LeagueModel.accept(l, null, 0, 15, 3).accepted);   // any gain, as before
        LeagueModel.Acceptance a = LeagueModel.accept(l, null, 0, 15, 3, 1);
        assertFalse(a.accepted);
        assertEquals(2, a.pairedGain);
        assertEquals(10, a.discordant);
        assertTrue(a.reason.contains("erros-padrão"), a.reason);
        LeagueModel.Acceptance b = LeagueModel.accept(r, null, 0, 15, 3, 1);
        assertTrue(b.accepted, b.reason);
        assertEquals(10.0 / Math.sqrt(14), b.meanZ, 1e-9);
    }

    /** The tactical rules' wins with {@code won} lost fights won and {@code lost} won fights lost, far apart. */
    private static boolean[] flip(boolean[] tactical, int won, int lost) {
        boolean[] out = tactical.clone();
        int step = tactical.length / (won + lost + 1);
        for (int k = 0, i = 0; k < won + lost; k++, i += step) {
            int j = i + (k < won ? (tactical[i] ? 1 : 0) : (tactical[i] ? 0 : 1));
            out[j] = !tactical[j];
        }
        return out;
    }

    @Test
    void ranksInEachFightWeighEveryFightTheSame() {
        // candidate 0 wins the big fight by a lot, 1 and 2 win the two small ones: the mean picks 0, the ranks pick 1/2
        double[][] f = {{1000, 0, 0}, {0, 10, 10}, {0, 9, 9}};
        double[] r = com.ornnplanner.arena.ai.Trainer.meanEpisodeRanks(f);
        assertTrue(r[1] > r[0] && r[1] > r[2]);
        assertTrue(r[2] > r[0]);
        double[] ties = com.ornnplanner.arena.ai.Trainer.meanEpisodeRanks(new double[][] {{5, 5}, {5, 5}});
        assertEquals(0.0, ties[0], 1e-12);
        assertEquals(0.0, ties[1], 1e-12);
    }

    @Test
    void bankIsDeterministic() {
        List<Bout> a = LeagueModel.bank(settings(), adversaries(), List.of("Eu"));
        List<Bout> b = LeagueModel.bank(settings(), adversaries(), List.of("Eu"));
        for (int i = 0; i < a.size(); i++) {
            assertEquals(a.get(i).key(), b.get(i).key());
        }
        assertNotEquals(a.get(0).sample, a.get(1).sample);
    }

    static LeagueModel.Matrix matrix(double[] mine, double[] tactical) {
        List<Bout> bouts = new ArrayList<>();
        List<Boolean> m = new ArrayList<>();
        List<Boolean> t = new ArrayList<>();
        String[] types = {"rota", "aberto"};
        for (int c = 0; c < mine.length; c++) {
            for (int i = 0; i < 10; i++) {
                Bout b = new Bout();
                b.opponentClass = "C" + c;
                b.type = types[c % 2];
                bouts.add(b);
                m.add(i < mine[c] * 10);
                t.add(i < tactical[c] * 10);
            }
        }
        boolean[] mm = new boolean[m.size()];
        boolean[] tt = new boolean[t.size()];
        for (int i = 0; i < mm.length; i++) {
            mm[i] = m.get(i);
            tt[i] = t.get(i);
        }
        return LeagueModel.matrix(bouts, mm, tt);
    }

    @Test
    void matrixCellsAndMeans() {
        LeagueModel.Matrix m = matrix(new double[] {0.5, 1.0}, new double[] {0.3, 0.6});
        assertEquals(2, m.cells.size());
        assertEquals(50, m.cell("C0", "rota").success, 1e-9);
        assertEquals(30, m.cell("C0", "rota").tactical, 1e-9);
        assertEquals(75, m.mean, 1e-9);
        assertEquals(45, m.tacticalMean, 1e-9);
        assertEquals(30, m.gap(), 1e-9);
    }

    @Test
    void acceptanceNeedsTheMeanAndEveryCell() {
        LeagueModel.Matrix old = matrix(new double[] {0.5, 0.5}, new double[] {0.3, 0.3});
        // better on average, but one cell 20 points worse: refused with a limit of 15
        LeagueModel.Matrix worse = matrix(new double[] {0.3, 1.0}, new double[] {0.3, 0.3});
        LeagueModel.Acceptance a = LeagueModel.accept(worse, old, 0, 15);
        assertFalse(a.accepted, a.reason);
        assertEquals(-20, a.worstCell, 1e-9);
        // with a looser limit it passes
        assertTrue(LeagueModel.accept(worse, old, 0, 25).accepted);
        // the same mean is not above
        assertFalse(LeagueModel.accept(old, old, 0, 15).accepted);
        // with no version in use, against the tactical numbers of its own fights
        LeagueModel.Acceptance first = LeagueModel.accept(old, null, 0, 15);
        assertTrue(first.accepted, first.reason);
        assertEquals("tatico", first.against);
    }
}
