package com.ornnplanner.arena;

import com.ornnplanner.arena.AiResultRepository.Row;
import com.ornnplanner.arena.ai.PolicyRepository;
import com.ornnplanner.arena.fight.ChampionProfiles;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * The automatic brain: at each run it picks the brain of a slot from what the saved AIs have done (table ai_result), in
 * this order: the best AI of the champion that won this scenario; the best one in scenarios alike (the same enemies or
 * their classes, the same map, close minutes); the champion's best one; the best AI of its class; the tactical rules.
 * "Best" is the order of the criteria of {@code ia_automatica_<patch>.yml}.
 * <p>
 * A fight stays deterministic for its brains; which brain plays depends on the history, so the same scenario may change
 * of brain after a new AI wins it. The result says which one played and why.
 */
@Service
public class AutoBrain {

    public static final String AUTO = "auto";
    /** Saved in the champion's place: an AI of a class serves every champion of that class. */
    public static final String CLASS_PREFIX = "class:";
    /** Rodada 30: the objective of the team-fight AIs (5 x 5 at an objective, 3 x 3 in the river). */
    public static final String TEAM_OBJECTIVE = "liga_time";

    private final AiResultRepository results;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.ornnplanner.publico.PublicMode publicMode;
    private final PolicyRepository policies;
    private final ChampionProfiles profiles;
    private final List<String> criteria = new ArrayList<>();
    private final double closeMinutes;
    private final Map<String, Object> budget;
    private final double teamRadius;
    private final int teamMinimum;

