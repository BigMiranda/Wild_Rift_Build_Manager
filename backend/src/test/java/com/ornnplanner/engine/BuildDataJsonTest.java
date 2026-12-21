package com.ornnplanner.engine;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.seed.NucleoJson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 38: a build's data moved into the core ({@link BuildData}) reads and writes as it did in the repository: an old
 * rune rate (a plain number) is one period from 0:00 with any mapper of the app, and the objectives stay out when null.
 */
class BuildDataJsonTest {

    private static final String OLD = "{\"unitCode\":\"ORNN\",\"runePage\":{\"keystone\":\"K\",\"rates\":{\"R\":3,"
            + "\"S\":[{\"start\":5,\"perMinute\":2}]}}}";

    @Test
    void anOldRateIsOnePeriodWithAnyMapper() throws Exception {
        for (ObjectMapper m : new ObjectMapper[] {NucleoJson.mapper(), new ObjectMapper()}) {
            BuildData.Build b = m.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false).readValue(OLD, BuildData.Build.class);
            assertEquals(1, b.runePage.rates.get("R").size());
            assertEquals(0, b.runePage.rates.get("R").get(0).start);
            assertEquals(3, b.runePage.rates.get("R").get(0).perMinute);
            assertEquals(5, b.runePage.rates.get("S").get(0).start);
            assertEquals(2, b.runePage.rates.get("S").get(0).perMinute);
            // written back as periods
            String back = m.writeValueAsString(b);
            assertTrue(back.contains("\"R\":[{\"start\":0.0,\"perMinute\":3.0}]"), back);
        }
    }

    @Test
    void theObjectivesStayOutWhenNull() throws Exception {
        BuildData.Build b = new BuildData.Build();
        assertFalse(NucleoJson.mapper().writeValueAsString(b).contains("objectives"));
    }
}
