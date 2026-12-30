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
    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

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

    /**
     * What one more item brings ({@code -Dsignature.items=Coração de Aço+0+429,Couraça do Defunto}, {@code +n} = health
     * stacked): the cell with it, and its real duels against {@code -Dsignature.versus} to check what the cell says.
     */
    @Test
    @EnabledIfSystemProperty(named = "signature.items", matches = ".+")
    void items() throws Exception {
        double minute = Double.parseDouble(System.getProperty("signature.minute", "12"));
        int samples = Integer.getInteger("signature.samples", 4);
        Map<String, Long> ids = new java.util.HashMap<>();
        jdbc.query("SELECT id, name FROM item", rs -> {
            ids.put(rs.getString("name"), rs.getLong("id"));
        });
        List<String> variants = new ArrayList<>(List.of(""));
        for (String i : System.getProperty("signature.items").split(",")) {
            String[] x = i.split("\\+");
            org.junit.jupiter.api.Assertions.assertTrue(ids.containsKey(x[0]), x[0]);
            if (x.length == 1) {
                variants.add(i);
            }
            for (int k = 1; k < x.length; k++) {
                variants.add(x[0] + "+" + x[k]);
            }
        }
        List<String> versus = Arrays.asList(System.getProperty("signature.versus", "").split(","));
        ExecutorService pool = Executors.newFixedThreadPool(Integer.getInteger("signature.threads", 8));
        List<Future<String>> jobs = new ArrayList<>();
        for (String c : System.getProperty("signature.champions").split(",")) {
            for (String v : variants) {
                for (int k = 0; k < samples; k++) {
                    int sample = k;
                    jobs.add(pool.submit(() -> {
                        Map<String, Object> line = new LinkedHashMap<>();
                        line.put("campeao", c);
                        line.put("minuto", minute);
                        line.put("amostra", sample);
                        line.put("item", v);
                        line.put("lutas", fights.cell(add(fights.slot(c, minute, sample), v, ids), minute));
                        Map<String, Object> duels = new LinkedHashMap<>();
                        for (String o : versus) {
                            if (!o.isEmpty() && !o.equals(c)) {
                                duels.put(o, fights.duel(add(fights.slot(c, minute, sample), v, ids), fights.slot(o, minute, sample)).get("margem"));
                            }
                        }
                        line.put("duelos", duels);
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
        Files.write(Paths.get(System.getProperty("signature.out") + ".itens"), lines, StandardCharsets.UTF_8);
    }

    private com.ornnplanner.arena.ArenaSetup.Slot add(com.ornnplanner.arena.ArenaSetup.Slot s, String variant, Map<String, Long> ids) {
        if (variant.isEmpty()) {
            return s;
        }
        String[] x = variant.split("\\+");
        return fights.with(s, ids.get(x[0]), x.length > 1 ? Double.parseDouble(x[1]) : 0);
    }

    /**
     * How long a champion stands alone against whole teams, with each item ({@code -Dsignature.teams=file}, a JSON list of
     * lists of five champions): what the signatures say (no fight between them) beside the real fight.
     */
    @Test
    @SuppressWarnings("unchecked")
    @EnabledIfSystemProperty(named = "signature.teams", matches = ".+")
    void teams() throws Exception {
        double minute = Double.parseDouble(System.getProperty("signature.minute", "12"));
        int samples = Integer.getInteger("signature.samples", 4);
        List<List<String>> teams = JSON.readValue(Paths.get(System.getProperty("signature.teams")).toFile(), List.class);
        Map<String, Long> ids = new java.util.HashMap<>();
        jdbc.query("SELECT id, name FROM item", rs -> {
            ids.put(rs.getString("name"), rs.getLong("id"));
        });
        List<String> variants = new ArrayList<>(List.of(""));
        variants.addAll(Arrays.asList(System.getProperty("signature.with").split(",")));
        ExecutorService pool = Executors.newFixedThreadPool(Integer.getInteger("signature.threads", 8));
        Map<String, Future<SignatureModel.Signature>> read = new LinkedHashMap<>();
        List<String> tanks = Arrays.asList(System.getProperty("signature.champions").split(","));
        for (List<String> t : teams) {
            for (String c : t) {
                read.computeIfAbsent(c + "|", k -> pool.submit(() -> read(c, "", minute, samples, ids)));
            }
        }
        for (String c : tanks) {
            for (String v : variants) {
                read.computeIfAbsent(c + "|" + v, k -> pool.submit(() -> read(c, v, minute, samples, ids)));
            }
        }
        Map<String, SignatureModel.Signature> sig = new LinkedHashMap<>();
        for (Map.Entry<String, Future<SignatureModel.Signature>> e : read.entrySet()) {
            sig.put(e.getKey(), e.getValue().get());
        }
        List<Future<String>> jobs = new ArrayList<>();
        for (String c : tanks) {
            for (String v : variants) {
                for (int t = 0; t < teams.size(); t++) {
                    List<String> five = teams.get(t);
                    int team = t;
                    jobs.add(pool.submit(() -> {
                        List<Double> real = new ArrayList<>();
                        for (int k = 0; k < samples; k++) {
                            List<com.ornnplanner.arena.ArenaSetup.Slot> foes = new ArrayList<>();
                            for (String f : five) {
                                foes.add(fights.slot(f, minute, k));
                            }
                            real.add(fights.stands(add(fights.slot(c, minute, k), v, ids), foes, 40));
                        }
                        List<SignatureModel.Signature> foes = five.stream().map(f -> sig.get(f + "|")).collect(java.util.stream.Collectors.toList());
                        Map<String, Object> line = new LinkedHashMap<>();
                        line.put("campeao", c);
                        line.put("item", v);
                        line.put("time", team);
                        line.put("previsto", SignatureModel.seconds(foes, sig.get(c + "|" + v)));
                        line.put("lutas", real);
                        line.put("pressao", SignatureModel.pressure(foes, sig.get(c + "|" + v)));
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
        Files.write(Paths.get(System.getProperty("signature.out") + ".times"), lines, StandardCharsets.UTF_8);
    }

    private SignatureModel.Signature read(String champion, String variant, double minute, int samples, Map<String, Long> ids) {
        List<Map<String, Map<String, Double>>> cells = new ArrayList<>();
        for (int k = 0; k < samples; k++) {
            cells.add(fights.cell(add(fights.slot(champion, minute, k), variant, ids), minute));
        }
        String cls = profiles.of(champion).mainClasses.get(0);
        return SignatureModel.read(SignatureModel.mean(cells), SignatureModel.settings(fights.seed(), minute, cls));
    }
}
