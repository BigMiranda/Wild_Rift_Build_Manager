package com.ornnplanner.arena.draft;

import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What each number of the game's Item and Rune tabs is (seed estatisticas_partida.yml): per item or rune, in the
 * order the reader gives them (tools/leitor/estatisticas.py: "8/8" is two numbers, "06:24" is seconds), the sentence's
 * label, its kind (dano, cura, escudo, reducao, ouro, vezes, tempo, outro) and its unit (null = an amount, "%",
 * "segundos"). An item or rune not in it still shows its numbers, unlabelled. And the pure means of the item sheet.
 * Section {@code icones}: the number drawn over an item's icon in the side columns (tools/leitor/acumulos.py), with the
 * stat it is (`status`) and the modeled effect it replaces (`efeito`) when the real-match fights give it on top.
 */
public final class CountedStats {

    public static final class Label {
        public String rotulo;
        public String tipo;
        public String unidade;
        /** Rodada 31, part 2: what the number counts (absorvido | concedido | causado; null = none of those). */
        public String conta;
        /** Only in {@code icones}: the stat the icon's number is an amount of (null = shown only). */
        public String status;
        /** Only in {@code icones}: the item's modeled effect those stacks are (switched off where the read stat goes). */
        public String efeito;
    }

    private final Map<String, Map<String, List<Label>>> byTab;

    private final Set<String> executes = new LinkedHashSet<>();

    private CountedStats(Map<String, Map<String, List<Label>>> byTab) {
        this.byTab = byTab;
    }

    private static CountedStats loaded;

    /** The seed's catalog (read once). */
    @SuppressWarnings("unchecked")
    public static synchronized CountedStats load() {
        if (loaded != null) {
            return loaded;
        }
        Map<String, Map<String, List<Label>>> out = new LinkedHashMap<>();
        List<String> executes = new ArrayList<>();
        try (InputStream in = CountedStats.class.getResourceAsStream("/seed/estatisticas_partida.yml")) {
            Map<String, Object> y = in == null ? Map.of() : new Yaml().load(in);
            if (y.get("execucoes") instanceof List) {
                ((List<Object>) y.get("execucoes")).forEach(o -> executes.add(String.valueOf(o)));
            }
            for (String tab : List.of("itens", "runas", "icones")) {
                Map<String, List<Label>> names = new LinkedHashMap<>();
                Object section = y.get(tab);
                if (section instanceof Map) {
                    for (Map.Entry<String, Object> e : ((Map<String, Object>) section).entrySet()) {
                        List<Label> labels = new ArrayList<>();
                        Object v = e.getValue() instanceof Map ? List.of(e.getValue()) : e.getValue();
                        for (Object o : v instanceof List ? (List<Object>) v : List.of()) {
                            Map<String, Object> m = o instanceof Map ? (Map<String, Object>) o : Map.of("rotulo", String.valueOf(o));
                            Label l = new Label();
                            l.rotulo = m.get("rotulo") == null ? null : String.valueOf(m.get("rotulo"));
                            l.tipo = m.get("tipo") == null ? "outro" : String.valueOf(m.get("tipo"));
                            l.unidade = m.get("unidade") == null ? null : String.valueOf(m.get("unidade"));
                            l.conta = m.get("conta") == null ? null : String.valueOf(m.get("conta"));
                            l.status = m.get("status") == null ? null : String.valueOf(m.get("status"));
                            l.efeito = m.get("efeito") == null ? null : String.valueOf(m.get("efeito"));
                            labels.add(l);
                        }
                        names.put(e.getKey(), labels);
                    }
                }
                out.put(tab, names);
            }
        } catch (IOException e) {
            throw new IllegalStateException("estatisticas_partida.yml", e);
        }
        loaded = new CountedStats(out);
        loaded.executes.addAll(executes);
        return loaded;
    }

    /** The items and champions whose execution the game adds to the damage before mitigation (seed, execucoes): {@link PreMitigation}. */
    public Set<String> executes() {
        return executes;
    }

    private static Map<String, String> statCodes;

