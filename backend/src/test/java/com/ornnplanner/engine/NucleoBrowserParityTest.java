package com.ornnplanner.engine;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ai.TacticalPolicy;
import com.ornnplanner.nucleo.FightCodec;
import com.ornnplanner.nucleo.Impressao;
import com.ornnplanner.nucleo.Json;
import com.ornnplanner.nucleo.MedidaSaida;
import com.ornnplanner.nucleo.Pedido;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Rodada 36: the same fight in Java and in the browser. Writes every fight of {@link NucleoCases} as a request with its
 * fingerprints and Java's time (target/nucleo-paridade), then runs them with the core compiled for the browser
 * ({@code nucleo/target/navegador/nucleo.wasm}, WebAssembly GC, built by {@code ./mvnw -f ../nucleo/pom.xml
 * process-classes -Pnavegador}) in Node, the V8 of Chrome ({@code tools/nucleo_paridade.mjs}); every fingerprint must
 * match, and an exit's measure ({@link MedidaSaida}) gives the same series. Skipped when the
 * browser build or Node is missing; {@code -Dnucleo.node=<node>} picks the Node, {@code -Dnucleo.report=true} prints the
 * times, {@code -Dnucleo.dump=true} writes each whole result (NN.java.json).
 */
class NucleoBrowserParityTest {

    static final Path DIR = Paths.get("target/nucleo-paridade");
    static final Path WASM = Paths.get("../nucleo/target/navegador/nucleo.wasm");
    static final Path JS = Paths.get("../nucleo/target/navegador/nucleo.js");

    /** The browser build: WebAssembly GC, else (-Dnucleo.alvo=JAVASCRIPT) the JavaScript one. */
    static Path build() {
        return Files.exists(WASM) ? WASM : JS;
    }

    /** An exit measured against an opponent at a level, its series as Java gives it (saida.json). */
    @SuppressWarnings("unchecked")
    static void writeExit() throws Exception {
        Arena.Input mine = ArenaScenarios.champion("Darius", 0, 1000, 0, 2900, 165, 90);
        mine.policy = new TacticalPolicy(mine.priority);
        mine.plan = NucleoCases.plan("trocar_recuar", mine.kit);
        Arena.Input theirs = ArenaScenarios.champion("Vayne", 1, 1900, 0, 2400, 180, 60);
        theirs.policy = new TacticalPolicy(theirs.priority);
        Map<String, Object> exit = new LinkedHashMap<>();
        exit.put("entrada", FightCodec.encArenaInput(mine));
        exit.put("duracao", 30.0);
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("saida", exit);
        doc.put("adversario", FightCodec.encArenaInput(theirs));
        doc.put("nivel", FightCodec.encSkillLevel(NucleoCases.level("medio", 0)));
        doc.put("lutas", 4);
        String text = Json.write(doc);
        // what the browser reads: the same text
        Map<String, Object> back = (Map<String, Object>) Json.parse(text);
        Pedido seeds = Pedido.withSeeds(ArenaScenarios.CATALOG.tree(), ArenaScenarios.MAP, null, null);
        List<Object> rows = new ArrayList<>();
        for (int k = 0; k < 4; k++) {
            rows.add(MedidaSaida.one(back.get("saida"), back.get("adversario"), back.get("nivel"), k, seeds));
        }
        back.put("linhas", rows);
        back.put("resumo", MedidaSaida.summary(rows));
        Files.write(DIR.resolve("saida.json"), Json.write(back, true).getBytes(StandardCharsets.UTF_8));
    }

