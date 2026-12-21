package com.ornnplanner.engine;

import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.nucleo.FightCodec;
import com.ornnplanner.nucleo.Impressao;
import com.ornnplanner.nucleo.Json;
import com.ornnplanner.nucleo.Pedido;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 36: the fight core receives everything as JSON. A fight sent through it (written, read back) is the same fight:
 * the recorded ones give their golden fingerprints, the ones with brains, levels and a plan what they give directly; and
 * the codec writes every public field of every type it knows.
 */
class FightCodecTest {

    @Test
    void theCodecWritesEveryPublicField() throws Exception {
        for (Map.Entry<String, List<String>> e : FightCodec.FIELDS.entrySet()) {
            Class<?> c = load(e.getKey());
            List<String> pub = new ArrayList<>();
            for (Field f : c.getFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getDeclaringClass() == c) {
                    pub.add(f.getName());
                }
            }
            assertEquals(new java.util.TreeSet<>(pub), new java.util.TreeSet<>(e.getValue()),
                    e.getKey() + ": run tools/gerar_codec_nucleo.py after changing its fields");
        }
    }

    private static Class<?> load(String name) throws ClassNotFoundException {
        String n = name;
        while (true) {
            try {
                return Class.forName(n);
            } catch (ClassNotFoundException e) {
                int dot = n.lastIndexOf('.');
                if (dot < 0) {
                    throw e;
                }
                n = n.substring(0, dot) + "$" + n.substring(dot + 1);
            }
        }
    }

    @Test
    void theRecordedFightsThroughJsonGiveTheirGoldenFingerprints() throws Exception {
        Map<String, String> golden = new LinkedHashMap<>();
        for (String line : Files.readAllLines(Paths.get("src/test/resources/arena/golden-fingerprints.txt"), StandardCharsets.UTF_8)) {
            String[] p = line.split("\t");
            if (p.length >= 2) {
                golden.put(p[1], p[0]);
            }
        }
        int n = 0;
        for (Map.Entry<String, Supplier<Pedido>> e : NucleoCases.golden().entrySet()) {
            Pedido back = Pedido.of(Json.parse(Json.write(e.getValue().get().tree())));
            assertEquals(golden.get(e.getKey()), ArenaScenarios.fingerprint(back.run()), e.getKey());
            n++;
        }
        assertTrue(n >= 30, "recorded fights: " + n);
    }

    @Test
    void fightsWithBrainsThroughJsonAreTheSameFights() {
        for (Map.Entry<String, Supplier<Pedido>> e : NucleoCases.brains().entrySet()) {
            Result direct = e.getValue().get().run();
            String text = Json.write(e.getValue().get().tree());
            Result back = Pedido.of(Json.parse(text)).run();
            assertEquals(Impressao.all(direct), Impressao.all(back), e.getKey());
            assertEquals(ArenaScenarios.fingerprint(direct), ArenaScenarios.fingerprint(back), e.getKey());
            // the request written again from what was read is the same text
            assertEquals(text, Json.write(Pedido.of(Json.parse(text)).tree()), e.getKey());
        }
    }

    @Test
    void theJsonKeepsTheSeedsNumberTypes() {
        Object t = Json.parse("{\"a\":1,\"b\":1.0,\"c\":3000000000,\"d\":-2.5e-3,\"e\":[true,null,\"x\\\"y\"],\"f\":NaN}");
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) t;
        assertEquals(Integer.valueOf(1), m.get("a"));
        assertEquals(Double.valueOf(1.0), m.get("b"));
        assertEquals(Long.valueOf(3000000000L), m.get("c"));
        assertEquals(Double.valueOf(-0.0025), m.get("d"));
        assertEquals("x\"y", ((List<?>) m.get("e")).get(2));
        assertTrue(Double.isNaN((Double) m.get("f")));
        assertEquals("{\"a\":1,\"b\":1.0,\"c\":3000000000,\"d\":-0.0025,\"e\":[true,null,\"x\\\"y\"],\"f\":NaN}", Json.write(t));
    }
}
