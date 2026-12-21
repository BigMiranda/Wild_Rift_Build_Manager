package com.ornnplanner.arena.style;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicExporter;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 28, part 7: the profile tags that go out to the public version and the site carry the Arena's measures and the
 * seed's words, never the counts of the user's real matches (where a page came from, the real damage, the builds).
 */
class ProfileTagsExportTest {

    static ThreatProfileService.ChampionThreat threat() {
        ThreatProfileService.ChampionThreat ct = new ThreatProfileService.ChampionThreat();
        ct.champion = "Teste";
        ct.patch = "7.3h";
        StyleService.Style st = new StyleService.Style();
        st.key = "teste_barao";
        st.name = "Duelista · Troca longa";
        st.lane = "Barão";
        st.plan = "troca_longa";
        st.purpose = "duelista";
        st.pageSources.put("partidas_reais", 4);
        st.pageSources.put("builds", 2);
        st.notes.add("visto em 4 partidas reais");
        ThreatProfileService.StyleProfile sp = new ThreatProfileService.StyleProfile();
        sp.style = st;
        sp.fights = 6;
        ThreatProfileModel.Phase lanes = new ThreatProfileModel.Phase();
        lanes.phase = "rotas";
        lanes.name = "Rotas";
        ThreatProfileModel.Label l = new ThreatProfileModel.Label();
        l.key = "contato_repetitivo";
        l.name = "contato repetitivo";
        lanes.labels.add(l);
        lanes.damageType = "físico";
        sp.lanes = lanes;
        sp.phases.add(lanes);
        ct.styles.add(sp);
        ct.profile = sp;
        Map<String, Object> real = new LinkedHashMap<>();
        real.put("jogadores", 7);
        real.put("tipo", "físico");
        ct.real = real;
        ct.probability.put("builds_por_proposito", Map.of("duelista", 3));
        return ct;
    }

    @Test
    void theTagLeavesOutTheRealMatchCounts() throws Exception {
        ThreatProfileService.Tag tag = ThreatProfileService.tagOf(threat());
        String json = com.ornnplanner.seed.NucleoJson.mapper().writeValueAsString(tag);
        assertTrue(json.contains("contato_repetitivo"), json);
        assertTrue(json.contains("troca_longa"), json);
        for (String leak : new String[] {"partidas_reais", "jogadores", "builds_por_proposito", "pageSources", "visto em"}) {
            assertFalse(json.contains(leak), leak + " in " + json);
        }
    }

    @Test
    void noProfileMeansNoTag() {
        ThreatProfileService.ChampionThreat ct = threat();
        ct.profile = null;
        assertNull(ThreatProfileService.tagOf(ct));
    }

    @Test
    void theExportDropsTheFightsAndTheRealMatches() {
        for (String t : new String[] {"perfil_luta", "resposta_luta", "estilo_jogo", "partida_importada", "partida_importada_jogador"}) {
            assertTrue(PublicExporter.DROPPED.contains(t), t);
        }
    }
}