    /** A stat's code from its shop name ("Vida Máxima" -> "Max Health", seed precos_status.yml); unknown names stay. */
    @SuppressWarnings("unchecked")
    public static synchronized String statCode(String shopName) {
        if (statCodes == null) {
            Map<String, String> m = new LinkedHashMap<>();
            try (InputStream in = CountedStats.class.getResourceAsStream("/seed/precos_status.yml")) {
                Map<String, Object> raw = in == null ? Map.of() : new Yaml().load(in);
                raw.forEach((k, v) -> {
                    if (v instanceof Map && ((Map<String, Object>) v).get("loja") != null) {
                        m.put(String.valueOf(((Map<String, Object>) v).get("loja")), k);
                    }
                });
            } catch (IOException e) {
                throw new IllegalStateException("precos_status.yml", e);
            }
            statCodes = m;
        }
        return statCodes.getOrDefault(shopName, shopName);
    }

    /** The label of the number over an item's icon (null = not catalogued: shown with the generic one). */
    public Label icon(String item) {
        List<Label> l = of("icones", item);
        return l.isEmpty() ? null : l.get(0);
    }

    /** The whole catalog, for the screens ({itens: {name: [label]}, runas: {...}, icones: {name: [label]}}). */
    public Map<String, Map<String, List<Label>>> all() {
        return byTab;
    }

    /** The labels of one item ("itens") or rune ("runas"); empty when not catalogued. */
    public List<Label> of(String tab, String name) {
        return byTab.getOrDefault(tab, Map.of()).getOrDefault(name, List.of());
    }

    /**
     * The means of an item's numbers over the matches that show it: for each position, the mean and standard error per
     * match, per minute of the match and per 1000 gold of the item (only for amounts: a "%" or a time is meant as it is),
     * with how many matches had that number read. `games` holds, per match, [numbers, minutes].
     */
    public static List<Map<String, Object>> means(List<Label> labels, List<Object[]> games, Integer cost) {
        // a reading with more numbers than the catalog has is another row's or noise: left out (fewer is a reading
        // whose lower numbers were run over by a wrapped sentence: the ones read are the first ones)
        List<Object[]> kept = new ArrayList<>();
        for (Object[] g : games) {
            if (labels.isEmpty() || ((List<?>) g[0]).size() <= labels.size()) {
                kept.add(g);
            }
        }
        games = kept;
        int width = 0;
        for (Object[] g : games) {
            width = Math.max(width, ((List<?>) g[0]).size());
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < width; i++) {
            List<Double> raw = new ArrayList<>();
            List<Double> perMin = new ArrayList<>();
            for (Object[] g : games) {
                List<?> nums = (List<?>) g[0];
                if (i < nums.size() && nums.get(i) instanceof Number) {
                    double v = ((Number) nums.get(i)).doubleValue();
                    raw.add(v);
                    if (g[1] instanceof Number && ((Number) g[1]).doubleValue() > 0) {
                        perMin.add(v / ((Number) g[1]).doubleValue());
                    }
                }
            }
            if (raw.isEmpty()) {
                continue;
            }
            Label l = i < labels.size() ? labels.get(i) : null;
            boolean amount = l == null || l.unidade == null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("i", i);
            m.put("rotulo", l == null ? null : l.rotulo);
            m.put("tipo", l == null ? null : l.tipo);
            m.put("unidade", l == null ? null : l.unidade);
            if (l != null && l.conta != null) {
                m.put("conta", l.conta);
            }
            m.put("n", raw.size());
            m.put("media", RealMatchReportModel.round(RealMatchReportModel.meanSe(raw), 1));
            if (amount && !perMin.isEmpty()) {
                m.put("por_minuto", RealMatchReportModel.round(RealMatchReportModel.meanSe(perMin), 1));
            }
            if (amount && cost != null && cost > 0) {
                List<Double> perGold = new ArrayList<>();
                raw.forEach(v -> perGold.add(1000.0 * v / cost));
                m.put("por_mil_ouro", RealMatchReportModel.round(RealMatchReportModel.meanSe(perGold), 1));
            }
            out.add(m);
        }
        return out;
    }
}
