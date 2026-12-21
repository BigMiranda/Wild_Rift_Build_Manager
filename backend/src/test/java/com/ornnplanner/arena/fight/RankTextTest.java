package com.ornnplanner.arena.fight;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The numbers of a formula that the rank table does not have ({@code por_posto}): none may stay at the rank-1 value without
 * the seed saying that it is fixed or what is left to check. The fixture {@code frontend/test/texto-por-posto.json} gives the
 * frontend's twin the same texts ({@code -Dlevel.text.write=true} writes it again).
 */
class RankTextTest {

    static final File FIXTURE = new File("../frontend/test/texto-por-posto.json");
    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT);
    static Map<String, Map<String, Object>> champions;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = new ClassPathResource("seed/campeoes_7_3h.yml").getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            champions = cast(root.get("campeoes"));
        }
    }

    /** "Campeão · habilidade" -> its block, of the four abilities and the other form's. */
    static Map<String, Map<String, Object>> abilities() {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        champions.forEach((name, c) -> {
            List<Map<String, Object>> list = cast(c.getOrDefault("habilidades", List.of()));
            for (int i = 0; i < list.size(); i++) {
                out.put(name + " · " + (i == 3 ? "R" : i + 1), list.get(i));
            }
            Map<String, Object> other = cast(c.get("forma_alternativa"));
            List<Map<String, Object>> alt = other == null ? List.of() : cast(other.getOrDefault("habilidades", List.of()));
            for (int i = 0; i < alt.size(); i++) {
                out.put(name + " · forma " + (i + 1), alt.get(i));
            }
        });
        return out;
    }

    private static String levelText(Map<String, Object> a, int level) {
        return LevelText.at(String.valueOf(a.get("texto")), cast(a.get("por_nivel")), level);
    }

    @Test
    void everyFormulaNumberIsInTheTableOrSaysHowItGoesByRank() {
        List<String> loose = new ArrayList<>();
        abilities().forEach((where, a) -> {
            Map<String, Object> table = new LinkedHashMap<>(cast(a.getOrDefault("niveis", Map.of())));
            table.keySet().removeIf(k -> k.startsWith("Tempo de Recarga") || k.startsWith("Custo"));
            if (table.isEmpty()) {
                return;   // nothing of it goes by rank
            }
            List<Object[]> rows = AbilityParser.rows(table);
            String text = levelText(a, 15);
            Matcher m = AbilityParser.FORMULA.matcher(text);
            while (m.find()) {
                String[] raws = m.group(4).split(" \\+ ");
                boolean read = m.group(2).isEmpty() && !m.group(4).contains(" - ");
                for (String raw : raws) {
                    read &= AbilityParser.term(raw.trim(), rows) != null;
                }
                int at = m.start(4);
                for (String raw : raws) {
                    if (read && raw.trim().matches("[\\d.,]+") && AbilityParser.term(raw.trim(), rows).byRank.length == 1 && entry(a, text, at) == null) {
                        loose.add(where + ": " + m.group(4));
                    }
                    at += raw.length() + 3;
                }
            }
        });
        assertEquals(List.of(), loose);
    }

    private static Map<String, Object> entry(Map<String, Object> a, String text, int at) {
        return entries(a).stream().filter(e -> text.startsWith(String.valueOf(e.get("trecho")), at)).findFirst().orElse(null);
    }

    @Test
    void everyEntryIsInTheTextStartsAtItsNumberAndHasAValuePerRank() {
        List<String> wrong = new ArrayList<>();
        abilities().forEach((where, a) -> {
            Map<String, Object> table = cast(a.getOrDefault("niveis", Map.of()));
            int ranks = table.values().stream()
                    .mapToInt(v -> v instanceof List ? ((List<?>) v).size() : 1).max().orElse(1);
            for (Map<String, Object> e : entries(a)) {
                String piece = String.valueOf(e.get("trecho"));
                String id = where + ": \"" + piece + "\"";
                if (!levelText(a, 1).contains("(" + piece) && !levelText(a, 1).contains(" + " + piece)) {
                    wrong.add(id + " não começa uma parte da conta");
                }
                List<Number> values = cast(e.get("valores"));
                if (values == null) {
                    if (e.get("conferir") == null && !Boolean.TRUE.equals(e.get("fixo"))) {
                        wrong.add(id + " sem valores, sem fixo e sem dizer o que conferir");
                    }
                    continue;
                }
                double first = AbilityParser.parseNum(piece.replaceFirst("^([\\d.,]*\\d).*", "$1"));
                if (values.size() != ("R".equals(e.get("posto_de")) ? 3 : ranks) || Math.abs(values.get(0).doubleValue() - first) > 0.5) {
                    wrong.add(id + ": " + values + " não tem " + ranks + " postos ou não começa em " + first);
                }
                if (e.get("fonte") == null) {
                    wrong.add(id + " sem fonte");
                }
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void dariusHandleFollowsTheBlade() {
        AbilityParser.Damage q = AbilityParser.abilities(cast(champions.get("Darius")), 15).get(0).damage;
        assertArrayEquals(new double[] {17.5, 31.5, 45.5, 59.5}, q.terms.get(0).byRank, 1e-9);
        assertArrayEquals(new double[] {0.35, 0.4025, 0.455, 0.5075}, q.terms.get(1).byRank, 1e-9);
        // Shyvana's fireball as a dragon goes by the rank and by the champion's level
        Map<String, Object> e = abilities().get("Shyvana · 3");
        String text = levelText(e, 15);
        assertArrayEquals(new double[] {180, 230, 280, 330},
                AbilityParser.seedRanks(entries(e), text, text.indexOf("110 + 100%"), 15), 1e-9);
    }

    /** Alone in the area: the damage of the table, plus the level's part, times 1 + the table's multiplier. */
    @Test
    void mordekaiserAloneIsTheWholeDamageTimesTheMultiplier() {
        Map<String, Object> a = abilities().get("Mordekaiser · 1");
        double[] base = {80, 110, 140, 170};
        double[] times = {1.45, 1.5, 1.55, 1.6};
        for (int level : new int[] {1, 8, 15}) {
            String text = levelText(a, level);
            double[] alone = AbilityParser.seedRanks(entries(a), text, text.indexOf("122 + 101,5%"), level);
            for (int i = 0; i < 4; i++) {
                assertEquals((base[i] + 4 + 66 * (level - 1) / 14.0) * times[i], alone[i], 1e-6);
            }
        }
    }

    @Test
    void theFrontendHasTheSameTexts() throws Exception {
        List<Map<String, Object>> cases = new ArrayList<>();
        abilities().forEach((where, a) -> {
            if (!entries(a).isEmpty()) {
                Map<String, Object> c = new LinkedHashMap<>();
                c.put("onde", where);
                for (String k : List.of("texto", "niveis", "por_nivel", "por_posto")) {
                    c.put(k, a.get(k));
                }
                cases.add(c);
            }
        });
        if (Boolean.getBoolean("level.text.write")) {
            JSON.writeValue(FIXTURE, cases);
        }
        assertEquals(JSON.readTree(JSON.writeValueAsString(cases)), JSON.readTree(FIXTURE),
                "o texto por posto mudou: -Dlevel.text.write=true grava de novo");
    }

    private static List<Map<String, Object>> entries(Map<String, Object> a) {
        return cast(a.getOrDefault("por_posto", List.of()));
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object o) {
        return (T) o;
    }
}
