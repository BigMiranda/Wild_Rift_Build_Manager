package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The analysis after a match: the executions the game counts as thousands of true damage never reach the screen. */
class AfterMatchServiceTest {

    private static final String TIP = "{\"jogador\":\"%s\",\"campeao\":\"%s\",\"valor\":%d,\"dano\":{\"fisico\":%d,\"verdadeiro\":%d}}";

    private static String measures(int raw, String item, String aimed, String passed) {
        return "{\"geral\":{\"Total de dano sofrido\":{\"valor\":9900}},\"dano_sofrido\":{\"Dano pré-mitigação sofrido\":{\"valor\":" + raw + "}},"
                + "\"equipamento\":{\"itens\":[{\"nome\":\"" + item + "\"}]},"
                + "\"dicas\":{\"geral\":{\"Total de dano sofrido\":{\"linhas\":[" + passed + "]}},"
                + "\"dano_sofrido\":{\"Dano pré-mitigação sofrido\":{\"linhas\":[" + aimed + "]}}}}";
    }

    /** The user (a1) hit by i1 (8,000 true damage aimed, 900 through) and i2 (1,100 and 1,000). */
    private static Map<String, Object> read(String champion, String item) {
        return read(champion, item, null);
    }

    private static Map<String, Object> read(String champion, String item, String charts) {
        JdbcTemplate jdbc = new JdbcTemplate(new SingleConnectionDataSource("jdbc:sqlite::memory:", true));
        jdbc.execute("CREATE TABLE partida_importada (id INTEGER PRIMARY KEY, live_game_id INTEGER, resultado TEXT, meu_lado TEXT, meu_indice INTEGER, graficos TEXT, lido_em TEXT)");
        jdbc.execute("CREATE TABLE partida_importada_jogador (partida_id INTEGER, lado TEXT, n INTEGER, campeao TEXT, medidas TEXT)");
        jdbc.update("INSERT INTO partida_importada VALUES (5, 9, 'vitoria', 'a', 1, ?, NULL)", charts);
        String aimed = String.format(TIP, "i1", champion, 18000, 10000, 8000) + "," + String.format(TIP, "i2", "Ashe", 7100, 6000, 1100);
        String passed = String.format(TIP, "i1", champion, 5900, 5000, 900) + "," + String.format(TIP, "i2", "Ashe", 4000, 3000, 1000);
        jdbc.update("INSERT INTO partida_importada_jogador VALUES (5, 'a', 1, 'Ornn', ?)", measures(25100, "Coração de Aço", aimed, passed));
        jdbc.update("INSERT INTO partida_importada_jogador VALUES (5, 'i', 1, ?, ?)", champion, measures(100, item, "", ""));
        jdbc.update("INSERT INTO partida_importada_jogador VALUES (5, 'i', 2, 'Ashe', NULL)");
        AfterMatchService service = new AfterMatchService(jdbc, null);
        assertNull(service.of(8), "no match collected for that game");
        return service.of(9);
    }

    @SuppressWarnings("unchecked")
    private static void check(Map<String, Object> match, double raw, double byFirst, double pure) {
        Map<String, Object> me = ((Map<String, Map<String, Object>>) match.get("jogadores")).get("a1");
        assertEquals(raw, me.get("bruto"));
        List<Map<String, Object>> by = (List<Map<String, Object>>) me.get("por");
        assertEquals(byFirst, by.get(0).get("valor"));
        assertEquals(pure, by.get(0).get("verdadeiro"));
        assertEquals(10000.0, by.get(0).get("fisico"));
        assertEquals(7100.0, by.get(1).get("valor"), "who executes nothing stays as read");
        assertEquals(9900.0, me.get("sofreu"));
    }

    @Test
    void theCurveBySecondAndWhatHappenedOnIt() {
        Map<String, Object> m = read("Jinx", "Gume do Infinito", "{\"ouro\": {\"pontos\": [0, 50, 90], \"curva\": [[0, 0], [30, 20], [60, 50]]}, \"exp\": {\"pontos\": [0, 7, 9]},"
                + "\"eventos\": {\"objetivos\": [{\"t\": 384, \"lado\": \"eles\", \"oque\": \"dragao\"}], \"lutas\": []}}");
        Map<?, ?> curves = (Map<?, ?>) m.get("curvas");
        assertEquals(List.of(List.of(0.0, 0.0), List.of(30.0, 20.0), List.of(60.0, 50.0)), curves.get("ouro"));
        assertEquals(List.of(List.of(0.0, 0.0), List.of(30.0, 7.0), List.of(90.0, 9.0)), curves.get("exp"), "read before the seconds were kept");
        assertEquals(Map.of("t", 384, "lado", "eles", "oque", "dragao"), ((List<?>) ((Map<?, ?>) m.get("eventos")).get("objetivos")).get(0));
        assertNull(read("Jinx", "Gume do Infinito").get("eventos"), "a match read before the marks were");
    }

    @Test
    void anExecutingItemLeaves() {
        check(read("Jinx", "A Coletora"), 18000, 10900, 900);
    }

    @Test
    void anExecutingChampionLeaves() {
        check(read("Pyke", "Coração de Aço"), 18000, 10900, 900);
    }

    @Test
    void withoutThemTheNumbersStayAsRead() {
        check(read("Jinx", "Gume do Infinito"), 25100, 18000, 8000);
    }
}
