package com.ornnplanner.inbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.guide.GuideSettings;
import com.ornnplanner.engine.Model;
import com.ornnplanner.service.PlannerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The site's inbox: the stranger's guide read as data, the approval, and the key that never comes out. */
class InboxServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String KEY = "chave-de-teste-123";
    private static final String GUIDE = "{'formato':'forja-guia','unitCode':'ornn','name':'Minha guia','publico':true,'id':7,'nota_ia':5,'origem':'ia',"
            + "'nodes':[{'id':'a','kind':'decisao','decision':'item','itemId':1,'invento':1},"
            + "{'id':'b','kind':'condicao','cond':{'type':'adversario_poder','value':'fim'},'then':[{'id':'a','decision':'item','itemId':2}],'otherwise':[]}]}";

    @TempDir
    Path dir;
    private final GuideService guides = mock(GuideService.class);
    private final List<String> sent = new ArrayList<>();
    private String answer;

    private static JsonNode json(String s) {
        try {
            return JSON.readTree(s.replace('\'', '"'));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static GuideSettings settings() {
        try {
            return new GuideSettings(new org.springframework.core.io.ClassPathResource("seed/guias_7_3h.yml"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private InboxService inbox() {
        ChampionProfiles profiles = mock(ChampionProfiles.class);
        ChampionProfiles.Profile p = new ChampionProfiles.Profile();
        p.code = "ornn";
        when(profiles.all()).thenReturn(List.of(p));
        PlannerService planner = mock(PlannerService.class);
        Model.ReferenceData ref = new Model.ReferenceData();
        ref.items.put(1L, new Model.ItemDef());
        ref.items.put(2L, new Model.ItemDef());
        when(planner.referenceData()).thenReturn(ref);
        return new InboxService(dir.resolve("chave.txt").toString(), body -> {
            sent.add(body);
            return answer.replace('\'', '"');
        }, guides, profiles, planner, settings());
    }

    @BeforeEach
    void saves() {
        when(guides.save(any())).thenAnswer(a -> a.getArgument(0));
    }

    private static GuideService.View read(String s) {
        return ReceivedGuide.read(json(s), Set.of("ornn"), Set.of(1L, 2L), 6);
    }

    @Test
    void onlyAGuidesOwnFieldsAreTaken() {
        GuideService.View g = read(GUIDE);
        assertNull(g.id);
        assertFalse(g.publico, "never public by itself");
        assertNull(g.notaIa);
        assertEquals("usuario", g.origem);
        assertEquals(2, g.nodes.size());
        assertFalse("a".equals(g.nodes.get(1).then.get(0).id), "a repeated id gets another");
        assertEquals("adversario_poder", g.nodes.get(1).cond.type);
    }

    @Test
    void whatIsWrongIsRefusedWithWhy() {
        for (String bad : List.of(
                "{'unitCode':'ornn'}", "[]", "{'unitCode':'x','nodes':[{'decision':'item','itemId':1}]}", "{'unitCode':'ornn','nodes':[]}",
                "{'unitCode':'ornn','nodes':[{'decision':'item','itemId':99}]}", "{'unitCode':'ornn','nodes':[{'decision':'build','buildId':4}]}",
                "{'unitCode':'ornn','nodes':[{'decision':'item','itemId':1,'buildId':4}]}", "{'unitCode':'ornn','nodes':[{'decision':'apagar'}]}",
                "{'unitCode':'ornn','nodes':[{'kind':'condicao'}]}", "{'unitCode':'ornn','nodes':[{'decision':'momento','atMinute':900}]}",
                "{'unitCode':'ornn','nodes':[{'decision':'ajustes','setup':{'goldPerMin':'muito'}}]}",
                "{'unitCode':'ornn','nodes':[{'decision':'item','itemId':'um'}]}",
                "{'unitCode':'ornn','nodes':[{'decision':'item','itemId':1,'note':'" + "x".repeat(700) + "'}]}",
                "{'unitCode':'ornn','nodes':[" + "{'decision':'item','itemId':1},".repeat(700) + "{'decision':'item','itemId':1}]}",
                "{'unitCode':'ornn','nodes':" + "[{'kind':'condicao','cond':{'type':'ouro'},'then':".repeat(60) + "[]" + "}]".repeat(60) + "}")) {
            assertThrows(IllegalArgumentException.class, () -> read(bad), bad.substring(0, Math.min(90, bad.length())));
        }
    }

    @Test
    void withoutTheKeyNothingIsAsked() {
        InboxService in = inbox();
        assertEquals(false, in.state().get("configurado"));
        assertThrows(ResponseStatusException.class, () -> in.list(null));
        assertTrue(sent.isEmpty());
    }

    @Test
    void approvingSavesThePrivateGuideAndMarks() throws Exception {
        Files.writeString(dir.resolve("chave.txt"), "\uFEFF" + KEY + "\r\n");
        answer = "{'ok':true,'item':{'id':'i1','tipo':'guia','estado':'novo','dados':" + GUIDE + "}}";
        InboxService in = inbox();
        assertTrue(in.open("i1").containsKey("guia"));
        Map<String, Object> out = in.approve("i1");
        assertFalse(((GuideService.View) out.get("guia")).publico);
        assertFalse(out.containsKey("aviso"));
        JsonNode mark = JSON.readTree(sent.get(sent.size() - 1));
        assertEquals("marcar", mark.path("acao").asText());
        assertEquals("aprovado", mark.path("estado").asText());
        assertEquals(KEY, mark.path("chave").asText());
        assertFalse((JSON.writeValueAsString(in.state()) + JSON.writeValueAsString(in.open("i1").get("item"))).contains(KEY));
        answer = answer.replace("'novo'", "'aprovado'");
        assertThrows(ResponseStatusException.class, () -> in.approve("i1"), "not twice");
    }

    @Test
    void aFileIsSavedAsAPrivateGuideWithoutTheScript() {
        saves();
        GuideService.View g = inbox().importFile(json(GUIDE));
        assertEquals("Minha guia", g.name);
        assertFalse(g.publico);
        assertNull(g.notaIa);
        assertTrue(sent.isEmpty());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> inbox().importFile(json("{'nodes':3}"))).getRawStatusCode());
    }

    @Test
    void aReportIsOnlyMarkedAndTheErrorsSayWhy() throws Exception {
        Files.writeString(dir.resolve("chave.txt"), KEY);
        answer = "{'ok':true,'item':{'id':'i2','tipo':'denuncia','estado':'novo','dados':{'alvo':'ficha','campeao':'Ornn'}}}";
        InboxService in = inbox();
        assertFalse(in.open("i2").containsKey("guia"));
        in.approve("i2");
        verify(guides, never()).save(any());
        answer = "{'ok':false,'erro':'chave'}";
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> in.list("novo"));
        assertTrue(e.getReason().contains("chave de leitura") && !e.getReason().contains(KEY));
        answer = "<html>" + KEY + "</html>";
        assertFalse(assertThrows(ResponseStatusException.class, () -> in.list("novo")).getReason().contains(KEY));
        assertThrows(ResponseStatusException.class, () -> in.mark("i2", "apagado"));
    }
}
