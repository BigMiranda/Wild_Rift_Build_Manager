package com.ornnplanner.arena.fight;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Combat effects of the items and the summoner spells used in a fight ({@code seed/combate_<patch>.yml}). */
/** Built from the file's tree (the backend reads the YAML: {@code seed/NucleoBeans}). */
public class CombatCatalog {

    private final Map<String, List<Map<String, Object>>> items = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> spells = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> activations = new LinkedHashMap<>();
    private final Map<String, List<Map<String, Object>>> runes = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> triggers = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    /**
     * The passive of the shop a combat effect belongs to: its {@code passiva}, or the first named passive of the item
     * that gives no stats (the first named one if they all do); null = the item names none.
     */
    public static String passiveOf(com.ornnplanner.engine.Model.ItemDef item, Map<String, Object> effect) {
        Object named = effect.get("passiva");
        if (named != null) {
            return String.valueOf(named);
        }
        String first = null;
        for (com.ornnplanner.engine.Model.PassiveText p : item.passives) {
            if (p.name == null) {
                continue;
            }
            if (first == null) {
                first = p.name;
            }
            if (item.stats.stream().noneMatch(l -> p.name.equals(l.passive))) {
                return p.name;
            }
        }
        return first;
    }

    private final Map<String, Object> root;

    @SuppressWarnings("unchecked")
    public CombatCatalog(Map<String, Object> root) {
        this.root = root;
        items.putAll((Map<String, List<Map<String, Object>>>) root.get("itens"));
        spells.putAll((Map<String, Map<String, Object>>) root.get("feiticos"));
        activations.putAll((Map<String, Map<String, Object>>) root.getOrDefault("ativacao", Map.of()));
        runes.putAll((Map<String, List<Map<String, Object>>>) root.getOrDefault("runas", Map.of()));
        triggers.putAll((Map<String, Map<String, Object>>) root.getOrDefault("gatilhos", Map.of()));
    }

    /** Rodada 36: the file's tree it was built from (what a fight request carries). */
    public Map<String, Object> tree() {
        return root;
    }

    public List<Map<String, Object>> effects(String item) {
        return items.getOrDefault(item, List.of());
    }

    public Map<String, Object> spell(String name) {
        return spells.get(name);
    }

    public Map<String, Map<String, Object>> activations() {
        return activations;
    }

    /** Fight effects of a rune (the arena's procs: Electrocute, Grasp, Brutal...). */
    public List<Map<String, Object>> runeEffects(String rune) {
        return runes.getOrDefault(rune, List.of());
    }

    /**
     * When a conditional effect of the planner counts in the arena ("Item|Effect", rune or champion effect name);
     * null = no trigger written (it follows the build's switch for the whole fight).
     */
    public Map<String, Object> trigger(String key) {
        return triggers.get(key);
    }

    public Map<String, List<Map<String, Object>>> items() {
        return items;
    }

    /** Rodada 22: every trigger ("Item|Effect", rune or champion effect name), for the guide report's constancy. */
    public Map<String, Map<String, Object>> triggers() {
        return triggers;
    }
}
