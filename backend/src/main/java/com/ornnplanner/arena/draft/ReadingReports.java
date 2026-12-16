package com.ornnplanner.arena.draft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The user's reports of what the reader misread in a match (the form's `denuncias`, pure): each one says where (a
 * player's K / D / A, a Dados cell, the numbers of an item or rune on the Item / Rune tabs), what was read and, when
 * the user knows it, what is right. A report with the right value is applied over the player's numbers ("corrigido",
 * the read value kept beside it as `lido`); one without only marks the place for the reader's next round. The prints
 * of a report are copied apart (capturas/casos-leitor/denuncias), so the reader can learn from them after the
 * collector deletes the match's screenshots.
 * <pre>
 * {jogador: "a1", tipo: "kda",     certo: {abates, mortes, assistencias}, lido: {...}, nota, em, prints: [...]}
 * {jogador: "a3", tipo: "celula",  visao: "dano_causado", coluna: "Dano causado", certo: {valor, pct}, lido: {...}, ...}
 * {jogador: "i2", tipo: "numeros", aba: "itens", linha: 2, certo: [2719, 5815], lido: [...], ...}
 * </pre>
 * A later report of the same place replaces an earlier one's value.
 */
public final class ReadingReports {

    public static final List<String> TYPES = List.of("kda", "celula", "numeros");

    private ReadingReports() { }

    /** The match's screenshots that show a report's place (names as the collector saves them, without extension). */
    public static List<String> screensFor(Map<String, Object> report, List<String> files) {
        String type = String.valueOf(report.get("tipo"));
        String k = String.valueOf(report.get("jogador"));
        List<String> out = new ArrayList<>();
        for (String f : files) {
            boolean take;
            switch (type) {
                case "kda":
                    take = f.startsWith("01-placar") || f.matches("10-dados-[0-3]-.*");
                    break;
                case "celula":
                    take = f.matches("10-dados-\\d-" + java.util.regex.Pattern.quote(String.valueOf(report.get("visao"))) + "\\..*")
                            || f.startsWith("11-") && f.contains(String.valueOf(report.get("visao")));
                    break;
                case "numeros":
                    take = f.startsWith(("runas".equals(report.get("aba")) ? "20-runa-" : "30-item-") + k + ".");
                    break;
                default:
                    take = false;
            }
            if (take) {
                out.add(f);
            }
        }
        return out;
    }

    /** Whether a report is well formed (a known type, a player, its place). */
    public static String invalid(Map<String, Object> r) {
        if (!TYPES.contains(String.valueOf(r.get("tipo")))) {
            return "tipo de denúncia desconhecido: " + r.get("tipo");
        }
        if (!ImportedMatchService.KEYS.contains(String.valueOf(r.get("jogador")))) {
            return "jogador desconhecido: " + r.get("jogador");
        }
        if ("celula".equals(r.get("tipo")) && (r.get("visao") == null || r.get("coluna") == null)) {
            return "a célula precisa da visão e da coluna";
        }
        if ("numeros".equals(r.get("tipo")) && (!(r.get("linha") instanceof Number) || !List.of("itens", "runas").contains(String.valueOf(r.get("aba"))))) {
            return "os números precisam da aba (itens / runas) e da linha";
        }
        return null;
    }

    /** A player's numbers as the reader read them: every earlier correction taken back. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> strip(Map<String, Object> measures) {
        Map<String, Object> out = new LinkedHashMap<>(measures);
        out.remove("kda");
        for (Map.Entry<String, Object> e : measures.entrySet()) {
            if (!(e.getValue() instanceof Map) || "estatisticas".equals(e.getKey())) {
                continue;
            }
            Map<String, Object> cols = new LinkedHashMap<>((Map<String, Object>) e.getValue());
            boolean changed = false;
            for (Map.Entry<String, Object> c : cols.entrySet()) {
                if (c.getValue() instanceof Map && ((Map<String, Object>) c.getValue()).containsKey("lido")) {
                    c.setValue(((Map<String, Object>) c.getValue()).get("lido"));
                    changed = true;
                }
            }
            if (changed) {
                out.put(e.getKey(), cols);
            }
        }
        if (measures.get("estatisticas") instanceof Map) {
            Map<String, Object> st = new LinkedHashMap<>((Map<String, Object>) measures.get("estatisticas"));
            for (Map.Entry<String, Object> tab : st.entrySet()) {
                if (!(tab.getValue() instanceof List)) {
                    continue;
                }
                List<Object> rows = new ArrayList<>();
                for (Object row : (List<Object>) tab.getValue()) {
                    if (row instanceof Map && ((Map<String, Object>) row).containsKey("lido")) {
                        Map<String, Object> r = new LinkedHashMap<>((Map<String, Object>) row);
                        r.put("numeros", r.remove("lido"));
                        r.remove("corrigido");
                        row = r;
                    }
                    rows.add(row);
                }
                tab.setValue(rows);
            }
            out.put("estatisticas", st);
        }
        return out;
    }

    /** A player's numbers with the reports that carry a right value applied, in order (the later one wins). */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> apply(Map<String, Object> measures, String player, List<Map<String, Object>> reports) {
        Map<String, Object> out = strip(measures);
        for (Map<String, Object> r : reports == null ? List.<Map<String, Object>>of() : reports) {
            Object right = r.get("certo");
            if (!player.equals(r.get("jogador")) || right == null || invalid(r) != null) {
                continue;
            }
            switch (String.valueOf(r.get("tipo"))) {
                case "kda": {
                    Map<String, Object> kda = new LinkedHashMap<>((Map<String, Object>) right);
                    kda.put("corrigido", true);
                    out.put("kda", kda);
                    break;
                }
                case "celula": {
                    String view = String.valueOf(r.get("visao"));
                    Map<String, Object> cols = new LinkedHashMap<>(out.get(view) instanceof Map ? (Map<String, Object>) out.get(view) : Map.of());
                    Object read = cols.get(String.valueOf(r.get("coluna")));
                    Map<String, Object> cell = new LinkedHashMap<>((Map<String, Object>) right);
                    cell.put("corrigido", true);
                    cell.put("lido", read instanceof Map && ((Map<String, Object>) read).containsKey("lido") ? ((Map<String, Object>) read).get("lido") : read);
                    cols.put(String.valueOf(r.get("coluna")), cell);
                    out.put(view, cols);
                    break;
                }
                case "numeros": {
                    if (!(out.get("estatisticas") instanceof Map)) {
                        break;
                    }
                    Map<String, Object> st = new LinkedHashMap<>((Map<String, Object>) out.get("estatisticas"));
                    String tab = String.valueOf(r.get("aba"));
                    List<Object> rows = st.get(tab) instanceof List ? new ArrayList<>((List<Object>) st.get(tab)) : new ArrayList<>();
                    int line = ((Number) r.get("linha")).intValue();
                    if (line < 0 || line >= rows.size() || !(rows.get(line) instanceof Map)) {
                        break;
                    }
                    Map<String, Object> row = new LinkedHashMap<>((Map<String, Object>) rows.get(line));
                    row.putIfAbsent("lido", row.get("numeros"));
                    row.put("numeros", right);
                    row.put("corrigido", true);
                    rows.set(line, row);
                    st.put(tab, rows);
                    out.put("estatisticas", st);
                    break;
                }
                default:
                    break;
            }
        }
        return out;
    }
}
