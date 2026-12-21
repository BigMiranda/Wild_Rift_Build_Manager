package com.ornnplanner.arena.atlas;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.EffectModel;
import com.ornnplanner.arena.EffectTestService;
import com.ornnplanner.arena.discovery.CampaignService;
import com.ornnplanner.arena.fight.FighterBuilder;
import com.ornnplanner.engine.Model.ItemDef;
import com.ornnplanner.engine.Model.ItemEdit;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.arena.ArenaSetup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rodada 16, the interaction atlas: a run fights two champions (its fixed context: champions, mode, minutes) with
 * conditions alone, in pairs and in triples, and keeps every set's race; the guide predicts any set from them and ranks
 * what each side gains next, from whatever is fixed ahead. Deterministic: the same run gives the same races.
 */
@Service
public class AtlasService {

    private static final Logger log = LoggerFactory.getLogger(AtlasService.class);
    private static final int BATCH = 400;
    /** Starts of a real fight of two whole builds: one build swings from 0 to 100 between starts. */
    private static final int CONFIRM_STARTS = 24;
    private static final double[] DISTANCES = {800, 650, 950, 720, 880, 760, 900};
    private static final double[] LATERAL = {0, 80, -80, 40, -40, 120, -120};

    private final AtlasRepository repo;
    private final AtlasCatalog catalog;
    private final ArenaService arena;
    private final CampaignService campaign;
    private final com.ornnplanner.publico.PublicMode publicMode;
    private final com.ornnplanner.arena.progressao.ProgressionService progression;
    private final com.ornnplanner.arena.fight.ChampionProfiles profiles;
    private final com.ornnplanner.seed.ChampionCatalog champions;
    private final EffectTestService effects;
    private final com.ornnplanner.arena.fight.BuildArchetypes archetypes;
    private final Map<String, Object> seed;
    private final KitUse.Rules kitRules;
    private final Map<String, KitUse.Kit> kits = new java.util.concurrent.ConcurrentHashMap<>();
    private final ExecutorService runner = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "atlas");
        t.setDaemon(true);
        return t;
    });
    private volatile Long running;
    private volatile boolean cancel;

    public AtlasService(AtlasRepository repo, AtlasCatalog catalog, ArenaService arena, @Lazy CampaignService campaign,
                        com.ornnplanner.publico.PublicMode publicMode,
                        @Lazy com.ornnplanner.arena.progressao.ProgressionService progression,
                        com.ornnplanner.arena.fight.ChampionProfiles profiles, com.ornnplanner.seed.ChampionCatalog champions,
                        @Lazy EffectTestService effects, @Lazy com.ornnplanner.arena.fight.BuildArchetypes archetypes,
                        @Value("${planner.seed.atlas:classpath:seed/atlas_7_3d.yml}") Resource file) {
        this.repo = repo;
        this.archetypes = archetypes;
        this.progression = progression;
        this.profiles = profiles;
        this.champions = champions;
        this.effects = effects;
        this.publicMode = publicMode;
        this.catalog = catalog;
        this.arena = arena;
        this.campaign = campaign;
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.kitRules = kitRules(seed);
    }

    /** The seed's {@code aproveita_kit}. */
    @SuppressWarnings("unchecked")
    static KitUse.Rules kitRules(Map<String, Object> seed) {
        KitUse.Rules r = new KitUse.Rules();
        Map<String, Object> m = (Map<String, Object>) seed.getOrDefault("aproveita_kit", Map.of());
        ((Map<String, Object>) m.getOrDefault("dependencia_ataque", Map.of())).forEach((k, v) -> r.classAttack.put(k, num(v, 0.5)));
        r.classWeight = num(m.get("peso_classe"), r.classWeight);
        r.critWithoutText = num(m.get("critico_sem_texto"), r.critWithoutText);
        r.attackSpeed = num(m.get("velocidade_ataque"), r.attackSpeed);
        r.threshold = num(m.get("limiar"), r.threshold);
        r.margin = num(m.get("margem"), r.margin);
        ((Map<String, Object>) m.getOrDefault("status", Map.of())).forEach((k, v) -> r.stats.put(k, String.valueOf(v)));
        return r;
    }

    /** A side of the patch impact (a context over a copy of the database): never starts the queue there. */
    @org.springframework.beans.factory.annotation.Value("${planner.impact.side:false}")
    private boolean impactSide;

    /** Runs left running by a stop of the app go back to the queue, which starts again. */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void resume() {
        if (publicMode.on() || impactSide) {
            return;   // the public version reads a read-only copy: the atlas is local only
        }
        repo.resetRunning();
        kick();
    }

    // ------------------------------------------------------------------ runs

    /** The presets of atlas_&lt;patch&gt;.yml (key -> config), with the seed's defaults applied. */
    @SuppressWarnings("unchecked")
    public Map<String, AtlasModel.Config> presets() {
        Map<String, AtlasModel.Config> out = new LinkedHashMap<>();
        Map<String, Object> runs = (Map<String, Object>) seed.getOrDefault("execucoes", Map.of());
        runs.forEach((k, v) -> out.put(k, config((Map<String, Object>) v)));
        return out;
    }

    @SuppressWarnings("unchecked")
    AtlasModel.Config config(Map<String, Object> m) {
        Map<String, Object> d = (Map<String, Object>) seed.getOrDefault("padrao", Map.of());
        Map<String, Object> all = new LinkedHashMap<>(d);
        all.putAll(m);
        AtlasModel.Config c = new AtlasModel.Config();
        c.name = str(all.get("nome"));
        c.mode = String.valueOf(all.getOrDefault("modo", "x1"));
        c.a = str(all.get("a"));
        c.b = str(all.get("b"));
        if (all.get("minutos") instanceof List) {
            c.minutes = new ArrayList<>();
            for (Object o : (List<Object>) all.get("minutos")) {
                c.minutes.add(((Number) o).doubleValue());
            }
        }
        if (all.get("dimensoes") instanceof List) {
            c.dims = new ArrayList<>();
            for (Object o : (List<Object>) all.get("dimensoes")) {
                c.dims.add(((Number) o).intValue());
            }
        }
        c.duration = num(all.get("duracao"), c.duration);
        c.starts = (int) num(all.get("largadas"), c.starts);
        c.top2d = (int) num(all.get("top_2d"), c.top2d);
        c.top3d = (int) num(all.get("top_3d"), c.top3d);
        c.validation = (int) num(all.get("validacao"), c.validation);
        c.builds = (int) num(all.get("builds_inteiras"), c.builds);
        c.refineRounds = (int) num(all.get("refino_rodadas"), c.refineRounds);
        c.refineBuilds = (int) num(all.get("refino_builds"), c.refineBuilds);
        if (all.get("fontes") instanceof List) {
            c.sources = new ArrayList<>();
            for (Object o : (List<Object>) all.get("fontes")) {
                c.sources.add(String.valueOf(o));
            }
        }
        c.seed = (long) num(all.get("semente"), c.seed);
        c.brain = all.get("cerebro") != null ? str(all.get("cerebro")) : com.ornnplanner.arena.BrainDefaults.of("atlas");
        c.guideMode = str(all.get("modo_guia"));
        if (all.get("minutos_progressao") instanceof List) {
            c.progressionMinutes = new ArrayList<>();
            for (Object o : (List<Object>) all.get("minutos_progressao")) {
                c.progressionMinutes.add(((Number) o).doubleValue());
            }
        }
        c.progressionSamples = (int) num(all.get("amostras_progressao"), c.progressionSamples);
        c.meanWeight = num(all.get("peso_media"), c.meanWeight);
        c.lowPercentile = num(all.get("percentil_baixo"), c.lowPercentile);
        c.branchWarning = num(all.get("aviso_ramo"), c.branchWarning);
        c.objective = str(all.get("objetivo"));
        c.teamStarts = (int) num(all.get("largadas_equipe"), c.teamStarts);
        return c;
    }

    public List<AtlasModel.Run> list() {
        return repo.list();
    }

    public AtlasModel.Run find(long id) {
        return repo.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Execução do atlas " + id + " não existe."));
    }

    /** Queues a run (a preset by key, or a config) and starts it when nothing else of the atlas runs. */
    public AtlasModel.Run start(String preset, AtlasModel.Config given) {
        AtlasModel.Config c = given;
        if (preset != null) {
            c = presets().get(preset);
            if (c == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Execução pronta desconhecida: " + preset);
            }
        }
        if (c == null || c.a == null || c.b == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe os dois campeões.");
        }
        if (!"x1".equals(c.mode)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Só o modo x1 existe por enquanto.");
        }
        if (c.minutes == null || c.minutes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe ao menos um minuto.");
        }
        long id = repo.insert(c);
        kick();
        return find(id);
    }

    public void cancel(long id) {
        if (running != null && running == id) {
            cancel = true;
        } else {
            repo.finish(id, "cancelado", null, null);
        }
    }

    public void delete(long id) {
        if (running != null && running == id) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Essa execução está rodando: cancele antes.");
        }
        repo.delete(id);
    }

    /** Runs the next pending run, if none is running. */
    private synchronized void kick() {
        if (running != null) {
            return;
        }
        AtlasModel.Run next = repo.list().stream().filter(r -> "pendente".equals(r.status))
                .min(Comparator.comparingLong(r -> r.id)).orElse(null);
        if (next == null) {
            return;
        }
        running = next.id;
        cancel = false;
        runner.submit(() -> {
            try {
                AtlasModel.Result res = execute(next.id, next.config);
                repo.finish(next.id, cancel ? "cancelado" : "feito", null, res);
            } catch (RuntimeException e) {
                log.error("Atlas run {} failed", next.id, e);
                repo.finish(next.id, "erro", e.getMessage() == null ? e.toString() : e.getMessage(), null);
            } finally {
                synchronized (this) {
                    running = null;
                }
                kick();
            }
        });
    }

    // ------------------------------------------------------------------ the measures

    AtlasModel.Result execute(long id, AtlasModel.Config c) {
        BuildRepository.Build baseA = campaign.standardBuild(c.a);
        BuildRepository.Build baseB = campaign.standardBuild(c.b);
        AtlasModel.Result res = new AtlasModel.Result();
        for (double minute : c.minutes) {
            if (cancel) {
                break;
            }
            res.minutes.add(minute(id, c, baseA, baseB, minute));
        }
        return res;
    }

    private AtlasModel.MinuteResult minute(long id, AtlasModel.Config c, BuildRepository.Build baseA, BuildRepository.Build baseB, double minute) {
        long t0 = System.nanoTime();
        AtlasModel.MinuteResult mr = new AtlasModel.MinuteResult();
        mr.minute = minute;
        mr.a = side(baseA, c);
        mr.b = side(baseB, c);
        brains(c, mr, baseA, baseB);
        objectives(c, mr);
        Fights f = new Fights(c, baseA, baseB, minute, mr);
        String tag = "min " + fmt(minute) + ": ";
        // 1 dimension (and the base)
        List<String> sets = new ArrayList<>();
        sets.add("");
        mr.a.conditions.forEach(x -> sets.add("A:" + x.key));
        mr.b.conditions.forEach(x -> sets.add("B:" + x.key));
        f.measure(sets, id, tag + "1 dimensão");
        mr.base = mr.races.get("");
        for (AtlasModel.MinuteResult t : teams(mr)) {
            t.base = t.races.getOrDefault("", 50.0);
        }
        List<String> poolA = top(mr, "A", c.top2d, false);
        List<String> poolB = top(mr, "B", c.top2d, false);
        if (c.dims.contains(2) && !cancel) {
            List<String> pairs = new ArrayList<>();
            addCombos(pairs, poolA, poolA, null, f);
            addCombos(pairs, poolB, poolB, null, f);
            addCombos(pairs, poolA, poolB, null, f);
            f.measure(pairs, id, tag + "2 dimensões");
        }
        List<String> ta = top(mr, "A", c.top3d, true);
        List<String> tb = top(mr, "B", c.top3d, true);
        if (c.dims.contains(3) && !cancel) {
            // the pairs among them (with top2d some may be missing), then the triples
            List<String> pairs = new ArrayList<>();
            addCombos(pairs, ta, ta, null, f);
            addCombos(pairs, tb, tb, null, f);
            addCombos(pairs, ta, tb, null, f);
            f.measure(pairs, id, tag + "pares dos mais relevantes");
            List<String> triples = new ArrayList<>();
            addCombos(triples, ta, ta, ta, f);
            addCombos(triples, tb, tb, tb, f);
            addCombos(triples, ta, ta, tb, f);
            addCombos(triples, ta, tb, tb, f);
            f.measure(triples, id, tag + "3 dimensões");
        }
        if (c.validation > 0 && !cancel) {
            validate(mr, c, f, poolA, poolB, ta, tb, id, tag);
        }
        if (c.builds > 0 && !cancel) {
            f.fights += measureBuilds(id, c, mr, baseA, baseB, tag);
        }
        mr.fights = f.fights;
        mr.seconds = (System.nanoTime() - t0) / 1e9;
        return mr;
    }

    /**
     * The brain of each side for the whole minute. The automatic one is picked once, on the two bases facing each other
     * (the conditions never change who fights with which AI), so every measure of the run uses the same AI.
     */
    void brains(AtlasModel.Config c, AtlasModel.MinuteResult mr, BuildRepository.Build baseA, BuildRepository.Build baseB) {
        String brain = c.brain == null || c.brain.isBlank() ? ArenaService.STAND : c.brain;
        if (!com.ornnplanner.arena.AutoBrain.AUTO.equals(brain)) {
            mr.brainA = brain;
            mr.brainB = brain;
            return;
        }
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = List.of(slot(baseA, mr.minute, List.of(), 0, brain), slot(baseB, mr.minute, List.of(), 1, brain));
        List<Arena.Input> ins = arena.prepareSlots(sc);
        com.ornnplanner.arena.BrainChoice ca = ins.get(0).autoChoice;
        com.ornnplanner.arena.BrainChoice cb = ins.get(1).autoChoice;
        mr.brainA = ca == null ? "tactical" : ca.brain;
        mr.brainB = cb == null ? "tactical" : cb.brain;
        mr.brainNoteA = ca == null ? null : choiceNote(ca);
        mr.brainNoteB = cb == null ? null : choiceNote(cb);
    }

    // ------------------------------------------------------------------ objective by role (Rodada 19, part 4)

    /**
     * Each side's objective by its class (seed {@code objetivo_por_classe}: "Classe/Subclasse" first, then the class):
     * the duel's weight and the team fight's. A side with a team weight gets its team measures.
     */
    @SuppressWarnings("unchecked")
    void objectives(AtlasModel.Config c, AtlasModel.MinuteResult mr) {
        if (!"papel".equals(c.objective)) {
            return;
        }
        Map<String, Object> table = (Map<String, Object>) seed.getOrDefault("objetivo_por_classe", Map.of());
        for (String side : List.of("A", "B")) {
            AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
            double[] o = {1, 0};
            com.ornnplanner.arena.fight.ChampionProfiles.Profile p = profiles.of(s.champion);
            if (p != null) {
                Object w = null;
                for (String cl : p.classes) {
                    if (w == null) {
                        w = table.get(cl);
                    }
                }
                for (String cl : p.mainClasses) {
                    if (w == null) {
                        w = table.get(cl);
                    }
                }
                if (w instanceof Map) {
                    double duel = num(((Map<String, Object>) w).get("duelo"), 1);
                    double team = num(((Map<String, Object>) w).get("equipe"), 0);
                    double sum = duel + team;
                    if (sum > 0) {
                        o = new double[] {duel / sum, team / sum};
                    }
                }
            }
            AtlasModel.MinuteResult t = null;
            if (o[1] > 0) {
                t = new AtlasModel.MinuteResult();
                t.minute = mr.minute;
                t.a = null;
                t.b = null;
            }
            if ("A".equals(side)) {
                mr.objectiveA = o;
                mr.teamA = t;
            } else {
                mr.objectiveB = o;
                mr.teamB = t;
            }
        }
    }

    /** The minute's team measures (none, one or two). */
    static List<AtlasModel.MinuteResult> teams(AtlasModel.MinuteResult mr) {
        List<AtlasModel.MinuteResult> out = new ArrayList<>();
        if (mr.teamA != null) {
            out.add(mr.teamA);
        }
        if (mr.teamB != null) {
            out.add(mr.teamB);
        }
        return out;
    }

    /** The team fight's settings: the preset scenario its carry comes from, which ally, and its starts. */
    @SuppressWarnings("unchecked")
    private String teamScenario() {
        Map<String, Object> m = (Map<String, Object>) seed.getOrDefault("equipe", Map.of());
        return String.valueOf(m.getOrDefault("cenario", "mergulho_no_carry"));
    }

    @SuppressWarnings("unchecked")
    private int teamAlly() {
        Map<String, Object> m = (Map<String, Object>) seed.getOrDefault("equipe", Map.of());
        return (int) num(m.get("aliado"), 0);
    }

    /** The allied carry of each side at a minute: {A's, B's} (null when the side has no team measure). */
    private Arena.Input[] carries(AtlasModel.MinuteResult mr) {
        Arena.Input ca = mr.teamA == null ? null : effects.allyOf(teamScenario(), teamAlly(), mr.minute, 0);
        Arena.Input cb = mr.teamB == null ? null : effects.allyOf(teamScenario(), teamAlly(), mr.minute, 1);
        if (mr.teamA != null && ca == null || mr.teamB != null && cb == null) {
            throw new IllegalStateException("Cenário de equipe sem aliado: " + teamScenario());
        }
        return new Arena.Input[] {ca, cb};
    }

    /**
     * The small team fight of start k, in side A's view: the protecting side with its allied carry behind it, the other
     * champion diving the carry (Rodada 14's support scenarios). The race is the carry's lifebar against the diver's.
     */
    private double teamRaceAt(Arena.Input a, Arena.Input b, Arena.Input carry, String protect, AtlasModel.Config c, int k) {
        Arena.Input x = a.copy();
        Arena.Input y = b.copy();
        Arena.Input z = carry.copy();
        x.x = 4600;
        x.y = 0;
        y.x = 4600 + DISTANCES[k % DISTANCES.length];
        y.y = LATERAL[(k + k / DISTANCES.length) % LATERAL.length];
        x.healthTrail = true;
        y.healthTrail = true;
        z.healthTrail = true;
        EffectModel.Measures m = new EffectModel.Measures();
        if ("A".equals(protect)) {
            z.x = x.x - 350;
            z.y = 0;
            y.target = 2;
            EffectTestService.race(m, arena.runPlain(List.of(x, y, z), c.duration), 2, 1, 0);
            return m.race;
        }
        z.x = y.x + 350;
        z.y = y.y;
        x.target = 2;
        EffectTestService.race(m, arena.runPlain(List.of(y, x, z), c.duration), 2, 1, 0);
        return 100 - m.race;
    }

    /** The team fights' races over the run's team starts: {A protecting, B protecting} (NaN when not measured). */
    private double[] teamRaces(Arena.Input a, Arena.Input b, Arena.Input[] carry, AtlasModel.Config c) {
        double[] out = {Double.NaN, Double.NaN};
        int n = Math.max(1, c.teamStarts);
        for (int side = 0; side < 2; side++) {
            if (carry[side] == null) {
                continue;
            }
            double sum = 0;
            for (int k = 0; k < n; k++) {
                sum += teamRaceAt(a, b, carry[side], side == 0 ? "A" : "B", c, k);
            }
            out[side] = sum / n;
        }
        return out;
    }

    // ------------------------------------------------------------------ the kit (Rodada 19, part 4)

    /** What the kit of a champion is read from (cached by name). */
    KitUse.Kit kitOf(String champion) {
        return kits.computeIfAbsent(champion == null ? "" : champion, name -> {
            KitUse.Kit k = new KitUse.Kit();
            com.ornnplanner.arena.fight.ChampionProfiles.Profile p = profiles.of(name);
            if (p != null) {
                k.classes = p.mainClasses;
                k.attackShare = p.attackDps + p.abilityDps > 0 ? p.attackDps / (p.attackDps + p.abilityDps) : 0.5;
                k.physical = p.physical;
                k.magic = p.magic;
            }
            Map<String, Object> champ = champions.find(com.ornnplanner.seed.ChampionCatalog.code(name)).orElse(null);
            if (champ != null) {
                Set<String> ratios = new HashSet<>();
                for (com.ornnplanner.arena.fight.AbilityParser.Ability ab : com.ornnplanner.arena.fight.AbilityParser.abilities(champ)) {
                    if (ab.damage != null) {
                        ab.damage.terms.forEach(t -> {
                            if (t.stat != null) {
                                ratios.add(t.stat);
                            }
                        });
                    }
                }
                k.ratios = ratios;
                String text = String.valueOf(champ.get("habilidades")).toLowerCase(java.util.Locale.ROOT);
                k.critText = text.contains("crític") || text.contains("critic");
                Object st = champ.get("status");
                Object l1 = st instanceof Map ? ((Map<?, ?>) st).get("nv1") : null;
                Object mana = l1 instanceof Map ? ((Map<?, ?>) l1).get("Mana") : null;
                k.mana = mana instanceof Number && ((Number) mana).doubleValue() > 0;
            }
            return k;
        });
    }

    /** How much a side's kit turns an item (its flat stats, weighted by their gold) into effect. */
    double itemKit(String champion, long itemId) {
        Map<String, Double> gold = new LinkedHashMap<>();
        catalog.flatStats(itemId).forEach((stat, v) -> {
            Double g = catalog.statGold(stat, v);
            if (g != null && g > 0) {
                gold.merge(stat, g, Double::sum);
            }
        });
        return KitUse.weighted(kitOf(champion), kitRules, gold);
    }

    /** A condition's kit use: a stat's own, an item passive's as its item's, runes and spells 1. */
    double conditionKit(String champion, AtlasModel.Condition c) {
        if ("status".equals(c.source)) {
            return KitUse.stat(kitOf(champion), kitRules, c.stat);
        }
        if ("passiva".equals(c.source) && c.itemId != null) {
            return itemKit(champion, c.itemId);
        }
        return 1;
    }

    private static String choiceNote(com.ornnplanner.arena.BrainChoice ch) {
        return ch.owner == null ? ch.kind : ch.kind + " · " + ch.owner + (ch.version == null ? "" : " v" + ch.version);
    }

    /** A side's brain in a minute's fights (tactical_stand for the runs before Rodada 19). */
    static String brainOf(AtlasModel.MinuteResult mr, String side) {
        String b = "A".equals(side) ? mr.brainA : mr.brainB;
        return b == null ? ArenaService.STAND : b;
    }

    private AtlasModel.Side side(BuildRepository.Build base, AtlasModel.Config c) {
        AtlasModel.Side s = new AtlasModel.Side();
        s.unit = base.unitCode;
        FighterBuilder.Combatant cb = new FighterBuilder.Combatant();
        cb.build = base;
        s.champion = arena.championOf(cb);
        s.baseName = base.name;
        if (base.runePage != null) {
            s.keystone = base.runePage.keystone;
            if (base.runePage.primaryRunes != null) {
                s.runes.addAll(base.runePage.primaryRunes);
            }
            if (base.runePage.secondaryRune != null) {
                s.runes.add(base.runePage.secondaryRune);
            }
        }
        if (base.spells != null) {
            s.spells.addAll(base.spells);
        }
        s.conditions = catalog.conditions(base, c.sources);
        return s;
    }

    /**
     * The most relevant conditions of a side: by the size of their note, and with {@code withPairs} also of their pairs'
     * interactions; {@code n} &lt;= 0 = all.
     */
    static List<String> top(AtlasModel.MinuteResult mr, String side, int n, boolean withPairs) {
        AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
        List<String> keys = new ArrayList<>();
        s.conditions.forEach(x -> keys.add(side + ":" + x.key));
        if (n <= 0 || keys.size() <= n) {
            return keys;
        }
        Map<String, Double> rel = new LinkedHashMap<>();
        List<String> all = new ArrayList<>();
        mr.a.conditions.forEach(x -> all.add("A:" + x.key));
        mr.b.conditions.forEach(x -> all.add("B:" + x.key));
        for (String k : keys) {
            Double n1 = AtlasMath.note1(mr.races, mr.base, k);
            double r = n1 == null ? 0 : Math.abs(n1);
            if (withPairs) {
                for (String o : all) {
                    if (!o.equals(k)) {
                        Double n2 = AtlasMath.note2(mr.races, mr.base, k, o);
                        r += n2 == null ? 0 : Math.abs(n2) / 4;
                    }
                }
            }
            rel.put(k, r);
        }
        keys.sort(Comparator.comparingDouble((String k) -> -rel.get(k)).thenComparing(k -> k));
        return new ArrayList<>(keys.subList(0, n));
    }

    /** Every compatible combination of one from each list (two or three lists), as set keys, without repeats. */
    private static void addCombos(List<String> out, List<String> x, List<String> y, List<String> z, Fights f) {
        Set<String> seen = new HashSet<>(out);
        for (String a : x) {
            for (String b : y) {
                if (a.equals(b)) {
                    continue;
                }
                if (z == null) {
                    if (f.compatible(List.of(a, b))) {
                        String k = AtlasMath.setKey(List.of(a, b));
                        if (seen.add(k)) {
                            out.add(k);
                        }
                    }
                    continue;
                }
                for (String c : z) {
                    if (c.equals(a) || c.equals(b)) {
                        continue;
                    }
                    if (f.compatible(List.of(a, b, c))) {
                        String k = AtlasMath.setKey(List.of(a, b, c));
                        if (seen.add(k)) {
                            out.add(k);
                        }
                    }
                }
            }
        }
    }

    /** Random sets never measured: their real race against the prediction of each order. */
    private void validate(AtlasModel.MinuteResult mr, AtlasModel.Config c, Fights f, List<String> poolA, List<String> poolB,
                          List<String> topA, List<String> topB, long id, String tag) {
        Random rng = new Random(c.seed * 31 + (long) (mr.minute * 100));
        List<String> sets = new ArrayList<>();
        Set<String> seen = new HashSet<>(mr.races.keySet());
        int guard = 0;
        while (sets.size() < c.validation && guard++ < c.validation * 50) {
            // half among the most relevant, where the triples were measured (so the third order is judged too)
            boolean relevant = sets.size() % 2 == 1 && !topA.isEmpty();
            List<String> pa = relevant ? topA : poolA;
            List<String> pb = relevant ? topB : poolB;
            List<String> s = new ArrayList<>();
            int na = 1 + rng.nextInt(4);
            int nb = rng.nextInt(4);
            for (int i = 0; i < na && !pa.isEmpty(); i++) {
                s.add(pa.get(rng.nextInt(pa.size())));
            }
            for (int i = 0; i < nb && !pb.isEmpty(); i++) {
                s.add(pb.get(rng.nextInt(pb.size())));
            }
            List<String> uniq = new ArrayList<>(new LinkedHashSet<>(s));
            if (uniq.size() < 3 || !f.compatible(uniq)) {
                continue;
            }
            String k = AtlasMath.setKey(uniq);
            if (seen.add(k)) {
                sets.add(k);
            }
        }
        mr.validationRaces = f.measureApart(sets, id, tag + "validação");
        score(mr);
    }

    /** The validation's numbers on both scales and each order, and the scale the guide uses (the smaller error). */
    static void score(AtlasModel.MinuteResult mr) {
        mr.validation = new ArrayList<>();
        Map<String, Double> lg = AtlasMath.logits(mr.races);
        double lb = AtlasMath.logit(mr.base);
        for (int scale = 0; scale <= 1; scale++) {
            for (int o = 1; o <= 3; o++) {
                List<Double> actual = new ArrayList<>();
                List<Double> pred = new ArrayList<>();
                for (Map.Entry<String, Double> e : mr.validationRaces.entrySet()) {
                    Map<String, Double> w = new LinkedHashMap<>();
                    for (String x : e.getKey().split("\\|")) {
                        w.put(x, 1.0);
                    }
                    actual.add(e.getValue());
                    pred.add(scale == 0 ? AtlasMath.predict(mr.races, mr.base, w, o) : AtlasMath.predictLogit(lg, lb, w, o));
                }
                double mae = 0;
                for (int i = 0; i < actual.size(); i++) {
                    mae += Math.abs(actual.get(i) - pred.get(i)) / Math.max(1, actual.size());
                }
                mr.validation.add(new double[] {o, AtlasMath.correlation(actual, pred), mae, actual.size(), scale});
            }
        }
        fit(mr, lg, lb);
    }

    private static final double[] F1 = {1, 0.75, 0.5};
    private static final double[] F2 = {0, 0.25, 0.5, 1};
    private static final double[] F3 = {0, 0.25, 0.5, 1};

    /**
     * The scale and the factors per order that predict the validation best, by two-fold cross validation: each half of
     * the sets picks the factors that predict it best, judged on the other half; the error is the two halves' mean,
     * and the guide uses the factors that predict all the sets best.
     */
    static void fit(AtlasModel.MinuteResult mr, Map<String, Double> lg, double lb) {
        List<Map.Entry<String, Double>> sets = new ArrayList<>(mr.validationRaces.entrySet());
        if (sets.size() < 10) {
            return;
        }
        List<double[]> grid = new ArrayList<>();
        for (int scale = 0; scale <= 1; scale++) {
            for (double a : F1) {
                for (double b : F2) {
                    for (double c : F3) {
                        grid.add(new double[] {scale, a, b, c});
                    }
                }
            }
        }
        // each set's prediction for each choice, once
        double[][] pred = new double[grid.size()][sets.size()];
        for (int g = 0; g < grid.size(); g++) {
            double[] f = {grid.get(g)[1], grid.get(g)[2], grid.get(g)[3]};
            for (int i = 0; i < sets.size(); i++) {
                Map<String, Double> w = new LinkedHashMap<>();
                for (String x : sets.get(i).getKey().split("\\|")) {
                    w.put(x, 1.0);
                }
                pred[g][i] = grid.get(g)[0] == 0 ? AtlasMath.predict(mr.races, mr.base, w, f) : AtlasMath.predictLogit(lg, lb, w, f);
            }
        }
        double cv = 0;
        List<Double> cvActual = new ArrayList<>();
        List<Double> cvPred = new ArrayList<>();
        for (int fold = 0; fold < 2; fold++) {
            int bestG = best(pred, sets, fold, 1 - fold);
            double err = 0;
            int n = 0;
            for (int i = fold; i < sets.size(); i += 2) {
                err += Math.abs(pred[bestG][i] - sets.get(i).getValue());
                cvActual.add(sets.get(i).getValue());
                cvPred.add(pred[bestG][i]);
                n++;
            }
            cv += err / Math.max(1, n) / 2;
        }
        int all = best(pred, sets, -1, -1);
        mr.scale = grid.get(all)[0] == 0 ? "pontos" : "logit";
        mr.factors = new double[] {grid.get(all)[1], grid.get(all)[2], grid.get(all)[3]};
        mr.fitted = new double[] {cv, AtlasMath.correlation(cvActual, cvPred)};
    }

    /** The choice with the smallest error on the sets of one half ({@code half} 0 / 1 = even / odd sets; -1 = all). */
    private static int best(double[][] pred, List<Map.Entry<String, Double>> sets, int skip, int half) {
        int best = 0;
        double bestErr = Double.MAX_VALUE;
        for (int g = 0; g < pred.length; g++) {
            double err = 0;
            for (int i = 0; i < sets.size(); i++) {
                if (half >= 0 && i % 2 != half) {
                    continue;
                }
                err += Math.abs(pred[g][i] - sets.get(i).getValue());
            }
            if (err < bestErr - 1e-12) {
                best = g;
                bestErr = err;
            }
        }
        return best;
    }

    /**
     * Redoes the validation of a finished run (new sets, half among the most relevant), keeping its races: for runs
     * measured before the validation kept its sets. Runs on the calling thread.
     */
    public AtlasModel.Run revalidate(long id) {
        AtlasModel.Run run = find(id);
        if (run.result == null || running != null && running == id) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Essa execução não terminou.");
        }
        AtlasModel.Config c = run.config;
        BuildRepository.Build baseA = campaign.standardBuild(c.a);
        BuildRepository.Build baseB = campaign.standardBuild(c.b);
        for (AtlasModel.MinuteResult mr : run.result.minutes) {
            Fights f = new Fights(c, baseA, baseB, mr.minute, mr);
            List<String> poolA = top(mr, "A", c.top2d, false);
            List<String> poolB = top(mr, "B", c.top2d, false);
            validate(mr, c, f, poolA, poolB, top(mr, "A", c.top3d, true), top(mr, "B", c.top3d, true), id, "validação");
        }
        repo.finish(id, run.status, run.error, run.result);
        return find(id);
    }

    /** The fights of one minute: each side's sets prepared once, the fights in parallel by batches. */
    private final class Fights {
        final AtlasModel.Config c;
        final BuildRepository.Build baseA;
        final BuildRepository.Build baseB;
        final double minute;
        final AtlasModel.MinuteResult mr;
        final Map<String, AtlasModel.Condition> byKey = new LinkedHashMap<>();
        int fights;
        private final Map<String, Arena.Input> prepared = new LinkedHashMap<>();
        /** The base and the single conditions of each side: every pair across the sides reuses them, never dropped. */
        private final Map<String, Arena.Input> kept = new LinkedHashMap<>();

        Fights(AtlasModel.Config c, BuildRepository.Build baseA, BuildRepository.Build baseB, double minute, AtlasModel.MinuteResult mr) {
            this.c = c;
            this.baseA = baseA;
            this.baseB = baseB;
            this.minute = minute;
            this.mr = mr;
            mr.a.conditions.forEach(x -> byKey.put("A:" + x.key, x));
            mr.b.conditions.forEach(x -> byKey.put("B:" + x.key, x));
        }

        boolean compatible(Collection<String> keys) {
            Set<String> tags = new HashSet<>();
            for (String k : keys) {
                AtlasModel.Condition x = byKey.get(k);
                if (x == null) {
                    return false;
                }
                for (String t : x.exclusive) {
                    if (!tags.add(k.substring(0, 1) + "|" + t)) {
                        return false;
                    }
                }
            }
            return true;
        }

        /** Measures the sets not measured yet, into the minute's races. */
        void measure(List<String> sets, long id, String stage) {
            List<String> todo = new ArrayList<>();
            for (String s : sets) {
                if (!mr.races.containsKey(s)) {
                    todo.add(s);
                }
            }
            Map<String, double[]> got = run(todo, id, stage, true);
            got.forEach((k, v) -> {
                mr.races.put(k, v[0]);
                if (mr.teamA != null && !Double.isNaN(v[1])) {
                    mr.teamA.races.put(k, v[1]);
                }
                if (mr.teamB != null && !Double.isNaN(v[2])) {
                    mr.teamB.races.put(k, v[2]);
                }
            });
        }

        /** Measures sets kept apart from the races (the validation: the prediction must not see them; duel only). */
        Map<String, Double> measureApart(List<String> sets, long id, String stage) {
            Map<String, Double> out = new LinkedHashMap<>();
            run(sets, id, stage, false).forEach((k, v) -> out.put(k, v[0]));
            return out;
        }

        private Arena.Input[] carry;

        private Map<String, double[]> run(List<String> todo, long id, String stage, boolean team) {
            if (team && carry == null) {
                carry = carries(mr);
            }
            Arena.Input[] cs = team ? carry : new Arena.Input[] {null, null};
            Map<String, double[]> out = new LinkedHashMap<>();
            for (int from = 0; from < todo.size() && !cancel; from += BATCH) {
                List<String> batch = todo.subList(from, Math.min(todo.size(), from + BATCH));
                List<Callable<double[]>> jobs = new ArrayList<>();
                long p0 = System.nanoTime();
                for (String set : batch) {
                    Arena.Input a = input(set, "A");
                    Arena.Input b = input(set, "B");
                    jobs.add(() -> {
                        double[] t = teamRaces(a, b, cs, c);
                        return new double[] {race(a, b), t[0], t[1]};
                    });
                }
                long p1 = System.nanoTime();
                List<double[]> done = ArenaService.parallel(jobs);
                mr.prepareSeconds += (p1 - p0) / 1e9;
                mr.fightSeconds += (System.nanoTime() - p1) / 1e9;
                for (int i = 0; i < batch.size(); i++) {
                    out.put(batch.get(i), done.get(i));
                }
                fights += batch.size() * Math.max(1, c.starts);
                repo.progress(id, "rodando", stage, Math.min(todo.size(), from + BATCH), todo.size());
                if (prepared.size() > 4000) {
                    prepared.clear();
                }
            }
            return out;
        }

        /** The side's fighter for the set's conditions of that side, prepared once (on this thread). */
        private Arena.Input input(String set, String side) {
            List<AtlasModel.Condition> mine = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            if (!set.isEmpty()) {
                for (String k : set.split("\\|")) {
                    if (k.startsWith(side + ":")) {
                        mine.add(byKey.get(k));
                        keys.add(k);
                    }
                }
            }
            String key = side + "#" + String.join("|", keys);
            Map<String, Arena.Input> cache = keys.size() <= 1 ? kept : prepared;
            Arena.Input in = cache.get(key);
            if (in == null) {
                ArenaSetup.Slot me = slot("A".equals(side) ? baseA : baseB, minute, mine, "A".equals(side) ? 0 : 1, brainOf(mr, side));
                ArenaSetup.Slot dummy = new ArenaSetup.Slot();   // only to prepare this side: a ragdoll is cheap
                dummy.team = "A".equals(side) ? 1 : 0;
                dummy.dummy = new ArenaModel.Dummy();
                ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
                sc.fighters = "A".equals(side) ? List.of(me, dummy) : List.of(dummy, me);
                List<Arena.Input> ins = arena.prepareSlots(sc);
                in = ins.get("A".equals(side) ? 0 : 1);
                cache.put(key, in);
            }
            return in;
        }

        private double race(Arena.Input a, Arena.Input b) {
            double sum = 0;
            for (double r : races(a, b, c, c.starts)) {
                sum += r;
            }
            return sum / Math.max(1, c.starts);
        }
    }

    /**
     * Side A's race in each of n starts. The first seven pair each distance with its lateral offset; after them every
     * round of seven shifts the offsets by one, so up to 49 starts are all different (the first seven never change).
     */
    private List<Double> races(Arena.Input a, Arena.Input b, AtlasModel.Config c, int starts) {
        List<Double> out = new ArrayList<>();
        int n = Math.max(1, starts);
        for (int k = 0; k < n; k++) {
            out.add(raceAt(a, b, c, k));
        }
        return out;
    }

    /** Side A's race in start k alone. */
    private double raceAt(Arena.Input a, Arena.Input b, AtlasModel.Config c, int k) {
        Arena.Input x = a.copy();
        Arena.Input y = b.copy();
        x.x = 4600;
        x.y = 0;
        y.x = 4600 + DISTANCES[k % DISTANCES.length];
        y.y = LATERAL[(k + k / DISTANCES.length) % LATERAL.length];
        x.healthTrail = true;
        y.healthTrail = true;
        EffectModel.Measures m = new EffectModel.Measures();
        EffectTestService.race(m, arena.runPlain(List.of(x, y), c.duration), 0, 1, 0);
        return m.race;
    }

    /** Starts of each real fight of the improvement by fights (the first twelve of the confirmation's). */
    private static final int IMPROVE_STARTS = 12;
    /** The model's best swaps fought for real per slot. */
    private static final int IMPROVE_CANDIDATES = 4;

    /**
     * Improves one side's assembled build by real fights: the two builds are assembled jointly from what is fixed;
     * then, slot by slot (never a fixed item; boots for boots), the model's best swaps are fought for real against the
     * other side's build and the one with the best real race stays, while it gains a point or more. Every build fought
     * joins the run's whole builds and the model is fitted again: the model proposes, the fights decide.
     */
    public AtlasModel.Improvement improveByFights(long id, AtlasModel.GuideRequest q) {
        synchronized (this) {
            if (running != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "O atlas está rodando uma execução: espere ou cancele.");
            }
            running = id;
            cancel = false;
        }
        try {
            AtlasModel.Run run = find(id);
            AtlasModel.MinuteResult mr = minuteOf(run, q.minute);
            if (mr.model == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Meça as builds inteiras antes (aba Validação).");
            }
            prime(mr);
            AtlasModel.Config c = run.config;
            BuildRepository.Build baseA = campaign.standardBuild(c.a);
            BuildRepository.Build baseB = campaign.standardBuild(c.b);
            String side = "B".equals(q.side) ? "B" : "A";
            AtlasModel.Fixed[] p = joint(mr, q.a, q.b, 0, new AtlasModel.SideGuide(), new AtlasModel.SideGuide());
            AtlasModel.Fixed mine = copy("A".equals(side) ? p[0] : p[1]);
            AtlasModel.Fixed theirs = "A".equals(side) ? p[1] : p[0];
            AtlasModel.Fixed fixedMine = "A".equals(side) ? q.a : q.b;
            Set<Long> fixed = new HashSet<>(fixedMine.items == null ? List.of() : fixedMine.items);
            AtlasModel.Improvement out = new AtlasModel.Improvement();
            out.side = side;
            out.champion = ("A".equals(side) ? mr.a : mr.b).champion;
            out.start = copy(mine);
            out.against = theirs;
            List<AtlasModel.BuildSample> fought = new ArrayList<>();
            out.startPredicted = view(side, predictPair(mr, side, mine, theirs));
            double cur = real(c, mr, baseA, baseB, side, mine, theirs, fought);
            out.startReal = cur;
            for (int pass = 0; pass < 2; pass++) {
                boolean changed = false;
                for (int i = 0; i < mine.items.size(); i++) {
                    Long old = mine.items.get(i);
                    if (fixed.contains(old)) {
                        continue;
                    }
                    ItemDef oi = catalog.item(old);
                    boolean boots = oi != null && oi.boots();
                    List<Long> others = new ArrayList<>(mine.items);
                    others.remove(i);
                    // the model's best swaps for this slot
                    List<double[]> cands = new ArrayList<>();
                    for (ItemDef it : catalog.buyable()) {
                        if (it.id == old || mine.items.contains(it.id) || it.boots() != boots || !itemFits(it, others)) {
                            continue;
                        }
                        mine.items.set(i, it.id);
                        cands.add(new double[] {it.id, view(side, predictPair(mr, side, mine, theirs))});
                    }
                    mine.items.set(i, old);
                    cands.sort(Comparator.comparingDouble((double[] x) -> -x[1]).thenComparingDouble(x -> x[0]));
                    Long bestId = null;
                    double bestReal = cur;
                    for (int k = 0; k < Math.min(IMPROVE_CANDIDATES, cands.size()); k++) {
                        long cand = (long) cands.get(k)[0];
                        mine.items.set(i, cand);
                        double r = real(c, mr, baseA, baseB, side, mine, theirs, fought);
                        if (r > bestReal + 1) {
                            bestReal = r;
                            bestId = cand;
                        }
                    }
                    mine.items.set(i, bestId != null ? bestId : old);
                    if (bestId != null) {
                        AtlasModel.Step st = new AtlasModel.Step();
                        st.from = oi == null ? String.valueOf(old) : oi.name;
                        st.to = catalog.item(bestId).name;
                        st.before = cur;
                        st.after = bestReal;
                        out.steps.add(st);
                        cur = bestReal;
                        changed = true;
                    }
                }
                if (!changed) {
                    break;
                }
            }
            out.build = mine;
            out.names = new ArrayList<>();
            for (Long it : mine.items) {
                ItemDef d = catalog.item(it);
                out.names.add(d == null ? String.valueOf(it) : d.name);
            }
            // the final build confirmed with the confirmation's starts
            AtlasModel.BuildSample last = sample(side, mine, theirs);
            ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
            sc.fighters = List.of(fixedSlot(baseA, mr, last.a, 0), fixedSlot(baseB, mr, last.b, 1));
            List<Arena.Input> ins = arena.prepareSlots(sc);
            List<Double> rs = races(ins.get(0), ins.get(1), c, Math.max(CONFIRM_STARTS, c.starts));
            double mean = 0;
            for (double r : rs) {
                mean += r / rs.size();
            }
            double var = 0;
            for (double r : rs) {
                var += (r - mean) * (r - mean) / Math.max(1, rs.size() - 1);
            }
            out.endReal = view(side, mean);
            out.endMargin = 1.96 * Math.sqrt(var / rs.size());
            out.fights = fought.size() * IMPROVE_STARTS + rs.size();
            // what was fought teaches the model
            mr.builds.addAll(fought);
            fitBuilds(mr);
            out.endPredicted = view(side, predictPair(mr, side, mine, theirs));
            out.learned = fought.size();
            repo.finish(id, run.status, run.error, run.result);
            return out;
        } finally {
            synchronized (this) {
                running = null;
            }
            kick();
        }
    }

    /** Side A's predicted race of a side's build against the other's. */
    private double predictPair(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed mine, AtlasModel.Fixed theirs) {
        String other = "A".equals(side) ? "B" : "A";
        return predict(mr, weights(mr, side, mine), weights(mr, other, theirs), 0);
    }

    private static AtlasModel.BuildSample sample(String side, AtlasModel.Fixed mine, AtlasModel.Fixed theirs) {
        AtlasModel.BuildSample s = new AtlasModel.BuildSample();
        s.kind = "real";
        s.a = copy("A".equals(side) ? mine : theirs);
        s.b = copy("A".equals(side) ? theirs : mine);
        return s;
    }

    /** A side's real race (its view) of its build against the other's, over the improvement's starts; kept as a sample. */
    private double real(AtlasModel.Config c, AtlasModel.MinuteResult mr, BuildRepository.Build baseA, BuildRepository.Build baseB,
                        String side, AtlasModel.Fixed mine, AtlasModel.Fixed theirs, List<AtlasModel.BuildSample> fought) {
        AtlasModel.BuildSample s = sample(side, mine, theirs);
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = List.of(fixedSlot(baseA, mr, s.a, 0), fixedSlot(baseB, mr, s.b, 1));
        List<Arena.Input> ins = arena.prepareSlots(sc);
        List<Callable<Double>> jobs = new ArrayList<>();
        for (int k = 0; k < IMPROVE_STARTS; k++) {
            final int start = k;
            jobs.add(() -> raceAt(ins.get(0), ins.get(1), c, start));
        }
        double sum = 0;
        for (double r : ArenaService.parallel(jobs)) {
            sum += r;
        }
        s.race = sum / IMPROVE_STARTS;
        fought.add(s);
        return view(side, s.race);
    }


    /** A side's slot: its base build at the minute, holding exactly the conditions' items, runes and spell swapped in. */
    ArenaSetup.Slot slot(BuildRepository.Build base, double minute, List<AtlasModel.Condition> conds, int team, String brain) {
        BuildRepository.Build b = AtlasRepository.read(AtlasRepository.write(base), BuildRepository.Build.class);
        b.id = null;
        ArenaSetup.Slot s = new ArenaSetup.Slot();
        s.team = team;
        s.minute = minute;
        s.brain = brain == null ? ArenaService.STAND : brain;
        s.holdItems = new ArrayList<>();
        s.extraItems = new ArrayList<>();
        Map<Long, ItemEdit> edits = new LinkedHashMap<>();
        for (AtlasModel.Condition c : conds) {
            switch (c.source) {
                case "status":
                    s.extraItems.add(AtlasCatalog.statItem(c));
                    break;
                case "passiva":
                    s.holdItems.add(c.itemId);
                    edits.put(c.itemId, catalog.passiveOnly(c.itemId));
                    break;
                case "fundamental":
                    page(b).keystone = c.rune;
                    break;
                case "runa":
                    swapRune(page(b), c);
                    break;
                case "feitico":
                    swapSpell(b, c.spell);
                    break;
                default:
                    break;
            }
        }
        s.edits = edits.isEmpty() ? null : edits;
        s.build = b;
        return s;
    }

    private static BuildRepository.RunePage page(BuildRepository.Build b) {
        if (b.runePage == null) {
            b.runePage = new BuildRepository.RunePage();
        }
        return b.runePage;
    }

    /** A rune in its row of the primary tree, or in the secondary slot (its tree becomes the secondary). */
    static void swapRune(BuildRepository.RunePage p, AtlasModel.Condition c) {
        if (c.tree != null && c.tree.equals(p.primary) && c.row != null && c.row >= 1) {
            while (p.primaryRunes.size() < c.row) {
                p.primaryRunes.add(null);
            }
            p.primaryRunes.set(c.row - 1, c.rune);
        } else {
            p.secondary = c.tree;
            p.secondaryRune = c.rune;
        }
    }

    /** The spell takes the place of the one that is not Flash (or is added). */
    static void swapSpell(BuildRepository.Build b, String spell) {
        List<String> s = new ArrayList<>(b.spells == null ? List.of() : b.spells);
        int i = -1;
        for (int k = 0; k < s.size(); k++) {
            if (!"Flash".equals(s.get(k))) {
                i = k;
            }
        }
        if (i >= 0) {
            s.set(i, spell);
        } else {
            s.add(spell);
        }
        b.spells = s;
    }

    // ------------------------------------------------------------------ whole builds

    /**
     * Whole builds fought for real: half drawn from the whole shop, half among the empty guide's best items per gold
     * (where the guide works), with close sizes on both sides and sometimes a keystone, a rune or a spell swapped; then
     * the model of whole builds is fitted on them. Returns the fights.
     */
    private int measureBuilds(long id, AtlasModel.Config c, AtlasModel.MinuteResult mr, BuildRepository.Build baseA,
                              BuildRepository.Build baseB, String tag) {
        Random rng = new Random(c.seed * 131 + (long) (mr.minute * 100) + 7);
        prime(mr);
        AtlasModel.BuildModel keep = mr.model;
        mr.model = null;   // the guided pool comes from the notes, not from an earlier model
        List<ItemDef> shop = catalog.buyable();
        List<ItemDef> bestA = guided(mr, "A", shop);
        List<ItemDef> bestB = guided(mr, "B", shop);
        mr.model = keep;
        List<AtlasModel.BuildSample> todo = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int guard = 0;
        while (todo.size() < c.builds && guard++ < c.builds * 20) {
            boolean guidedKind = todo.size() % 2 == 1;
            int ka = 1 + rng.nextInt(5);
            int kb = Math.max(1, Math.min(5, ka + rng.nextInt(3) - 1));
            AtlasModel.BuildSample s = new AtlasModel.BuildSample();
            s.kind = guidedKind ? "guiada" : "sorteada";
            s.a = draw(rng, guidedKind ? bestA : shop, shop, ka, mr, "A", guidedKind);
            s.b = draw(rng, guidedKind ? bestB : shop, shop, kb, mr, "B", guidedKind);
            if (seen.add(AtlasRepository.write(s.a) + "/" + AtlasRepository.write(s.b))) {
                todo.add(s);
            }
        }
        int fights = fight(id, c, mr, baseA, baseB, todo, tag + "builds inteiras");
        if (cancel) {
            return fights;
        }
        mr.builds = new ArrayList<>(todo);
        mr.refinement = new ArrayList<>();
        fitBuilds(mr);
        fights += refine(id, c, mr, baseA, baseB, tag);
        return fights;
    }

    /** Fights the samples (each its real race, the mean over the run's starts). Returns the fights. */
    private int fight(long id, AtlasModel.Config c, AtlasModel.MinuteResult mr, BuildRepository.Build baseA,
                      BuildRepository.Build baseB, List<AtlasModel.BuildSample> todo, String stage) {
        int fights = 0;
        for (int from = 0; from < todo.size() && !cancel; from += BATCH) {
            List<AtlasModel.BuildSample> batch = todo.subList(from, Math.min(todo.size(), from + BATCH));
            List<Callable<double[]>> jobs = new ArrayList<>();
            long p0 = System.nanoTime();
            Arena.Input[] cs = carries(mr);
            for (AtlasModel.BuildSample s : batch) {
                ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
                sc.fighters = List.of(fixedSlot(baseA, mr, s.a, 0), fixedSlot(baseB, mr, s.b, 1));
                List<Arena.Input> ins = arena.prepareSlots(sc);
                jobs.add(() -> {
                    List<Double> r = races(ins.get(0), ins.get(1), c, c.starts);
                    double sum = 0;
                    for (double v : r) {
                        sum += v;
                    }
                    double[] t = teamRaces(ins.get(0), ins.get(1), cs, c);
                    return new double[] {sum / r.size(), t[0], t[1]};
                });
            }
            long p1 = System.nanoTime();
            List<double[]> done = ArenaService.parallel(jobs);
            mr.prepareSeconds += (p1 - p0) / 1e9;
            mr.fightSeconds += (System.nanoTime() - p1) / 1e9;
            for (int i = 0; i < batch.size(); i++) {
                batch.get(i).race = done.get(i)[0];
                batch.get(i).teamA = Double.isNaN(done.get(i)[1]) ? null : done.get(i)[1];
                batch.get(i).teamB = Double.isNaN(done.get(i)[2]) ? null : done.get(i)[2];
            }
            fights += batch.size() * Math.max(1, c.starts);
            repo.progress(id, "rodando", stage, Math.min(todo.size(), from + BATCH), todo.size());
        }
        return fights;
    }

    /**
     * Refinement: rounds of the guide's own builds. Each round assembles the two builds jointly from nothing fixed and
     * from random first items (the guided pools), adds neighbours (one item swapped on one side, a side without its
     * rune page), predicts them with the current model, fights them, records how far the prediction was, and fits the
     * model again with them. Returns the fights.
     */
    private int refine(long id, AtlasModel.Config c, AtlasModel.MinuteResult mr, BuildRepository.Build baseA,
                       BuildRepository.Build baseB, String tag) {
        if (mr.model == null || c.refineRounds <= 0 || c.refineBuilds <= 0) {
            return 0;
        }
        int fights = 0;
        List<ItemDef> shop = catalog.buyable();
        prime(mr);
        AtlasModel.BuildModel keep = mr.model;
        mr.model = null;
        List<ItemDef> poolA = guided(mr, "A", shop);
        List<ItemDef> poolB = guided(mr, "B", shop);
        mr.model = keep;
        Set<String> seen = new HashSet<>();
        for (AtlasModel.BuildSample s : mr.builds) {
            seen.add(AtlasRepository.write(s.a) + "/" + AtlasRepository.write(s.b));
        }
        int done = mr.refinement.size();
        for (int round = 0; round < c.refineRounds && !cancel; round++) {
            Random rng = new Random(c.seed * 977 + (long) (mr.minute * 100) + 31L * (done + round));
            prime(mr);
            List<AtlasModel.BuildSample> todo = new ArrayList<>();
            for (int ctx = 0; todo.size() < c.refineBuilds && ctx < c.refineBuilds; ctx++) {
                AtlasModel.Fixed fa = new AtlasModel.Fixed();
                AtlasModel.Fixed fb = new AtlasModel.Fixed();
                if (ctx > 0) {
                    fa.items.add(pick(rng, poolA, fa).id);
                    fb.items.add(pick(rng, poolB, fb).id);
                }
                AtlasModel.Fixed[] p = joint(mr, fa, fb, 0, new AtlasModel.SideGuide(), new AtlasModel.SideGuide());
                List<AtlasModel.Fixed[]> pairs = new ArrayList<>();
                pairs.add(p);
                pairs.add(new AtlasModel.Fixed[] {swap(rng, p[0], poolA, fa), p[1]});
                pairs.add(new AtlasModel.Fixed[] {p[0], swap(rng, p[1], poolB, fb)});
                pairs.add(new AtlasModel.Fixed[] {rng.nextBoolean() ? itemsOnly(p[0]) : p[0], rng.nextBoolean() ? p[1] : itemsOnly(p[1])});
                for (AtlasModel.Fixed[] x : pairs) {
                    if (todo.size() >= c.refineBuilds) {
                        break;
                    }
                    if (seen.add(AtlasRepository.write(x[0]) + "/" + AtlasRepository.write(x[1]))) {
                        AtlasModel.BuildSample s = new AtlasModel.BuildSample();
                        s.kind = "refino";
                        s.a = x[0];
                        s.b = x[1];
                        todo.add(s);
                    }
                }
                repo.progress(id, "rodando", tag + "refino " + (done + round + 1) + ": montando builds", todo.size(), c.refineBuilds);
            }
            List<Double> pred = new ArrayList<>();
            for (AtlasModel.BuildSample s : todo) {
                pred.add(predict(mr, weights(mr, "A", s.a), weights(mr, "B", s.b), 0));
            }
            fights += fight(id, c, mr, baseA, baseB, todo, tag + "refino " + (done + round + 1) + ": lutando");
            if (cancel) {
                break;
            }
            List<Double> real = new ArrayList<>();
            double mae = 0;
            double bias = 0;
            for (int i = 0; i < todo.size(); i++) {
                real.add(todo.get(i).race);
                mae += Math.abs(pred.get(i) - todo.get(i).race) / todo.size();
                bias += (pred.get(i) - todo.get(i).race) / todo.size();
            }
            mr.refinement.add(new double[] {done + round + 1, todo.size(), mae, bias, AtlasMath.correlation(real, pred)});
            mr.builds.addAll(todo);
            fitBuilds(mr);
        }
        return fights;
    }

    /** A random item of the pool that is not boots and goes with what the build holds. */
    private ItemDef pick(Random rng, List<ItemDef> pool, AtlasModel.Fixed f) {
        for (int i = 0; i < 50; i++) {
            ItemDef it = pool.get(rng.nextInt(pool.size()));
            if (!it.boots() && !f.items.contains(it.id) && itemFits(it, f.items)) {
                return it;
            }
        }
        return pool.get(0);
    }

    /** The build with one item it chose (not one fixed) swapped for another of the pool. */
    private AtlasModel.Fixed swap(Random rng, AtlasModel.Fixed b, List<ItemDef> pool, AtlasModel.Fixed fixed) {
        AtlasModel.Fixed out = copy(b);
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < out.items.size(); i++) {
            ItemDef it = catalog.item(out.items.get(i));
            if (!fixed.items.contains(out.items.get(i)) && it != null && !it.boots()) {
                free.add(i);
            }
        }
        if (free.isEmpty()) {
            return out;
        }
        int at = free.get(rng.nextInt(free.size()));
        out.items.remove(at);
        out.items.add(at, pick(rng, pool, out).id);
        return out;
    }

    /** The build without its rune page and spell (the base's). */
    private static AtlasModel.Fixed itemsOnly(AtlasModel.Fixed b) {
        AtlasModel.Fixed out = copy(b);
        out.keystone = null;
        out.runes = new ArrayList<>();
        out.spell = null;
        return out;
    }

    private static AtlasModel.Fixed copy(AtlasModel.Fixed b) {
        AtlasModel.Fixed out = new AtlasModel.Fixed();
        out.items.addAll(b.items);
        out.keystone = b.keystone;
        out.runes.addAll(b.runes);
        out.spell = b.spell;
        out.conditions.addAll(b.conditions);
        return out;
    }


    /** The empty guide's 30 best items per gold and 3 best boots of a side (the notes with the validation's factors). */
    private List<ItemDef> guided(AtlasModel.MinuteResult mr, String side, List<ItemDef> shop) {
        AtlasModel.Fixed none = new AtlasModel.Fixed();
        List<AtlasModel.Option> opts = new ArrayList<>();
        for (ItemDef it : shop) {
            opts.add(itemOption(mr, side, none, Map.of(), Map.of(), 0, it));
        }
        opts.sort(Comparator.comparingDouble((AtlasModel.Option o) -> -(o.perThousand == null ? o.gain : o.perThousand))
                .thenComparing(o -> o.name));
        List<ItemDef> out = new ArrayList<>();
        int items = 0;
        int boots = 0;
        for (AtlasModel.Option o : opts) {
            ItemDef it = catalog.item(o.itemId);
            if (it.boots() ? boots++ < 3 : items++ < 30) {
                out.add(it);
            }
        }
        return out;
    }

    /**
     * A random build: k items of the pool that go together and boots most of the time. Drawn from the whole shop it
     * sometimes swaps one keystone, one rune or the spell; guided it takes a page like the guide's, among the side's best
     * by their notes: often a keystone and the spell, and up to four runes that go together.
     */
    private AtlasModel.Fixed draw(Random rng, List<ItemDef> pool, List<ItemDef> shop, int k, AtlasModel.MinuteResult mr,
                                  String sideKey, boolean page) {
        AtlasModel.Side side = "A".equals(sideKey) ? mr.a : mr.b;
        List<ItemDef> items = new ArrayList<>();
        List<ItemDef> boots = new ArrayList<>();
        for (ItemDef it : pool) {
            (it.boots() ? boots : items).add(it);
        }
        if (boots.isEmpty()) {
            shop.stream().filter(ItemDef::boots).forEach(boots::add);
        }
        AtlasModel.Fixed f = new AtlasModel.Fixed();
        int guard = 0;
        while (f.items.size() < k && guard++ < 200 && !items.isEmpty()) {
            ItemDef it = items.get(rng.nextInt(items.size()));
            if (!f.items.contains(it.id) && itemFits(it, f.items)) {
                f.items.add(it.id);
            }
        }
        if (rng.nextDouble() < 0.7 && !boots.isEmpty()) {
            ItemDef b = boots.get(rng.nextInt(boots.size()));
            if (itemFits(b, f.items)) {
                f.items.add(b.id);
            }
        }
        List<AtlasModel.Condition> keystones = new ArrayList<>();
        List<AtlasModel.Condition> runes = new ArrayList<>();
        List<AtlasModel.Condition> spells = new ArrayList<>();
        for (AtlasModel.Condition c : side.conditions) {
            if ("fundamental".equals(c.source)) {
                keystones.add(c);
            } else if ("runa".equals(c.source)) {
                runes.add(c);
            } else if ("feitico".equals(c.source)) {
                spells.add(c);
            }
        }
        if (page) {
            keystones = best(mr, sideKey, keystones, 4);
            runes = best(mr, sideKey, runes, 8);
            spells = best(mr, sideKey, spells, 3);
        }
        double chance = page ? 0.6 : 0.25;
        if (rng.nextDouble() < chance && !keystones.isEmpty()) {
            f.keystone = keystones.get(rng.nextInt(keystones.size())).rune;
        }
        int nRunes = page ? rng.nextInt(5) : rng.nextDouble() < 0.25 ? 1 : 0;
        Set<String> tags = new HashSet<>();
        for (int i = 0; i < 20 && f.runes.size() < nRunes && !runes.isEmpty(); i++) {
            AtlasModel.Condition r = runes.get(rng.nextInt(runes.size()));
            if (!f.runes.contains(r.rune) && r.exclusive.stream().noneMatch(tags::contains)) {
                f.runes.add(r.rune);
                tags.addAll(r.exclusive);
            }
        }
        if (rng.nextDouble() < chance && !spells.isEmpty()) {
            f.spell = spells.get(rng.nextInt(spells.size())).spell;
        }
        return f;
    }

    /** The n conditions with the best notes for their side (its own view). */
    private static List<AtlasModel.Condition> best(AtlasModel.MinuteResult mr, String side, List<AtlasModel.Condition> l, int n) {
        List<AtlasModel.Condition> out = new ArrayList<>(l);
        out.sort(Comparator.comparingDouble((AtlasModel.Condition c) -> {
            Double v = AtlasMath.note1(mr.races, mr.base, side + ":" + c.key);
            return v == null ? 1e9 : "A".equals(side) ? -v : v;
        }).thenComparing(c -> c.key));
        return new ArrayList<>(out.subList(0, Math.min(n, out.size())));
    }

    /** The model of whole builds on the measured ones, and each condition's mean gain inside them. */
    void fitBuilds(AtlasModel.MinuteResult mr) {
        List<Map<String, Double>> ws = new ArrayList<>();
        List<Double> ys = new ArrayList<>();
        for (AtlasModel.BuildSample s : mr.builds) {
            Map<String, Double> all = weights(mr, "A", s.a);
            all.putAll(weights(mr, "B", s.b));
            ws.add(all);
            ys.add(s.race);
        }
        mr.model = fitModel(mr, ws, ys);
        prime(mr);
        mr.inBuilds = inBuilds(mr, ws);
        for (String side : List.of("A", "B")) {
            AtlasModel.MinuteResult t = "A".equals(side) ? mr.teamA : mr.teamB;
            if (t == null) {
                continue;
            }
            List<Map<String, Double>> tw = new ArrayList<>();
            List<Double> ty = new ArrayList<>();
            for (int i = 0; i < mr.builds.size(); i++) {
                Double v = "A".equals(side) ? mr.builds.get(i).teamA : mr.builds.get(i).teamB;
                if (v != null) {
                    tw.add(ws.get(i));
                    ty.add(v);
                }
            }
            t.model = fitModel(t, tw, ty);
            prime(t);
        }
    }

    /** Penalties on the conditions' corrections tried by the cross validation (-1 = no corrections). */
    private static final double[] LAMBDAS = {-1, 300, 100, 30, 10, 3};
    /** The small penalty on the four global coefficients. */
    private static final double GLOBAL_PENALTY = 0.5;
    private static final int FOLDS = 5;

    /**
     * Ridge regression of the measured builds' log-odds on the four terms and the conditions' weights, its penalty
     * picked by five-fold cross validation on the error in points; the errors of the other predictions next to it.
     */
    static AtlasModel.BuildModel fitModel(AtlasModel.MinuteResult mr, List<Map<String, Double>> ws, List<Double> ys) {
        int n = ws.size();
        if (n < 20) {
            return null;
        }
        Map<String, Double> lg = AtlasMath.logits(mr.races);
        double lb = AtlasMath.logit(mr.base);
        java.util.TreeSet<String> keySet = new java.util.TreeSet<>();
        ws.forEach(w -> keySet.addAll(w.keySet()));
        List<String> keys = new ArrayList<>(keySet);
        Map<String, Integer> col = new java.util.HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            col.put(keys.get(i), 4 + i);
        }
        double[][] x = new double[n][4 + keys.size()];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            double[] t = AtlasMath.terms(lg, lb, ws.get(i));
            System.arraycopy(t, 0, x[i], 0, 4);
            for (Map.Entry<String, Double> e : ws.get(i).entrySet()) {
                x[i][col.get(e.getKey())] = e.getValue();
            }
            y[i] = AtlasMath.logit(Math.max(1, Math.min(99, ys.get(i)))) - lb;
        }
        double best = Double.MAX_VALUE;
        double bestLambda = -1;
        double[] bestPred = null;
        for (double lambda : LAMBDAS) {
            int p = lambda < 0 ? 4 : 4 + keys.size();
            double[] pred = new double[n];
            for (int fold = 0; fold < FOLDS; fold++) {
                List<double[]> tx = new ArrayList<>();
                List<Double> ty = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    if (i % FOLDS != fold) {
                        tx.add(java.util.Arrays.copyOf(x[i], p));
                        ty.add(y[i]);
                    }
                }
                double[] beta = AtlasMath.ridge(tx.toArray(new double[0][]), ty.stream().mapToDouble(Double::doubleValue).toArray(),
                        penalty(p, lambda));
                for (int i = fold; i < n; i += FOLDS) {
                    pred[i] = AtlasMath.expit(lb + dot(x[i], beta));
                }
            }
            double mae = 0;
            for (int i = 0; i < n; i++) {
                mae += Math.abs(pred[i] - ys.get(i)) / n;
            }
            if (mae < best - 1e-9) {
                best = mae;
                bestLambda = lambda;
                bestPred = pred;
            }
        }
        int p = bestLambda < 0 ? 4 : 4 + keys.size();
        double[][] xs = new double[n][];
        for (int i = 0; i < n; i++) {
            xs[i] = java.util.Arrays.copyOf(x[i], p);
        }
        double[] beta = AtlasMath.ridge(xs, y, penalty(p, bestLambda));
        AtlasModel.BuildModel m = new AtlasModel.BuildModel();
        m.coef = java.util.Arrays.copyOf(beta, 4);
        for (int i = 4; i < p; i++) {
            if (Math.abs(beta[i]) > 1e-9) {
                m.theta.put(keys.get(i - 4), beta[i]);
            }
        }
        m.lambda = bestLambda < 0 ? null : bestLambda;
        m.samples = n;
        m.errors.put("modelo", new double[] {best, AtlasMath.correlation(ys, toList(bestPred))});
        // the other predictions, on the same builds
        double[] base = new double[n];
        double[] one = new double[n];
        double[] whole = new double[n];
        double[] fitted = new double[n];
        for (int i = 0; i < n; i++) {
            base[i] = mr.base;
            one[i] = AtlasMath.predictLogit(lg, lb, ws.get(i), 1);
            whole[i] = AtlasMath.predictLogit(lg, lb, ws.get(i), 3);
            if (mr.factors != null) {
                fitted[i] = "pontos".equals(mr.scale) ? AtlasMath.predict(mr.races, mr.base, ws.get(i), mr.factors)
                        : AtlasMath.predictLogit(lg, lb, ws.get(i), mr.factors);
            }
        }
        m.errors.put("base", errors(base, ys));
        m.errors.put("notas", errors(one, ys));
        m.errors.put("inteiras", errors(whole, ys));
        if (mr.factors != null) {
            m.errors.put("fatores", errors(fitted, ys));
        }
        return m;
    }

    private static double[] penalty(int p, double lambda) {
        double[] pen = new double[p];
        for (int i = 0; i < p; i++) {
            pen[i] = i < 4 ? GLOBAL_PENALTY : lambda;
        }
        return pen;
    }

    private static double dot(double[] x, double[] beta) {
        double s = 0;
        for (int i = 0; i < beta.length; i++) {
            s += x[i] * beta[i];
        }
        return s;
    }

    private static List<Double> toList(double[] v) {
        List<Double> out = new ArrayList<>();
        for (double d : v) {
            out.add(d);
        }
        return out;
    }

    private static double[] errors(double[] pred, List<Double> ys) {
        double mae = 0;
        for (int i = 0; i < pred.length; i++) {
            mae += Math.abs(pred[i] - ys.get(i)) / pred.length;
        }
        return new double[] {mae, AtlasMath.correlation(ys, toList(pred))};
    }

    /** Each status and passive condition's mean gain over the measured builds, in its side's view. */
    static Map<String, Double> inBuilds(AtlasModel.MinuteResult mr, List<Map<String, Double>> ws) {
        Map<String, Double> sum = new LinkedHashMap<>();
        if (ws.isEmpty()) {
            return sum;
        }
        for (Map<String, Double> w : ws) {
            double raw = raw(mr, w);
            for (String side : List.of("A", "B")) {
                for (AtlasModel.Condition c : ("A".equals(side) ? mr.a : mr.b).conditions) {
                    if ("status".equals(c.source) || "passiva".equals(c.source)) {
                        String k = side + ":" + c.key;
                        sum.merge(k, gain(mr, w, raw, k, "status".equals(c.source)), Double::sum);
                    }
                }
            }
        }
        sum.replaceAll((k, v) -> v / ws.size());
        return sum;
    }

    /** The run's own scale for the readings (the model, when there is one, is on log-odds). */
    static void prime(AtlasModel.MinuteResult mr) {
        mr.useLogit = !"pontos".equals(mr.scale);
        mr.logits = AtlasMath.logits(mr.races);
        for (AtlasModel.MinuteResult t : teams(mr)) {
            prime(t);
        }
    }

    /** A set's prediction before the scale's last step: log-odds (model or logit scale) or points. */
    static double raw(AtlasModel.MinuteResult mr, Map<String, Double> w) {
        double lb = AtlasMath.logit(mr.base);
        if (mr.model != null) {
            return AtlasMath.modelLogit(mr.logits, lb, w, mr.model);
        }
        double[] f = mr.factors != null ? mr.factors : AtlasMath.factors(3);
        return mr.useLogit ? AtlasMath.sum(mr.logits, lb, w, f) : AtlasMath.sum(mr.races, mr.base, w, f);
    }

    /** The raw prediction's derivative in a condition's weight (the set taken without it). */
    private static double grad(AtlasModel.MinuteResult mr, Map<String, Double> w, String x) {
        double lb = AtlasMath.logit(mr.base);
        if (mr.model != null) {
            return AtlasMath.modelGrad(mr.logits, lb, w, x, mr.model);
        }
        double[] f = mr.factors != null ? mr.factors : AtlasMath.factors(3);
        double[] d = mr.useLogit ? AtlasMath.partial(mr.logits, lb, w, x) : AtlasMath.partial(mr.races, mr.base, w, x);
        return f[0] * d[0] + f[1] * d[1] + f[2] * d[2];
    }

    private static double out(AtlasModel.MinuteResult mr, double raw) {
        return mr.model != null || mr.useLogit ? AtlasMath.expit(raw) : Math.max(0, Math.min(100, raw));
    }

    /**
     * What a condition changes in its side's race over a set (in that side's view): a stat one more level's worth, a
     * passive having it against not having it. Exact: the prediction is multilinear in each weight.
     */
    static double gain(AtlasModel.MinuteResult mr, Map<String, Double> w, double raw, String key, boolean stat) {
        double g = grad(mr, w, key);
        double without = stat ? raw : raw - w.getOrDefault(key, 0.0) * g;
        double with = without + g;
        double d = out(mr, with) - out(mr, without);
        return key.startsWith("A:") ? d : -d;
    }

    /**
     * Measures the whole builds of a finished run again (or for the first time, for runs from before them) and refits
     * the model, in the background on the atlas's thread; the run's other measures stay.
     */
    public AtlasModel.Run remeasureBuilds(long id, boolean onlyRefine) {
        AtlasModel.Run run = find(id);
        if (run.result == null || run.result.minutes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Essa execução ainda não tem resultado.");
        }
        synchronized (this) {
            if (running != null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "O atlas está rodando outra execução: espere ou cancele.");
            }
            running = id;
            cancel = false;
        }
        AtlasModel.Config c = run.config;
        if (c.builds <= 0) {
            c.builds = new AtlasModel.Config().builds;
        }
        repo.progress(id, "rodando", "builds inteiras", 0, c.builds);
        runner.submit(() -> {
            String error = null;
            try {
                BuildRepository.Build baseA = campaign.standardBuild(c.a);
                BuildRepository.Build baseB = campaign.standardBuild(c.b);
                for (AtlasModel.MinuteResult mr : run.result.minutes) {
                    if (cancel) {
                        break;
                    }
                    String tag = "min " + fmt(mr.minute) + ": ";
                    if (!onlyRefine || mr.model == null) {
                        mr.fights += measureBuilds(id, c, mr, baseA, baseB, tag);
                    } else {
                        if (mr.refinement == null) {
                            mr.refinement = new ArrayList<>();
                        }
                        mr.fights += refine(id, c, mr, baseA, baseB, tag);
                    }
                }
            } catch (RuntimeException e) {
                log.error("Atlas builds of run {} failed", id, e);
                error = e.getMessage() == null ? e.toString() : e.getMessage();
            } finally {
                repo.finish(id, "feito", error, run.result);
                synchronized (this) {
                    running = null;
                }
                kick();
            }
        });
        return find(id);
    }

    // ------------------------------------------------------------------ the report of conditions

    /**
     * The status and passive conditions of each side and what they are worth: alone, inside the measured builds, and
     * over what is fixed now; with the conditions that raise or cancel them (measured pairs).
     */
    public AtlasModel.ConditionReport report(long id, AtlasModel.GuideRequest q) {
        AtlasModel.MinuteResult mr = minuteOf(find(id), q.minute);
        prime(mr);
        Map<String, Double> all = weights(mr, "A", q.a);
        all.putAll(weights(mr, "B", q.b));
        double raw = raw(mr, all);
        Map<String, String> names = new LinkedHashMap<>();
        mr.a.conditions.forEach(c -> names.put("A:" + c.key, c.name));
        mr.b.conditions.forEach(c -> names.put("B:" + c.key, c.name));
        AtlasModel.ConditionReport out = new AtlasModel.ConditionReport();
        out.minute = mr.minute;
        out.model = mr.model != null;
        out.a = sideReport(mr, "A", all, raw, names);
        out.b = sideReport(mr, "B", all, raw, names);
        return out;
    }

    private AtlasModel.SideReport sideReport(AtlasModel.MinuteResult mr, String side, Map<String, Double> all, double raw,
                                             Map<String, String> names) {
        AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
        AtlasModel.SideReport r = new AtlasModel.SideReport();
        r.champion = s.champion;
        r.race = view(side, out(mr, raw));
        for (AtlasModel.Condition c : s.conditions) {
            boolean stat = "status".equals(c.source);
            if (!stat && !"passiva".equals(c.source)) {
                continue;
            }
            String k = side + ":" + c.key;
            AtlasModel.ConditionRow row = new AtlasModel.ConditionRow();
            row.key = c.key;
            row.name = c.name;
            row.source = c.source;
            row.itemId = stat ? null : c.itemId;
            row.stat = c.stat;
            row.amount = c.amount;
            row.level = c.level;
            Double n = AtlasMath.note1(mr.races, mr.base, k);
            row.alone = n == null ? null : "A".equals(side) ? n : -n;
            row.inBuilds = mr.inBuilds == null ? null : mr.inBuilds.get(k);
            row.here = gain(mr, all, raw, k, stat);
            row.gold = stat ? catalog.statGold(c.stat, c.amount) : null;
            row.kit = conditionKit(s.champion, c);
            row.offKit = row.kit < kitRules.threshold;
            partners(mr, side, k, row, names);
            r.rows.add(row);
        }
        r.rows.sort(Comparator.comparingDouble((AtlasModel.ConditionRow x) -> -(x.inBuilds != null ? x.inBuilds : x.here))
                .thenComparing(x -> x.name));
        return r;
    }

    /** The measured pairs that change a condition's worth by a point or more, the three largest of each kind. */
    private static void partners(AtlasModel.MinuteResult mr, String side, String k, AtlasModel.ConditionRow row,
                                 Map<String, String> names) {
        for (Map.Entry<String, String> e : names.entrySet()) {
            String o = e.getKey();
            if (o.equals(k)) {
                continue;
            }
            Double v = AtlasMath.note2(mr.races, mr.base, k, o);
            if (v == null) {
                continue;
            }
            double mine = "A".equals(side) ? v : -v;
            if (Math.abs(mine) < 1) {
                continue;
            }
            AtlasModel.Partner p = new AtlasModel.Partner();
            p.key = o.substring(2);
            p.name = e.getValue();
            p.value = mine;
            boolean own = o.startsWith(side + ":");
            (own ? mine > 0 ? row.synergies : row.overlaps : mine > 0 ? row.punishes : row.counters).add(p);
        }
        for (List<AtlasModel.Partner> l : List.of(row.synergies, row.overlaps, row.counters, row.punishes)) {
            l.sort(Comparator.comparingDouble((AtlasModel.Partner p) -> -Math.abs(p.value)).thenComparing(p -> p.name));
            while (l.size() > 3) {
                l.remove(l.size() - 1);
            }
        }
    }

    /** The run's minute nearest to the one asked (the first when none is asked). */
    private static AtlasModel.MinuteResult minuteOf(AtlasModel.Run run, Double minute) {
        if (run.result == null || run.result.minutes.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Essa execução ainda não tem resultado.");
        }
        AtlasModel.MinuteResult mr = run.result.minutes.get(0);
        if (minute != null) {
            for (AtlasModel.MinuteResult m : run.result.minutes) {
                if (Math.abs(m.minute - minute) < Math.abs(mr.minute - minute)) {
                    mr = m;
                }
            }
        }
        return mr;
    }

    // ------------------------------------------------------------------ the guide

    /** What each side gains next from what is fixed, predicted from the run's races at the nearest minute. */
    public AtlasModel.Guide guide(long id, AtlasModel.GuideRequest q) {
        AtlasModel.Run run = find(id);
        AtlasModel.MinuteResult mr = minuteOf(run, q.minute);
        boolean fitted = mr.factors != null || mr.model != null;
        int order = q.order <= 0 && fitted ? 0 : Math.max(1, Math.min(3, q.order <= 0 ? 3 : q.order));
        AtlasModel.Guide g = new AtlasModel.Guide();
        g.minute = mr.minute;
        g.order = order;
        g.scale = q.scale != null ? q.scale : mr.scale == null ? "logit" : mr.scale;
        g.factors = order == 0 ? mr.factors : AtlasMath.factors(order);
        mr.useLogit = "logit".equals(g.scale);
        if (mr.useLogit || mr.model != null) {
            mr.logits = AtlasMath.logits(mr.races);
        }
        Map<String, Double> wa = weights(mr, "A", q.a);
        Map<String, Double> wb = weights(mr, "B", q.b);
        Map<String, Double> all = new LinkedHashMap<>(wa);
        all.putAll(wb);
        for (int o = fitted ? 0 : 1; o <= 3; o++) {
            g.byOrder.put(o, predict(mr, all, Map.of(), o));
        }
        g.a = sideGuide(mr, "A", q.a, wa, wb, order);
        g.b = sideGuide(mr, "B", q.b, wb, wa, order);
        String mode = q.mode != null ? q.mode : run.config.guideMode;
        g.mode = "progressao".equals(mode) ? "progressao" : "fixado";
        g.opponent = "perfeito".equals(q.opponent) ? "perfeito" : "natural";
        if ("fixado".equals(g.mode)) {
            joint(mr, q.a, q.b, order, g.a, g.b);
            return g;
        }
        AtlasModel.Fixed[] perfect = "perfeito".equals(g.opponent)
                ? joint(mr, q.a, q.b, 0, new AtlasModel.SideGuide(), new AtlasModel.SideGuide()) : null;
        String archA = blank(q.archetypeA);
        String archB = blank(q.archetypeB);
        natural(run, "A", q.a, q.b, perfect == null ? null : perfect[1], archA, archB, g.a);
        natural(run, "B", q.b, q.a, perfect == null ? null : perfect[0], archB, archA, g.b);
        return g;
    }

    // ------------------------------------------------------------------ against the natural progression (Rodada 19)

    /** The other side at one minute: its distinct drawn builds' weights, items and share, read on the run's nearest minute. */
    static final class Opp {
        double minute;
        AtlasModel.MinuteResult mr;
        List<Map<String, Double>> weights = new ArrayList<>();
        List<List<Long>> items = new ArrayList<>();
        List<Double> share = new ArrayList<>();
    }

    /** The minutes the natural progression is read at (the run's own minutes when the config has none). */
    private static List<Double> naturalMinutes(AtlasModel.Run run) {
        List<Double> m = run.config.progressionMinutes;
        if (m != null && !m.isEmpty()) {
            return m;
        }
        List<Double> out = new ArrayList<>();
        run.result.minutes.forEach(x -> out.add(x.minute));
        return out;
    }

    private double standardPace() {
        return progression.model().settings().paces.getOrDefault("padrao", 700.0);
    }

    /**
     * The other side's builds at each minute: drawn from its natural progression from what it fixed (its items are the
     * chain's first state), against this side's champion; or, against a perfect opponent, its assembled build as far as
     * the gold clock gets it by then.
     */
    List<Opp> opponents(AtlasModel.Run run, String side, AtlasModel.Fixed theirs, AtlasModel.Fixed perfect) {
        return opponents(run, side, theirs, perfect, null);
    }

    /** As above; {@code theirArchetype} (null = their usual one) leans the other side's drawn builds to an archetype. */
    List<Opp> opponents(AtlasModel.Run run, String side, AtlasModel.Fixed theirs, AtlasModel.Fixed perfect, String theirArchetype) {
        String other = "A".equals(side) ? "B" : "A";
        AtlasModel.Config c = run.config;
        String champ = "A".equals(other) ? c.a : c.b;
        String mine = "A".equals(side) ? c.a : c.b;
        List<Long> fixedItems = theirs.items == null ? List.of() : theirs.items;
        com.ornnplanner.arena.progressao.ProgressionModel pm = progression.model();
        List<Opp> out = new ArrayList<>();
        for (double minute : naturalMinutes(run)) {
            Opp o = new Opp();
            o.minute = minute;
            o.mr = minuteOf(run, minute);
            prime(o.mr);
            Map<String, Double> byItems = new LinkedHashMap<>();
            if (perfect != null) {
                List<Double> t = pm.minutes(perfect.items, standardPace());
                List<Long> held = new ArrayList<>();
                for (int i = 0; i < perfect.items.size(); i++) {
                    if (t.get(i) <= minute + 1e-9 || fixedItems.contains(perfect.items.get(i))) {
                        held.add(perfect.items.get(i));
                    }
                }
                byItems.put(AtlasRepository.write(held), 1.0);
            } else {
                int n = Math.max(1, c.progressionSamples);
                long seedValue = c.seed * 7919 + (long) (minute * 10) + ("A".equals(other) ? 1 : 2);
                for (com.ornnplanner.arena.progressao.ProgressionModel.Sample sm
                        : progression.sample(champ, fixedItems, List.of(), List.of(mine), null, theirArchetype, minute, n, seedValue)) {
                    byItems.merge(AtlasRepository.write(sm.items), 1.0 / n, Double::sum);
                }
            }
            for (Map.Entry<String, Double> e : byItems.entrySet()) {
                AtlasModel.Fixed f = copy(theirs);
                f.items = new ArrayList<>(java.util.Arrays.asList(AtlasRepository.read(e.getKey(), Long[].class)));
                o.items.add(f.items);
                o.weights.add(weights(o.mr, other, f));
                o.share.add(e.getValue());
            }
            out.add(o);
        }
        return out;
    }

    /** A side's value (its own view) of its weights against the other side's, on a minute's measures. */
    double value(AtlasModel.MinuteResult mr, String side, Map<String, Double> mine, Map<String, Double> theirs) {
        double duel = view(side, predict(mr, mine, theirs, 0));
        double[] o = "A".equals(side) ? mr.objectiveA : mr.objectiveB;
        AtlasModel.MinuteResult t = "A".equals(side) ? mr.teamA : mr.teamB;
        if (o == null || o[1] <= 0 || t == null || t.races.isEmpty()) {
            return duel;   // the duel only (runs before Rodada 19, or a class without a team weight)
        }
        if (t.logits == null) {
            prime(t);
        }
        return o[0] * duel + o[1] * view(side, predict(t, mine, theirs, 0));
    }

    /** A purchase order's evaluation: {score, mean, robustness, worst, low percentile}; with notes, each minute's. */
    double[] evaluate(AtlasModel.Run run, String side, AtlasModel.Fixed build, List<Opp> opps, List<AtlasModel.MinuteNote> notes) {
        List<Double> t = progression.model().minutes(build.items, standardPace());
        List<double[]> vals = new ArrayList<>();
        double total = 0;
        for (Opp o : opps) {
            AtlasModel.Fixed held = heldAt(build, t, o.minute);
            Map<String, Double> mine = weights(o.mr, side, held);
            double sum = 0;
            double worst = Double.MAX_VALUE;
            for (int k = 0; k < o.weights.size(); k++) {
                double v = value(o.mr, side, mine, o.weights.get(k));
                double w = o.share.get(k) / opps.size();
                vals.add(new double[] {v, w});
                total += w;
                sum += v * o.share.get(k);
                worst = Math.min(worst, v);
            }
            if (notes != null) {
                AtlasModel.MinuteNote n = new AtlasModel.MinuteNote();
                n.minute = o.minute;
                n.measured = o.mr.minute;
                for (Long id : held.items) {
                    ItemDef d = catalog.item(id);
                    n.items.add(d == null ? String.valueOf(id) : d.name);
                }
                n.mean = sum;
                n.worst = worst;
                n.samples = o.weights.size();
                notes.add(n);
            }
        }
        return mix(run.config, vals, total);
    }

    /** {score, mean, robustness, worst, low percentile} of weighted values: robustness = (worst + low percentile) / 2. */
    static double[] mix(AtlasModel.Config c, List<double[]> vals, double total) {
        if (vals.isEmpty() || total <= 0) {
            return new double[] {50, 50, 50, 50, 50};
        }
        double mean = 0;
        for (double[] v : vals) {
            mean += v[0] * v[1] / total;
        }
        List<double[]> sorted = new ArrayList<>(vals);
        sorted.sort(Comparator.comparingDouble((double[] v) -> v[0]));
        double worst = sorted.get(0)[0];
        double low = worst;
        double acc = 0;
        for (double[] v : sorted) {
            acc += v[1] / total;
            low = v[0];
            if (acc >= c.lowPercentile - 1e-12) {
                break;
            }
        }
        double robust = (worst + low) / 2;
        return new double[] {c.meanWeight * mean + (1 - c.meanWeight) * robust, mean, robust, worst, low};
    }

    /** Boots the natural build may buy: the shop's tier-2 and tier-3 ones (the tier-1 is a component). */
    private static boolean finalBoots(ItemDef it) {
        return "tier_medio".equals(it.section) || "aprimorado".equals(it.section);
    }

    /**
     * A side's build against the other side's natural progression (or the perfect opponent's build over time): items
     * by gain of the score per gold, up to five and boots, then keystone, runes and spell, then swaps while the score
     * goes up. Each item gets its minute, and a warning when it only pays against an unlikely branch.
     */
    private void natural(AtlasModel.Run run, String side, AtlasModel.Fixed fixed, AtlasModel.Fixed theirs, AtlasModel.Fixed perfect,
                         String target, String theirArchetype, AtlasModel.SideGuide g) {
        List<Opp> opps = opponents(run, side, theirs, perfect, theirArchetype);
        AtlasModel.MinuteResult ref = opps.isEmpty() ? minuteOf(run, null) : opps.get(opps.size() / 2).mr;
        AtlasModel.Side s = "A".equals(side) ? ref.a : ref.b;
        AtlasModel.Fixed cur = copy(fixed);
        Set<Long> held0 = new HashSet<>(cur.items);
        double now = steer(evaluate(run, side, cur, opps, null)[0], cur.items, target);
        String champ = s.champion;
        // the kit's rule only where the objective is the role's (a run that measures it); else every item is in the kit.
        // An archetype asked for replaces it: the user chose what the build is
        double margin = target == null && "papel".equals(run.config.objective) ? kitRules.margin : 0;
        Map<Long, Double> offKit = new LinkedHashMap<>();
        for (int guard = 0; guard < 8; guard++) {
            long items = cur.items.stream().map(catalog::item).filter(it -> it != null && !it.boots()).count();
            boolean boots = cur.items.stream().map(catalog::item).anyMatch(it -> it != null && it.boots());
            if (items >= 5 && boots) {
                break;
            }
            List<ItemDef> cands = new ArrayList<>();
            List<double[]> vs = new ArrayList<>();
            for (ItemDef it : catalog.buyable()) {
                if (cur.items.contains(it.id) || it.boots() && (boots || !finalBoots(it)) || !it.boots() && items >= 5
                        || !itemFits(it, cur.items) || it.cost <= 0) {
                    continue;
                }
                cur.items.add(it.id);
                double sc = steer(evaluate(run, side, cur, opps, null)[0], cur.items, target);
                cur.items.remove(cur.items.size() - 1);
                cands.add(it);
                vs.add(new double[] {(sc - now) / it.cost * 1000, sc, inKit(champ, it.id) ? 1 : 0});
            }
            if (cands.isEmpty()) {
                break;
            }
            double[] values = new double[cands.size()];
            double[] scores = new double[cands.size()];
            boolean[] in = new boolean[cands.size()];
            for (int k = 0; k < cands.size(); k++) {
                values[k] = vs.get(k)[0];
                scores[k] = vs.get(k)[1];
                in[k] = vs.get(k)[2] > 0;
            }
            int pick = KitUse.choose(values, scores, margin > 0 ? in : all(in.length), margin);
            if (pick < 0) {
                break;
            }
            if (margin > 0 && !in[pick]) {
                int bestIn = KitUse.choose(values, scores, in, Double.MAX_VALUE);
                offKit.put(cands.get(pick).id, bestIn >= 0 && in[bestIn] ? scores[pick] - scores[bestIn] : null);
            }
            cur.items.add(cands.get(pick).id);
            now = scores[pick];
        }
        for (String kind : List.of("fundamental", "runa", "feitico")) {
            for (int guard = 0; guard < 4; guard++) {
                Map<String, Double> w = weights(ref, side, cur);
                Set<String> tags = tags(s, w.keySet(), side);
                AtlasModel.Condition best = null;
                double bestScore = now + 1e-9;
                for (AtlasModel.Condition x : s.conditions) {
                    if (!kind.equals(x.source) || !fits(x, tags) || w.containsKey(side + ":" + x.key)) {
                        continue;
                    }
                    double sc = steer(evaluate(run, side, withCondition(cur, x), opps, null)[0], cur.items, target);
                    if (sc > bestScore) {
                        best = x;
                        bestScore = sc;
                    }
                }
                if (best == null) {
                    break;
                }
                cur = withCondition(cur, best);
                now = bestScore;
                if (!"runa".equals(kind)) {
                    break;
                }
            }
        }
        // swaps (never a fixed item; boots for boots) while the score goes up
        for (int pass = 0; pass < 2; pass++) {
            boolean changed = false;
            for (int i = 0; i < cur.items.size(); i++) {
                Long old = cur.items.get(i);
                if (held0.contains(old)) {
                    continue;
                }
                ItemDef oi = catalog.item(old);
                boolean boots = oi != null && oi.boots();
                List<Long> others = new ArrayList<>(cur.items);
                others.remove(i);
                Long bestId = null;
                for (ItemDef it : catalog.buyable()) {
                    if (it.id == old || cur.items.contains(it.id) || it.boots() != boots || boots && !finalBoots(it)
                            || !itemFits(it, others) || it.cost <= 0) {
                        continue;
                    }
                    cur.items.set(i, it.id);
                    double sc = steer(evaluate(run, side, cur, opps, null)[0], cur.items, target);
                    boolean out = margin > 0 && !inKit(champ, it.id);
                    if (sc > now + (out ? margin : 0.05)) {
                        now = sc;
                        bestId = it.id;
                    }
                }
                cur.items.set(i, bestId != null ? bestId : old);
                if (bestId != null && margin > 0 && !inKit(champ, bestId)) {
                    offKit.put(bestId, null);
                }
                changed |= bestId != null;
            }
            if (!changed) {
                break;
            }
        }
        fillNatural(run, side, cur, held0, theirs, opps, perfect != null, theirArchetype, g);
        archetypeOf(cur.items, target, g.natural);
        // the kit of each item, and the ones out of the archetype that won by the margin
        for (AtlasModel.Option o : g.build) {
            o.kit = itemKit(champ, o.itemId);
            if (margin > 0 && !"fixo".equals(o.key) && o.kit < kitRules.threshold) {
                Double by = offKit.get(o.itemId);
                String w = String.format(java.util.Locale.ROOT, "fora do arquétipo (o kit aproveita %.0f%%)%s: descoberta a conferir",
                        100 * o.kit, by == null ? "" : String.format(java.util.Locale.ROOT, ", vence as do kit por %.1f pontos", by));
                o.warning = o.warning == null ? w : w + "; " + o.warning;
                g.natural.warnings.add(o.name + ": " + w);
            }
        }
    }

    /** The seed's {@code arquetipo_alvo.penalidade}: points off the score per unit of distance to the asked archetype. */
    double archetypePenalty() {
        Object o = seed.get("arquetipo_alvo");
        Object p = o instanceof Map ? ((Map<?, ?>) o).get("penalidade") : null;
        return p instanceof Number ? ((Number) p).doubleValue() : 25;
    }

    /** A score steered to an archetype: the distance of the items to it, times the penalty, off (no archetype: as is). */
    double steer(double score, List<Long> items, String target) {
        if (target == null) {
            return score;
        }
        return score - archetypePenalty() * archetypeDistance(items, target);
    }

    double archetypeDistance(List<Long> items, String target) {
        List<ItemDef> defs = new ArrayList<>();
        items.forEach(id -> defs.add(catalog.item(id)));
        return archetypes.distance(archetypes.ofItems(defs), target);
    }

    /** The assembled build's archetype next to the asked one, with a warning when it was not reached. */
    private void archetypeOf(List<Long> items, String target, AtlasModel.Natural nat) {
        if (nat == null) {
            return;
        }
        List<ItemDef> defs = new ArrayList<>();
        items.forEach(id -> defs.add(catalog.item(id)));
        com.ornnplanner.arena.fight.BuildArchetypes.Archetype a = archetypes.ofItems(defs);
        nat.archetype = a.key;
        nat.archetypeName = a.name;
        if (target != null) {
            Map<String, String> names = archetypes.names();
            nat.targetArchetype = target;
            nat.targetName = names.getOrDefault(target, target);
            nat.archetypeDistance = archetypes.distance(a, target);
            if (nat.archetypeDistance > 1e-9) {
                nat.warnings.add(0, String.format(java.util.Locale.ROOT,
                        "a build montada é %s, não %s (distância %.2f): o que o arquétipo pede custou mais pontos do que a penalidade",
                        a.name, nat.targetName, nat.archetypeDistance));
            }
        }
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** Whether a side's kit uses an item (its kit use at or above the seed's threshold). */
    boolean inKit(String champion, long itemId) {
        return itemKit(champion, itemId) >= kitRules.threshold;
    }

    private static boolean[] all(int n) {
        boolean[] b = new boolean[n];
        java.util.Arrays.fill(b, true);
        return b;
    }

    /** The build with a keystone, a rune or a spell condition added. */
    private static AtlasModel.Fixed withCondition(AtlasModel.Fixed f, AtlasModel.Condition x) {
        AtlasModel.Fixed out = copy(f);
        if ("fundamental".equals(x.source)) {
            out.keystone = x.rune;
        } else if ("runa".equals(x.source)) {
            out.runes.add(x.rune);
        } else if ("feitico".equals(x.source)) {
            out.spell = x.spell;
        }
        return out;
    }

    /** The side guide's build, item by item with its minute and warning, the minute notes and the other side's timeline. */
    private void fillNatural(AtlasModel.Run run, String side, AtlasModel.Fixed cur, Set<Long> fixed, AtlasModel.Fixed theirs,
                             List<Opp> opps, boolean perfect, String theirArchetype, AtlasModel.SideGuide g) {
        AtlasModel.Config c = run.config;
        com.ornnplanner.arena.progressao.ProgressionModel pm = progression.model();
        List<Double> t = pm.minutes(cur.items, standardPace());
        AtlasModel.Natural nat = new AtlasModel.Natural();
        nat.opponent = perfect ? "perfeito" : "natural";
        opps.forEach(o -> nat.minutes.add(o.minute));
        double[] ev = evaluate(run, side, cur, opps, nat.notes);
        nat.score = ev[0];
        nat.mean = ev[1];
        nat.robust = ev[2];
        nat.worst = ev[3];
        nat.low = ev[4];
        for (Opp o : opps) {
            nat.samples += o.weights.size();
        }
        g.build = new ArrayList<>();
        for (int i = 0; i < cur.items.size(); i++) {
            Long id = cur.items.get(i);
            ItemDef it = catalog.item(id);
            AtlasModel.Option o = new AtlasModel.Option();
            o.itemId = id;
            o.name = it == null ? String.valueOf(id) : it.name;
            o.cost = it == null ? null : it.cost;
            o.minute = t.get(i);
            o.key = fixed.contains(id) ? "fixo" : "item:" + id;
            if (!fixed.contains(id)) {
                branches(run, side, cur, i, t, opps, o);
                if (o.warning != null && o.branchShare != null) {
                    nat.warnings.add(o.name + ": " + o.warning);
                }
            }
            g.build.add(o);
        }
        AtlasModel.MinuteResult ref = opps.isEmpty() ? minuteOf(run, null) : opps.get(opps.size() / 2).mr;
        AtlasModel.Side s = "A".equals(side) ? ref.a : ref.b;
        g.buildKeystone = cur.keystone != null ? cur.keystone : s.keystone;
        g.buildRunes = new ArrayList<>(cur.runes);
        g.buildSpell = cur.spell;
        g.buildRace = nat.score;
        if (!perfect) {
            String champ = "A".equals(side) ? c.b : c.a;
            nat.opponentTimeline = progression.answer(champ, theirs.items == null ? List.of() : theirs.items, List.of(),
                    List.of("A".equals(side) ? c.a : c.b), null, theirArchetype, 3).continuations;
        }
        g.natural = nat;
    }

    /**
     * An item's gain against each drawn build of the other side, at the minutes it is held: the weighted mean, the share
     * of the builds it gains half a point or more against, and a warning when that share is small.
     */
    private void branches(AtlasModel.Run run, String side, AtlasModel.Fixed cur, int i, List<Double> t, List<Opp> opps,
                          AtlasModel.Option o) {
        AtlasModel.Fixed without = copy(cur);
        without.items.remove(i);
        List<Double> tw = progression.model().minutes(without.items, standardPace());
        double gain = 0;
        double good = 0;
        double all = 0;
        for (Opp op : opps) {
            if (t.get(i) > op.minute + 1e-9) {
                continue;
            }
            Map<String, Double> with = weights(op.mr, side, heldAt(cur, t, op.minute));
            Map<String, Double> wo = weights(op.mr, side, heldAt(without, tw, op.minute));
            for (int k = 0; k < op.weights.size(); k++) {
                double d = value(op.mr, side, with, op.weights.get(k)) - value(op.mr, side, wo, op.weights.get(k));
                gain += d * op.share.get(k);
                all += op.share.get(k);
                if (d >= 0.5) {
                    good += op.share.get(k);
                }
            }
        }
        if (all <= 0) {
            o.warning = "sai depois do último minuto lido";
            return;
        }
        o.gain = gain / all;
        o.branchShare = good / all;
        if (o.gain > 0 && o.branchShare < run.config.branchWarning) {
            o.warning = String.format(java.util.Locale.ROOT, "só rende contra %.0f%% das builds previstas do outro lado",
                    100 * o.branchShare);
        }
    }

    /** What a build holds by a minute, by its purchase minutes. */
    private static AtlasModel.Fixed heldAt(AtlasModel.Fixed build, List<Double> t, double minute) {
        AtlasModel.Fixed held = copy(build);
        held.items = new ArrayList<>();
        for (int i = 0; i < build.items.size(); i++) {
            if (t.get(i) <= minute + 1e-9) {
                held.items.add(build.items.get(i));
            }
        }
        return held;
    }


    /** Rounds of the joint assembly: each side builds against the other's assembled build, in turns. */
    private static final int JOINT_ROUNDS = 2;

    /**
     * The two builds assembled against each other: A against what B fixed, then B against A's build, then A again
     * against B's, and so on; each side's build race is then the duel of the two builds. Returns {A's, B's}.
     */
    AtlasModel.Fixed[] joint(AtlasModel.MinuteResult mr, AtlasModel.Fixed fa, AtlasModel.Fixed fb, int order,
                             AtlasModel.SideGuide ga, AtlasModel.SideGuide gb) {
        AtlasModel.Fixed curA = build(mr, "A", fa, weights(mr, "B", fb), order, ga);
        AtlasModel.Fixed curB = build(mr, "B", fb, weights(mr, "A", curA), order, gb);
        for (int r = 1; r < JOINT_ROUNDS; r++) {
            curA = build(mr, "A", fa, weights(mr, "B", curB), order, ga);
            curB = build(mr, "B", fb, weights(mr, "A", curA), order, gb);
        }
        double duel = predict(mr, weights(mr, "A", curA), weights(mr, "B", curB), order);
        ga.buildRace = duel;
        gb.buildRace = 100 - duel;
        return new AtlasModel.Fixed[] {curA, curB};
    }

    /**
     * Fights for real what each side fixed (the real items, with their stats, the keystone, runes and spell) at the run's
     * minute, from the run's starts: how far the prediction is from a whole build.
     */
    public AtlasModel.Confirmation confirm(long id, AtlasModel.GuideRequest q) {
        AtlasModel.Run run = find(id);
        AtlasModel.MinuteResult mr = minuteOf(run, q.minute);
        AtlasModel.Config c = run.config;
        ArenaSetup.Slot sa = fixedSlot(campaign.standardBuild(c.a), mr, q.a, 0);
        ArenaSetup.Slot sb = fixedSlot(campaign.standardBuild(c.b), mr, q.b, 1);
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = List.of(sa, sb);
        List<Arena.Input> ins = arena.prepareSlots(sc);
        AtlasModel.Confirmation out = new AtlasModel.Confirmation();
        out.minute = mr.minute;
        out.starts = races(ins.get(0), ins.get(1), c, Math.max(CONFIRM_STARTS, c.starts));
        for (double r : out.starts) {
            out.real += r / out.starts.size();
        }
        double var = 0;
        for (double r : out.starts) {
            var += (r - out.real) * (r - out.real) / Math.max(1, out.starts.size() - 1);
        }
        out.margin = 1.96 * Math.sqrt(var / out.starts.size());
        // the team fights, when the run measures them (Rodada 19, part 4)
        Arena.Input[] cs = carries(mr);
        int n = Math.max(CONFIRM_STARTS, c.starts);
        for (int side = 0; side < 2; side++) {
            if (cs[side] == null) {
                continue;
            }
            final Arena.Input carry = cs[side];
            final String protect = side == 0 ? "A" : "B";
            List<Callable<Double>> jobs = new ArrayList<>();
            for (int k = 0; k < n; k++) {
                final int start = k;
                jobs.add(() -> teamRaceAt(ins.get(0), ins.get(1), carry, protect, c, start));
            }
            List<Double> rs = ArenaService.parallel(jobs);
            double mean = rs.stream().mapToDouble(Double::doubleValue).average().orElse(50);
            double v = 0;
            for (double r : rs) {
                v += (r - mean) * (r - mean) / Math.max(1, rs.size() - 1);
            }
            if (side == 0) {
                out.teamA = mean;
                out.teamAMargin = 1.96 * Math.sqrt(v / rs.size());
            } else {
                out.teamB = mean;
                out.teamBMargin = 1.96 * Math.sqrt(v / rs.size());
            }
        }
        AtlasModel.GuideRequest g = new AtlasModel.GuideRequest();
        g.minute = mr.minute;
        g.a = q.a;
        g.b = q.b;
        g.order = q.order;
        g.scale = q.scale;
        AtlasModel.Guide pred = guide(id, g);
        out.predicted = pred.byOrder.getOrDefault(pred.order, pred.a.race);
        return out;
    }

    /** A side holding its fixed items (real ones, with their stats), keystone, runes and spell. */
    private ArenaSetup.Slot fixedSlot(BuildRepository.Build base, AtlasModel.MinuteResult mr, AtlasModel.Fixed f, int team) {
        List<AtlasModel.Condition> swaps = new ArrayList<>();
        if (f.keystone != null) {
            AtlasModel.Condition k = new AtlasModel.Condition();
            k.source = "fundamental";
            k.rune = f.keystone;
            swaps.add(k);
        }
        for (String r : f.runes == null ? List.<String>of() : f.runes) {
            com.ornnplanner.seed.RuneCatalog.Rune rune = catalog.rune(r);
            AtlasModel.Condition c = new AtlasModel.Condition();
            c.source = "runa";
            c.rune = r;
            c.tree = rune == null ? null : rune.tree;
            c.row = rune == null ? null : rune.row;
            swaps.add(c);
        }
        if (f.spell != null) {
            AtlasModel.Condition s = new AtlasModel.Condition();
            s.source = "feitico";
            s.spell = f.spell;
            swaps.add(s);
        }
        ArenaSetup.Slot s = slot(base, mr.minute, swaps, team, brainOf(mr, team == 0 ? "A" : "B"));
        s.holdItems = new ArrayList<>(f.items == null ? List.of() : f.items);
        return s;
    }

    /** A side's weights from what it fixed: items spread on the stat levels and their passives, runes, spell, conditions. */
    Map<String, Double> weights(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed f) {
        AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
        Map<String, Double> w = new LinkedHashMap<>();
        Map<String, Double> stats = new LinkedHashMap<>();
        for (Long item : f.items == null ? List.<Long>of() : f.items) {
            catalog.flatStats(item).forEach((k, v) -> stats.merge(k, v, Double::sum));
            for (AtlasModel.Condition c : s.conditions) {
                if ("passiva".equals(c.source) && item.equals(c.itemId)) {
                    w.put(side + ":" + c.key, 1.0);
                }
            }
        }
        stats.forEach((stat, amount) -> {
            AtlasModel.Condition l1 = null;
            AtlasModel.Condition l2 = null;
            for (AtlasModel.Condition c : s.conditions) {
                if ("status".equals(c.source) && stat.equals(c.stat)) {
                    if (c.level == 1) {
                        l1 = c;
                    } else if (c.level == 2) {
                        l2 = c;
                    }
                }
            }
            if (l1 != null) {
                double[] ws = AtlasMath.statWeights(amount, l1.amount, l2 == null ? 0 : l2.amount);
                if (ws[0] > 0) {
                    w.put(side + ":" + l1.key, ws[0]);
                }
                if (ws[1] > 0 && l2 != null) {
                    w.put(side + ":" + l2.key, ws[1]);
                }
            }
        });
        if (f.keystone != null) {
            w.put(side + ":fundamental:" + f.keystone, 1.0);
        }
        for (String r : f.runes == null ? List.<String>of() : f.runes) {
            w.put(side + ":runa:" + r, 1.0);
        }
        if (f.spell != null) {
            w.put(side + ":feitico:" + f.spell, 1.0);
        }
        for (String k : f.conditions == null ? List.<String>of() : f.conditions) {
            w.put(side + ":" + k, 1.0);
        }
        // only conditions the side has (a keystone equal to the base's is no condition)
        Set<String> known = new HashSet<>();
        s.conditions.forEach(c -> known.add(side + ":" + c.key));
        w.keySet().removeIf(k -> !known.contains(k));
        return w;
    }

    private AtlasModel.SideGuide sideGuide(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed f,
                                           Map<String, Double> mine, Map<String, Double> theirs, int order) {
        AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
        AtlasModel.SideGuide g = new AtlasModel.SideGuide();
        g.champion = s.champion;
        g.race = view(side, predict(mr, mine, theirs, order));
        Set<String> tags = tags(s, mine.keySet(), side);
        for (AtlasModel.Condition c : s.conditions) {
            String k = side + ":" + c.key;
            if (mine.containsKey(k) || !fits(c, tags)) {
                continue;
            }
            AtlasModel.Option o = option(mr, side, mine, theirs, order, Map.of(k, 1.0));
            o.key = c.key;
            o.name = c.name;
            switch (c.source) {
                case "fundamental":
                    g.keystones.add(o);
                    break;
                case "runa":
                    g.runes.add(o);
                    break;
                case "feitico":
                    g.spells.add(o);
                    break;
                default:
                    g.conditions.add(o);
            }
        }
        Set<Long> held = new HashSet<>(f.items == null ? List.of() : f.items);
        boolean hasBoots = held.stream().map(catalog::item).anyMatch(it -> it != null && it.boots());
        double before = predict(mr, mine, theirs, order);
        for (ItemDef it : catalog.buyable()) {
            if (held.contains(it.id) || it.boots() && hasBoots || !itemFits(it, f.items)) {
                continue;
            }
            g.items.add(itemOption(mr, side, f, mine, theirs, order, it, before));
        }
        g.conditions.sort(byGain());
        g.keystones.sort(byGain());
        g.runes.sort(byGain());
        g.spells.sort(byGain());
        g.items.sort(Comparator.comparingDouble((AtlasModel.Option o) -> -(o.perThousand == null ? o.gain : o.perThousand))
                .thenComparing(o -> o.name));
        cut(g.conditions, 40);
        cut(g.items, 40);
        return g;
    }

    /**
     * The build the notes assemble against {@code theirs}: items by gain per gold up to five and boots, then keystone,
     * runes and spell. Fills the side guide's build (replacing an earlier one) and returns it.
     */
    private AtlasModel.Fixed build(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed f, Map<String, Double> theirs, int order,
                                   AtlasModel.SideGuide g) {
        g.build = new ArrayList<>();
        g.buildRunes = new ArrayList<>();
        AtlasModel.Fixed cur = new AtlasModel.Fixed();
        cur.items.addAll(f.items == null ? List.of() : f.items);
        cur.keystone = f.keystone;
        cur.runes.addAll(f.runes == null ? List.of() : f.runes);
        cur.spell = f.spell;
        cur.conditions.addAll(f.conditions == null ? List.of() : f.conditions);
        for (Long id : cur.items) {
            ItemDef it = catalog.item(id);
            AtlasModel.Option o = new AtlasModel.Option();
            o.itemId = id;
            o.name = it == null ? String.valueOf(id) : it.name;
            o.cost = it == null ? null : it.cost;
            o.key = "fixo";
            g.build.add(o);
        }
        for (int guard = 0; guard < 8; guard++) {
            long items = cur.items.stream().map(catalog::item).filter(it -> it != null && !it.boots()).count();
            boolean boots = cur.items.stream().map(catalog::item).anyMatch(it -> it != null && it.boots());
            if (items >= 5 && boots) {
                break;
            }
            Map<String, Double> mine = weights(mr, side, cur);
            double before = predict(mr, mine, theirs, order);
            AtlasModel.Option best = null;
            for (ItemDef it : catalog.buyable()) {
                if (cur.items.contains(it.id) || it.boots() && boots || !it.boots() && items >= 5 || !itemFits(it, cur.items)) {
                    continue;
                }
                AtlasModel.Option o = itemOption(mr, side, cur, mine, theirs, order, it, before);
                double v = o.perThousand == null ? o.gain : o.perThousand;
                if (best == null || v > (best.perThousand == null ? best.gain : best.perThousand)) {
                    best = o;
                }
            }
            if (best == null) {
                break;
            }
            cur.items.add(best.itemId);
            g.build.add(best);
        }
        for (String kind : List.of("fundamental", "runa", "feitico")) {
            for (int guard = 0; guard < 4; guard++) {
                Map<String, Double> mine = weights(mr, side, cur);
                AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
                Set<String> tags = tags(s, mine.keySet(), side);
                AtlasModel.Condition best = null;
                double bestGain = 0;
                for (AtlasModel.Condition c : s.conditions) {
                    if (!kind.equals(c.source) || mine.containsKey(side + ":" + c.key) || !fits(c, tags)) {
                        continue;
                    }
                    double gain = option(mr, side, mine, theirs, order, Map.of(side + ":" + c.key, 1.0)).gain;
                    if (gain > bestGain + 1e-9) {
                        best = c;
                        bestGain = gain;
                    }
                }
                if (best == null) {
                    break;
                }
                if ("fundamental".equals(kind)) {
                    cur.keystone = best.rune;
                } else if ("runa".equals(kind)) {
                    cur.runes.add(best.rune);
                } else {
                    cur.spell = best.spell;
                }
                if (!"runa".equals(kind)) {
                    break;
                }
            }
        }
        improve(mr, side, f, cur, theirs, order);
        // the build in purchase order, each item's gain over the ones before it (with the final page)
        Set<Long> fixed = new HashSet<>(f.items == null ? List.of() : f.items);
        g.build = new ArrayList<>();
        AtlasModel.Fixed prefix = copy(cur);
        prefix.items = new ArrayList<>();
        for (Long id : cur.items) {
            ItemDef it = catalog.item(id);
            if (fixed.contains(id) || it == null) {
                AtlasModel.Option o = new AtlasModel.Option();
                o.itemId = id;
                o.name = it == null ? String.valueOf(id) : it.name;
                o.cost = it == null ? null : it.cost;
                o.key = "fixo";
                g.build.add(o);
            } else {
                g.build.add(itemOption(mr, side, prefix, weights(mr, side, prefix), theirs, order, it));
            }
            prefix.items.add(id);
        }
        AtlasModel.Side s = "A".equals(side) ? mr.a : mr.b;
        g.buildKeystone = cur.keystone != null ? cur.keystone : s.keystone;
        g.buildRunes.addAll(cur.runes);
        g.buildSpell = cur.spell;
        g.buildRace = view(side, predict(mr, weights(mr, side, cur), theirs, order));
        return cur;
    }

    /**
     * Swaps of one chosen item (never a fixed one; boots for boots) for the one that raises the side's race the most,
     * until no swap helps: the greedy picks by gain per gold, which orders the purchases but does not make the best
     * whole build.
     */
    private void improve(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed f, AtlasModel.Fixed cur,
                         Map<String, Double> theirs, int order) {
        Set<Long> fixed = new HashSet<>(f.items == null ? List.of() : f.items);
        double best = view(side, predict(mr, weights(mr, side, cur), theirs, order));
        for (int pass = 0; pass < 3; pass++) {
            boolean changed = false;
            for (int i = 0; i < cur.items.size(); i++) {
                Long old = cur.items.get(i);
                if (fixed.contains(old)) {
                    continue;
                }
                ItemDef oi = catalog.item(old);
                boolean boots = oi != null && oi.boots();
                List<Long> others = new ArrayList<>(cur.items);
                others.remove(i);
                Long bestId = null;
                for (ItemDef it : catalog.buyable()) {
                    if (it.id == old || cur.items.contains(it.id) || it.boots() != boots || !itemFits(it, others)) {
                        continue;
                    }
                    cur.items.set(i, it.id);
                    double v = view(side, predict(mr, weights(mr, side, cur), theirs, order));
                    if (v > best + 0.05) {
                        best = v;
                        bestId = it.id;
                    }
                }
                cur.items.set(i, bestId != null ? bestId : old);
                changed |= bestId != null;
            }
            if (!changed) {
                break;
            }
        }
    }

    private AtlasModel.Option itemOption(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed f, Map<String, Double> mine,
                                         Map<String, Double> theirs, int order, ItemDef it) {
        return itemOption(mr, side, f, mine, theirs, order, it, predict(mr, mine, theirs, order));
    }

    /** An item's option with the prediction before it already known (the same for every item of one step). */
    private AtlasModel.Option itemOption(AtlasModel.MinuteResult mr, String side, AtlasModel.Fixed f, Map<String, Double> mine,
                                         Map<String, Double> theirs, int order, ItemDef it, double before) {
        AtlasModel.Fixed with = new AtlasModel.Fixed();
        with.items.addAll(f.items == null ? List.of() : f.items);
        with.items.add(it.id);
        with.keystone = f.keystone;
        with.runes.addAll(f.runes == null ? List.of() : f.runes);
        with.spell = f.spell;
        with.conditions.addAll(f.conditions == null ? List.of() : f.conditions);
        Map<String, Double> after = weights(mr, side, with);
        double now = predict(mr, after, theirs, order);
        AtlasModel.Option o = new AtlasModel.Option();
        o.key = "item:" + it.id;
        o.itemId = it.id;
        o.name = it.name;
        o.cost = it.cost;
        o.gain = "A".equals(side) ? now - before : before - now;
        o.perThousand = it.cost > 0 ? o.gain / it.cost * 1000 : null;
        Map<String, Double> parts = new LinkedHashMap<>();
        after.forEach((k, v) -> {
            if (!v.equals(mine.get(k))) {
                parts.put(k.substring(2), v - mine.getOrDefault(k, 0.0));
            }
        });
        o.parts = parts;
        return o;
    }

    private AtlasModel.Option option(AtlasModel.MinuteResult mr, String side, Map<String, Double> mine, Map<String, Double> theirs,
                                     int order, Map<String, Double> add) {
        Map<String, Double> after = new LinkedHashMap<>(mine);
        add.forEach((k, v) -> after.merge(k, v, Double::sum));
        double before = predict(mr, mine, theirs, order);
        double now = predict(mr, after, theirs, order);
        AtlasModel.Option o = new AtlasModel.Option();
        o.gain = "A".equals(side) ? now - before : before - now;
        return o;
    }

    private static double predict(AtlasModel.MinuteResult mr, Map<String, Double> mine, Map<String, Double> theirs, int order) {
        Map<String, Double> all = new LinkedHashMap<>(mine);
        all.putAll(theirs);
        if (order == 0 && mr.model != null) {
            return AtlasMath.expit(AtlasMath.modelLogit(mr.logits, AtlasMath.logit(mr.base), all, mr.model));
        }
        double[] f = order == 0 && mr.factors != null ? mr.factors : AtlasMath.factors(order);
        return mr.useLogit ? AtlasMath.predictLogit(mr.logits, AtlasMath.logit(mr.base), all, f)
                : AtlasMath.predict(mr.races, mr.base, all, f);
    }

    /** Side A's race in that side's own view (B's is 100 minus A's). */
    private static double view(String side, double raceA) {
        return "A".equals(side) ? raceA : 100 - raceA;
    }

    private static Set<String> tags(AtlasModel.Side s, Collection<String> keys, String side) {
        Set<String> tags = new HashSet<>();
        for (AtlasModel.Condition c : s.conditions) {
            if (keys.contains(side + ":" + c.key) && !"status".equals(c.source)) {
                tags.addAll(c.exclusive);
            }
        }
        return tags;
    }

    private static boolean fits(AtlasModel.Condition c, Set<String> tags) {
        if ("status".equals(c.source)) {
            return true;   // stats add up (the item spreads them on the levels)
        }
        for (String t : c.exclusive) {
            if (tags.contains(t)) {
                return false;
            }
        }
        return true;
    }

    /** An item can join these: not the same item group, no shared exclusive group. */
    private boolean itemFits(ItemDef it, List<Long> held) {
        for (Long id : held == null ? List.<Long>of() : held) {
            ItemDef h = catalog.item(id);
            if (h == null) {
                continue;
            }
            String gh = h.group == null ? h.name : h.group;
            String gi = it.group == null ? it.name : it.group;
            if (gh.equals(gi)) {
                return false;
            }
            for (String g : it.exclusiveGroups == null ? List.<String>of() : it.exclusiveGroups) {
                if (h.exclusiveGroups != null && h.exclusiveGroups.contains(g)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Comparator<AtlasModel.Option> byGain() {
        return Comparator.comparingDouble((AtlasModel.Option o) -> -o.gain).thenComparing(o -> o.name == null ? "" : o.name);
    }

    private static void cut(List<AtlasModel.Option> l, int n) {
        while (l.size() > n) {
            l.remove(l.size() - 1);
        }
    }

    private static double num(Object o, double def) {
        return o instanceof Number ? ((Number) o).doubleValue() : def;
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static String fmt(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf((long) Math.rint(v)) : String.valueOf(v);
    }
}
