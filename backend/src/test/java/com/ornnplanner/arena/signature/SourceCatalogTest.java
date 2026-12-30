package com.ornnplanner.arena.signature;

import com.ornnplanner.seed.SeedYaml;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 40: the catalogue covers every passive, ability, rune and spell of the current patch (and nothing else), its
 * words are the vocabulary's, every excerpt is literally in the game's text, and it agrees with the fight's kit sheets.
 */
class SourceCatalogTest {

    private static final String PATCH = "_7_3i.yml";
    private final SourceCatalog catalog = new SourceCatalog(seed("formas_dano_vida"));

    private static Map<String, Object> seed(String name) {
        return SeedYaml.load(new ClassPathResource("seed/" + name + (name.endsWith(".yml") ? "" : PATCH)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private static List<?> list(Object o) {
        return o instanceof List ? (List<?>) o : List.of();
    }

    private static String plain(Object text) {
        return String.valueOf(text).trim().replaceAll("\\s+", " ");
    }

    /** group -> key -> the game's text, from the seeds the app plays with. */
    private static Map<String, Map<String, String>> texts() {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        Map<String, String> champions = new LinkedHashMap<>();
        map(seed("campeoes").get("campeoes")).forEach((name, o) -> {
            Map<String, Object> c = map(o);
            champions.put(name + "|P", plain(map(c.get("passiva")).get("texto")));
            String[] slots = {"1", "2", "3", "R"};
            List<?> abilities = list(c.get("habilidades"));
            for (int i = 0; i < abilities.size(); i++) champions.put(name + "|" + slots[i], plain(map(abilities.get(i)).get("texto")));
            Object form = c.get("forma_alternativa");
            List<?> other = form instanceof Map ? list(map(form).get("habilidades")) : list(form);
            for (int i = 0; i < other.size(); i++) champions.put(name + "|F" + (i + 1), plain(map(other.get(i)).get("texto")));
        });
        out.put("campeoes", champions);
        Map<String, String> items = new LinkedHashMap<>();
        map(seed("loja").get("itens")).forEach((name, o) -> {
            List<?> passives = list(map(o).get("passivas"));
            for (int i = 0; i < passives.size(); i++) {
                Map<String, Object> p = map(passives.get(i));
                Object n = p.get("nome");
                items.put(name + "|" + (n == null || String.valueOf(n).isEmpty() ? "passiva" + (i + 1) : n), plain(p.get("texto")));
            }
        });
        out.put("itens", items);
        Map<String, String> runes = new LinkedHashMap<>();
        for (String g : List.of("fundamentais", "runas"))
            map(seed("runas").get(g)).forEach((n, o) -> runes.put(n, plain(map(o).get("texto"))));
        out.put("runas", runes);
        Map<String, String> spells = new LinkedHashMap<>();
        map(seed("feiticos").get("feiticos")).forEach((n, o) -> spells.put(n, plain(map(o).get("texto"))));
        out.put("feiticos", spells);
        return out;
    }

    @Test
    void coversEverySourceOfThePatchAndNothingElse() {
        assertEquals("7.3i", catalog.patch());
        texts().forEach((group, texts) -> assertEquals(texts.keySet(), new LinkedHashSet<>(catalog.group(group).keySet()), group));
        assertTrue(catalog.group("mapa").size() >= 20);
    }

    @Test
    void everyExcerptIsInTheGamesText() {
        List<String> wrong = new ArrayList<>();
        texts().forEach((group, texts) -> catalog.group(group).forEach((key, s) -> {
            for (SourceCatalog.Line l : s.all())
                if (l.trecho == null || l.trecho.isEmpty() || !texts.get(key).contains(l.trecho)) wrong.add(group + " " + key + ": " + l.trecho);
        }));
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyMapLinePointsToAnExistingField() {
        Map<String, Object> objectives = seed("objetivos_7_3d.yml");
        List<String> wrong = new ArrayList<>();
        catalog.group("mapa").forEach((key, s) -> {
            for (SourceCatalog.Line l : s.all()) {
                Object at = objectives;
                for (String step : String.valueOf(l.caminho).split("\\.")) at = map(at).get(step);
                if (at == null) wrong.add(key + ": " + l.caminho);
            }
        });
        assertEquals(List.of(), wrong);
    }

    @Test
    void everyWordIsInTheVocabulary() {
        List<String> wrong = new ArrayList<>();
        for (String group : SourceCatalog.GROUPS)
            catalog.group(group).forEach((key, s) -> {
                String at = group + " " + key;
                for (SourceCatalog.Line l : s.dano) {
                    one(wrong, at, "tipo", l.tipo);
                    one(wrong, at, "entrega", l.entrega);
                    one(wrong, at, "ritmo", l.ritmo);
                    one(wrong, at, "alvos", l.alvos);
                    if (l.escala.isEmpty()) wrong.add(at + ": dano sem escala");
                }
                for (SourceCatalog.Line l : s.sobrevive) {
                    one(wrong, at, "forma", l.forma);
                    one(wrong, at, "para", l.para);
                    one(wrong, at, "gatilho", l.gatilho);
                    if ("controle".equals(l.forma) == l.controle.isEmpty()) wrong.add(at + ": controle sem dizer qual, ou dito fora dele");
                    l.controle.forEach(c -> one(wrong, at, "controle", c));
                }
                for (SourceCatalog.Line l : s.combate) one(wrong, at, "contra", l.contra);
                for (SourceCatalog.Line l : s.fortalece) {
                    if (l.status.isEmpty()) wrong.add(at + ": fortalece sem status");
                    l.status.forEach(c -> one(wrong, at, "status", c));
                }
                for (SourceCatalog.Line l : s.all()) l.escala.forEach(c -> one(wrong, at, "escala", c));
            });
        assertEquals(List.of(), wrong);
    }

    private void one(List<String> wrong, String at, String field, String word) {
        if (word == null || !catalog.vocabulary().get(field).contains(word)) wrong.add(at + ": " + field + " = " + word);
    }

    @Test
    void everyFormOfSurvivingSaysWhatItAnswersAndWhatCancelsIt() {
        assertEquals(new LinkedHashSet<>(catalog.vocabulary().get("forma")).size(), catalog.relations().size());
        Set<String> words = new LinkedHashSet<>(List.of("execucao"));
        catalog.vocabulary().values().forEach(words::addAll);
        catalog.relations().forEach((form, r) -> {
            assertTrue(catalog.vocabulary().get("forma").contains(form), form);
            assertTrue(!r.responde.isEmpty(), form);
            for (List<String> of : List.of(r.responde, r.naoResponde, r.cancela)) assertTrue(words.containsAll(of), form + " " + of);
            for (String pace : new String[]{r.melhor, r.pior}) assertTrue(pace == null || catalog.vocabulary().get("ritmo").contains(pace), form);
        });
    }

    /** The fight's sheets and the texts were read apart: where they differ is known and written, never silent. */
    @Test
    void agreesWithTheKitSheets() {
        Set<String> known = Set.of("Corki|R tipo magico", "Sivir|3 escudo", "Kennen|2 controle");
        Set<String> different = new LinkedHashSet<>();
        map(seed("kits").get("campeoes")).forEach((name, o) -> map(map(o).get("habilidades")).forEach((slot, h) -> {
            SourceCatalog.Source s = catalog.group("campeoes").get(name + "|" + slot);
            if (s == null) return;
            String at = name + "|" + slot + " ";
            Set<String> types = new LinkedHashSet<>();
            types(h, types);
            for (SourceCatalog.Line l : s.dano) types.remove(l.tipo);
            types.forEach(t -> different.add(at + "tipo " + t));
            Set<String> forms = new LinkedHashSet<>();
            Set<String> scales = new LinkedHashSet<>();
            for (SourceCatalog.Line l : s.sobrevive) forms.add(l.forma);
            for (SourceCatalog.Line l : s.all()) scales.addAll(l.escala);
            for (String scale : List.of("vida_max_alvo", "vida_atual_alvo", "vida_perdida_alvo"))
                if (has(h, Set.of(scale)) && !scales.contains(scale)) different.add(at + scale);
            if (has(h, Set.of("escudo")) && forms.stream().noneMatch(f -> f.startsWith("escudo"))) different.add(at + "escudo");
            if (has(h, Set.of("cura", "cura_por_campeao", "cura_aliados", "vampirismo")) && !forms.contains("cura") && !forms.contains("vampirismo"))
                different.add(at + "cura");
            if (has(h, Set.of("atordoa", "arremessa", "enraiza", "lentidao", "silencia", "provoca", "amedronta", "encanta", "puxa", "afasta", "suprime"))
                    && !forms.contains("controle")) different.add(at + "controle");
            if (has(h, Set.of("mobilidade", "salta")) && !forms.contains("mobilidade")) different.add(at + "mobilidade");
        }));
        assertEquals(new java.util.TreeSet<>(known), new java.util.TreeSet<>(different));
    }

    private static void types(Object o, Set<String> out) {
        if (o instanceof Map) {
            Object t = map(o).get("tipo");
            if (t != null && Set.of("fisico", "magico", "verdadeiro", "adaptativo").contains(String.valueOf(t))) out.add(String.valueOf(t));
            map(o).values().forEach(v -> types(v, out));
        }
        list(o).forEach(v -> types(v, out));
    }

    private static boolean has(Object o, Set<String> keys) {
        for (Map.Entry<String, Object> e : map(o).entrySet()) if (keys.contains(e.getKey()) || has(e.getValue(), keys)) return true;
        for (Object v : list(o)) if (has(v, keys)) return true;
        return false;
    }
}
