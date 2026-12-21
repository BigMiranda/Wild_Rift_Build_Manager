package com.ornnplanner.arena.fight;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** A conditional effect of a build in a fight (moved out of {@code FighterBuilder} for the fight core, Rodada 36). */
/** A conditional effect of the planner (item passive, rune, champion effect) and when it counts in the arena. */
public class Triggered {
/** Stats of a one-shot kind (heal, shield, stasis): they enter a delta only when the effect lists them. */
public static final Set<String> ONE_SHOT = Set.of("Shield", "Magic Shield", "Physical Shield", "Heal",
        "Ally Shield", "Ally Heal", "Stasis");


    /** "Item|Effect" (item effects and the shop's conditional lines), rune or champion effect name. */
    public String key;
    /** Item, rune or champion effect it belongs to (the ledger's source). */
    public String source;
    public String effect;
    /** item | loja | runa | campeao */
    public String kind;
    /** The trigger (gatilhos of the combat file); null = none written: it follows the build's switch. */
    public Map<String, Object> spec;
    /** The trigger's "quando", or "estatico". */
    public String mode;
    /** The build's own switch for it. */
    public boolean buildOn;
    /** What it adds when it is on (stats, and shields / heals / stasis as effective stats). */
    public Map<String, Double> delta = new LinkedHashMap<>();
    /** Second of the fight at which it turns on, set by hand on the scenario (instead of its trigger). */
    public Double fixedAt;
    Long itemId;
    /** Stat codes its own lines give: a one-shot kind (heal, shield, stasis) enters its delta only when listed. */
    Set<String> own = new LinkedHashSet<>();

    /** Counts the whole fight as the build says: no trigger, it depends on the match (kills, stacks, mana). */
    public boolean followsBuild() {
        return "estatico".equals(mode);
    }

    /** Turned on by something in the fight (not static, not done by a fight effect, not impossible). */
    public boolean fightTriggered() {
        return !followsBuild() && !"modelado".equals(mode) && !"nunca".equals(mode);
    }
}
