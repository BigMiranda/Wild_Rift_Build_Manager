package com.ornnplanner.inbox;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.guide.GuideService;
import com.ornnplanner.arena.guide.GuideSettings;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * What the site's visitors sent (guides and reports), kept by the user's own Google script. The reading key is in a file
 * of this computer, outside git, and only goes in the body of the calls to the script: never to the screen, a log or an
 * error. What arrives is a stranger's: a guide is read by {@link ReceivedGuide}, and approving one saves it here as a
 * private guide (the user publishes it, or not).
 */
@Service
@Profile("!" + com.ornnplanner.publico.PublicMode.PROFILE)
public class InboxService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> STATES = Set.of("novo", "aprovado", "recusado");

    /** How the script is called: a body in, its answer out (a test gives its own). */
    interface Wire {
        String post(String body) throws IOException, InterruptedException;
    }

    private final Path keyFile;
    private final Wire wire;
    private final GuideService guides;
    private final ChampionProfiles profiles;
    private final PlannerService planner;
    private final int maxExits;

    @org.springframework.beans.factory.annotation.Autowired
    public InboxService(@Value("${planner.inbox.url}") String url, @Value("${planner.inbox.key-file}") String keyFile,
                        GuideService guides, ChampionProfiles profiles, PlannerService planner, GuideSettings settings) {
        this(keyFile, http(url), guides, profiles, planner, settings);
    }

    InboxService(String keyFile, Wire wire, GuideService guides, ChampionProfiles profiles, PlannerService planner, GuideSettings settings) {
        this.keyFile = Paths.get(keyFile).toAbsolutePath().normalize();
        this.wire = wire;
        this.guides = guides;
        this.profiles = profiles;
        this.planner = planner;
        this.maxExits = settings.maxExits;
    }

    /** The script answers a POST with a redirect to where its answer is: the client follows it with a GET, without the body. */
    private static Wire http(String url) {
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build();
        return body -> client.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                .header("Content-Type", "text/plain;charset=utf-8").POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).body();
    }

    /** Whether the key is there, and the file it goes in (never the key). */
    public Map<String, Object> state() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configurado", key() != null);
        out.put("arquivo", keyFile.toString());
        return out;
    }

    public JsonNode list(String state) {
        ObjectNode q = JSON.createObjectNode().put("acao", "listar");
        if (state != null && !state.isBlank()) {
            q.put("estado", known(state));
        }
        return ask(q);
    }

    /** One item with its data; a guide comes also as this app would save it ({@code guia}), or with why it cannot ({@code problema}). */
    public Map<String, Object> open(String id) {
        JsonNode item = item(id);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("item", item);
        JsonNode data = guideIn(item);
        if (data != null) {
            try {
                out.put("guia", clean(data));
            } catch (IllegalArgumentException e) {
                out.put("problema", e.getMessage());
            }
        }
        return out;
    }

    /**
     * Approves: a recommended guide is saved as a new private guide first; then the item is marked. A guide saved whose
     * mark failed says so ({@code aviso}), so nobody approves it twice without knowing.
     */
    public Map<String, Object> approve(String id) {
        JsonNode item = item(id);
        Map<String, Object> out = new LinkedHashMap<>();
        if ("aprovado".equals(item.path("estado").asText())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este envio já foi aprovado.");
        }
        if ("guia".equals(item.path("tipo").asText())) {
            GuideService.View g;
            try {
                g = clean(item.path("dados"));
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
            }
            out.put("guia", guides.save(g));
        }
        try {
            mark(id, "aprovado");
        } catch (ResponseStatusException e) {
            if (!out.containsKey("guia")) {
                throw e;
            }
            out.put("aviso", "A guia foi salva, mas o envio continua como novo: " + e.getReason());
        }
        return out;
    }

    /** A guide's file (exported by the site or the app), read like one that arrived: saved as a new private guide. */
    public GuideService.View importFile(JsonNode file) {
        GuideService.View g;
        try {
            g = clean(file);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        return guides.save(g);
    }

    public void mark(String id, String state) {
        ask(JSON.createObjectNode().put("acao", "marcar").put("id", id).put("estado", known(state)));
    }

    private GuideService.View clean(JsonNode data) {
        return ReceivedGuide.read(data, profiles.all().stream().map(p -> p.code).collect(Collectors.toSet()),
                planner.referenceData().items.keySet(), maxExits);
    }

    /** The guide of an item: a recommended one, or the one a report is about (null = none). */
    private static JsonNode guideIn(JsonNode item) {
        JsonNode data = item.path("dados");
        return "guia".equals(item.path("tipo").asText()) ? data : data.path("guia").isObject() ? data.path("guia") : null;
    }

    private JsonNode item(String id) {
        JsonNode item = ask(JSON.createObjectNode().put("acao", "abrir").put("id", id)).path("item");
        if (!item.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "A caixa de entrada respondeu sem o envio.");
        }
        if (item.path("dados").isTextual()) {   // a sheet's cell holds the data as text
            try {
                ((ObjectNode) item).set("dados", JSON.readTree(item.path("dados").textValue()));
            } catch (IOException e) {
                ((ObjectNode) item).putNull("dados");
            }
        }
        return item;
    }

    private static String known(String state) {
        if (!STATES.contains(state)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado desconhecido.");
        }
        return state;
    }

    private String key() {
        try {
            // a file saved by the Notepad may start with a mark (BOM)
            String k = Files.isRegularFile(keyFile) ? new String(Files.readAllBytes(keyFile), StandardCharsets.UTF_8).replace("\uFEFF", "").trim() : "";
            return k.isEmpty() ? null : k;
        } catch (IOException e) {
            return null;
        }
    }

    private JsonNode ask(ObjectNode body) {
        String key = key();
        if (key == null) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED, "Falta a chave de leitura no arquivo " + keyFile + ".");
        }
        JsonNode r;
        try {
            r = JSON.readTree(wire.post(body.put("chave", key).toString()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "A leitura da caixa de entrada foi interrompida.");
        } catch (IOException e) {   // its message is not passed on: it may quote what was sent
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "A caixa de entrada não respondeu.");
        }
        if (r == null || !r.path("ok").asBoolean(false)) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, why(r == null ? "" : r.path("erro").asText("")));
        }
        return r;
    }

    private static String why(String error) {
        switch (error) {
            case "chave":
                return "A caixa de entrada recusou a chave de leitura.";
            case "id":
                return "Este envio não existe mais na caixa de entrada.";
            case "ocupado":
                return "A caixa de entrada está ocupada. Tente de novo em alguns segundos.";
            default:
                return "A caixa de entrada recusou o pedido.";
        }
    }
}
