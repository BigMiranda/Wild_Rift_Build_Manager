package com.ornnplanner.arena.league;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaTraining;
import com.ornnplanner.arena.AutoBrain;
import com.ornnplanner.arena.Gym;
import com.ornnplanner.arena.ai.ActionSpace;
import com.ornnplanner.arena.ai.Network;
import com.ornnplanner.arena.ai.NeuralPolicy;
import com.ornnplanner.arena.ai.Observation;
import com.ornnplanner.arena.ai.Policy;
import com.ornnplanner.arena.ai.PolicyRepository;
import com.ornnplanner.arena.ai.Trainer;
import com.ornnplanner.arena.league.LeagueModel.Bout;
import com.ornnplanner.arena.league.LeagueModel.Matrix;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Rodada 21, part 2: training in a league. The {@link Trainer} (evolution strategy) is the same; the episodes are not
 * one scenario's any more but a pool drawn anew each generation ({@code treino_liga_<patch>.yml}): opponents of every
 * class (the validation bank's left out), minutes 3 to 25 by a curriculum (early lane duels first, then 2 x 2 and
 * chases), builds by the natural progression (some pulled to another archetype), varied spells and keystones, and a
 * requested style whose reward ({@link StyleReward}) is the fitness. Opponents play with the tactical rules, the
 * accepted AIs of their champion or class, or the hall: the last versions of the AI being trained and its own weights of
 * a few generations before.
 *
 * <p>A new version replaces the one in use only if it is better on the whole validation matrix ({@link LeagueModel#accept}).
 * Deterministic: the same request (seed, budget, saved AIs) gives the same weights whatever the threads.
 */
@Service
public class LeagueTrainer {

    /** The seed's settings. */
    public static class Settings {
        public long baseSeed = 7301;
        public int poolEpisodes = 12;
        public double minMinute = 3;
        public double maxMinute = 25;
        public double earlyMinutes = 10;
        public boolean excludeBank = true;
        public double wrongBuild = 0.2;
        public double variedLoadout = 0.3;
        /** The health the one who flees starts with in a training chase: drawn in this range. */
        public double fleeHealthMin = 0.3;
        public double fleeHealthMax = 1.0;
        public String minQuality = "C";
        public Map<String, Double> typesStart = new LinkedHashMap<>();
        public Map<String, Double> typesEnd = new LinkedHashMap<>();
        public Map<String, Double> opponents = new LinkedHashMap<>();
        public int hallVersions = 4;
        public int selfPlayEvery = 5;
        public String allies = "tactical";
        public Map<String, Map<String, Double>> stylesByType = new LinkedHashMap<>();
        public Map<String, Map<String, Double>> rewards = new LinkedHashMap<>();
        public double acceptMeanAbove = 0;
        public double acceptWorstCell = 15;
        /** A cell refuses only past this many standard errors of the paired difference too (0 = the limit alone). */
        public double acceptCellZ = 0;
        /** The mean must beat the reference by this many standard errors of the paired difference too (0 = any gain). */
        public double acceptMeanZ = 0;
        public Map<String, Map<String, Budget>> budgets = new LinkedHashMap<>();
        public int selectionFights = 24;
        /** exito (the bank's success first, the reward breaks ties) | recompensa (the style reward alone). */
        public String selectionMetric = "exito";
        public int selectionEvery = 2;
        public List<String> archetypes = new ArrayList<>();
        /** melhor | atual | zero: where a class AI starts. */
        public String classStart = "melhor";
        /** Share of the cores the mass campaign uses alone, and with the builds campaign running. */
        public double workersAlone = 1.0;
        public double workersShared = 0.5;
        /** How many trained owners of each kind the estimate is measured on. */
        public int estimateSample = 3;
        /** The evolution strategy's noise and Adam step (12/12/2026: they were fixed at 0.1 and 0.1). */
        public double sigma = 0.1;
        public double learningRate = 0.1;
        /** Rank the candidates in each fight, then average (every fight weighs the same); false = rank the mean reward. */
        public boolean perEpisodeRanks = false;
        /**
         * Where the selection fights come from: pool (the pool's draw at the curriculum's end) | banco (the bank's own
         * layout, 7 classes x 2 x 3 minutes x 4 types x {@link #selectionSeeds}, with the pool's champions, never the
         * bank's, and other seeds).
         */
        public String selectionShape = "pool";
        public int selectionSeeds = 1;
        /**
         * A generation is chosen only if its successes on the selection fights beat the start's by more than this many
         * standard errors of the paired difference (sqrt of the fights where the two differ): against the winner's curse
         * of taking the maximum of many noisy measures. 0 = any gain, as before.
         */
        public double selectionMargin = 0;
        /**
         * Stop after this many selection checks in a row without more successes than any check before (0 = never). The
         * style reward's tie-break does not count: it moves at every generation.
         */
        public int patience = 0;
        /**
         * Going back (13/12/2026; 200 generations showed the runs drifting below their best and the selection then
         * picking a late lucky check): once a generation was chosen, after {@link #rewindAfter} checks without a better
         * one, with the current one below it, the run goes back to the chosen weights with the step times {@link #rewindStep}; after
         * {@link #rewinds} times it stops instead. 0 = never.
         */
        public int rewindAfter = 0;
        public int rewinds = 0;
        public double rewindStep = 0.5;
        /**
         * What a training fight is worth: recompensa (the style's reward, as before) | exito (the bank's success first,
         * the reward only breaks ties: what the selection and the acceptance measure).
         */
        public String fitness = "recompensa";
        /**
         * Which weights train: todos | saida (the output layer and the style's direct links; the hidden layer stays as
         * the start has it, or, from zero weights, fixed random features of scale {@link #features}) | estilo (only the
         * style's direct links and the output biases). Zero output weights are the tactical rules whatever the hidden
         * layer, so every start still plays exactly like them.
         */
        public String weightsTrained = "todos";
        public double features = 0.3;
        /** Rodada 30, team fights: the reward weights by role, and the role of each main class. */
        public Map<String, Map<String, Double>> teamRewards = new LinkedHashMap<>();
        public Map<String, String> roleOfClass = new LinkedHashMap<>();
    }

    /** A training budget. */
    public static class Budget {
        public int generations = 20;
        public int population = 16;
        public int episodes = 8;

        public Budget() {
        }

        public Budget(int generations, int population, int episodes) {
            this.generations = generations;
            this.population = population;
            this.episodes = episodes;
        }
    }

    /** What to train. */
    public static class Request {
        /** A champion, or class:&lt;Classe&gt;. */
        public String owner;
        /** Rodada 30: liga (the lane fights, as before) or liga_time (the team fights: their seed, bank and hall). */
        public String objective = "liga";
        /** The champions it plays in training (a class AI: its class in turn). */
        public List<String> players = new ArrayList<>();
        /** The champions it plays in validation (null = the bank's for the owner). */
        public List<String> validationPlayers;
        /** Weights it starts from (null = zeros: the tactical rules) and what they are. */
        public Network start;
        public Long parentId;
        public String startLabel;
        /** The AI in use it must beat on the matrix (null = the tactical rules), as the player's input with its brain. */
        public Function<Arena.Input, Arena.Input> incumbent;
        public Long incumbentId;
        public String incumbentLabel;
        public Budget budget = new Budget();
        public long seed = 1;
        public int threads = Runtime.getRuntime().availableProcessors();
        /** Bouts of the validation (null = the whole bank). */
        public List<Bout> validation;
        /** The pool's settings may be narrowed for a test (null = the seed's). */
        public Settings settings;
        /** Save the version (false: a dry run, e.g. a test that only measures). */
        public boolean save = true;
    }

    /** One generation as a job shows it. */
    public static class Point {
        public int generation;
        public double mean;
        public double best;
        /** The weights' mean reward on the selection fights, and the tactical rules' (when measured). */
        public Double selection;
        public Double selectionTactical;
        /** Successes on the selection fights (when measured). */
        public Integer selectionSuccess;
        /** After this generation the run went back to the weights of this one (null = it went on). */
        public Integer rewoundTo;
    }

    public static class Result {
        public PolicyRepository.Record policy;
        public Network network;
        public Matrix matrix;
        public Matrix incumbentMatrix;
        public LeagueModel.Acceptance acceptance;
        public int generations;
        public int bestGeneration;
        public double trainSeconds;
        public double validationSeconds;
        public List<String> opponents = new ArrayList<>();
        public List<Point> curve = new ArrayList<>();
        public boolean cancelled;
        /** Stopped by {@link Settings#patience}, or after the last of {@link Settings#rewinds}. */
        public boolean stoppedEarly;
        /** The generations where the run went back to the chosen weights. */
        public List<Integer> rewoundAt = new ArrayList<>();
        /**
         * No generation beat the start on the selection fights by the margin: the start stays, nothing is validated or
         * saved ({@link #matrix} null, {@link #acceptance} refused with the reason).
         */
        public boolean noGain;
        /** The selection set's size, and the successes of the start and of the chosen weights on it. */
        public int selectionFights;
        public int startSelectionSuccess;
        public int bestSelectionSuccess;
    }

    /** Hears a training. */
    public interface Listener {
        default void message(String text) {
        }

        default void point(Point p) {
        }

        default void validation(int done, int total) {
        }

        default boolean cancelled() {
            return false;
        }

        /** The weights at a selection check (a report may measure them elsewhere; the training never reads back). */
        default void checkpoint(int generation, Network center) {
        }
    }

    private final LeagueService league;
    private final PolicyRepository policies;
    private final Settings settings = new Settings();
    /** A fingerprint of the training seed as read (13/12/2026): a campaign repeats a failed owner only when it changed. */
    private final String recipe;

    @SuppressWarnings("unchecked")
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(LeagueTrainer.class);
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ImprintService imprints;

    public LeagueTrainer(LeagueService league, PolicyRepository policies,
                         @Value("${planner.seed.league:classpath:seed/treino_liga_7_3f.yml}") Resource file) {
        this.league = league;
        this.policies = policies;
        Map<String, Object> root;
        try (InputStream in = file.getInputStream()) {
            root = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        recipe = LeagueService.sha(String.valueOf(root)).substring(0, 16);
        parse(root, settings);
    }

    /** Reads a training seed (the lane league's, or the team league's of Rodada 30) into {@code s}. */
    @SuppressWarnings("unchecked")
    static void parse(Map<String, Object> root, Settings s) {
        s.baseSeed = num(root.get("semente_base"), 7301).longValue();
        Map<String, Object> pool = map(root.get("pool"));
        s.poolEpisodes = num(pool.get("episodios"), 12).intValue();
        List<Object> minutes = (List<Object>) pool.getOrDefault("minutos", List.of(3, 25));
        s.minMinute = ((Number) minutes.get(0)).doubleValue();
        s.maxMinute = ((Number) minutes.get(1)).doubleValue();
        s.excludeBank = !Boolean.FALSE.equals(pool.get("exclui_banco"));
        s.wrongBuild = num(pool.get("build_errada"), 0.2).doubleValue();
        s.variedLoadout = num(pool.get("feiticos_variados"), 0.3).doubleValue();
        s.minQuality = String.valueOf(pool.getOrDefault("qualidade_minima", "C"));
        List<Object> flee = (List<Object>) pool.getOrDefault("vida_na_fuga", List.of(0.3, 1.0));
        s.fleeHealthMin = ((Number) flee.get(0)).doubleValue();
        s.fleeHealthMax = ((Number) flee.get(1)).doubleValue();
        Map<String, Object> cur = map(root.get("curriculo"));
        s.typesStart = doubles(cur.get("inicio"));
        s.typesEnd = doubles(cur.get("fim"));
        s.earlyMinutes = num(cur.get("minutos_cedo"), 10).doubleValue();
        s.opponents = doubles(root.get("adversarios"));
        Map<String, Object> hall = map(root.get("salao"));
        s.hallVersions = num(hall.get("versoes"), 4).intValue();
        s.selfPlayEvery = num(hall.get("self_play_a_cada"), 5).intValue();
        s.allies = String.valueOf(root.getOrDefault("aliados", "tactical"));
        map(root.get("estilos_por_tipo")).forEach((k, v) -> s.stylesByType.put(k, doubles(v)));
        map(root.get("recompensas")).forEach((k, v) -> s.rewards.put(k, doubles(v)));
        Map<String, Object> acc = map(root.get("aceite"));
        s.acceptMeanAbove = num(acc.get("media_acima"), 0).doubleValue();
        s.acceptWorstCell = num(acc.get("pior_celula"), 15).doubleValue();
        s.acceptCellZ = num(acc.get("z_celula"), 0).doubleValue();
        s.acceptMeanZ = num(acc.get("z_media"), 0).doubleValue();
        map(root.get("orcamentos")).forEach((name, v) -> {
            Map<String, Budget> byKind = new LinkedHashMap<>();
            map(v).forEach((kind, b) -> {
                Map<String, Object> m = map(b);
                byKind.put(kind, new Budget(num(m.get("geracoes"), 20).intValue(), num(m.get("populacao"), 16).intValue(),
                        num(m.get("episodios"), 8).intValue()));
            });
            s.budgets.put(name, byKind);
        });
        Map<String, Object> sel = map(root.get("selecao"));
        s.selectionFights = num(sel.get("lutas"), 24).intValue();
        s.selectionEvery = num(sel.get("a_cada"), 2).intValue();
        s.selectionMetric = String.valueOf(sel.getOrDefault("metrica", "exito"));
        ((List<Object>) root.getOrDefault("arquetipos", List.of())).forEach(a -> s.archetypes.add(String.valueOf(a)));
        s.classStart = String.valueOf(root.getOrDefault("inicio_classe", "melhor"));
        Map<String, Object> workers = map(root.get("trabalhadores"));
        s.workersAlone = num(workers.get("sozinha"), 1.0).doubleValue();
        s.workersShared = num(workers.get("com_campanha_de_builds"), 0.5).doubleValue();
        s.estimateSample = num(map(root.get("estimativa")).get("amostra"), 3).intValue();
        Map<String, Object> es = map(root.get("estrategia"));
        s.sigma = num(es.get("ruido"), 0.1).doubleValue();
        s.learningRate = num(es.get("passo"), 0.1).doubleValue();
        s.perEpisodeRanks = "por_luta".equals(String.valueOf(es.getOrDefault("aptidao", "media")));
        s.selectionShape = String.valueOf(sel.getOrDefault("forma", "pool"));
        s.selectionSeeds = num(sel.get("sementes"), 1).intValue();
        s.selectionMargin = num(sel.get("margem"), 0).doubleValue();
        s.patience = num(sel.get("paciencia"), 0).intValue();
        s.rewindAfter = num(sel.get("volta"), 0).intValue();
        s.rewinds = num(sel.get("voltas"), 0).intValue();
        s.rewindStep = num(sel.get("passo_na_volta"), 0.5).doubleValue();
        if ((s.selectionMargin > 0 || s.patience > 0 || s.rewindAfter > 0) && !"exito".equals(s.selectionMetric)) {
            // both count successes: with another metric no generation would ever pass the margin (every run "sem melhora")
            // and the patience would stop every run at its first checks
            throw new IllegalStateException("treino_liga: selecao.margem, selecao.paciencia e selecao.volta contam êxitos e pedem selecao.metrica: exito");
        }
        s.fitness = String.valueOf(es.getOrDefault("objetivo", "recompensa"));
        s.weightsTrained = String.valueOf(es.getOrDefault("pesos", "todos"));
        s.features = num(es.get("atributos"), 0.3).doubleValue();
        for (Map<String, Double> w : s.rewards.values()) {
            w.keySet().forEach(term -> {
                if (!TERMS.contains(term)) {
                    throw new IllegalStateException("treino_liga: termo de recompensa desconhecido: " + term);
                }
            });
        }
        Map<String, Object> team = map(root.get("recompensa_time"));
        map(team.get("papeis")).forEach((k, v) -> s.teamRewards.put(k, doubles(v)));
        map(team.get("por_classe")).forEach((k, v) -> s.roleOfClass.put(k, String.valueOf(v)));
    }

    /** Above any style reward: one success more always wins the selection. */
    static final double SUCCESS_WEIGHT = 1e6;

    static final List<String> TERMS = List.of("vitoria", "limpa", "rapidez", "dano", "vida", "viveu", "tempo_vivo", "chegou",
            "chegou_cedo", "presos", "controle", "ouro", "vantagem");

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private static Map<String, Double> doubles(Object o) {
        Map<String, Double> out = new LinkedHashMap<>();
        map(o).forEach((k, v) -> out.put(k, ((Number) v).doubleValue()));
        return out;
    }

    private static Number num(Object o, Number def) {
        return o instanceof Number ? (Number) o : def;
    }

    /**
     * What decides an owner's training besides the game data its imprint covers: the training seed, the bank it is
     * validated on (its seed and champions) and the network's shape. The same owner, imprint and recipe train to the
     * same result in the same patch (the seed is the owner's and the patch's), and in another patch only to another
     * draw of the same chance: a campaign has nothing to gain from running a failed one again.
     */
    public String recipe(String owner) {
        return LeagueService.sha(recipe + "|" + league.bankKey(league.players(owner)) + "|" + Observation.SCHEMA_VERSION
                + "|" + ActionSpace.SIZE).substring(0, 16);
    }

    public Settings settings() {
        return settings;
    }

    /** Rodada 30: the team league's seed (treino_liga_time_&lt;patch&gt;.yml), read on first use. */
    @Value("${planner.seed.league.team:classpath:seed/treino_liga_time_7_3h.yml}")
    private Resource teamFile;
    private volatile Settings teamSettings;

    /** Rodada 30: the settings of the team-fight training (objective liga_time). */
    public Settings teamSettings() {
        if (teamSettings == null) {
            synchronized (this) {
                if (teamSettings == null) {
                    try (InputStream in = teamFile.getInputStream()) {
                        Settings t = new Settings();
                        parse(new Yaml().load(in), t);
                        teamSettings = t;
                    } catch (IOException e) {
                        throw new IllegalStateException("Cannot read seed file " + teamFile, e);
                    }
                }
            }
        }
        return teamSettings;
    }

    /** A copy of the team settings (a report narrows its own). */
    public Settings copyTeamSettings() {
        return new com.fasterxml.jackson.databind.ObjectMapper().convertValue(teamSettings(), Settings.class);
    }

    /**
     * A fight's reward for the player: the team reward of its role in a team fight (Rodada 30), else the style's.
     */
    double reward(ArenaModel.Result r, Bout b, Settings s) {
        if (LeagueModel.team(b.type) && !s.teamRewards.isEmpty()) {
            String role = s.roleOfClass.getOrDefault(String.valueOf(league.mainClass(b.player)), "dano");
            Map<String, Double> w = s.teamRewards.getOrDefault(role, s.teamRewards.values().iterator().next());
            return TeamReward.score(r, 0, b.duration, w);
        }
        return StyleReward.score(r, 0, 0, b.duration, weights(s, b.style));
    }

    /** A copy of the seed's settings (a test narrows its own). */
    public Settings copySettings() {
        return new com.fasterxml.jackson.databind.ObjectMapper().convertValue(settings, Settings.class);
    }

    public Budget budget(String name, String kind) {
        Map<String, Budget> b = settings.budgets.get(name);
        Budget out = b == null ? null : b.get(kind);
        return out == null ? new Budget() : out;
    }

    /** The reward weights of a style (padrao for an unknown one). */
    public Map<String, Double> weights(Settings s, String style) {
        Map<String, Double> w = s.rewards.get(style);
        return w != null ? w : s.rewards.getOrDefault(LeagueModel.DEFAULT_STYLE, Map.of("vitoria", 1.0));
    }

    // ------------------------------------------------------------------ the pool

    /** The champions the league draws opponents and allies from: with a sheet of the minimum quality, by main class. */
    public Map<String, List<String>> opponentsByClass(Settings s) {
        Set<String> bank = new HashSet<>();
        if (s.excludeBank) {
            league.adversaries().values().forEach(bank::addAll);
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String c : league.withSheet()) {
            String q = league.quality(c);
            String cls = league.mainClass(c);
            if (cls == null || bank.contains(c) || q == null || q.compareTo(s.minQuality) > 0) {
                continue;
            }
            out.computeIfAbsent(cls, k -> new ArrayList<>()).add(c);
        }
        return out;
    }

    /** The curriculum's fight type weights at a share {@code t} of the training (0 = start, 1 = end). */
    static Map<String, Double> typeWeights(Settings s, double t) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String type : LeagueModel.TYPES) {
            double a = s.typesStart.getOrDefault(type, 0.0);
            double b = s.typesEnd.getOrDefault(type, 0.0);
            out.put(type, a + (b - a) * t);
        }
        // Rodada 30: the team types only when the curriculum names them (the lane league's draws stay as they were)
        for (String type : LeagueModel.TEAM_TYPES) {
            if (s.typesStart.containsKey(type) || s.typesEnd.containsKey(type)) {
                double a = s.typesStart.getOrDefault(type, 0.0);
                double b = s.typesEnd.getOrDefault(type, 0.0);
                out.put(type, a + (b - a) * t);
            }
        }
        return out;
    }

    /**
     * The bouts of a generation's pool (or of the selection set): drawn from the generation's number, so a training is
     * the same whatever the threads. {@code t} is how far the curriculum has gone.
     */
    public List<Bout> pool(Settings s, String owner, List<String> players, Map<String, List<String>> opponents, int count,
                           double t, long seedValue) {
        Random rnd = new Random(seedValue);
        List<String> classes = new ArrayList<>(opponents.keySet());
        Map<String, Double> types = typeWeights(s, t);
        double hi = s.earlyMinutes + (s.maxMinute - s.earlyMinutes) * t;
        List<String> lanes = league.bankSettings().lanes;
        List<Bout> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Bout b = new Bout();
            b.player = players.get(rnd.nextInt(players.size()));
            String cls = classes.get(rnd.nextInt(classes.size()));
            List<String> pick = opponents.get(cls);
            b.opponent = pick.get(rnd.nextInt(pick.size()));
            b.opponentClass = cls;
            b.type = LeagueModel.weighted(types, rnd);
            b.minute = Math.round(2 * (s.minMinute + rnd.nextDouble() * (Math.max(s.minMinute, hi) - s.minMinute))) / 2.0;
            b.seed = i;
            b.sample = rnd.nextLong() & Long.MAX_VALUE;
            b.style = LeagueModel.weighted(s.stylesByType.getOrDefault(b.type, Map.of(LeagueModel.DEFAULT_STYLE, 1.0)), rnd);
            b.duration = LeagueModel.team(b.type) ? league.teamSettings().duration.getOrDefault(b.type, 35.0)
                    : league.bankSettings().duration.getOrDefault(b.type, 40.0);
            boolean coin = rnd.nextBoolean();   // drawn always: the draws after it never depend on the style
            b.playerFlees = "fugir".equals(b.style) || coin && !"agressivo".equals(b.style);
            b.lane = lanes.get(rnd.nextInt(lanes.size()));
            if ("dupla".equals(b.type)) {
                b.myAlly = any(opponents, rnd, b.player, b.opponent);
                b.theirAlly = any(opponents, rnd, b.player, b.opponent, b.myAlly);
            }
            if (!s.archetypes.isEmpty() && rnd.nextDouble() < s.wrongBuild) {
                b.archetype = s.archetypes.get(rnd.nextInt(s.archetypes.size()));
            }
            b.variedLoadout = rnd.nextDouble() < s.variedLoadout;
            double h = s.fleeHealthMin + rnd.nextDouble() * (s.fleeHealthMax - s.fleeHealthMin);
            b.fleeHealth = "fuga".equals(b.type) ? Math.round(h * 20) / 20.0 : null;
            if (LeagueModel.team(b.type)) {
                // Rodada 30: the teams by the bank's seats, from the league's champions (drawn after every lane draw)
                List<String> comp = league.teamSettings().composition.getOrDefault(b.type, List.of());
                List<String> mates = opponents.getOrDefault(cls, List.of());
                String second = null;
                for (int k = 0; k < mates.size() && second == null; k++) {
                    String c = mates.get((rnd.nextInt(mates.size()) + k) % mates.size());
                    if (!c.equals(b.opponent) && !c.equals(b.player)) {
                        second = c;
                    }
                }
                List<String> used = new ArrayList<>(List.of(b.player, b.opponent));
                if (second != null) {
                    used.add(second);
                }
                b.theirAllies = LeagueModel.fill(comp, cls, second, opponents, used, rnd.nextInt(1 << 16), true);
                b.myAllies = LeagueModel.fill(comp, league.mainClass(b.player), null, opponents, used, rnd.nextInt(1 << 16), false);
                List<String> places = league.teamSettings().places.getOrDefault(b.type, List.of());
                b.place = places.isEmpty() ? null : places.get(rnd.nextInt(places.size()));
            }
            out.add(b);
        }
        return out;
    }

    private static String any(Map<String, List<String>> opponents, Random rnd, String... avoid) {
        List<String> all = new ArrayList<>();
        opponents.values().forEach(all::addAll);
        for (int k = 0; k < 20; k++) {
            String c = all.get(rnd.nextInt(all.size()));
            if (!List.of(avoid).contains(c)) {
                return c;
            }
        }
        return all.get(0);
    }

    // ------------------------------------------------------------------ opponents' brains

    /** The newest accepted, compatible AI of an owner (null = none). */
    PolicyRepository.Record newestAccepted(String owner) {
        for (PolicyRepository.Record r : policies.list(owner)) {
            if (r.accepted && r.compatible() && r.champion.equalsIgnoreCase(owner)) {
                return r;
            }
        }
        return null;
    }

    /** An opponent's AI: its champion's own accepted one, else its class's (null = none: the tactical rules). */
    PolicyRepository.Record aiOf(String champion, Map<String, Object> cache) {
        Object c = cache.computeIfAbsent(champion.toLowerCase(), k -> {
            PolicyRepository.Record r = newestAccepted(champion);
            if (r == null) {
                String cls = league.mainClass(champion);
                r = cls == null ? null : newestAccepted(AutoBrain.CLASS_PREFIX + cls);
            }
            return r == null ? Boolean.FALSE : policies.find(r.id).orElse(null);
        });
        return c instanceof PolicyRepository.Record ? (PolicyRepository.Record) c : null;
    }

    /** An input playing a saved AI's weights directly (any champion: the networks are not by champion). */
    static Arena.Input playing(Arena.Input in, Policy p) {
        Arena.Input c = in.copy();
        c.policy = p;
        c.combos = List.of();
        return c;
    }

    // ------------------------------------------------------------------ training

    public Result train(Request q, Listener l) {
        Settings s = q.settings != null ? q.settings : settings;
        Result out = new Result();
        long t0 = System.nanoTime();
        l.message("preparando a liga");
        Map<String, List<String>> opponents = opponentsByClass(s);
        if (opponents.isEmpty()) {
            throw new IllegalStateException("A liga não tem adversários (fichas da qualidade mínima).");
        }
        Map<String, Object> aiCache = new ConcurrentHashMap<>();
        // the hall: the last versions of this AI, and its own weights of a few generations before (self-play)
        List<PolicyRepository.Record> hall = new ArrayList<>();
        for (PolicyRepository.Record r : policies.list(q.owner)) {
            // Rodada 30: the hall of a team AI is made of team AIs, and the lane one of lane ones
            boolean sameKind = AutoBrain.TEAM_OBJECTIVE.equals(q.objective) == AutoBrain.TEAM_OBJECTIVE.equals(r.objective);
            if (r.compatible() && sameKind && r.champion.equalsIgnoreCase(q.owner) && hall.size() < s.hallVersions) {
                policies.find(r.id).ifPresent(hall::add);
            }
        }
        AtomicReference<Network> self = new AtomicReference<>(leagueStart(q.start));
        hall.forEach(h -> out.opponents.add("salão: v" + h.version));
        out.opponents.add(0, "tático");
        out.opponents.add(1, "IAs dos adversários (campeão, senão classe)");
        out.opponents.add("salão: ela mesma de " + s.selfPlayEvery + " gerações atrás");

        Trainer.Config cfg = new Trainer.Config();
        cfg.population = Math.max(4, Math.min(128, q.budget.population));
        cfg.generations = Math.max(1, q.budget.generations);
        cfg.episodesPerGeneration = Math.max(1, q.budget.episodes);
        cfg.seed = LeagueModel.mix(s.baseSeed, q.owner, q.seed);
        cfg.threads = Math.max(1, q.threads);
        int poolSize = cfg.episodesPerGeneration;
        String others = s.allies;

        cfg.sigma = s.sigma;
        cfg.learningRate = s.learningRate;
        cfg.perEpisodeRanks = s.perEpisodeRanks;
        Network begin = withFeatures(leagueStart(q.start), s, LeagueModel.mix(s.baseSeed, q.owner, "atributos"));
        cfg.trainable = trainable(begin, s.weightsTrained);

        // the selection set: the curriculum's end mix (or the bank's layout), the tactical rules for everyone else,
        // prepared once
        List<Bout> selBouts = "banco".equals(s.selectionShape)
                ? selectionLikeBank(s, q.owner, q.players, opponents, LeagueModel.mix(s.baseSeed, q.owner, q.seed, "selecao"))
                : pool(s, q.owner, q.players, opponents, s.selectionFights, 1.0, LeagueModel.mix(s.baseSeed, q.owner, q.seed, "selecao"));
        List<Gym.Episode> selection = LeagueService.all(cfg.threads, toCalls(selBouts, b -> league.episode(b, LeagueService.TACTICAL)));
        double selTacticalMean = mean(scores(selection, null, s, cfg.threads));

        List<Gym.Episode>[] current = new List[] {List.of()};
        Network start = begin;
        Network[] best = {start};
        int[] bestGen = {0};
        Selection startSel = select(selection, start, s, cfg.threads);
        Selection[] bestSel = {startSel};
        int[] topSuccess = {startSel.successes};
        int[] stale = {0};
        int[] sinceBest = {0};
        Trainer.Rewind[] back = {null};
        boolean[] exhausted = {false};
        boolean[] checkpoint = {false};
        out.selectionFights = selection.size();
        out.startSelectionSuccess = startSel.successes;
        {
            Point p = new Point();
            p.generation = 0;
            p.selection = startSel.value;
            p.selectionTactical = selTacticalMean;
            p.selectionSuccess = startSel.successes;
            out.curve.add(p);
            l.point(p);
            l.checkpoint(0, start);
        }
        l.message("treinando em liga");
        int[] done = {0};
        new Trainer(cfg).train(start, poolSize, new Trainer.Evaluator() {
            @Override
            public void generationStart(int gen) {
                double t = cfg.generations <= 1 ? 1 : (gen - 1) / (double) (cfg.generations - 1);
                long sv = LeagueModel.mix(s.baseSeed, q.owner, q.seed, "geracao", gen);
                List<Bout> bouts = pool(s, q.owner, q.players, opponents, poolSize, t, sv);
                Random rnd = new Random(sv ^ 0x2F0E);
                List<String> brains = new ArrayList<>();
                for (int i = 0; i < bouts.size(); i++) {
                    brains.add(LeagueModel.weighted(s.opponents, rnd));
                }
                int hallPick = rnd.nextInt(hall.size() + 1);
                Network snapshot = self.get();
                List<java.util.concurrent.Callable<Gym.Episode>> calls = new ArrayList<>();
                for (int i = 0; i < bouts.size(); i++) {
                    Bout b = bouts.get(i);
                    String kind = brains.get(i);
                    int k = i;
                    calls.add(() -> {
                        Gym.Episode e = league.episode(b, others);
                        List<Arena.Input> in = new ArrayList<>(e.inputs);
                        for (int j = 0; j < in.size(); j++) {
                            Arena.Input x = in.get(j);
                            if (x.f.team == 0) {
                                continue;
                            }
                            if ("ias".equals(kind)) {
                                PolicyRepository.Record r = aiOf(x.f.champion, aiCache);
                                if (r != null) {
                                    in.set(j, playing(x, r.policy(x.priority)));
                                }
                            } else if ("salao".equals(kind)) {
                                int h = (hallPick + k) % (hall.size() + 1);
                                Policy p = h < hall.size() ? hall.get(h).policy(x.priority) : NeuralPolicy.everyStep(snapshot, x.priority);
                                in.set(j, playing(x, p));
                            }
                        }
                        in.get(0).combos = List.of();
                        Gym.Episode ep = new Gym.Episode(in, e.actions, e.duration, 0, e.policies, kind);
                        ep.safeZone = e.safeZone;
                        ep.rift = e.rift;
                        ep.tag = b;
                        return ep;
                    });
                }
                current[0] = LeagueService.all(cfg.threads, calls);
            }

            @Override
            public double evaluate(Network candidate, int episode) {
                Gym.Episode e = current[0].get(episode);
                Bout b = (Bout) e.tag;
                ArenaModel.Result r = league.gym().play(e, NeuralPolicy.everyStep(candidate, e.inputs.get(0).priority));
                double reward = reward(r, b, s);
                return "exito".equals(s.fitness) ? (LeagueModel.success(r, b) ? SUCCESS_WEIGHT : 0) + reward : reward;
            }
        }, new Trainer.Listener() {
            @Override
            public void generation(Trainer.Generation g) {
                done[0] = g.index;
                Point p = new Point();
                p.generation = g.index;
                p.mean = g.mean;
                p.best = g.best;
                if (g.index % Math.max(1, s.selectionEvery) == 0 || g.index == cfg.generations) {
                    Selection sel = select(selection, g.center, s, cfg.threads);
                    p.selection = sel.value;
                    p.selectionTactical = selTacticalMean;
                    p.selectionSuccess = sel.successes;
                    if (eligible(sel, startSel, s.selectionMargin) && sel.value > bestSel[0].value + 1e-9) {
                        bestSel[0] = sel;
                        best[0] = g.center;
                        bestGen[0] = g.index;
                        sinceBest[0] = 0;
                    } else {
                        sinceBest[0]++;
                    }
                    // only once a generation was chosen: before that a dip is the run exploring (the Mago went back to
                    // the start at 20 and lost the gain the 200-generation run found at 24 to 40)
                    if (s.rewindAfter > 0 && bestGen[0] > 0 && sinceBest[0] >= s.rewindAfter
                            && sel.successes < bestSel[0].successes && g.index < cfg.generations) {
                        if (out.rewoundAt.size() < s.rewinds) {
                            back[0] = new Trainer.Rewind(best[0], s.rewindStep);
                            out.rewoundAt.add(g.index);
                            p.rewoundTo = bestGen[0];
                            sinceBest[0] = 0;
                            l.message(String.format(Locale.ROOT, "geração %d abaixo da escolhida (%d êxitos, a %d tem %d): voltando à %d, passo x%.2f",
                                    g.index, sel.successes, bestGen[0], bestSel[0].successes, bestGen[0], s.rewindStep));
                        } else {
                            exhausted[0] = true;
                        }
                    }
                    if (sel.successes > topSuccess[0]) {
                        topSuccess[0] = sel.successes;
                        stale[0] = 0;
                    } else {
                        stale[0]++;
                    }
                    checkpoint[0] = true;
                }
                if (s.selfPlayEvery > 0 && g.index % s.selfPlayEvery == 0) {
                    self.set(g.center);
                }
                out.curve.add(p);
                l.point(p);
                if (checkpoint[0]) {
                    checkpoint[0] = false;
                    l.checkpoint(g.index, g.center);
                }
            }

            @Override
            public boolean cancelled() {
                return l.cancelled();
            }

            @Override
            public Trainer.Rewind rewind() {
                Trainer.Rewind r = back[0];
                back[0] = null;
                return r;
            }

            @Override
            public boolean stop() {
                if (exhausted[0]) {
                    if (!out.stoppedEarly) {
                        out.stoppedEarly = true;
                        l.message("voltou à escolhida " + out.rewoundAt.size() + " vezes e piorou de novo: parando na geração " + done[0]);
                    }
                    return true;
                }
                boolean stop = s.patience > 0 && stale[0] >= s.patience;
                if (stop && !out.stoppedEarly) {
                    out.stoppedEarly = true;
                    l.message("sem melhora na seleção por " + s.patience + " medidas: parando na geração " + done[0]);
                }
                return stop;
            }
        });
        out.generations = done[0];
        out.bestSelectionSuccess = bestSel[0].successes;
        out.bestGeneration = bestGen[0];
        out.network = best[0];
        out.trainSeconds = (System.nanoTime() - t0) / 1e9;
        if (l.cancelled()) {
            out.cancelled = true;
            return out;
        }
        if (s.selectionMargin > 0 && bestGen[0] == 0) {
            out.noGain = true;
            out.acceptance = new LeagueModel.Acceptance();
            out.acceptance.accepted = false;
            out.acceptance.against = q.incumbent == null ? "tatico" : q.incumbentLabel != null ? q.incumbentLabel : "atual";
            out.acceptance.reason = String.format(Locale.ROOT,
                    "sem melhora: nenhuma geração passou a de partida (%s) na seleção por mais de %.1f erros-padrão (%d lutas, %d êxitos na partida, %d gerações)",
                    q.startLabel != null ? q.startLabel : "o Tático", s.selectionMargin, out.selectionFights, out.startSelectionSuccess, out.generations);
            l.message(out.acceptance.reason);
            if (q.save && q.incumbent != null && q.incumbentId != null) {
                out.incumbentMatrix = refreshIncumbent(q, cfg.threads, l);
            }
            return out;
        }

        // validation on the bank: the new weights, the AI in use and the tactical rules in the same fights
        l.message("validando no banco");
        long t1 = System.nanoTime();
        List<String> vPlayers = q.validationPlayers != null ? q.validationPlayers : league.players(q.owner);
        List<Bout> bank = q.validation != null ? q.validation : league.bank(vPlayers);
        Network chosen = best[0];
        List<Function<Arena.Input, Arena.Input>> brains = new ArrayList<>();
        brains.add(in -> playing(in, NeuralPolicy.everyStep(chosen, in.priority)));
        if (q.incumbent != null) {
            brains.add(q.incumbent);
        }
        List<Matrix> ms = league.validateMany(brains, bank, cfg.threads, new LeagueService.Progress() {
            @Override
            public void done(int fights, int total) {
                l.validation(fights, total);
            }

            @Override
            public boolean cancelled() {
                return l.cancelled();
            }
        });
        out.validationSeconds = (System.nanoTime() - t1) / 1e9;
        if (l.cancelled()) {
            out.cancelled = true;
            return out;
        }
        out.matrix = ms.get(0);
        out.incumbentMatrix = q.incumbent != null ? ms.get(1) : null;
        out.acceptance = LeagueModel.accept(out.matrix, out.incumbentMatrix, s.acceptMeanAbove, s.acceptWorstCell, s.acceptCellZ,
                s.acceptMeanZ);
        out.acceptance.against = q.incumbent == null ? "tatico" : q.incumbentLabel != null ? q.incumbentLabel : "atual";
        if (!q.save) {
            return out;
        }
        PolicyRepository.Record r = new PolicyRepository.Record();
        r.champion = q.owner;
        r.objective = q.objective == null ? "liga" : q.objective;
        r.fitness = out.matrix.mean;
        r.winrate = out.matrix.mean / 100;
        r.winrateScript = null;
        r.betterVsTactical = null;
        r.betterVsScript = null;
        r.accepted = out.acceptance.accepted;
        r.generations = out.generations;
        r.population = cfg.population;
        r.seed = q.seed;
        r.scenario = String.format(Locale.ROOT, "Liga (%s): êxito %.1f%%, Tático %.1f%%", q.owner, out.matrix.mean, out.matrix.tacticalMean);
        r.obsSchema = Observation.SCHEMA_VERSION;
        r.actions = ActionSpace.SIZE;
        r.parentId = q.parentId;
        r.weights = PolicyRepository.Weights.trained(chosen, NeuralPolicy.BASE_BONUS);
        r.weights.interval = 0.0;   // decides every step: zero weights are exactly the tactical rules
        r.level = ArenaTraining.LEVEL_ALONE;
        out.policy = policies.insert(r);
        String champion = q.owner.startsWith(AutoBrain.CLASS_PREFIX) ? "*" : q.owner;
        String key = league.bankKey(vPlayers);
        league.save(out.policy.id, q.owner, champion, key, out.matrix, out.validationSeconds, imprint(q.owner));
        if (q.incumbentId != null && out.incumbentMatrix != null) {
            LeagueService.Saved old = league.latest(q.incumbentId, champion);
            if (old == null || !key.equals(old.bank)) {
                league.save(q.incumbentId, q.incumbentLabel == null ? q.owner : q.incumbentLabel, champion, key, out.incumbentMatrix,
                        out.validationSeconds);
            }
        }
        return out;
    }

    /**
     * 13/12/2026: a run with no gain validates nothing new, but the AI in use is measured again when its latest matrix is
     * from another bank (a meta change, or an AI trained where the meta was missing): the automatic brain reads the
     * latest one. Null when it was already on this bank (or the run was cancelled).
     */
    private Matrix refreshIncumbent(Request q, int threads, Listener l) {
        String champion = q.owner.startsWith(AutoBrain.CLASS_PREFIX) ? "*" : q.owner;
        List<String> vPlayers = q.validationPlayers != null ? q.validationPlayers : league.players(q.owner);
        String key = league.bankKey(vPlayers);
        LeagueService.Saved old = league.latest(q.incumbentId, champion);
        if (old != null && key.equals(old.bank)) {
            return null;
        }
        l.message("medindo a IA em uso no banco atual (a medida dela era de outro banco)");
        List<Bout> bank = q.validation != null ? q.validation : league.bank(vPlayers);
        long t = System.nanoTime();
        List<Matrix> ms = league.validateMany(List.of(q.incumbent), bank, threads, new LeagueService.Progress() {
            @Override
            public void done(int fights, int total) {
                l.validation(fights, total);
            }

            @Override
            public boolean cancelled() {
                return l.cancelled();
            }
        });
        if (l.cancelled()) {
            return null;
        }
        league.save(q.incumbentId, q.incumbentLabel == null ? q.owner : q.incumbentLabel, champion, key, ms.get(0),
                (System.nanoTime() - t) / 1e9);
        return ms.get(0);
    }

    /** The imprint saved with a trained AI (null when it cannot be read: the AI is then judged as an old one). */
    private Imprint imprint(String owner) {
        try {
            return imprints == null ? null : imprints.current(owner);
        } catch (RuntimeException e) {
            log.warn("impressão de {} não lida: {}", owner, e.toString());
            return null;
        }
    }

    /**
     * Where a league training starts: zero weights, or a saved network given the style's direct inputs (zero, so it
     * plays as it did) when it has none.
     */
    static Network leagueStart(Network start) {
        if (start == null) {
            return Network.league();
        }
        if (start.skip() > 0) {
            return start;
        }
        int[] layers = start.layers();
        int outputs = layers[layers.length - 1];
        int skip = Observation.STYLES.size();
        double[] w = java.util.Arrays.copyOf(start.weights(), Network.count(layers) + skip * outputs);
        return new Network(layers, w, skip);
    }

    /**
     * With {@code saida} and a start whose output layer is all zero (zero weights), the hidden layer gets fixed random
     * features (scale {@link Settings#features}, from the owner's seed): through zero output weights they change nothing.
     */
    static Network withFeatures(Network start, Settings s, long seedValue) {
        if (!"saida".equals(s.weightsTrained)) {
            return start;
        }
        int[] layers = start.layers();
        if (layers.length != 3) {
            return start;
        }
        double[] w = start.weights();
        int first = (layers[0] + 1) * layers[1];
        for (int i = 0; i < first; i++) {
            if (w[i] != 0) {
                return start;   // a trained hidden layer: kept
            }
        }
        Random rnd = new Random(seedValue);
        for (int i = 0; i < first; i++) {
            w[i] = rnd.nextGaussian() * s.features / Math.sqrt(layers[0]);
        }
        return start.withWeights(w);
    }

    /** The weights that train (null = all). */
    static boolean[] trainable(Network net, String which) {
        if ("todos".equals(which) || which == null) {
            return null;
        }
        int[] layers = net.layers();
        boolean[] t = new boolean[net.size()];
        int first = 0;
        for (int l = 1; l < layers.length - 1; l++) {
            first += (layers[l - 1] + 1) * layers[l];
        }
        int hidden = layers[layers.length - 2];
        int outputs = layers[layers.length - 1];
        for (int i = first; i < t.length; i++) {
            boolean outputLayer = i < first + (hidden + 1) * outputs;
            boolean bias = outputLayer && (i - first) % (hidden + 1) == hidden;
            t[i] = "saida".equals(which) || !outputLayer || bias;
        }
        return t;
    }

    private static <T> List<java.util.concurrent.Callable<T>> toCalls(List<Bout> bouts, Function<Bout, T> f) {
        List<java.util.concurrent.Callable<T>> out = new ArrayList<>();
        for (Bout b : bouts) {
            out.add(() -> f.apply(b));
        }
        return out;
    }

    /** The weights on the selection fights: each fight's success, the count, and the value the selection ranks by. */
    static final class Selection {
        boolean[] success;
        int successes;
        double value;
    }

    private Selection select(List<Gym.Episode> eps, Network net, Settings s, int threads) {
        double[] v = scores(eps, net, s, threads);
        Selection out = new Selection();
        out.success = new boolean[v.length];
        boolean exito = "exito".equals(s.selectionMetric);
        for (int i = 0; i < v.length; i++) {
            out.success[i] = exito && v[i] >= SUCCESS_WEIGHT / 2;
            out.successes += out.success[i] ? 1 : 0;
        }
        out.value = mean(v);
        return out;
    }

    /**
     * Whether a generation may be chosen: with a margin, its successes beat the start's by more than {@code margin}
     * standard errors of the paired difference (the fights where only one of the two succeeds; McNemar).
     */
    static boolean eligible(Selection g, Selection start, double margin) {
        return eligible(g.success, start.success, margin);
    }

    /** {@link #eligible(Selection, Selection, double)} on each fight's success. */
    public static boolean eligible(boolean[] g, boolean[] start, double margin) {
        if (margin <= 0) {
            return true;
        }
        int discordant = 0;
        int gain = 0;
        for (int i = 0; i < g.length; i++) {
            discordant += g[i] != start[i] ? 1 : 0;
            gain += (g[i] ? 1 : 0) - (start[i] ? 1 : 0);
        }
        return gain > margin * Math.sqrt(Math.max(1, discordant));
    }

    /**
     * The selection fights in the bank's layout (its classes, 2 opponents each, its minutes, types and styles, {@link
     * Settings#selectionSeeds} seeds), with opponents drawn from the league's own (never the bank's) and other seeds.
     */
    List<Bout> selectionLikeBank(Settings s, String owner, List<String> players, Map<String, List<String>> opponents, long seedValue) {
        LeagueModel.BankSettings b = league.bankSettings();
        LeagueModel.BankSettings c = new LeagueModel.BankSettings();
        c.classes = new ArrayList<>(b.classes);
        c.adversaries = b.adversaries;
        c.players = b.players;
        c.minutes = new ArrayList<>(b.minutes);
        c.types = new ArrayList<>(b.types);
        c.seeds = Math.max(1, s.selectionSeeds);
        c.baseSeed = seedValue;
        c.duration = new LinkedHashMap<>(b.duration);
        c.style = new LinkedHashMap<>(b.style);
        c.chaserStyle = b.chaserStyle;
        c.lanes = new ArrayList<>(b.lanes);
        c.myAllyShift = b.myAllyShift;
        c.theirAllyShift = b.theirAllyShift;
        Random rnd = new Random(seedValue);
        Map<String, List<String>> picks = new LinkedHashMap<>();
        for (String cls : c.classes) {
            List<String> pool = new ArrayList<>(opponents.getOrDefault(cls, List.of()));
            pool.removeAll(players);
            java.util.Collections.shuffle(pool, rnd);
            picks.put(cls, new ArrayList<>(pool.subList(0, Math.min(c.adversaries, pool.size()))));
        }
        return LeagueModel.bank(c, picks, players);
    }

    /**
     * The selection value of each episode with these weights (null = the tactical rules as prepared): with the metric
     * "exito", the bank's success (1 or 0, the clean victory or the escape) weighs {@link #SUCCESS_WEIGHT} and the style
     * reward only breaks ties; with "recompensa", the style reward alone.
     */
    private double[] scores(List<Gym.Episode> eps, Network net, Settings s, int threads) {
        List<java.util.concurrent.Callable<Double>> calls = new ArrayList<>();
        for (Gym.Episode e : eps) {
            calls.add(() -> {
                Bout b = (Bout) e.tag;
                Gym.Episode ep = e;
                if (net != null) {
                    Arena.Input me = playing(e.inputs.get(0), NeuralPolicy.everyStep(net, e.inputs.get(0).priority));
                    ep = LeagueService.withInput(e, me);
                }
                ArenaModel.Result r = league.gym().play(ep, null);
                double reward = reward(r, b, s);
                return "exito".equals(s.selectionMetric) ? (LeagueModel.success(r, b) ? SUCCESS_WEIGHT : 0) + reward : reward;
            });
        }
        List<Double> r = LeagueService.all(threads, calls);
        double[] out = new double[r.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = r.get(i);
        }
        return out;
    }

    private static double mean(double[] x) {
        double s = 0;
        for (double v : x) {
            s += v;
        }
        return x.length == 0 ? 0 : s / x.length;
    }
}
