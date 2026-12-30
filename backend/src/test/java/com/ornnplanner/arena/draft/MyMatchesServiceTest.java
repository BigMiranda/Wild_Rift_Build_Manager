package com.ornnplanner.arena.draft;

import com.ornnplanner.engine.Model;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The user's own matches for the stream: only theirs, with the corrections, boots as their upgraded pair and no components. */
class MyMatchesServiceTest {

    private static CountedStats.Label label(String text, String kind, String unit) {
        CountedStats.Label l = new CountedStats.Label();
        l.rotulo = text;
        l.tipo = kind;
        l.unidade = unit;
        return l;
    }

    @Test
    void whatTheGameCountedByKind() {
        List<CountedStats.Label> boots = List.of(label("Dano Físico absorvido", "mitigado", null), label("Dano reduzido", "mitigado", null));
        assertEquals(Map.of("mitigado", 1000.0), MyMatchesService.counted(boots, List.of(1000, 500)), "the second is often lost: never added");
        assertEquals(java.util.Collections.singletonMap("mitigado", null), MyMatchesService.counted(boots, List.of()), "missing, and said so");
        assertEquals(Map.of(), MyMatchesService.counted(boots, List.of(1, 2, 3)), "another row's numbers");
        assertEquals(Map.of(), MyMatchesService.counted(List.of(label("Dano Verdadeiro a tropas inimigas", "dano", null), label("Ativo", "tempo", "segundos")), List.of(600, 90)));
        assertNull(MyMatchesService.thrown(List.of()));
    }

    private static Model.ItemDef item(long id, String name, String section, boolean boots, Long from) {
        Model.ItemDef d = new Model.ItemDef();
        d.id = id;
        d.name = name;
        d.section = section;
        d.tabs = boots ? List.of("Botas") : List.of("Defesa");
        if (from != null) {
            Model.ComponentRef c = new Model.ComponentRef();
            c.itemId = from;
            d.components = List.of(c);
        }
        return d;
    }

    @Test
    void onlyTheUsersMatchesWithWhatTheyCorrected() {
        JdbcTemplate jdbc = new JdbcTemplate(new SingleConnectionDataSource("jdbc:sqlite::memory:", true));
        jdbc.execute("CREATE TABLE partida_importada (id INTEGER PRIMARY KEY, data_hora TEXT, coletado_em TEXT, conta TEXT, resultado TEXT, graficos TEXT, meu_lado TEXT, "
                + "meu_indice INTEGER, estado TEXT, colega INTEGER, lido_em TEXT)");
        jdbc.execute("CREATE TABLE partida_importada_jogador (partida_id INTEGER, lado TEXT, n INTEGER, campeao TEXT, medidas TEXT)");
        jdbc.execute("CREATE TABLE partida_anotacao (partida_id INTEGER, dados TEXT, updated_at TEXT)");
        String gear = "{\"geral\":{\"Total de dano sofrido\":{\"valor\":40000.0}},\"dano_sofrido\":{\"Dano pré-mitigação sofrido\":{\"valor\":90000.0}},"
                + "\"equipamento\":{\"itens\":[{\"nome\":\"Coração de Aço\",\"acumulos\":796},{\"nome\":\"Cinto do Gigante\"},{\"nome\":\"Botas Galvanizadas de Aço\"}],"
                + "\"runas\":[{\"nome\":\"Aperto dos Mortos-Vivos\"}]},"
                + "\"estatisticas\":{\"itens\":[{\"nome\":\"Coração de Aço\",\"numeros\":[1317]},{\"nome\":\"Desespero Eterno\",\"numeros\":[900,700]}]},"
                + "\"dicas\":{\"dano_sofrido\":{\"Dano pré-mitigação sofrido\":{\"linhas\":[{\"dano\":{\"fisico\":100,\"magico\":800,\"verdadeiro\":10}},{\"dano\":{\"fisico\":300}}]}}}}";
        Object[][] matches = {{1L, null, "confirmada", null}, {2L, "smurf", "confirmada", null}, {3L, "amigo", "confirmada", 1}, {4L, null, "a_confirmar", null}};
        for (Object[] m : matches) {
            jdbc.update("INSERT INTO partida_importada VALUES (?, '2026-12-27T00:59', '2026-12-27T17:20:00', ?, 'vitoria', '{\"ouro\":{\"pontos\":[1,2,3]}}', 'a', 2, ?, ?, NULL)",
                    m[0], m[1], m[2], m[3]);
            jdbc.update("INSERT INTO partida_importada_jogador VALUES (?, 'a', 2, 'Ornn', ?)", m[0], gear);
            jdbc.update("INSERT INTO partida_importada_jogador VALUES (?, 'a', 1, 'Jinx', NULL)", m[0]);
            jdbc.update("INSERT INTO partida_importada_jogador VALUES (?, 'i', 1, 'Darius', NULL)", m[0]);
        }
        jdbc.update("INSERT INTO partida_anotacao VALUES (2, '{\"correcoes\":{\"a2\":{\"itens\":[\"Desespero Eterno\",\"Botas da Velocidade\"]}}}', 'x')");
        List<Model.ItemDef> shop = List.of(item(1, "Botas da Velocidade", "basico", true, null), item(2, "Botas Galvanizadas de Aço", "tier_medio", true, 1L),
                item(3, "Mobilização Blindada", "aprimorado", true, 2L), item(4, "Cinto do Gigante", "tier_medio", false, null),
                item(5, "Coração de Aço", "aprimorado", false, 4L), item(6, "Desespero Eterno", "aprimorado", false, 4L));
        List<MyMatchesService.Row> rows = new MyMatchesService(jdbc, () -> shop).rows();
        assertEquals(List.of(1L, 2L), List.of(rows.get(0).id, rows.get(1).id));
        assertEquals(2, rows.size(), "no colleague's match and none still to confirm");
        MyMatchesService.Row a = rows.get(0);
        assertEquals(List.of(5L), a.itens, "a component is not a favorite item");
        assertEquals(3L, a.bota, "the pair it upgrades to");
        assertEquals(Map.of(5L, 796), a.acumulos);
        assertEquals(Map.of(5L, Map.of("dano", 1317.0)), a.contou, "only of an item in the build");
        assertEquals("magica", a.golpes);
        assertEquals("Aperto dos Mortos-Vivos", a.runa);
        assertEquals(List.of("Darius"), a.inimigos);
        assertEquals(50000.0, a.evitado);
        assertEquals(2, a.minutos);
        assertEquals("principal", a.conta);
        assertEquals(List.of(6L), rows.get(1).itens, "the correction replaces what was read");
        assertNull(rows.get(1).bota, "the first boots say nothing");
    }
}
