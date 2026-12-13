package com.ornnplanner.engine;

import com.ornnplanner.arena.AutoBrain;
import com.ornnplanner.arena.ai.Network;
import com.ornnplanner.arena.ai.NeuralPolicy;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The league training's recipe, compared in short runs (12/12/2026, report style, opt-in), on a <b>copy</b>: each variant
 * trains a class AI from zero weights (the tactical rules) without saving, and its weights are measured on the whole
 * validation bank every few generations (a diagnostic only: the training never reads it), then the chosen ones.
 *
 * <p>A variant is {@code name:key=value,...}; variants are separated by {@code ;}. Keys: g (generations), p (population),
 * e (fights per generation), sigma, lr, rank (1 = rank in each fight), sel (pool | banco), sels (selection seeds of
 * the banco shape), self (selection fights of the pool shape), every (selection every n generations), marg (margin in
 * standard errors), pac (patience in checks), seed.
 *
 * <pre>./mvnw test -Dtest=LeagueTuneReportTest -Dtune.report=data/ornn-planner.db -Dtune.classes=Lutador
 *   "-Dtune.variants=atual:g=20,p=32,e=12;novo:g=20,p=16,e=48,rank=1,lr=0.03,sel=banco,marg=1,pac=4"
 *   [-Dtune.bankEvery=4 -Dtune.out=target/tune/relatorio.md]</pre>
 */
@SpringBootTest(properties = {"server.port=0"})
@EnabledIfSystemProperty(named = "tune.report", matches = ".+")
class LeagueTuneReportTest {