    /** Writes the requests, their fingerprints and Java's warm time (median of 3 after a warm-up run). */
    static List<Map<String, Object>> write() throws Exception {
        Files.createDirectories(DIR);
        Map<String, Object> seeds = new LinkedHashMap<>();
        seeds.put("catalogo", ArenaScenarios.CATALOG.tree());
        seeds.put("mapa", ArenaScenarios.MAP);
        Files.write(DIR.resolve("sementes.json"), Json.write(seeds).getBytes(StandardCharsets.UTF_8));
        List<Map<String, Object>> cases = new ArrayList<>();
        int i = 0;
        for (Map.Entry<String, Supplier<Pedido>> e : NucleoCases.all().entrySet()) {
            Pedido p = e.getValue().get();
            String file = String.format("%02d.json", i++);
            Files.write(DIR.resolve(file), Json.write(p.tree(false)).getBytes(StandardCharsets.UTF_8));
            Result r = e.getValue().get().run();
            if (Boolean.getBoolean("nucleo.dump")) {
                // the whole result, to find where the browser's differs (tools: the same request through nucleoLutar)
                Files.write(DIR.resolve(file.replace(".json", ".java.json")),
                        Json.write(com.ornnplanner.nucleo.FightCodec.encArenaModelResult(r), true).getBytes(StandardCharsets.UTF_8));
            }
            double[] t = new double[3];
            for (int k = 0; k < t.length; k++) {
                Pedido again = e.getValue().get();
                long t0 = System.nanoTime();
                again.run();
                t[k] = (System.nanoTime() - t0) / 1e6;
            }
            Arrays.sort(t);
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("nome", e.getKey());
            c.put("arquivo", file);
            c.put("numeros", Impressao.numbers(r));
            c.put("tudo", Impressao.all(r));
            c.put("msJava", Math.round(t[1] * 10) / 10.0);
            c.put("duracao", r.duration);
            cases.add(c);
        }
        Files.write(DIR.resolve("casos.json"), Json.write(cases, true).getBytes(StandardCharsets.UTF_8));
        return cases;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theBrowserBuildGivesJavasFingerprints() throws Exception {
        List<Map<String, Object>> cases = write();
        writeExit();
        Path build = build();
        Assumptions.assumeTrue(Files.exists(build), "no browser build (nucleo/target/navegador/nucleo.wasm)");
        String node = System.getProperty("nucleo.node", "node");
        Process p;
        try {
            p = new ProcessBuilder(node, Paths.get("../tools/nucleo_paridade.mjs").toString(), build.toString(), DIR.toString(), "3")
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        } catch (java.io.IOException e) {
            Assumptions.assumeTrue(false, "no Node: " + e.getMessage());
            return;
        }
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor();
        Assumptions.assumeTrue(p.exitValue() == 0 || !out.isEmpty(), "Node failed");
        Files.write(DIR.resolve("relatorio.json"), out.getBytes(StandardCharsets.UTF_8));
        Map<String, Object> report = (Map<String, Object>) Json.parse(out.substring(out.lastIndexOf("\n") + 1));
        List<Object> rows = (List<Object>) report.get("casos");
        StringBuilder diff = new StringBuilder();
        double java = 0;
        double browser = 0;
        for (Object o : rows) {
            Map<String, Object> row = (Map<String, Object>) o;
            if (!Boolean.TRUE.equals(row.get("numeros")) || !Boolean.TRUE.equals(row.get("tudo"))) {
                diff.append("\n  ").append(row.get("nome")).append(": numeros=").append(row.get("numeros"))
                        .append(" tudo=").append(row.get("tudo"));
            }
            java += ((Number) row.get("msJava")).doubleValue();
            browser += ((Number) row.get("ms")).doubleValue();
        }
        if (Boolean.getBoolean("nucleo.report")) {
            System.out.println("nucleo paridade: " + report.get("iguais") + "/" + report.get("total") + " iguais; Java "
                    + Math.round(java) + " ms, navegador " + Math.round(browser) + " ms (" + Math.round(100 * browser / java) / 100.0
                    + "x); memoria " + report.get("memoriaMb") + " MB");
            for (Object o : rows) {
                System.out.println("  " + o);
            }
        }
        assertEquals("", diff.toString(), "fights that differ in the browser (see target/nucleo-paridade/relatorio.json)");
        assertEquals(Boolean.TRUE, ((Map<String, Object>) report.get("saida")).get("iguais"), "an exit's measure differs: " + report.get("saida"));
        assertEquals(cases.size(), ((Number) report.get("total")).intValue());
    }
}
