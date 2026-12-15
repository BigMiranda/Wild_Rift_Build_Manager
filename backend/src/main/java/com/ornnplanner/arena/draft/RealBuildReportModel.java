package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Partidas › Relatórios, the builds as they were played (pure): each player's build read as its core (the first two
 * non-boots items in the order of the end screen's slots, the ones that weigh most), its boots, the third and fourth
 * items, the rune page and the spells, grouped by champion and core or by core alone, with how those players did
 * (victory, and against their lane opponent: the trade of damage, the kill balance, the gold difference). It also
 * gives the glossary of the report's words: which champions of these matches are of each class and which champions,
 * items and cores made each build archetype. Association, never cause.
 */
public final class RealBuildReportModel {

    private RealBuildReportModel() {
    }

    public static final List<String> GROUPINGS = List.of("campeao", "nucleo");
    /** The lane measures a build row carries (the lane duels' own, without the victory, which the row has apart). */
    static final List<String> LANE = List.of("troca", "abates", "ouro");
    static final int MAX_GAMES = 30;

    /** One player of one match, with its lane duel's measures when it had a lane opponent. */
    static class Seen {
        RealMatchReportModel.Match m;
        RealMatchReportModel.Player p;
        Map<String, Double> lane = Map.of();
    }

    /** The item at a place of the order among the non-boots (1 = first), null when there is none. */
    static String at(RealMatchReportModel.Player p, int place) {
        for (Map.Entry<String, Integer> e : p.position.entrySet()) {
            if (e.getValue() == place) {
                return e.getKey();
            }
        }
        return null;
    }

    static String boots(RealMatchReportModel.Player p) {
        return at(p, 0);
    }

    /** The items in purchase order, the boots last (as the end screen shows them). */
    static List<String> ordered(RealMatchReportModel.Player p) {
        List<String> out = new ArrayList<>();
        p.position.entrySet().stream().filter(e -> e.getValue() > 0).sorted(Map.Entry.comparingByValue()).forEach(e -> out.add(e.getKey()));
        String b = boots(p);
        if (b != null) {
            out.add(b);
        }
        return out;
    }

