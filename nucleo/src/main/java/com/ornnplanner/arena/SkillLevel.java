package com.ornnplanner.arena;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rodada 35: a player's level as limitations over any brain (the tactical rules, a league AI, a game plan): one AI, not
 * one AI per level. Each limitation is drawn from {@link Arena#unit} with the fighter's seed and a counter, so a fight
 * with a level is as deterministic as one without. A level with every limitation at zero changes nothing: the fight is
 * exactly the one of today ({@link #none}).
 * <ul>
 *   <li>{@code reacao}: seconds a threat must be there before it is answered (the dodge, the escape);</li>
 *   <li>{@code mira_graus} / {@code erro_mira}: the aimed abilities leave up to that many degrees off, and with that chance
 *   they go wide (three times the deviation);</li>
 *   <li>{@code distracao}: the chance a decision is lost (the fighter stands for that step: attacks and casts late);</li>
 *   <li>{@code visao}: the chance a threat (a projectile or zone coming) is not seen, so the dodge is not offered;</li>
 *   <li>{@code disciplina}: the chance a decision ignores the game plan (trades without the window, chases);</li>
 *   <li>{@code recursos}: the chance a decision may spend what the plan keeps (the cooldown held for the window or the
 *   escape).</li>
 * </ul>
 */
public final class SkillLevel {

    public String key = "dificil";
    public String name;
    public double reaction;
    public double aimDegrees;
    public double miss;
    public double blind;
    public double discipline;
    public double resources;
    public double distraction;
    /** The fighter's own stream of draws (set when the level is given to a slot). */
    public long seed;

    /** True when nothing is limited: the fight is the one without a level. */
    public boolean none() {
        return reaction <= 0 && aimDegrees <= 0 && miss <= 0 && blind <= 0 && discipline <= 0 && resources <= 0 && distraction <= 0;
    }

    /** A level from the seed's map (niveis_ia_<patch>.yml, one entry of `niveis`). */
    public static SkillLevel of(String key, Map<String, Object> m) {
        SkillLevel l = new SkillLevel();
        l.key = key;
        if (m == null) {
            return l;
        }
        l.name = m.get("nome") == null ? key : String.valueOf(m.get("nome"));
        l.reaction = num(m.get("reacao"));
        l.aimDegrees = num(m.get("mira_graus"));
        l.miss = num(m.get("erro_mira"));
        l.blind = num(m.get("visao"));
        l.discipline = num(m.get("disciplina"));
        l.resources = num(m.get("recursos"));
        l.distraction = num(m.get("distracao"));
        return l;
    }

    /** A copy with its own seed (one per fighter). */
    public SkillLevel withSeed(long s) {
        SkillLevel l = new SkillLevel();
        l.key = key;
        l.name = name;
        l.reaction = reaction;
        l.aimDegrees = aimDegrees;
        l.miss = miss;
        l.blind = blind;
        l.discipline = discipline;
        l.resources = resources;
        l.distraction = distraction;
        l.seed = s;
        return l;
    }

    /** The limitations in words (the report). */
    public Map<String, Object> describe() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("nivel", key);
        out.put("reacao", reaction);
        out.put("mira_graus", aimDegrees);
        out.put("erro_mira", miss);
        out.put("visao", blind);
        out.put("disciplina", discipline);
        out.put("recursos", resources);
        out.put("distracao", distraction);
        return out;
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }
}