    @SuppressWarnings("unchecked")
    public AutoBrain(AiResultRepository results, PolicyRepository policies, ChampionProfiles profiles,
                     @Value("${planner.seed.auto:classpath:seed/ia_automatica_7_3d.yml}") Resource file) {
        this.results = results;
        this.policies = policies;
        this.profiles = profiles;
        try (InputStream in = file.getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            ((List<Object>) root.get("criterios")).forEach(c -> criteria.add(String.valueOf(c)));
            closeMinutes = ((Number) ((Map<String, Object>) root.get("parecido")).get("minutos")).doubleValue();
            budget = (Map<String, Object>) root.get("orcamento");
            Map<String, Object> team = (Map<String, Object>) root.getOrDefault("luta_em_equipe", Map.of());
            teamRadius = ((Number) team.getOrDefault("raio", 1500)).doubleValue();
            teamMinimum = ((Number) team.getOrDefault("minimo", 3)).intValue();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }

    /** The default budget of "Treinar automaticamente". */
    public Map<String, Object> budget() {
        return budget;
    }

    /** The order of the criteria: negative when {@code a} is better. */
    public static int compare(List<String> criteria, Row a, Row b) {
        for (String c : criteria) {
            int r = 0;
            switch (c) {
                case "vitoria_limpa_sem_morrer":
                    r = Boolean.compare(b.won && b.clean && !b.died, a.won && a.clean && !a.died);
                    break;
                case "vitoria_sem_morrer":
                    r = Boolean.compare(b.won && !b.died, a.won && !a.died);
                    break;
                case "vitoria":
                    r = Boolean.compare(b.won, a.won);
                    break;
                case "mais_rapido":
                    // between two losses, the one that lasted longer did better
                    r = a.won ? Double.compare(a.time, b.time) : Double.compare(b.time, a.time);
                    break;
                case "mais_vida":
                    r = Double.compare(b.health, a.health);
                    break;
                default:
                    throw new IllegalStateException("Critério desconhecido: " + c);
            }
            if (r != 0) {
                return r;
            }
        }
        return 0;
    }

    public List<String> criteria() {
        return criteria;
    }

    // ------------------------------------------------------------------ the choice

    /** The brain of the champion at {@code slot} of a prepared scenario. */
    public BrainChoice choose(ArenaSetup.Scenario sc, List<Arena.Input> inputs, int slot) {
        Row me = print(sc, inputs, slot);
        String champion = inputs.get(slot).f.champion;
        Map<Long, PolicyRepository.Record> usable = new LinkedHashMap<>();
        policies.list(champion).stream().filter(PolicyRepository.Record::compatible).forEach(p -> usable.put(p.id, p));
        List<String> classes = profiles.classesOf(champion);
        for (String c : classes) {
            policies.list(CLASS_PREFIX + c).stream().filter(PolicyRepository.Record::compatible).forEach(p -> usable.put(p.id, p));
        }
        // Rodada 30: a team fight looks at the team-fight AIs, anything else at the others; a team fight with
        // none only takes a lane AI that won this scenario or one alike (Rodada 39)
        boolean teamFight = teamFight(inputs, slot);
        Map<Long, PolicyRepository.Record> team = new LinkedHashMap<>();
        usable.forEach((id, p) -> {
            if (TEAM_OBJECTIVE.equals(p.objective)) {
                team.put(id, p);
            }
        });
        BrainChoice c = new BrainChoice();
        c.fighter = slot;
        c.fight = teamFight ? "equipe" : "rota";
        if (teamFight && !team.isEmpty()) {
            usable.keySet().retainAll(team.keySet());
        } else {
            usable.keySet().removeAll(team.keySet());
            if (teamFight) {
                c.teamFallback = true;
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Row r : results.forChampion(champion)) {
            if (r.policyId != null && usable.containsKey(r.policyId)) {
                rows.add(r);
            }
        }
        Row exact = best(rows, r -> r.won && Objects.equals(r.scenarioKey, me.scenarioKey));
        if (exact != null) {
            return fill(c, "cenario", usable.get(exact.policyId), exact);
        }
        Row alike = best(rows, r -> r.won && Objects.equals(r.map, me.map) && Math.abs(r.minute - me.minute) <= closeMinutes
                && (r.enemies.equals(me.enemies) || r.enemyClasses.equals(me.enemyClasses)));
        if (alike != null) {
            return fill(c, "parecido", usable.get(alike.policyId), alike);
        }
        return general(c, champion, classes, usable, rows);
    }

    /**
     * Rodada 38: the choice with no scenario of its own (what the box plays as "auto"): the best AI in general, the
     * champion's saved one, its class's, else the tactical rules. {@code teamFight} picks the team-fight AIs first.
     */
    public BrainChoice general(String champion, boolean teamFight) {
        Map<Long, PolicyRepository.Record> usable = new LinkedHashMap<>();
        policies.list(champion).stream().filter(PolicyRepository.Record::compatible).forEach(p -> usable.put(p.id, p));
        List<String> classes = profiles.classesOf(champion);
        for (String cl : classes) {
            policies.list(CLASS_PREFIX + cl).stream().filter(PolicyRepository.Record::compatible).forEach(p -> usable.put(p.id, p));
        }
        Map<Long, PolicyRepository.Record> team = new LinkedHashMap<>();
        usable.forEach((id, p) -> {
            if (TEAM_OBJECTIVE.equals(p.objective)) {
                team.put(id, p);
            }
        });
        BrainChoice c = new BrainChoice();
        c.fight = teamFight ? "equipe" : "rota";
        if (teamFight && !team.isEmpty()) {
            usable.keySet().retainAll(team.keySet());
        } else {
            usable.keySet().removeAll(team.keySet());
            if (teamFight) {
                c.teamFallback = true;
            }
        }
        List<Row> rows = new ArrayList<>();
        for (Row r : results.forChampion(champion)) {
            if (r.policyId != null && usable.containsKey(r.policyId)) {
                rows.add(r);
            }
        }
        return general(c, champion, classes, usable, rows);
    }

    private BrainChoice general(BrainChoice c, String champion, List<String> classes, Map<Long, PolicyRepository.Record> usable,
                                List<Row> rows) {
        // Rodada 39: a team fight with no team-fight AI is the tactical rules' (an AI of the lane was measured in fights
        // of up to 2 x 2; past what it was trained on some stop casting). One that won this very scenario still plays it
        if (Boolean.TRUE.equals(c.teamFallback)) {
            return tactical(c);
        }
        // Rodada 21: an AI measured on the validation bank below the tactical rules is not used in general (the
        // tactical rules play better); a champion's own AI only if it also beats its class AI on the champion's bank
        Map<Long, PolicyRepository.Record> fit = new LinkedHashMap<>();
        usable.forEach((id, p) -> {
            if (!belowTactical(p, champion)) {
                fit.put(id, p);
            }
        });
        PolicyRepository.Record ofClass = null;
        for (String cl : classes) {
            ofClass = bestSaved(fit, CLASS_PREFIX + cl);
            if (ofClass != null) {
                break;
            }
        }
        PolicyRepository.Record classAi = ofClass;
        Map<Long, Boolean> gate = new java.util.HashMap<>();
        java.util.function.Predicate<PolicyRepository.Record> allowed = p -> fit.containsKey(p.id) && (p.champion.startsWith(CLASS_PREFIX)
                || gate.computeIfAbsent(p.id, id -> !Boolean.FALSE.equals(championOverClass(p, classAi, champion))));
        Row general = best(rows, r -> !usable.get(r.policyId).champion.startsWith(CLASS_PREFIX) && allowed.test(usable.get(r.policyId)));
        if (general != null) {
            return fill(c, "geral", usable.get(general.policyId), general);
        }
        Map<Long, PolicyRepository.Record> own = new LinkedHashMap<>();
        usable.forEach((id, p) -> {
            if (allowed.test(p)) {
                own.put(id, p);
            }
        });
        PolicyRepository.Record saved = bestSaved(own, champion);
        if (saved != null) {
            return fill(c, "geral", saved, null);
        }
        if (classAi != null) {
            return fill(c, "classe", classAi, null);
        }
        return tactical(c);
    }

    private static BrainChoice tactical(BrainChoice c) {
        c.kind = "tatico";
        c.brain = "tactical";
        return c;
    }

    /**
     * Rodada 30: whether the fight around {@code slot} is a team fight: at least {@code minimo} living champions of each
     * side within {@code raio} of it (itself counts on its side). Ragdolls and summons do not count.
     */
    public boolean teamFight(List<Arena.Input> inputs, int slot) {
        return ArenaPrep.teamFight(inputs, slot, teamRadius, teamMinimum);
    }

    /** The team fight's radius and minimum per side (the box's automatic brain reads them). */
    public Map<String, Object> teamRule() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("raio", teamRadius);
        m.put("minimo", teamMinimum);
        return m;
    }

    /** Where a new training of a champion starts from: its best AI, else the best of its class (null = zero weights). */
    public PolicyRepository.Record warmStart(String champion) {
        Map<Long, PolicyRepository.Record> usable = new LinkedHashMap<>();
        // Rodada 30: a lane training never starts from a team-fight AI
        policies.list(champion).stream().filter(PolicyRepository.Record::compatible)
                .filter(p -> !TEAM_OBJECTIVE.equals(p.objective)).forEach(p -> usable.put(p.id, p));
        List<Row> rows = new ArrayList<>();
        for (Row r : results.forChampion(champion)) {
            if (r.policyId != null && usable.containsKey(r.policyId)) {
                rows.add(r);
            }
        }
        Row best = best(rows, r -> true);
        PolicyRepository.Record out = best != null ? usable.get(best.policyId) : bestSaved(usable, champion);
        if (out == null) {
            for (String c : profiles.classesOf(champion)) {
                Map<Long, PolicyRepository.Record> ofClass = new LinkedHashMap<>();
                policies.list(CLASS_PREFIX + c).stream().filter(PolicyRepository.Record::compatible).forEach(p -> ofClass.put(p.id, p));
                out = bestSaved(ofClass, CLASS_PREFIX + c);
                if (out != null) {
                    break;
                }
            }
        }
        return out == null ? null : policies.find(out.id).orElse(null);
    }

    private interface Filter {
        boolean test(Row r);
    }

    /** The best row that passes; the current patch comes before the criteria (results of old patches only count alone). */
    private Row best(List<Row> rows, Filter f) {
        String patch = policies.gamePatch();
        Row out = null;
        Comparator<Row> order = Comparator.<Row, Boolean>comparing(r -> patch != null && !patch.equals(r.gamePatch))
                .thenComparing((a, b) -> compare(criteria, a, b));
        for (Row r : rows) {
            if (f.test(r) && (out == null || order.compare(r, out) < 0)) {
                out = r;
            }
        }
        return out;
    }

    /**
     * Rodada 21: whether an AI's matrix on the validation bank (played by this champion, else a class AI's rotation)
     * is below the tactical rules' in the same fights; false when never measured.
     */
    public boolean belowTactical(PolicyRepository.Record p, String champion) {
        double[] v = results.validation(p.id, champion);
        if (v == null && p.champion.startsWith(CLASS_PREFIX)) {
            v = results.validation(p.id, "*");
        }
        return v != null && v[0] < v[1] - 1e-9;
    }

    /**
     * Rodada 21: whether a champion's AI beats its class AI on the champion's validation (ai_validation); null = nothing to
     * compare (no matrix of either on that champion), the old order then.
     */
    public Boolean championOverClass(PolicyRepository.Record mine, PolicyRepository.Record cls, String champion) {
        if (cls == null || mine == null) {
            return null;
        }
        double[] c = results.validation(cls.id, champion);
        double[] m = results.validation(mine.id, champion);
        if (c == null && m == null) {
            return null;
        }
        if (m == null) {
            return false;
        }
        return c == null ? m[0] > m[1] : m[0] > c[0];
    }

    /**
     * An owner's saved AI with no fight behind it: accepted first, then one of the league (Rodada 21, validated on the
     * bank), the one that wins its own scenario, the newest.
     */
    private static PolicyRepository.Record bestSaved(Map<Long, PolicyRepository.Record> usable, String owner) {
        return usable.values().stream().filter(p -> p.champion.equalsIgnoreCase(owner))
                .max(Comparator.<PolicyRepository.Record, Boolean>comparing(p -> p.accepted)
                        .thenComparing(p -> "liga".equals(p.objective))
                        .thenComparing(p -> Boolean.TRUE.equals(p.winsScenario))
                        .thenComparingInt(p -> p.version)).orElse(null);
    }

    private static BrainChoice fill(BrainChoice c, String kind, PolicyRepository.Record p, Row r) {
        c.kind = kind;
        c.brain = "ai:" + p.id;
        c.policyId = p.id;
        c.version = p.version;
        c.owner = p.champion.startsWith(CLASS_PREFIX) ? p.champion.substring(CLASS_PREFIX.length()) : p.champion;
        if (r != null) {
            c.won = r.won;
            c.clean = r.clean;
            c.died = r.died;
            c.time = r.time;
        }
        return c;
    }

    // ------------------------------------------------------------------ the history

    /** Writes a fight: one row per champion whose brain is an AI or the automatic. */
    public void record(ArenaSetup.Scenario sc, List<Arena.Input> inputs, ArenaModel.Result r, String source) {
        if (publicMode != null && publicMode.on()) {
            return;   // the public version never writes: its fights do not enter the history
        }
        for (int k = 0; k < sc.fighters.size(); k++) {
            ArenaSetup.Slot s = sc.fighters.get(k);
            BrainChoice choice = inputs.get(k).autoChoice;
            String brain = choice != null ? choice.brain : s.brain;
            if (s.dummy != null || brain == null || choice == null && !brain.startsWith("ai:")) {
                continue;
            }
            Row row = print(sc, inputs, k);
            row.policyId = brain.startsWith("ai:") ? Long.valueOf(brain.substring(3)) : null;
            ArenaModel.FighterStats me = r.fighters.get(k);
            row.won = r.winner == s.team;
            row.died = me.deathTime != null;
            row.clean = true;
            for (ArenaModel.FighterStats f : r.fighters) {
                row.clean &= f.team == s.team || f.deathTime != null;
            }
            row.time = r.duration;
            row.health = me.health / Math.max(1, me.maxHealth);
            row.gamePatch = policies.gamePatch();
            row.source = source;
            results.insert(row);
        }
    }

    /** The fingerprint of a scenario from one slot's side: what makes two fights the same, or alike. */
    private Row print(ArenaSetup.Scenario sc, List<Arena.Input> inputs, int slot) {
        Arena.Input me = inputs.get(slot);
        Row r = new Row();
        r.champion = me.f.champion;
        r.minute = Math.round(me.f.minute * 10) / 10.0;
        r.map = "abismo";
        TreeSet<String> enemies = new TreeSet<>();
        TreeSet<String> classes = new TreeSet<>();
        List<String> sides = new ArrayList<>();
        for (int k = 0; k < inputs.size(); k++) {
            Arena.Input in = inputs.get(k);
            boolean enemy = in.f.team != me.f.team;
            if (enemy) {
                enemies.add(in.f.champion);
                List<String> cl = profiles.classesOf(in.f.champion);
                classes.addAll(cl.isEmpty() ? List.of(in.f.champion) : cl);
            }
            sides.add((k == slot ? "eu" : enemy ? "inimigo" : "aliado") + ":" + in.f.champion + ":" + in.f.minute + ":"
                    + new TreeSet<>(in.f.items.keySet()) + ":" + Math.round(in.x / 400) + ":" + Math.round(in.y / 300));
        }
        r.enemies = new ArrayList<>(enemies);
        r.enemyClasses = new ArrayList<>(classes);
        java.util.Collections.sort(sides);
        r.impression = String.join(" | ", sides) + " | zona " + (sc.safeZone == null ? "-" : sc.safeZone.team + ":" + sc.safeZone.depth)
                + " | " + ArenaService.duration(sc) + " s | ordens " + (sc.actions == null ? 0 : sc.actions.size());
        r.scenarioKey = EffectTestService.hash(r.impression);
        return r;
    }
}