    static final Path COPY = Paths.get("target/tune/copy.db");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        Files.createDirectories(COPY.getParent());
        Files.copy(Paths.get(System.getProperty("tune.report")), COPY, StandardCopyOption.REPLACE_EXISTING);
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
            Path p = Paths.get(System.getProperty("tune.out", "target/tune/relatorio.md"));
            Files.createDirectories(p.toAbsolutePath().getParent());
            Files.write(p, out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The bank measured both ways: with the chaser's style fixed (the whole bank) and as before (the chases asked "fugir"). */
    static final class BankRead {
        LeagueModel.Matrix fixed;
        double before;
        double tactical;
        double chaseFixed;
        double chaseBefore;
        double seconds;
    }

    private List<LeagueModel.Bout> bankFixed;
    private List<LeagueModel.Bout> chasesBefore;
    private List<LeagueModel.Bout> chasesFixed;

    private BankRead read(Network net, int threads) {
        long t0 = System.nanoTime();
        Function<com.ornnplanner.arena.Arena.Input, com.ornnplanner.arena.Arena.Input> brain =
                in -> playingNet(in, net);
        LeagueModel.Matrix m = league.validateMany(List.of(brain), bankFixed, threads, null).get(0);
        LeagueModel.Matrix old = league.validateMany(List.of(brain), chasesBefore, threads, null).get(0);
        LeagueModel.Matrix fixedChase = league.validateMany(List.of(brain), chasesFixed, threads, null).get(0);
        BankRead r = new BankRead();
        r.fixed = m;
        r.tactical = m.tacticalMean;
        r.chaseFixed = fixedChase.mean;
        r.chaseBefore = old.mean;
        int n = bankFixed.size();
        int k = chasesFixed.size();
        r.before = m.mean + (old.mean - fixedChase.mean) * k / n;
        r.seconds = (System.nanoTime() - t0) / 1e9;
        return r;
    }

    private static com.ornnplanner.arena.Arena.Input playingNet(com.ornnplanner.arena.Arena.Input in, Network net) {
        com.ornnplanner.arena.Arena.Input c = in.copy();
        c.policy = NeuralPolicy.everyStep(net, in.priority);
        c.combos = List.of();
        return c;
    }

    private static String byType(LeagueModel.Matrix m) {
        StringBuilder b = new StringBuilder();
        m.byType.forEach((t, v) -> b.append(b.length() == 0 ? "" : ", ").append(String.format(Locale.ROOT, "%s %+.0f", t, v[0] - v[1])));
        return b.toString();
    }

    private static double worst(LeagueModel.Matrix m, String[] key) {
        double w = Double.POSITIVE_INFINITY;
        for (LeagueModel.Cell c : m.cells) {
            if (c.success - c.tactical < w) {
                w = c.success - c.tactical;
                key[0] = c.opponentClass + " · " + c.type;
            }
        }
        return w;
    }

    @Test
    void recipes() {
        int threads = Integer.getInteger("tune.threads", Runtime.getRuntime().availableProcessors());
        int bankEvery = Integer.getInteger("tune.bankEvery", 4);
        String[] classes = System.getProperty("tune.classes", "Lutador").split(",");
        String[] variants = System.getProperty("tune.variants", "atual:g=10,p=32,e=12").split(";");
        line("# Receitas do treino em liga, comparadas em execuções curtas (%d threads)", threads);
        line("");
        line("Cada variante treina a IA da classe a partir da rede zerada (o Tático), sem salvar. O banco inteiro (504 lutas) "
                + "mede os pesos a cada %d gerações só como diagnóstico. \"banco\" = com o estilo da perseguição corrigido; "
                + "\"antes\" = como o banco media (a perseguição pedindo \"fugir\").", bankEvery);
        line("");
        List<String[]> summary = new ArrayList<>();
        for (String cls : classes) {
            String owner = AutoBrain.CLASS_PREFIX + cls.trim();
            List<String> vPlayers = league.players(owner);
            String keep = league.bankSettings().chaserStyle;
            league.bankSettings().chaserStyle = "padrao";
            bankFixed = league.bank(vPlayers);
            league.bankSettings().chaserStyle = null;
            List<LeagueModel.Bout> before = league.bank(vPlayers);
            league.bankSettings().chaserStyle = keep;
            chasesBefore = new ArrayList<>();
            chasesFixed = new ArrayList<>();
            for (int i = 0; i < before.size(); i++) {
                LeagueModel.Bout b = before.get(i);
                if ("fuga".equals(b.type) && !b.playerFlees) {
                    chasesBefore.add(b);
                    chasesFixed.add(bankFixed.get(i));
                }
            }
            for (String v : variants) {
                String name = v.contains(":") ? v.substring(0, v.indexOf(':')) : v;
                LeagueTrainer.Settings s = trainer.copySettings();
                LeagueTrainer.Budget budget = new LeagueTrainer.Budget(20, 16, 12);
                long seed = 1;
                if (v.contains(":")) {
                    for (String kv : v.substring(v.indexOf(':') + 1).split(",")) {
                        String[] p = kv.split("=");
                        String k = p[0].trim();
                        String x = p[1].trim();
                        switch (k) {
                            case "g": budget.generations = Integer.parseInt(x); break;
                            case "p": budget.population = Integer.parseInt(x); break;
                            case "e": budget.episodes = Integer.parseInt(x); break;
                            case "sigma": s.sigma = Double.parseDouble(x); break;
                            case "lr": s.learningRate = Double.parseDouble(x); break;
                            case "rank": s.perEpisodeRanks = "1".equals(x); break;
                            case "sel": s.selectionShape = x; break;
                            case "sels": s.selectionSeeds = Integer.parseInt(x); break;
                            case "self": s.selectionFights = Integer.parseInt(x); break;
                            case "every": s.selectionEvery = Integer.parseInt(x); break;
                            case "marg": s.selectionMargin = Double.parseDouble(x); break;
                            case "pac": s.patience = Integer.parseInt(x); break;
                            case "volta": s.rewindAfter = Integer.parseInt(x); break;
                            case "voltas": s.rewinds = Integer.parseInt(x); break;
                            case "vpasso": s.rewindStep = Double.parseDouble(x); break;
                            case "seed": seed = Long.parseLong(x); break;
                            case "fit": s.fitness = x; break;
                            case "w": s.weightsTrained = x; break;
                            case "feat": s.features = Double.parseDouble(x); break;
                            case "opp":   // tatico = only the tactical rules as opponents (as the bank)
                                s.opponents = new java.util.LinkedHashMap<>(java.util.Map.of("tatico", 1.0));
                                break;
                            case "cur":   // plano = the bank's mix from the start, every minute from the start
                                s.typesStart = new java.util.LinkedHashMap<>(s.typesEnd);
                                s.earlyMinutes = s.maxMinute;
                                break;
                            default: throw new IllegalArgumentException("chave desconhecida: " + k);
                        }
                    }
                }
                LeagueTrainer.Request q = new LeagueTrainer.Request();
                q.owner = owner;
                q.players = league.ofClass(cls.trim());
                q.validationPlayers = vPlayers;
                q.validation = bankFixed;
                q.budget = budget;
                q.seed = seed;
                q.threads = threads;
                q.settings = s;
                q.save = false;
                q.start = Network.league();
                List<String[]> curve = new ArrayList<>();
                double[] diag = {0};
                int[] lastBank = {-1};
                LeagueTrainer.Result[] holder = new LeagueTrainer.Result[1];
                java.util.Map<Integer, Integer> selAt = new java.util.HashMap<>();
                long t0 = System.nanoTime();
                LeagueTrainer.Result r = trainer.train(q, new LeagueTrainer.Listener() {
                    @Override
                    public void message(String text) {
                        System.out.println("... " + name + " " + cls + ": " + text);
                    }

                    @Override
                    public void point(LeagueTrainer.Point p) {
                        if (p.selectionSuccess != null) {
                            selAt.put(p.generation, p.selectionSuccess);
                        }
                    }

                    @Override
                    public void checkpoint(int generation, Network center) {
                        if (generation == 0 || generation - lastBank[0] >= bankEvery) {
                            lastBank[0] = generation;
                            BankRead b = read(center, threads);
                            diag[0] += b.seconds;
                            Integer sel = selAt.get(generation);
                            curve.add(new String[] {String.valueOf(generation), sel == null ? "-" : String.valueOf(sel),
                                    String.format(Locale.ROOT, "%.1f", b.fixed.mean), String.format(Locale.ROOT, "%.1f", b.before),
                                    String.format(Locale.ROOT, "%.1f", b.tactical),
                                    String.format(Locale.ROOT, "%.0f / %.0f", b.chaseFixed, b.chaseBefore), byType(b.fixed)});
                            System.out.printf(Locale.ROOT, "... %s %s g%d: seleção %s, banco %.1f (antes %.1f), Tático %.1f%n", name, cls,
                                    generation, sel, b.fixed.mean, b.before, b.tactical);
                        }
                    }
                });
                double total = (System.nanoTime() - t0) / 1e9;
                double train = r.trainSeconds - diag[0];
                BankRead chosen = read(r.network, threads);
                if (r.matrix == null) {
                    r.matrix = chosen.fixed;   // sem melhora: the start (zero weights, the tactical rules) on the bank
                }
                String[] wk = {""};
                double w = worst(r.matrix, wk);
                StringBuilder selCurve = new StringBuilder();
                for (LeagueTrainer.Point p : r.curve) {
                    if (p.selectionSuccess != null) {
                        selCurve.append(selCurve.length() == 0 ? "" : " ").append("g").append(p.generation).append(":").append(p.selectionSuccess);
                        if (p.rewoundTo != null) {
                            selCurve.append(" **↩").append(p.rewoundTo).append("**");
                        }
                    }
                }
                line("## %s · %s", cls, name);
                line("");
                line("`%s` — %d gerações feitas%s%s, escolhida a %d; seleção: %d lutas, êxitos início %d → escolhida %d. "
                                + "Treino %.0f s (sem o diagnóstico), validação %.0f s.", v, r.generations, r.stoppedEarly ? " (parou cedo)" : "",
                        r.rewoundAt.isEmpty() ? "" : ", voltou à escolhida nas gerações " + r.rewoundAt,
                        r.bestGeneration, r.selectionFights, r.startSelectionSuccess, r.bestSelectionSuccess, train, r.validationSeconds);
                line("");
                line("Seleção por geração: %s%s", selCurve, r.noGain ? " — **sem melhora**: " + r.acceptance.reason : "");
                line("");
                line("Escolhida no banco: **%.1f%%** (antes da correção %.1f%%), Tático %.1f%% → **%+.1f** (antes %+.1f); pior célula %+.0f (%s); "
                                + "perseguições %.0f%% (antes %.0f%%).", r.matrix.mean, chosen.before, r.matrix.tacticalMean,
                        r.matrix.mean - r.matrix.tacticalMean, chosen.before - r.matrix.tacticalMean, w, wk[0], chosen.chaseFixed, chosen.chaseBefore);
                line("");
                line("| geração | êxitos na seleção | banco | banco antes | Tático | perseguições (corrigido / antes) | por tipo: IA − Tático |");
                line("|---|---|---|---|---|---|---|");
                for (String[] c : curve) {
                    line("| %s | %s | %s | %s | %s | %s | %s |", (Object[]) c);
                }
                line("");
                summary.add(new String[] {cls, name, String.format(Locale.ROOT, "%.1f", r.matrix.mean),
                        String.format(Locale.ROOT, "%.1f", r.matrix.tacticalMean), String.format(Locale.ROOT, "%+.1f", r.matrix.mean - r.matrix.tacticalMean),
                        String.format(Locale.ROOT, "%+.1f", chosen.before - r.matrix.tacticalMean),
                        r.acceptance == null || r.acceptance.meanZ == null ? "-"
                                : String.format(Locale.ROOT, "%+d / %d = %.1f", r.acceptance.pairedGain, r.acceptance.discordant, r.acceptance.meanZ),
                        r.noGain ? "sem melhora" : r.acceptance != null && r.acceptance.accepted ? "aceita" : "recusada",
                        String.format(Locale.ROOT, "%d/%d", r.bestGeneration, r.generations), String.format(Locale.ROOT, "%.0f", train),
                        String.format(Locale.ROOT, "%.0f", total)});
            }
        }
        line("## Resumo");
        line("");
        line("| classe | variante | banco | Tático | diferença | diferença no banco antes | lutas ganhas − perdidas / diferentes = erros-padrão | aceite | escolhida / feitas | treino s | total s (com diagnóstico) |");
        line("|---|---|---|---|---|---|---|---|---|---|---|");
        for (String[] s : summary) {
            line("| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s |", (Object[]) s);
        }
    }
}
