package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 40: the damage aimed at a player before mitigation ("Dano pré-mitigação sofrido") without the executions. The game
 * counts an execution of A Coletora as thousands of true damage there (about 7,000 per kill), though the victim only
 * lost the little health it had left. True damage passes no armor and no magic resistance, so what really was aimed is
 * what got through: the same attacker's true part in "Total de dano sofrido". Only the lines of an attacker who holds
 * an executing item or whose own kit executes (Pyke, Urgot...; estatisticas_partida.yml, execucoes) change; what was read is never written over.
 */
public final class PreMitigation {

    public static final String COLUMN = "Dano pré-mitigação sofrido";
    private static final String TAKEN = "Total de dano sofrido";

    private PreMitigation() {
    }

    /** What {@link #holders} looks at in a player: the items' names and the champion's. */
    public static List<String> with(Collection<String> items, Object champion) {
        List<String> out = new ArrayList<>(items);
        if (champion != null) {
            out.add(String.valueOf(champion).trim());
        }
        return out;
    }

    /** The players, of those given by {@link #with}, who execute. */
    public static Set<String> holders(Map<String, ? extends Collection<String>> items) {
        Set<String> out = new LinkedHashSet<>();
        items.forEach((key, names) -> {
            if (names != null && names.stream().anyMatch(CountedStats.load().executes()::contains)) {
                out.add(key);
            }
        });
        return out;
    }

    /** The items' names of a loadout as read or corrected ({itens: [{nome}]}), or already as names ({itens: [name]}). */
    public static List<String> names(Map<String, Object> gear) {
        List<String> out = new ArrayList<>();
        for (Object o : list(gear == null ? null : gear.get("itens"))) {
            if (o instanceof String) {
                out.add((String) o);
            } else if (map(o).get("nome") != null) {
                out.add(String.valueOf(map(o).get("nome")));
            }
        }
        return out;
    }

    /** What the executions added to a victim's column, by attacker ("a3" -> 7100); empty when nothing did. */
    public static Map<String, Double> added(Map<String, Object> measures, Set<String> holders) {
        Map<String, Double> out = new LinkedHashMap<>();
        Map<String, Object> tips = map(measures.get("dicas"));
        Map<String, Double> passed = new LinkedHashMap<>();
        for (Object l : list(map(map(tips.get("geral")).get(TAKEN)).get("linhas"))) {
            passed.merge(String.valueOf(map(l).get("jogador")), number(map(map(l).get("dano")).get("verdadeiro")), Double::sum);
        }
        for (Object l : list(map(map(tips.get("dano_sofrido")).get(COLUMN)).get("linhas"))) {
            String who = String.valueOf(map(l).get("jogador"));
            double extra = number(map(map(l).get("dano")).get("verdadeiro")) - passed.getOrDefault(who, 0.0);
            if (holders.contains(who) && extra > 0) {
                out.merge(who, extra, Double::sum);
            }
        }
        return out;
    }

    /** The same measures with the column (its total and its tooltip) free of the executions; the very same map when nothing changes. */
    public static Map<String, Object> without(Map<String, Object> measures, Set<String> holders) {
        Map<String, Double> added = added(measures, holders);
        if (added.isEmpty()) {
            return measures;
        }
        Map<String, Object> out = new LinkedHashMap<>(measures);
        double all = added.values().stream().mapToDouble(Double::doubleValue).sum();
        Map<String, Object> view = new LinkedHashMap<>(map(measures.get("dano_sofrido")));
        Map<String, Object> cell = new LinkedHashMap<>(map(view.get(COLUMN)));
        if (cell.get("valor") instanceof Number) {
            cell.put("valor", Math.max(0, number(cell.get("valor")) - all));
            view.put(COLUMN, cell);
            out.put("dano_sofrido", view);
        }
        Map<String, Object> tips = new LinkedHashMap<>(map(measures.get("dicas")));
        Map<String, Object> tipView = new LinkedHashMap<>(map(tips.get("dano_sofrido")));
        Map<String, Object> tip = new LinkedHashMap<>(map(tipView.get(COLUMN)));
        List<Object> lines = new ArrayList<>();
        for (Object o : list(tip.get("linhas"))) {
            Double extra = added.get(String.valueOf(map(o).get("jogador")));
            if (extra == null) {
                lines.add(o);
                continue;
            }
            Map<String, Object> line = new LinkedHashMap<>(map(o));
            Map<String, Object> types = new LinkedHashMap<>(map(line.get("dano")));
            types.put("verdadeiro", number(types.get("verdadeiro")) - extra);
            line.put("dano", types);
            line.put("valor", Math.max(0, number(line.get("valor")) - extra));
            lines.add(line);
        }
        tip.put("linhas", lines);
        tipView.put(COLUMN, tip);
        tips.put("dano_sofrido", tipView);
        out.put("dicas", tips);
        return out;
    }

    private static double number(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return o instanceof List ? (List<Object>) o : List.of();
    }
}