    /**
     * The report: "voce" (the user's own builds) and "todos" (every player's), each by "campeao" (champion + core +
     * boots) and by "nucleo" (core + boots, any champion); a group of "todos" needs {@code min} players. Plus the
     * glossary.
     */
    public static Map<String, Object> report(List<RealMatchReportModel.Match> matches, int min, int limit) {
        Map<String, Map<String, Double>> laneOf = new HashMap<>();
        for (RealLaneReportModel.Duel d : RealLaneReportModel.duels(matches)) {
            laneOf.put(d.m.id + "|" + d.p.key, d.y);
        }
        List<Seen> all = new ArrayList<>();
        List<Seen> mine = new ArrayList<>();
        for (RealMatchReportModel.Match m : matches) {
            for (RealMatchReportModel.Player p : m.players) {
                if (p.champion == null || p.items.isEmpty()) {
                    continue;
                }
                Seen s = new Seen();
                s.m = m;
                s.p = p;
                s.lane = laneOf.getOrDefault(m.id + "|" + p.key, Map.of());
                all.add(s);
                if (p.me) {
                    mine.add(s);
                }
            }
        }
        Function<Seen, String> byChampion = s -> String.join("|", s.p.champion, nz(at(s.p, 1)), nz(at(s.p, 2)), nz(boots(s.p)));
        Function<Seen, String> byCore = s -> String.join("|", nz(at(s.p, 1)), nz(at(s.p, 2)), nz(boots(s.p)));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jogadores", all.size());
        out.put("seus", mine.size());
        out.put("minimo", min);
        Map<String, Object> you = new LinkedHashMap<>();
        you.put("campeao", groups(mine, byChampion, true, 1, limit));
        you.put("nucleo", groups(mine, byCore, false, 1, limit));
        out.put("voce", you);
        Map<String, Object> every = new LinkedHashMap<>();
        every.put("campeao", groups(all, byChampion, true, min, limit));
        every.put("nucleo", groups(all, byCore, false, min, limit));
        out.put("todos", every);
        out.put("glossario", glossary(matches));
        return out;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    static List<Map<String, Object>> groups(List<Seen> seen, Function<Seen, String> key, boolean champion, int min, int limit) {
        Map<String, List<Seen>> by = new LinkedHashMap<>();
        for (Seen s : seen) {
            by.computeIfAbsent(key.apply(s), k -> new ArrayList<>()).add(s);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (List<Seen> g : by.values()) {
            if (g.size() < min) {
                continue;
            }
            RealMatchReportModel.Player first = g.get(0).p;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("campeao", champion ? first.champion : null);
            Map<String, Integer> champs = new LinkedHashMap<>();
            g.forEach(s -> champs.merge(s.p.champion, 1, Integer::sum));
            row.put("campeoes", top(champs, 8));
            List<String> core = new ArrayList<>();
            core.add(at(first, 1));
            core.add(at(first, 2));
            row.put("nucleo", core);
            row.put("bota", boots(first));
            row.put("n", g.size());
            int won = 0;
            for (Seen s : g) {
                won += s.p.won ? 1 : 0;
            }
            row.put("vitoria", RealMatchReportModel.round(RealMatchReportModel.rate(won, g.size()), 4));
            Map<String, Object> lane = new LinkedHashMap<>();
            for (String k : LANE) {
                List<Double> v = new ArrayList<>();
                g.forEach(s -> {
                    if (s.lane.containsKey(k)) {
                        v.add(s.lane.get(k));
                    }
                });
                if (!v.isEmpty()) {
                    double[] ms = RealMatchReportModel.meanSe(v);
                    lane.put(k, new double[]{Math.round(ms[0] * 10000) / 10000.0, Math.round(ms[1] * 10000) / 10000.0, v.size()});
                }
            }
            row.put("rota", lane);
            Map<String, Integer> next = new LinkedHashMap<>();
            Map<String, Integer> pages = new LinkedHashMap<>();
            Map<String, Integer> spells = new LinkedHashMap<>();
            Map<String, Integer> keystones = new LinkedHashMap<>();
            for (Seen s : g) {
                for (int place = 3; place <= 4; place++) {
                    String it = at(s.p, place);
                    if (it != null) {
                        next.merge(it, 1, Integer::sum);
                    }
                }
                if (!s.p.runes.isEmpty() && s.p.runes.get(0) != null) {
                    keystones.merge(s.p.runes.get(0), 1, Integer::sum);
                    pages.merge(String.join("|", nz(s.p.runeTree), nz(s.p.secondaryTree), join(s.p.runes)), 1, Integer::sum);
                }
                if (!s.p.spells.isEmpty()) {
                    List<String> sp = new ArrayList<>(s.p.spells);
                    Collections.sort(sp);
                    spells.merge(String.join("|", sp), 1, Integer::sum);
                }
            }
            row.put("terceiro_quarto", top(next, 6));
            row.put("chaves", top(keystones, 3));
            List<Map<String, Object>> pageRows = new ArrayList<>();
            for (List<Object> e : top(pages, 3)) {
                String[] parts = ((String) e.get(0)).split("\\|", -1);
                Map<String, Object> pr = new LinkedHashMap<>();
                pr.put("arvore", parts[0].isEmpty() ? null : parts[0]);
                pr.put("arvore_secundaria", parts[1].isEmpty() ? null : parts[1]);
                List<String> runes = new ArrayList<>();
                for (int i = 2; i < parts.length; i++) {
                    runes.add(parts[i].isEmpty() ? null : parts[i]);
                }
                pr.put("runas", runes);
                pr.put("n", e.get(1));
                pageRows.add(pr);
            }
            row.put("paginas", pageRows);
            List<Map<String, Object>> spellRows = new ArrayList<>();
            for (List<Object> e : top(spells, 3)) {
                Map<String, Object> sr = new LinkedHashMap<>();
                sr.put("feiticos", List.of(((String) e.get(0)).split("\\|")));
                sr.put("n", e.get(1));
                spellRows.add(sr);
            }
            row.put("feiticos", spellRows);
            List<Seen> newest = new ArrayList<>(g);
            newest.sort(Comparator.comparingLong((Seen s) -> -s.m.id).thenComparing(s -> s.p.key));
            List<Map<String, Object>> games = new ArrayList<>();
            for (Seen s : newest.subList(0, Math.min(MAX_GAMES, newest.size()))) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("partida", s.m.id);
                x.put("jogador", s.p.key);
                x.put("campeao", s.p.champion);
                x.put("voce", s.p.me);
                x.put("venceu", s.p.won);
                x.put("itens", ordered(s.p));
                x.put("runas", s.p.runes);
                x.put("arvore", s.p.runeTree);
                x.put("arvore_secundaria", s.p.secondaryTree);
                x.put("feiticos", s.p.spells);
                x.put("rota", s.lane);
                games.add(x);
            }
            row.put("jogos", games);
            out.add(row);
        }
        out.sort(Comparator.comparingInt((Map<String, Object> r) -> -(int) r.get("n"))
                .thenComparingDouble(r -> -((double[]) r.get("vitoria"))[0])
                .thenComparing(r -> String.valueOf(r.get("campeao")) + r.get("nucleo") + r.get("bota")));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    private static String join(List<String> xs) {
        List<String> out = new ArrayList<>();
        xs.forEach(x -> out.add(nz(x)));
        return String.join("|", out);
    }

    /** The most counted keys first ([key, count]), ties by name. */
    static List<List<Object>> top(Map<String, Integer> counts, int k) {
        List<Map.Entry<String, Integer>> es = new ArrayList<>(counts.entrySet());
        es.sort(Comparator.comparingInt((Map.Entry<String, Integer> e) -> -e.getValue()).thenComparing(Map.Entry::getKey));
        List<List<Object>> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : es.subList(0, Math.min(k, es.size()))) {
            out.add(List.of(e.getKey(), e.getValue()));
        }
        return out;
    }

    /**
     * The words of the report, as these matches fill them: each champion class with the champions seen in it, and each
     * build archetype with the champions that built it, its most held items and its most common cores.
     */
    static Map<String, Object> glossary(List<RealMatchReportModel.Match> matches) {
        Map<String, Map<String, Integer>> classChamps = new java.util.TreeMap<>();
        Map<String, Map<String, Integer>> archChamps = new java.util.TreeMap<>();
        Map<String, Map<String, Integer>> archItems = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> archCores = new LinkedHashMap<>();
        Map<String, Integer> archN = new LinkedHashMap<>();
        for (RealMatchReportModel.Match m : matches) {
            for (RealMatchReportModel.Player p : m.players) {
                if (p.champion == null) {
                    continue;
                }
                if (p.cls != null) {
                    classChamps.computeIfAbsent(p.cls, k -> new LinkedHashMap<>()).merge(p.champion, 1, Integer::sum);
                }
                if (p.archetype != null) {
                    archN.merge(p.archetype, 1, Integer::sum);
                    archChamps.computeIfAbsent(p.archetype, k -> new LinkedHashMap<>()).merge(p.champion, 1, Integer::sum);
                    for (String it : new LinkedHashSet<>(p.items)) {
                        archItems.computeIfAbsent(p.archetype, k -> new LinkedHashMap<>()).merge(it, 1, Integer::sum);
                    }
                    String a = at(p, 1);
                    String b = at(p, 2);
                    if (a != null) {
                        archCores.computeIfAbsent(p.archetype, k -> new LinkedHashMap<>()).merge(a + "|" + nz(b), 1, Integer::sum);
                    }
                }
            }
        }
        Map<String, Object> classes = new LinkedHashMap<>();
        classChamps.forEach((c, champs) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("n", champs.values().stream().mapToInt(Integer::intValue).sum());
            x.put("campeoes", top(champs, 40));
            classes.put(c, x);
        });
        Map<String, Object> archetypes = new LinkedHashMap<>();
        archChamps.forEach((a, champs) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("n", archN.get(a));
            x.put("campeoes", top(champs, 15));
            x.put("itens", top(archItems.getOrDefault(a, Map.of()), 12));
            List<Map<String, Object>> cores = new ArrayList<>();
            for (List<Object> e : top(archCores.getOrDefault(a, Map.of()), 6)) {
                String[] parts = ((String) e.get(0)).split("\\|", -1);
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("nucleo", List.of(parts[0], parts[1]));
                c.put("n", e.get(1));
                cores.add(c);
            }
            x.put("nucleos", cores);
            archetypes.put(a, x);
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("classes", classes);
        out.put("arquetipos", archetypes);
        return out;
    }
}
