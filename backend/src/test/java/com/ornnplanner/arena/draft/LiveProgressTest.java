package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.api.DraftController;
import com.ornnplanner.engine.Model;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** How the match goes, from the phone into the followed match: items by the order they were bought, the user's corrections kept. */
@SpringBootTest(properties = {"server.port=0"})
class LiveProgressTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String BOARD = "{'tipo':'andamento','n':1,'t':%d,'quadro':{'nos':[{'campeao':'Ornn','nivel':9,'kda':[1,2,3],'ouro':7000,'itens':[%s]}],"
            + "'eles':[{'campeao':'Vladimir','nivel':null,'kda':[4,0,1],'ouro':8000,'itens':['Criafendas',null,false]}]}}";

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws IOException {
        String db = Files.createTempDirectory("andamento").resolve("t.db").toString();
        r.add("planner.db-path", () -> db);
    }

    @Autowired
    LiveReaderService reader;
    @Autowired
    LiveGameRepository games;
    @Autowired
    PlannerService planner;
    @Autowired
    DraftController draft;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void whatTheUserOpensGoesToTheCardsAndIntoTheMatchsProgress() throws Exception {
        Map<String, Long> id = planner.itemViews().stream().collect(Collectors.toMap(i -> i.name, i -> i.id, (a, b) -> a));
        note("{'tipo':'andamento','n':1,'t':5,'ouro':500}");
        assertTrue(games.latest().isEmpty(), "sem partida, nada é escrito");

        LiveReading.Reading r = LiveReadingTest.reading(1, "partida");
        r.times.get("nos").picks.set(0, "Ornn");
        r.times.get("eles").picks.set(0, "Vladimir");
        r.eu = 0;
        reader.read(r);
        long game = reader.state().jogo;
        note("{'tipo':'andamento','n':1,'t':60,'ouro':900,'kda':[0,1,0],'abates':[1,2]}");
        note("{'tipo':'andamento','n':1,'t':300,'loja':['Botas Ionianas da Lucidez','Colete Espinhoso']}");
        note(String.format(BOARD, 600, "'Desespero Eterno','Colete Espinhoso',null,'Botas Ionianas da Lucidez'"));
        LiveGameModel.Game g = games.find(game).orElseThrow();
        LiveGameModel.Player me = g.blue.players.get(0);
        assertEquals(List.of(id.get("Botas Ionianas da Lucidez"), id.get("Desespero Eterno")), me.items, "a ordem em que apareceram, não a do placar");
        assertEquals(List.of(id.get("Colete Espinhoso")), me.components);
        assertEquals(List.of(9, 1, 2, 3, 7000.0), List.of(me.level, me.kills, me.deaths, me.assists, me.gold));
        LiveGameModel.Player foe = g.red.players.get(0);
        assertEquals(List.of(id.get("Criafendas")), foe.items);
        assertNull(foe.level, "nível não lido não é inventado");
        assertEquals(1, ((List<?>) g.progress.get("quadros")).size());
        assertEquals(List.of(0, 1, 0), ((Map<?, ?>) ((List<?>) g.progress.get("pontos")).get(0)).get("kda"));

        assertFalse(((Map<?, ?>) ((List<?>) g.progress.get("quadros")).get(0)).containsKey("fim"));

        // the user takes an item out: the same scoreboard again does not bring it back, a new purchase does write
        me.items.remove(id.get("Botas Ionianas da Lucidez"));
        reader.rebase(g);
        games.save(g);
        note(String.format(BOARD, 620, "'Desespero Eterno','Colete Espinhoso',null,'Botas Ionianas da Lucidez'"));
        assertEquals(List.of(id.get("Desespero Eterno")), games.find(game).orElseThrow().blue.players.get(0).items);

        // the match's last scoreboard says so, and a level not read there keeps the one known
        note(String.format(BOARD, 880, "'Desespero Eterno'").replace("'nivel':9", "'nivel':null").replace("'quadro':{", "'quadro':{'fim':true,"));
        g = games.find(game).orElseThrow();
        List<?> boards = (List<?>) g.progress.get("quadros");
        assertEquals(true, ((Map<?, ?>) boards.get(boards.size() - 1)).get("fim"));
        assertEquals(9, g.blue.players.get(0).level);

        // a save from an older copy of the match loses nothing of the progress
        note("{'tipo':'andamento','n':1,'t':900,'venceu':true}");
        reader.rebase(g);
        assertEquals(true, g.progress.get("venceu"));

        // a purchase is told to the stream; one undone never was
        note("{'tipo':'andamento','n':1,'t':910,'compra':{'oque':'comprou','itens':['Armadura de Espinhos']}}");
        assertEquals(List.of(id.get("Armadura de Espinhos")), reader.state().compra.get("itens"));
        note("{'tipo':'andamento','n':1,'t':915,'compra':{'oque':'comprou','itens':['Capa Negatron']}}");
        note("{'tipo':'andamento','n':1,'t':920,'compra':{'oque':'desfez','itens':['Capa Negatron']}}");
        assertEquals("desfez", reader.state().compra.get("oque"));
        assertEquals(1, ((List<?>) games.find(game).orElseThrow().progress.get("compras")).size());

        // Coração de Aço goes on past its thousand; the same number again, or one that can not be, writes nothing
        for (String x : List.of("940,900", "960,980", "980,019", "990,019", "995,500")) {
            note(String.format("{'tipo':'andamento','n':1,'t':%s,'acumulos':{'item':'Coração de Aço','lido':'%s'}}", (Object[]) x.split(",")));
        }
        assertEquals(List.of(900, 980, 1019), ((List<?>) games.find(game).orElseThrow().progress.get("acumulos")).stream().map(x -> ((Map<?, ?>) x).get("valor")).collect(Collectors.toList()));
        assertTrue(games.find(game).orElseThrow().blue.players.get(0).items.contains(id.get("Coração de Aço")), "a compra que ninguém viu");

        int points = ((List<?>) g.progress.get("pontos")).size();
        note("{'tipo':'andamento','n':2,'t':950,'ouro':10}");
        assertEquals(points, ((List<?>) games.find(game).orElseThrow().progress.get("pontos")).size(), "nota de outra partida");
        assertFalse(LiveProgress.apply(g, JSON.readTree("{\"t\":1}"), n -> (Model.ItemDef) null));
    }

    @Test
    void theMatchThatEndedStaysToBeLookedAtUntilTheUserLeaves() throws Exception {
        LiveReading.Reading r = LiveReadingTest.reading(5, "partida");
        r.times.get("nos").picks.set(0, "Ornn");
        reader.read(r);
        long game = reader.state().jogo;
        r.etapa = "fora";
        reader.read(r);
        assertNull(reader.state().analise, "sem andamento lido, não há o que analisar");
        r.etapa = "partida";
        reader.read(r);
        note("{'tipo':'andamento','n':5,'t':60,'ouro':900}");
        r.etapa = "fora";
        reader.read(r);
        assertEquals(game, reader.state().analise);

        Map<?, ?> look = (Map<?, ?>) draft.obs(null).get("analise");
        assertEquals(game, ((LiveGameModel.Game) look.get("jogo")).id);
        assertNull(look.get("real"), "ainda não coletada");

        // the next draft begins and the analysis stays; it is the other match that is being written
        LiveReading.Reading next = LiveReadingTest.reading(6, "draft");
        next.times.get("nos").picks.set(0, "Ahri");
        reader.read(next);
        assertEquals(game, reader.state().analise);
        assertNotEquals(game, reader.state().jogo);

        // the end screens arrive by themselves, by the match they are tied to
        jdbc.update("INSERT INTO partida_importada (pasta, data_hora, tipo, resultado, meu_lado, meu_indice, graficos, created_at, estado, live_game_id) "
                + "VALUES ('x', '2026-12-05T20:00', 'Ranqueadas', 'derrota', 'a', 1, '{\"ouro\":{\"pontos\":[1,null,3]}}', 'x', 'confirmada', ?)", game);
        Long id = jdbc.queryForObject("SELECT id FROM partida_importada WHERE pasta = 'x'", Long.class);
        jdbc.update("INSERT INTO partida_importada_jogador (partida_id, lado, n, campeao, medidas, confirmado) VALUES (?, 'a', 1, 'Ornn', ?, 1)", id,
                ("{'geral':{'Dano causado':{'valor':40000},'Total de dano sofrido':{'valor':30000}},'dano_sofrido':{'Dano pré-mitigação sofrido':{'valor':90000}},"
                        + "'dicas':{'dano_sofrido':{'Dano pré-mitigação sofrido':{'linhas':[{'jogador':'segredo','campeao':'Shen','valor':50000,'dano':{'fisico':50000}}]}},"
                        + "'geral':{'Dano causado':{'linhas':[{'jogador':'segredo','campeao':'Shen','valor':30000,'dano':{'fisico':10000,'magico':20000}},"
                        + "{'jogador':'segredo','campeao':'Ahri','valor':10000,'dano':{'magico':9000,'verdadeiro':1000}}]}}},"
                        + "'equipamento':{'itens':[{'nome':'Coração de Aço','acumulos':109}]},"
                        + "'estatisticas':{'itens':[{'nome':'Desespero Eterno','numeros':[3387,null]},{'nome':'Coração de Aço','numeros':[3500]}]}}").replace('\'', '"'));
        Thread.sleep(2_100);        // the database is asked again at most every two seconds
        look = (Map<?, ?>) draft.obs(null).get("analise");
        Map<?, ?> real = (Map<?, ?>) look.get("real");
        assertEquals(List.of(false, "a1"), List.of(real.get("venceu"), real.get("eu")));
        Map<?, ?> me = (Map<?, ?>) ((Map<?, ?>) real.get("jogadores")).get("a1");
        assertEquals(List.of(90000.0, 30000.0), List.of(me.get("bruto"), me.get("sofreu")));
        assertEquals(Map.of("fisico", 10000.0, "magico", 29000.0, "verdadeiro", 1000.0), me.get("tipos"));
        assertEquals("Ahri", ((Map<?, ?>) ((List<?>) me.get("em")).get(1)).get("campeao"));
        assertEquals(1109, ((Map<?, ?>) ((List<?>) me.get("itens")).get(0)).get("acumulos"), "3.500 de dano não saem de 109 acúmulos");
        assertFalse(real.toString().contains("segredo"), "nome de jogador nenhum sai do banco");
        Map<?, ?> item = (Map<?, ?>) ((List<?>) ((Map<?, ?>) real.get("numeros")).get("itens")).get(0);
        assertEquals(2, ((List<?>) item.get("rotulos")).size(), "cada número com o que ele é");

        draft.look(null);
        assertNull(draft.obs(null).get("analise"));
        draft.look(game);
        next.etapa = "partida";
        reader.read(next);
        assertNull(reader.state().analise, "a próxima partida começou");
        ResponseStatusException no = assertThrows(ResponseStatusException.class, () -> draft.collectMatch(Map.of("conta", "smurf")));
        assertEquals(400, no.getStatus().value(), "sem aceitar os riscos, nada toca no celular");
        assertFalse(reader.state().coletando);
    }

    private void note(String json) throws IOException {
        reader.progress(JSON.readTree(json.replace('\'', '"')));
    }
}
