package com.ornnplanner.arena.signature;

import com.ornnplanner.seed.SeedYaml;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 40: how every source of the game deals damage and preserves life ({@code formas_dano_vida_<patch>.yml}): each
 * champion's passive and abilities, each item's passives, the runes, the spells and the map (buffs, epic monsters,
 * structures), one line per effect with the excerpt of the game's text that proves it. The seed also says what each
 * form of surviving answers and what cancels it ({@link Relation}). It holds words, not magnitudes: how much a champion
 * deals of each is measured. The flat stats of an item (health, armor, penetration) are the shop's, not repeated here.
 */
@Component
public class SourceCatalog {

    /** One classified effect. The fields that do not apply to its group are null / empty. */
    public static class Line {
        /** dano: fisico | magico | verdadeiro | adaptativo. */
        public String tipo;
        /** sobrevive: the form of surviving. */
        public String forma;
        /** combate: what it cancels of the other side. */
        public String contra;
        /** fortalece: the stats it gives. */
        public List<String> status = List.of();
        /** What its number grows with. */
        public List<String> escala = List.of();
        public List<String> controle = List.of();
        public String para;
        public String entrega;
        public String ritmo;
        public String alvos;
        public String gatilho;
        /** Kills below a share of health: the share, or 0 when the text gives no fraction (null = does not execute). */
        public Double execucao;
        public String condicao;
        /** The literal excerpt of the game's text, or (map only) the field of the objectives' seed. */
        public String trecho;
        public String caminho;
        /** A doubt the text does not settle (null = none). */
        public String conferir;
    }

    /** One source (an ability, an item's passive, a rune, a spell, a map effect): its lines by group. */
    public static class Source {
        /** campeoes | itens | runas | feiticos | mapa. */
        public String grupo;
        /** Who has it: the champion, the item, the rune... */
        public String dono;
        /** P, 1, 2, 3, R, F1.. (the other form) of a champion; the passive's name of an item; null for the others. */
        public String parte;
        public List<Line> dano = new ArrayList<>();
        public List<Line> sobrevive = new ArrayList<>();
        public List<Line> combate = new ArrayList<>();
        public List<Line> fortalece = new ArrayList<>();
        public String conferir;

        public List<Line> all() {
            List<Line> out = new ArrayList<>(dano);
            out.addAll(sobrevive);
            out.addAll(combate);
            out.addAll(fortalece);
            return out;
        }
    }

    /** What a form of surviving answers and what cancels it. */
    public static class Relation {
        public String forma;
        public List<String> responde = List.of();
        public List<String> naoResponde = List.of();
        public String melhor;
        public String pior;
        public List<String> cancela = List.of();
        public String obs;
    }

    public static final List<String> GROUPS = List.of("campeoes", "itens", "runas", "feiticos", "mapa");

    private final String patch;
    private final Map<String, List<String>> vocabulary = new LinkedHashMap<>();
    private final Map<String, Relation> relations = new LinkedHashMap<>();
    private final Map<String, Map<String, Source>> sources = new LinkedHashMap<>();

    @Autowired
    public SourceCatalog(@Value("${planner.seed.sources:classpath:seed/formas_dano_vida_7_3i.yml}") Resource file) {
        this(SeedYaml.load(file));
    }

    public SourceCatalog(Map<String, Object> seed) {
        patch = String.valueOf(seed.get("patch"));
        map(seed.get("vocabulario")).forEach((k, v) -> vocabulary.put(k, texts(v)));
        map(seed.get("relacoes")).forEach((k, v) -> relations.put(k, relation(k, map(v))));
        for (String group : GROUPS) {
            Map<String, Source> of = new LinkedHashMap<>();
            map(seed.get(group)).forEach((k, v) -> of.put(k, source(group, k, map(v))));
            sources.put(group, of);
        }
    }

    public String patch() {
        return patch;
    }

    public Map<String, List<String>> vocabulary() {
        return Collections.unmodifiableMap(vocabulary);
    }

    public Map<String, Relation> relations() {
        return Collections.unmodifiableMap(relations);
    }

    /** The sources of a group by key ("Ornn|2", "Coração de Aço|Consumo Colossal", "Conquistador"). */
    public Map<String, Source> group(String group) {
        return Collections.unmodifiableMap(sources.getOrDefault(group, Map.of()));
    }

    /** Everything one owner has in a group: a champion's passive and abilities, an item's passives. */
    public List<Source> of(String group, String owner) {
        List<Source> out = new ArrayList<>();
        for (Source s : group(group).values()) if (s.dono.equals(owner)) out.add(s);
        return out;
    }

    private static Source source(String group, String key, Map<String, Object> m) {
        Source s = new Source();
        s.grupo = group;
        int bar = key.indexOf('|');
        s.dono = bar < 0 ? key : key.substring(0, bar);
        s.parte = bar < 0 ? null : key.substring(bar + 1);
        s.dano = lines(m.get("dano"));
        s.sobrevive = lines(m.get("sobrevive"));
        s.combate = lines(m.get("combate"));
        s.fortalece = lines(m.get("fortalece"));
        s.conferir = text(m.get("conferir"));
        return s;
    }

    private static List<Line> lines(Object o) {
        List<Line> out = new ArrayList<>();
        if (!(o instanceof List)) return out;
        for (Object x : (List<?>) o) {
            Map<String, Object> m = map(x);
            Line l = new Line();
            l.tipo = text(m.get("tipo"));
            l.forma = text(m.get("forma"));
            l.contra = text(m.get("contra"));
            l.status = texts(m.get("status"));
            l.escala = texts(m.get("escala"));
            l.controle = texts(m.get("controle"));
            l.para = text(m.get("para"));
            l.entrega = text(m.get("entrega"));
            l.ritmo = text(m.get("ritmo"));
            l.alvos = text(m.get("alvos"));
            l.gatilho = text(m.get("gatilho"));
            Object e = m.get("execucao");
            l.execucao = e instanceof Number ? (Double) ((Number) e).doubleValue() : Boolean.TRUE.equals(e) ? (Double) 0.0 : null;
            l.condicao = text(m.get("condicao"));
            l.trecho = text(m.get("trecho"));
            l.caminho = text(m.get("caminho"));
            l.conferir = text(m.get("conferir"));
            out.add(l);
        }
        return out;
    }

    private static Relation relation(String form, Map<String, Object> m) {
        Relation r = new Relation();
        r.forma = form;
        r.responde = texts(m.get("responde"));
        r.naoResponde = texts(m.get("nao_responde"));
        r.melhor = text(m.get("melhor"));
        r.pior = text(m.get("pior"));
        r.cancela = texts(m.get("cancela"));
        r.obs = text(m.get("obs"));
        return r;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private static String text(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static List<String> texts(Object o) {
        if (!(o instanceof List)) return List.of();
        List<String> out = new ArrayList<>();
        for (Object x : (List<?>) o) out.add(String.valueOf(x));
        return out;
    }
}
