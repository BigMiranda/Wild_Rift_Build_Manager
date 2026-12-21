package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Rodada 24, part 2: what weighs on the win, from the real matches. tools/analise/vitoria.py reads the database (read
 * only) and trains two small models over the process metrics (numpy only: a regularized logistic regression and
 * shallow boosted trees), with the accuracy leaving one match out and the importance by SHAP. Each training is kept
 * (table vitoria_modelo) so the screen shows how the accuracy moves as the base grows. It retrains after every batch
 * import and when the user asks.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class WinFactorsService {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private final JdbcTemplate jdbc;
    private final Path root;
    private final String python;
    private final Path db;

    public WinFactorsService(JdbcTemplate jdbc, @Value("${planner.project-root:..}") String root, @Value("${planner.python:python}") String python,
                             @Value("${planner.db-path:./data/ornn-planner.db}") String db) {
        this.jdbc = jdbc;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.python = python;
        this.db = Path.of(db).toAbsolutePath().normalize();
    }

    /** Trains on the real matches (of a type and patch, or all) and keeps the result. */
    public synchronized Map<String, Object> train(String kind, String patch) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>(List.of(python, root.resolve("tools/analise/vitoria.py").toString(), "treinar", "--db", db.toString()));
        if (kind != null && !kind.isBlank()) {
            cmd.addAll(List.of("--tipo", kind));
        }
        if (patch != null && !patch.isBlank()) {
            cmd.addAll(List.of("--patch", patch));
        }
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile());
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (p.waitFor() != 0 || out.isEmpty()) {
            throw new IOException("O treino do que pesa na vitória parou (" + p.exitValue() + ").");
        }
        Map<String, Object> r = JSON.readValue(out.substring(out.lastIndexOf('\n') + 1), new TypeReference<Map<String, Object>>() { });
        Map<String, Object> models = asMap(r.get("modelos"));
        jdbc.update("INSERT INTO vitoria_modelo (criado_em, filtro, partidas, vitorias, acerto_base, acerto_logistica, acerto_arvores, resultado) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", r.get("treinado_em"), filter(kind, patch), r.get("partidas"), r.get("vitorias"),
                accuracy(models, "base"), accuracy(models, "logistica"), accuracy(models, "arvores"), JSON.writeValueAsString(r));
        return latest(kind, patch);
    }

    /** The last training of this filter, and the accuracy of every one before it (oldest first). */
    public Map<String, Object> latest(String kind, String patch) throws IOException {
        String f = filter(kind, patch);
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> last = jdbc.queryForList("SELECT resultado FROM vitoria_modelo WHERE filtro = ? ORDER BY id DESC LIMIT 1", String.class, f);
        out.put("ultimo", last.isEmpty() ? null : JSON.readValue(last.get(0), new TypeReference<Map<String, Object>>() { }));
        out.put("historico", jdbc.queryForList("SELECT criado_em, partidas, vitorias, acerto_base, acerto_logistica, acerto_arvores "
                + "FROM vitoria_modelo WHERE filtro = ? ORDER BY id", f));
        out.put("pronto", Files.exists(root.resolve("tools/analise/vitoria.py")));
        return out;
    }

    static String filter(String kind, String patch) {
        return "tipo=" + Objects.toString(kind == null || kind.isBlank() ? null : kind, "") + ";patch=" + Objects.toString(patch == null || patch.isBlank() ? null : patch, "");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    private static Object accuracy(Map<String, Object> models, String key) {
        return asMap(models.get(key)).get("acerto");
    }
}
