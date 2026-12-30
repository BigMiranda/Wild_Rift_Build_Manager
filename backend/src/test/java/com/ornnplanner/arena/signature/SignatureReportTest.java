package com.ornnplanner.arena.signature;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Rodada 40: the signature's fights (opt-in), over a <b>copy</b> of the database (opened as it is: give a copy). Each
 * cell (champion, minute, build drawn) is a line of {@code signature.out}; the ones already there are not fought again,
 * so a stopped run goes on where it was, and the first builds of everyone come before the second ones.
 *
 * <pre>./mvnw test -Dtest=SignatureReportTest -Dsignature.report=copy.db -Dsignature.out=target/assinatura/celulas.jsonl
 *   [-Dsignature.champions=Darius,Jinx -Dsignature.samples=1 -Dsignature.minutes=20 -Dsignature.threads=8]</pre>
 */
@SpringBootTest(properties = {"server.port=0", "spring.datasource.hikari.maximum-pool-size=12"})   // the fights only read
@EnabledIfSystemProperty(named = "signature.report", matches = ".+")
class SignatureReportTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("planner.db-path", () -> System.getProperty("signature.report"));
    }

    @Autowired
    SignatureFights fights;
    @Autowired
    com.ornnplanner.arena.fight.ChampionProfiles profiles;

    @Test
    void measures() throws Exception {
        Path out = Paths.get(System.getProperty("signature.out", "target/assinatura/celulas.jsonl"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Set<String> done = new HashSet<>();
        if (Files.exists(out)) {
            for (String l : Files.readAllLines(out, StandardCharsets.UTF_8)) {
                done.add(String.valueOf(JSON.readValue(l, Map.class).get("chave")));
            }
        }
        String only = System.getProperty("signature.champions");
        List<String> champions = only != null ? Arrays.asList(only.split(",")) : profiles.all().stream().map(p -> p.name).collect(java.util.stream.Collectors.toList());
        int samples = Integer.getInteger("signature.samples", (int) SignatureFights.num(fights.seed().get("amostras")));
        long until = System.currentTimeMillis() + (long) (Double.parseDouble(System.getProperty("signature.minutes", "600")) * 60000);
        long rules = Math.round(SignatureFights.num(fights.seed().get("regras")));
        List<Future<?>> jobs = new ArrayList<>();
        List<String> errors = java.util.Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(Integer.getInteger("signature.threads", 8));
        long t0 = System.currentTimeMillis();
        for (int k = 0; k < samples; k++) {
            for (Object minute : (List<?>) fights.seed().get("minutos")) {
                for (String c : champions) {
                    String key = c + "|" + minute + "|" + k + "|" + fights.seed().get("patch") + "|" + rules;
                    if (done.contains(key)) {
                        continue;
                    }
                    int sample = k;
                    jobs.add(pool.submit(() -> {
                        if (System.currentTimeMillis() > until) {
                            return null;
                        }
                        Map<String, Object> line = new LinkedHashMap<>();
                        line.put("chave", key);
                        line.put("campeao", c);
                        line.put("minuto", minute);
                        com.ornnplanner.arena.ArenaSetup.Slot slot = fights.slot(c, SignatureFights.num(minute), sample);
                        line.put("itens", slot.holdItems);
                        try {
                            line.put("lutas", fights.cell(slot, SignatureFights.num(minute)));
                        } catch (StackOverflowError | RuntimeException e) {   // one cell never stops the others
                            StackTraceElement[] at = e.getStackTrace();
                            errors.add(key + ": " + e + " " + Arrays.asList(at).subList(0, Math.min(40, at.length)));
                            return null;
                        }
                        synchronized (out) {
                            Files.write(out, (JSON.writeValueAsString(line) + "\n").getBytes(StandardCharsets.UTF_8),
                                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                        }
                        return null;
                    }));
                }
            }
        }
        for (Future<?> j : jobs) {
            j.get();
        }
        pool.shutdown();
        System.out.println(jobs.size() + " células em " + (System.currentTimeMillis() - t0) / 1000.0 + " s");
        org.junit.jupiter.api.Assertions.assertEquals(List.of(), errors);
    }

    /** Real duels between the champions given ({@code -Dsignature.duels=12}, the minute), to check the pairing by formula. */
    @Test
    @EnabledIfSystemProperty(named = "signature.duels", matches = ".+")
    void duels() throws Exception {
        double minute = Double.parseDouble(System.getProperty("signature.duels"));
        List<String> champions = Arrays.asList(System.getProperty("signature.champions").split(","));
        ExecutorService pool = Executors.newFixedThreadPool(Integer.getInteger("signature.threads", 8));
        List<Future<String>> jobs = new ArrayList<>();
        for (int i = 0; i < champions.size(); i++) {
            for (int j = i + 1; j < champions.size(); j++) {
                for (int k = 0; k < Integer.getInteger("signature.samples", 2); k++) {
                    String a = champions.get(i);
                    String b = champions.get(j);
                    int sample = k;
                    jobs.add(pool.submit(() -> {
                        Map<String, Object> line = new LinkedHashMap<>(fights.duel(a, b, minute, sample));
                        line.put("a", a);
                        line.put("b", b);
                        line.put("minuto", minute);
                        line.put("amostra", sample);
                        return JSON.writeValueAsString(line);
                    }));
                }
            }
        }
        List<String> lines = new ArrayList<>();
        for (Future<String> j : jobs) {
            lines.add(j.get());
        }
        pool.shutdown();
        Files.write(Paths.get(System.getProperty("signature.out") + ".duelos"), lines, StandardCharsets.UTF_8);
    }

    /** What the sheet alone says of each champion's damage (no fight), the baseline a signature has to beat. */
    @Test
    @EnabledIfSystemProperty(named = "signature.sheets", matches = "true")
    void sheets() throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        for (com.ornnplanner.arena.fight.ChampionProfiles.Profile p : profiles.all()) {
            out.put(p.name, List.of(p.physical, p.magic, p.trueDamage));
        }
        Files.write(Paths.get(System.getProperty("signature.out") + ".perfis"), JSON.writeValueAsBytes(out));
    }
}
