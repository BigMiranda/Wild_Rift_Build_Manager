package com.ornnplanner.engine;

import com.ornnplanner.arena.AutoBrain;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.arena.league.LeagueTrainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Rodada 30, part 3 (report style, opt-in): the proof before any campaign of team-fight AIs (liga_time). On a <b>copy</b>,
 * each owner trains from zero weights (the tactical rules) with the team league's recipe and is measured on the team bank
 * against the tactical rules in the same fights, with the acceptance rule of the lane league. Nothing is saved.
 *
 * <pre>./mvnw test -Dtest=TeamProofReportTest -Dteam.report=data/ornn-planner.db
 *   [-Dteam.owners=class:Tanque,class:Controlador,Ornn,Lulu -Dteam.budget=rapido -Dteam.seeds=1 -Dteam.out=target/team/prova.md]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "team.report", matches = ".+")
class TeamProofReportTest {

    static final Path COPY = Paths.get("target/team/copy.db");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.copy(Paths.get(System.getProperty("team.report")), COPY, StandardCopyOption.REPLACE_EXISTING);
        r.add("planner.db-path", COPY::toString);
    }

    @Autowired
    LeagueService league;
    @Autowired
    LeagueTrainer trainer;

    private final StringBuilder out = new StringBuilder();

    private void line(String f, Object... a) {
        String s = a.length == 0 ? f : String.format(Locale.ROOT, f, a);
        out.append(s).append('\n');
        System.out.println(s);
        try {
            Path p = Paths.get(System.getProperty("team.out", "target/team/prova.md"));
            Files.createDirectories(p.toAbsolutePath().getParent());
            Files.write(p, out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String byType(LeagueModel.Matrix m) {
        StringBuilder b = new StringBuilder();
        m.byType.forEach((t, v) -> b.append(b.length() == 0 ? "" : ", ")
                .append(String.format(Locale.ROOT, "%s %.1f%% x %.1f%%", t, v[0], v[1])));
        return b.toString();
    }

    @Test
    void proof() {
        int threads = Integer.getInteger("team.threads", Runtime.getRuntime().availableProcessors());
        String budgetName = System.getProperty("team.budget", "rapido");
        int seeds = Integer.getInteger("team.seeds", 1);
        String[] owners = System.getProperty("team.owners", "class:Tanque,class:Controlador,Ornn,Lulu").split(",");
        line("# Prova das IAs de luta em equipe (liga_time), orçamento %s, %d semente(s), %d threads", budgetName, seeds, threads);
        line("");
        line("| dono | semente | gerações | seleção (partida → escolhida) | banco: IA x Tático | por tipo | z da média | aceita? | treino | validação |");
        line("|---|---:|---:|---|---|---|---:|---|---:|---:|");
        for (String raw : owners) {
            String owner = raw.trim();
            boolean ofClass = owner.startsWith(AutoBrain.CLASS_PREFIX);
            LeagueTrainer.Settings s = trainer.copyTeamSettings();
            Map<String, LeagueTrainer.Budget> byKind = s.budgets.get(budgetName);
            LeagueTrainer.Budget budget = byKind == null ? new LeagueTrainer.Budget(8, 12, 12)
                    : byKind.getOrDefault(ofClass ? "classe" : "campeao", new LeagueTrainer.Budget(8, 12, 12));
            List<String> vPlayers = league.players(owner);
            List<LeagueModel.Bout> bank = league.teamBank(vPlayers);
            for (int seed = 1; seed <= seeds; seed++) {
                LeagueTrainer.Request q = new LeagueTrainer.Request();
                q.owner = owner;
                q.objective = AutoBrain.TEAM_OBJECTIVE;
                q.players = ofClass ? league.ofClass(owner.substring(AutoBrain.CLASS_PREFIX.length())) : List.of(owner);
                q.validationPlayers = vPlayers;
                q.validation = bank;
                q.settings = s;
                q.budget = budget;
                q.seed = seed;
                q.threads = threads;
                q.save = false;
                LeagueTrainer.Result r = trainer.train(q, new LeagueTrainer.Listener() {
                    @Override
                    public void message(String text) {
                        System.out.println("  [" + owner + "] " + text);
                    }
                });
                String sel = String.format(Locale.ROOT, "%d → %d de %d (geração %d)", r.startSelectionSuccess, r.bestSelectionSuccess,
                        r.selectionFights, r.bestGeneration);
                if (r.noGain || r.matrix == null) {
                    line("| %s | %d | %d | %s | — (sem melhora: nada validado) | — | — | não | %.0f s | — |", owner, seed, r.generations, sel,
                            r.trainSeconds);
                    continue;
                }
                LeagueModel.Acceptance a = r.acceptance;
                line("| %s | %d | %d | %s | %.1f%% x %.1f%% (%d lutas) | %s | %s | %s | %.0f s | %.0f s |", owner, seed, r.generations, sel,
                        r.matrix.mean, r.matrix.tacticalMean, r.matrix.fights, byType(r.matrix),
                        a.meanZ == null ? "—" : String.format(Locale.ROOT, "%.2f", a.meanZ), a.accepted ? "**sim**" : "não: " + a.reason,
                        r.trainSeconds, r.validationSeconds);
            }
        }
        line("");
        line("Banco: %s. Os outros 9 campeões jogam com o Tático (cerebro_outros). Êxito: o time do jogador vence.",
                league.teamBankKey(List.of("*")));
    }
}
