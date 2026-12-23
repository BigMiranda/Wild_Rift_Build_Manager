package com.ornnplanner.arena.guide;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.draft.CounterMechanics;
import com.ornnplanner.arena.fight.ChampionProfiles;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * What the app takes each champion for (class, kind, damage type, what it has), corrected by the user: a layer over what
 * is read from the sheets and the profiles, kept in {@code aprendizado} under {@link #KEY}. It reaches the guides'
 * conditions, the champion's page and the draft's "who punishes whom" (and the site, exported from them). The fights, the
 * AIs and the tracks keep the official class: a word changed here never sends an AI to training. What is measured (threat
 * profile, power timing) or comes from other rules (purpose, lanes) is not corrected here.
 */
@Service
public class ClassificationService {

    public static final String KEY = "classificacao_correcoes";
    /** The mechanics GuideService derives from the class, the kind and the lane (the others are the counter-mechanics'). */
    static final Set<String> DERIVED = Set.of("linha_de_frente", "split");
    static final List<String> DAMAGE = List.of("fisico", "magico", "misto");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** The user's word on a champion; null or absent = as the app reads it. */
    public static class Correction {
        public String classe;
        public String dano;
        public List<String> subclasses;
        /** Mechanic or attribute -> whether it has it. */
        public Map<String, Boolean> tem = new TreeMap<>();
        public String atualizado;

        boolean empty() {
            return classe == null && dano == null && subclasses == null && tem.isEmpty();
        }
    }

    /** One change asked: {@code campo} classe | dano | subclasse | tem; {@code acao} por | tirar | trocar | voltar. */
    public static class Change {
        public String campo;
        public String valor;
        public String acao;
    }

    private final JdbcTemplate jdbc;
    private final ChampionProfiles profiles;
    private final ObjectProvider<CounterMechanics> counter;
    private volatile Map<String, Correction> kept;
    private volatile long version;

    public ClassificationService(JdbcTemplate jdbc, ChampionProfiles profiles, ObjectProvider<CounterMechanics> counter) {
        this.jdbc = jdbc;
        this.profiles = profiles;
        this.counter = counter;
    }

    /** Goes up at each change: what is computed from the corrections is redone when it does. */
    public long version() {
        return version;
    }

    public Map<String, Correction> all() {
        Map<String, Correction> k = kept;
        if (k == null) {
            k = read();
            kept = k;
        }
        return k;
    }

    /** The correction of a champion (null = none). */
    public Correction of(String champion) {
        return champion == null ? null : all().get(champion);
    }

    private Map<String, Correction> read() {
        try {
            List<String> rows = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, KEY);
            return rows.isEmpty() ? new TreeMap<>() : new TreeMap<>(JSON.readValue(rows.get(0), new TypeReference<Map<String, Correction>>() { }));
        } catch (DataAccessException | IOException e) {
            return new TreeMap<>();   // the public copy has no such table
        }
    }

    public Set<String> classes() {
        Set<String> out = new TreeSet<>();
        profiles.all().forEach(p -> out.addAll(profiles.classesOf(p.name)));
        return out;
    }

    public Set<String> subclasses() {
        Set<String> out = new TreeSet<>();
        profiles.all().forEach(p -> out.addAll(p.subclasses));
        return out;
    }

    public Set<String> traits() {
        Set<String> out = new LinkedHashSet<>();
        CounterMechanics cm = counter.getIfAvailable();
        if (cm != null) {
            out.addAll(cm.keys());
        }
        out.addAll(new TreeSet<>(DERIVED));
        return out;
    }

    public synchronized Correction change(String champion, Change c) {
        ChampionProfiles.Profile p = profiles.of(champion);
        if (p == null || c == null || c.campo == null || c.acao == null) {
            throw bad("Campeão ou pedido desconhecido.");
        }
        Map<String, Correction> next = new TreeMap<>(all());
        Correction x = copy(next.get(p.name));
        boolean back = "voltar".equals(c.acao);
        switch (c.campo) {
            case "classe":
                x.classe = back ? null : one(c, "trocar", classes());
                break;
            case "dano":
                x.dano = back ? null : one(c, "trocar", DAMAGE);
                break;
            case "subclasse":
                if (back) {
                    x.subclasses = null;
                } else {
                    Set<String> now = new LinkedHashSet<>(x.subclasses == null ? p.subclasses : x.subclasses);
                    put(c, subclasses(), now);
                    x.subclasses = new ArrayList<>(now);
                }
                break;
            case "tem":
                if (back) {
                    x.tem.remove(c.valor);
                } else {
                    Set<String> has = new LinkedHashSet<>();
                    put(c, traits(), has);
                    x.tem.put(c.valor, !has.isEmpty());
                }
                break;
            default:
                throw bad("Esta classificação é medida ou vem de outra regra: não se corrige à mão.");
        }
        x.atualizado = LocalDateTime.now().toString();
        if (x.empty()) {
            next.remove(p.name);
        } else {
            next.put(p.name, x);
        }
        try {
            jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                    + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado",
                    KEY, JSON.writeValueAsString(next), x.atualizado);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        kept = next;
        version++;
        return x;
    }

    private static Correction copy(Correction c) {
        Correction x = new Correction();
        if (c != null) {
            x.classe = c.classe;
            x.dano = c.dano;
            x.subclasses = c.subclasses == null ? null : new ArrayList<>(c.subclasses);
            x.tem.putAll(c.tem);
        }
        return x;
    }

    private static String one(Change c, String action, Collection<String> known) {
        if (!action.equals(c.acao) || !known.contains(c.valor)) {
            throw bad("Valor desconhecido.");
        }
        return c.valor;
    }

    private static void put(Change c, Collection<String> known, Set<String> to) {
        if (!known.contains(c.valor) || !"por".equals(c.acao) && !"tirar".equals(c.acao)) {
            throw bad("Valor desconhecido.");
        }
        if ("por".equals(c.acao)) {
            to.add(c.valor);
        } else {
            to.remove(c.valor);
        }
    }

    private static ResponseStatusException bad(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }

    /** What is corrected of a champion, by name: "classe", "dano", "subclasse", "tem.cura". */
    public List<String> marks(String champion) {
        Correction c = of(champion);
        List<String> out = new ArrayList<>();
        if (c != null) {
            if (c.classe != null) {
                out.add("classe");
            }
            if (c.dano != null) {
                out.add("dano");
            }
            if (c.subclasses != null) {
                out.add("subclasse");
            }
            c.tem.keySet().forEach(k -> out.add("tem." + k));
        }
        return out;
    }
}
