package com.ornnplanner.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.ornnplanner.arena.fight.LevelText;
import com.ornnplanner.seed.ChampionCatalog;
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
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The numbers that grow with the champion's level ({@link LevelText}, {@link LevelCurve}): none may be shown or summed as
 * the level-1 one without saying so. The fixture {@code frontend/test/texto-por-nivel.json} holds the same texts for the
 * frontend's twin ({@code -Dlevel.text.write=true} writes it again).
 */
class LevelTextTest {

    static final File FIXTURE = new File("../frontend/test/texto-por-nivel.json");
    static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().enable(SerializationFeature.INDENT_OUTPUT);
    static final Pattern MARKER = Pattern.compile("\\{nível\\}");
    /** A title, not a number. */
    static final String HEADER = "Atributos da Torre Evolutiva H-28G ({nível})";

    static Map<String, Map<String, Object>> champions;
    static ChampionCatalog catalog;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = new ClassPathResource("seed/campeoes_7_3h.yml").getInputStream()) {
            Map<String, Object> root = new Yaml().load(in);
            champions = cast(root.get("campeoes"));
        }
        catalog = new ChampionCatalog(new ClassPathResource("seed/campeoes_7_3h.yml"),
                new ClassPathResource("seed/precos_status.yml"));
    }

    /** "Campeão · habilidade" -> its block (passive, the four abilities, the other form's). */
    static Map<String, Map<String, Object>> texts() {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        champions.forEach((name, c) -> {
            if (c.get("passiva") != null) {
                out.put(name + " · P", cast(c.get("passiva")));
            }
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

    @Test
    void everyNumberThatGrowsHasItsRangeOrIsOnTheListToCheck() {
        List<String> wrong = new ArrayList<>();
        texts().forEach((where, a) -> {
            String text = String.valueOf(a.get("texto"));
            List<Map<String, Object>> entries = entries(a);
            List<Map<String, Object>> all = new ArrayList<>();
            for (Map<String, Object> e : entries) {
                if (LevelText.find(text, String.valueOf(e.get("trecho"))).isEmpty()) {
                    wrong.add(where + ": o trecho \"" + e.get("trecho") + "\" não está no texto");
                }
                if (e.get("nv15") == null && e.get("conferir") == null) {
                    wrong.add(where + ": \"" + e.get("trecho") + "\" sem nv15 e sem dizer o que conferir");
                }
                Map<String, Object> known = new LinkedHashMap<>(e);
                known.putIfAbsent("nv15", 1);   // covered: the value itself does not matter here
                all.add(known);
            }
            String left = LevelText.at(text.replace(HEADER, ""), all, 15);
            if (MARKER.matcher(left).find()) {
                wrong.add(where + ": um {nível} sem por_nivel");
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void theLevelOneTextIsTheGamesOwn() {
        List<String> wrong = new ArrayList<>();
        texts().forEach((where, a) -> {
            for (Map<String, Object> e : entries(a)) {
                if (e.get("nv15") == null || e.get("nv1") != null) {
                    continue;
                }
                String piece = String.valueOf(e.get("trecho"));
                String one = LevelText.at(piece, List.of(e), 1).replace("~", "");
                String number = one.replaceFirst("^([\\d.,]+).*", "$1").replace(".", "");
                if (!piece.replace(".", "").replaceFirst("^\\(", "").startsWith(number)) {
                    wrong.add(where + ": \"" + piece + "\" no nível 1 vira \"" + one + "\"");
                }
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void mordekaiserGoesFromThreeToTwelve() {
        Map<String, Object> p = texts().get("Mordekaiser · P");
        String text = String.valueOf(p.get("texto"));
        assertTrue(LevelText.at(text, entries(p), 1).contains("~3% de Penetração Mágica"));
        assertTrue(LevelText.at(text, entries(p), 9).contains("~9% de Penetração Mágica"));
        assertTrue(LevelText.at(text, entries(p), 15).contains("~12% de Penetração Mágica"));
        assertTrue(LevelText.at(text, entries(p), 15).contains("~9% de Velocidade de Movimento"));
        // the sheet's own number, once: the effect, not the panel's on top of it
        assertEquals(3, penetration(1), 1e-9);
        assertEquals(6, penetration(5), 1e-9);
        assertEquals(12, penetration(15), 1e-9);
    }

    private static double penetration(int level) {
        String code = ChampionCatalog.code("Mordekaiser");
        assertFalse(catalog.units().get(code).stats.containsKey("% Magic Penetration"), "the panel's value would be summed again");
        return catalog.toItems(code, ChampionCatalog.DEFAULT_ORDER, null, null, null, null, -1).stream()
                .flatMap(i -> i.item.stats.stream()).filter(l -> "% Magic Penetration".equals(l.type))
                .mapToDouble(l -> l.levelValues.get(level - 1)).sum();
    }

    /** The readings on the phone (19/12/2026): the heal at levels 1 and 15 without items, with 150 and with 1,400 more health. */
    @Test
    void maokaiHealsByTheLevelAndByHisHealth() {
        String code = ChampionCatalog.code("Maokai");
        List<Model.StatLine> heal = catalog.toItems(code, ChampionCatalog.DEFAULT_ORDER, null, Map.of("Seiva Mágica", 1), null, null, -1).stream()
                .flatMap(i -> i.item.stats.stream()).filter(l -> "Heal".equals(l.type)).collect(java.util.stream.Collectors.toList());
        assertEquals(2, heal.size());
        double[][] read = {{1, 690, 30}, {1, 840, 36}, {1, 2090, 86}, {15, 2482, 279}, {15, 2632, 294}, {15, 3882, 419}};
        for (double[] r : read) {
            double v = 0;
            for (Model.StatLine l : heal) {
                v += l.levelRatios != null ? l.levelRatios.get((int) r[0] - 1) * r[1] : l.levelValues.get((int) r[0] - 1);
            }
            assertEquals(r[2], Math.ceil(v - 1e-9), 1e-9, "nível " + r[0] + ", Vida " + r[1]);
        }
    }

    /** The panel (19/12/2026): no critical strike without Fury, 50% with 100, at levels 1 and 15. */
    @Test
    void tryndameresCriticalStrikeIsHisFury() {
        String code = ChampionCatalog.code("Tryndamere");
        assertFalse(catalog.units().get(code).stats.containsKey("% Critical Rate"), "the Fury would be summed twice");
        for (int fury : new int[] {0, 100}) {
            for (int level : new int[] {1, 15}) {
                assertEquals(fury / 2.0, catalog.toItems(code, ChampionCatalog.DEFAULT_ORDER, null, Map.of("Fúria da Batalha", fury), null, null, -1)
                        .stream().flatMap(i -> i.item.stats.stream()).filter(l -> "% Critical Rate".equals(l.type))
                        .mapToDouble(l -> l.levelValues.get(level - 1)).sum(), 1e-9);
            }
        }
    }

    /** A stat the panel showed and the passive gives must be one or the other, never two different numbers summed. */
    @Test
    void noPassiveIsSummedOnTopOfThePanel() {
        Map<String, Model.UnitProfile> units = catalog.units();
        List<String> twice = new ArrayList<>();
        java.util.Set<String> base = java.util.Set.of("Max Health", "Max Mana", "Health Regen", "Mana Regen", "Armor",
                "Magic Resistance", "Attack Damage", "% Attack Speed");
        units.forEach((code, u) -> catalog.toItems(code, ChampionCatalog.DEFAULT_ORDER, null, null, null, null, -1).forEach(i ->
                i.item.stats.stream().filter(l -> !l.conditional && l.levelValues != null && !base.contains(l.type) && u.stats.containsKey(l.type)
                        && !"Move Speed".equals(l.type)).forEach(l -> twice.add(u.name + ": " + l.type))));
        assertEquals(List.of(), twice);
    }

    @Test
    void stepsAndStraightLines() {
        assertEquals(3, LevelCurve.at(3, 12, List.of(1, 5, 9, 13), 4), 1e-9);
        assertEquals(6, LevelCurve.at(3, 12, List.of(1, 5, 9, 13), 5), 1e-9);
        assertEquals(12, LevelCurve.at(3, 12, List.of(1, 5, 9, 13), 15), 1e-9);
        assertEquals(17, LevelCurve.at(7, List.of(7, 12, 17, 22), List.of(1, 7, 10, 13), 12), 1e-9);
        assertEquals(7.5, LevelCurve.at(5, 10, null, 8), 1e-9);
        assertEquals(10, LevelCurve.at(5, 10, null, 99), 1e-9);
    }

    @Test
    void theFrontendReadsTheSameTexts() throws Exception {
        List<Map<String, Object>> cases = new ArrayList<>();
        texts().forEach((where, a) -> {
            String text = String.valueOf(a.get("texto"));
            if (entries(a).isEmpty() && !text.contains("× {nível}")) {
                return;
            }
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("onde", where);
            c.put("texto", text);
            c.put("por_nivel", entries(a));
            Map<String, Object> at = new LinkedHashMap<>();
            for (int level : new int[] {1, 6, 15}) {
                at.put(String.valueOf(level), LevelText.at(text, entries(a), level));
            }
            c.put("niveis", at);
            cases.add(c);
        });
        if (Boolean.getBoolean("level.text.write")) {
            JSON.writeValue(FIXTURE, cases);
        }
        assertEquals(JSON.readTree(JSON.writeValueAsString(cases)), JSON.readTree(FIXTURE),
                "o texto por nível mudou: -Dlevel.text.write=true grava de novo");
    }

    private static List<Map<String, Object>> entries(Map<String, Object> a) {
        return cast(a.getOrDefault("por_nivel", List.of()));
    }

    @SuppressWarnings("unchecked")
    private static <T> T cast(Object o) {
        return (T) o;
    }
}
