package com.ornnplanner.arena.signature;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.draft.PreMitigation;
import com.ornnplanner.publico.PublicMode;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Rodada 40: what the real matches count of a signature. The type of each champion's damage (the attackers' lines of
 * "Dano pré-mitigação sofrido", without the executions): with {@link #LEAST_TYPES} matches it is off by about 3% of the
 * damage, against 12% of the simulator's, so it wins. And what a stacking item gave by the end of a match (the number the
 * game draws over its icon) behind, even and ahead: the thirds of the owner's gold over the match's mean. Counts only.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RealSignatureService {

    static final int LEAST = 20;
    static final int LEAST_TYPES = 5;
    static final List<String> TYPES = List.of("fisico", "magico", "verdadeiro");
    private static final ObjectMapper JSON = new ObjectMapper();

    /** One owner of an item in one match. */
    static class Read {
        String item;
        double stacks;
        double gold;
        boolean mine;

        Read(String item, double stacks, double gold, boolean mine) {
            this.item = item;
            this.stacks = stacks;
            this.gold = gold;
            this.mine = mine;
        }
    }

    private final JdbcTemplate jdbc;
    private String version = "";
    private Map<String, Object> stacks = Map.of();
    private Map<String, Object> types = Map.of();

    /** One player of a match. */
    static class Player {
        String key;
        String champion;
        Map<String, Object> measures;
        boolean mine;

        Player(String key, String champion, Map<String, Object> measures, boolean mine) {
            this.key = key;
            this.champion = champion;
            this.measures = measures;
            this.mine = mine;
        }
    }

    public RealSignatureService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** item -> {jogos, rotulo (what the number is), atras, igual, na_frente, minhas: {jogos, mediana}}. */
    public synchronized Map<String, Object> stacks() {
        refresh();
        return stacks;
    }

    /** champion -> {jogos, tipo: {fisico, magico, verdadeiro}} (adds up to 1), of those with enough matches. */
    public synchronized Map<String, Object> types() {
        refresh();
        return types;
    }

    private void refresh() {
        String now = jdbc.queryForObject("SELECT COUNT(*) || '.' || COALESCE(MAX(id), 0) || '.' || COALESCE(MAX(lido_em), '') FROM partida_importada", String.class);
        if (now.equals(version)) {
            return;
        }
        Map<Long, List<Player>> matches = new TreeMap<>();
        jdbc.query("SELECT j.partida_id, j.lado || j.n, j.campeao, j.medidas, "
                + "COALESCE(p.colega, 0) = 0 AND j.lado = p.meu_lado AND j.n = p.meu_indice "
                + "FROM partida_importada_jogador j JOIN partida_importada p ON p.id = j.partida_id WHERE j.medidas IS NOT NULL", rs -> {
            try {
                matches.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new Player(rs.getString(2), rs.getString(3),
                        JSON.readValue(rs.getString(4), new TypeReference<Map<String, Object>>() { }), rs.getInt(5) == 1));
            } catch (java.io.IOException e) {
                // a reading that does not parse says nothing
            }
        });
        stacks = summary(reads(matches.values()));
        types = types(matches.values());
        version = now;
    }

    static Map<String, Object> types(Collection<List<Player>> matches) {
        Map<String, double[]> by = new TreeMap<>();
        Map<String, Integer> games = new TreeMap<>();
        for (List<Player> players : matches) {
            Map<String, String> champions = new LinkedHashMap<>();
            Map<String, List<String>> items = new LinkedHashMap<>();
            for (Player p : players) {
                champions.put(p.key, p.champion);
                items.put(p.key, PreMitigation.with(PreMitigation.names(SignatureFights.map(p.measures.get("equipamento"))), p.champion));
            }
            Set<String> seen = new TreeSet<>();
            for (Player p : players) {
                Map<String, Object> tips = SignatureFights.map(PreMitigation.without(p.measures, PreMitigation.holders(items)).get("dicas"));
                Object lines = SignatureFights.map(SignatureFights.map(tips.get("dano_sofrido")).get(PreMitigation.COLUMN)).get("linhas");
                for (Object l : lines instanceof List ? (List<?>) lines : List.of()) {
                    String attacker = champions.get(String.valueOf(SignatureFights.map(l).get("jogador")));
                    Map<String, Object> damage = SignatureFights.map(SignatureFights.map(l).get("dano"));
                    if (attacker == null || damage.isEmpty()) {
                        continue;
                    }
                    double[] sum = by.computeIfAbsent(attacker, k -> new double[3]);
                    for (int t = 0; t < 3; t++) {
                        sum[t] += SignatureFights.num(damage.get(TYPES.get(t)));
                    }
                    seen.add(attacker);
                }
            }
            seen.forEach(c -> games.merge(c, 1, Integer::sum));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        by.forEach((champion, sum) -> {
            double all = sum[0] + sum[1] + sum[2];
            if (games.get(champion) >= LEAST_TYPES && all > 0) {
                Map<String, Object> share = new LinkedHashMap<>();
                for (int t = 0; t < 3; t++) {
                    share.put(TYPES.get(t), SignatureItems.few(sum[t] / all));
                }
                out.put(champion, Map.of("jogos", games.get(champion), "tipo", share));
            }
        });
        return out;
    }

    static List<Read> reads(Collection<List<Player>> matches) {
        List<Read> out = new ArrayList<>();
        for (List<Player> players : matches) {
            double all = 0;
            int n = 0;
            for (Player p : players) {
                if (gold(p) instanceof Number) {
                    all += ((Number) gold(p)).doubleValue();
                    n++;
                }
            }
            if (n < 10) {
                continue;   // the match's mean needs everyone's gold
            }
            for (Player p : players) {
                Object items = SignatureFights.map(p.measures.get("equipamento")).get("itens");
                for (Object i : items instanceof List ? (List<?>) items : List.of()) {
                    Map<String, Object> item = SignatureFights.map(i);
                    if (item.get("acumulos") instanceof Number && item.get("nome") != null) {
                        out.add(new Read(String.valueOf(item.get("nome")), ((Number) item.get("acumulos")).doubleValue(),
                                ((Number) gold(p)).doubleValue() / (all / n), p.mine));
                    }
                }
            }
        }
        return out;
    }

    private static Object gold(Player p) {
        return SignatureFights.map(SignatureFights.map(p.measures.get("geral")).get("Total de ouro")).get("valor");
    }

    static Map<String, Object> summary(List<Read> reads) {
        Map<String, List<Read>> by = new TreeMap<>();
        reads.forEach(r -> by.computeIfAbsent(r.item, k -> new ArrayList<>()).add(r));
        Map<String, Object> out = new LinkedHashMap<>();
        by.forEach((item, list) -> {
            if (list.size() < LEAST) {
                return;
            }
            list.sort(java.util.Comparator.comparingDouble((Read r) -> r.gold));
            int third = list.size() / 3;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("jogos", list.size());
            com.ornnplanner.arena.draft.CountedStats.Label icon = com.ornnplanner.arena.draft.CountedStats.load().icon(item);
            m.put("rotulo", icon == null ? null : icon.rotulo);
            m.put("atras", median(list.subList(0, third)));
            m.put("igual", median(list.subList(third, list.size() - third)));
            m.put("na_frente", median(list.subList(list.size() - third, list.size())));
            List<Read> mine = new ArrayList<>();
            list.stream().filter(r -> r.mine).forEach(mine::add);
            if (!mine.isEmpty()) {
                m.put("minhas", Map.of("jogos", mine.size(), "mediana", median(mine)));
            }
            out.put(item, m);
        });
        return out;
    }

    private static long median(List<Read> list) {
        List<Double> v = new ArrayList<>();
        list.forEach(r -> v.add(r.stacks));
        Collections.sort(v);
        int n = v.size();
        return Math.round(n % 2 == 1 ? v.get(n / 2) : (v.get(n / 2 - 1) + v.get(n / 2)) / 2);
    }
}
