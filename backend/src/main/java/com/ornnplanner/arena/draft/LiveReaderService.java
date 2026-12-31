package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.engine.Model;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.seed.RuneBook;
import com.ornnplanner.seed.RuneCatalog;
import com.ornnplanner.service.PlannerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Ao vivo's reader of the phone (local only, docs/ao-vivo-celular.md): runs {@code tools/aovivo/seguir.py} while the user
 * keeps it on and writes what it tells into the followed match, making a new one when another draft begins. It never
 * starts by itself.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class LiveReaderService {

    private static final Logger LOG = LoggerFactory.getLogger(LiveReaderService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** A match saved longer ago than this is never taken for the one on the phone. */
    private static final Duration RECENT = Duration.ofHours(2);

    /** What the screens show of the reader. */
    public static class State {
        public boolean ligado;
        /** draft | carregamento | partida | fora; null = not reading. */
        public String etapa;
        /** Where the phone's screen is looked at: janela (scrcpy's window) | cabo (adb); null = not reading. */
        public String fonte;
        /** A problem the user can act on. */
        public String aviso;
        /** The match it is writing. */
        public Long jogo;
        /** The opponents' champions shown and not confirmed, by card. */
        public List<String> previas = LiveReading.open();
        /** The allies' ones, only what the opponents see too ({@link LiveReading.Reading#nossas}). */
        public List<String> nossas = LiveReading.open();
        /** On the loading screen, how many of the ten rune pages were read. */
        public int runas;
        /** What the user just did in the shop, for the stream's animation: {n (another one = another number), oque: comprou | desfez | vendeu, itens (ids), em (ms)}. */
        public Map<String, Object> compra;
        /** The match being looked back at (its end was seen, or the user opened it), until they leave or the next one begins; null = none. */
        public Long analise;
        /** The match's end screens are being collected: the reader waits, and comes back by itself. */
        public boolean coletando;
        /** When the match's clock was at 0:00 (ms), by the clock as read; null = not seen yet. */
        public Long zero;
        public int versao;
    }

    /** Something the reader wrote in the match, to be written again over an older copy of it, and the match's moment once it was saved. */
    private static final class Written {
        final Predicate<LiveGameModel.Game> change;
        final Instant at;

        Written(Predicate<LiveGameModel.Game> change, LiveGameModel.Game saved) {
            this.change = change;
            this.at = Instant.parse(saved.updatedAt);
        }
    }

    private final LiveGameRepository games;
    private final DraftCatalog catalog;
    private final RuneBook runes;
    private final PlannerService planner;
    private Map<String, Model.ItemDef> shop = Map.of();
    private final Path root;
    private final String python;
    private final String port;
    private final State state = new State();
    private final List<Written> written = new ArrayList<>();
    /** Where 0:00 falls by each of the newest clocks read: the middle one is kept, for one of them may be misread. */
    private final List<Long> zeros = new ArrayList<>();
    private LiveReading.Reading last;
    private boolean played;
    private boolean resume;
    private Process process;

    public LiveReaderService(LiveGameRepository games, DraftCatalog catalog, RuneCatalog runes, PlannerService planner,
                             @Value("${planner.project-root:..}") String root, @Value("${planner.python:python}") String python,
                             @Value("${server.port:8080}") String port) {
        this.port = port;
        this.games = games;
        this.catalog = catalog;
        this.runes = runes;
        this.planner = planner;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.python = python;
    }

    public synchronized State state() {
        State s = new State();
        s.ligado = state.ligado;
        s.etapa = state.etapa;
        s.fonte = state.fonte;
        s.aviso = state.aviso;
        s.jogo = state.jogo;
        s.previas = state.previas;
        s.nossas = state.nossas;
        s.runas = state.runas;
        s.compra = state.compra;
        s.analise = state.analise;
        s.coletando = state.coletando;
        s.zero = state.zero;
        s.versao = state.versao;
        return s;
    }

    public synchronized State start() throws IOException {
        if (state.ligado) {
            return state();
        }
        if (state.coletando) {
            resume = true;       // it starts once the phone is free
            return state();
        }
        ProcessBuilder pb = new ProcessBuilder(python, "-u", "-X", "utf8", "tools/aovivo/seguir.py").directory(root.toFile());
        pb.redirectErrorStream(true);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        pb.environment().put("FORJA_APP", "http://127.0.0.1:" + port);     // the phone's screen, when the app shows it
        Process p = pb.start();
        process = p;
        last = null;
        written.clear();
        shop = Map.of();     // the catalog may have changed since the last time
        state.ligado = true;
        state.etapa = null;
        state.fonte = null;
        state.aviso = null;
        state.jogo = null;
        state.compra = null;
        state.versao++;
        Thread t = new Thread(() -> listen(p), "leitor-do-celular");
        t.setDaemon(true);
        t.start();
        return state();
    }

    /** The analysis of a match on the screens; null = left. */
    public synchronized State look(Long game) {
        state.analise = game;
        state.versao++;
        return state();
    }

    /** The collector takes the phone (only one of them at a time): the reader stops, and starts again when it is done. */
    public synchronized State collecting(boolean on) throws IOException {
        if (on) {
            resume = state.ligado;
            if (state.ligado) {
                stop();
            }
            state.coletando = true;
        } else if (state.coletando) {
            state.coletando = false;
            if (resume) {
                start();
            }
        }
        state.versao++;
        return state();
    }

    /** Closes the program's input: it lets go of the phone and ends by itself. */
    @PreDestroy
    public synchronized State stop() {
        if (process != null) {
            try {
                process.getOutputStream().close();
            } catch (IOException e) {
                process.destroy();
            }
            process = null;
        }
        ended(null);
        return state();
    }

    private void ended(String why) {
        state.ligado = false;
        state.etapa = null;
        state.fonte = null;
        state.previas = LiveReading.open();
        state.nossas = LiveReading.open();
        state.aviso = why;
        state.versao++;
    }

    private void listen(Process p) {
        String tail = "";
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                tail = line.isBlank() ? tail : line;
                if (line.startsWith("{")) {
                    try {
                        told(p, JSON.readTree(line));
                    } catch (Exception e) {
                        LOG.warn("Leitura do celular ignorada", e);
                    }
                }
            }
        } catch (IOException e) {
            LOG.warn("O leitor do celular parou", e);
        }
        synchronized (this) {
            if (process == p) {       // it ended by itself: say why
                process = null;
                ended(state.aviso != null ? state.aviso : "O leitor parou: " + (tail.length() > 200 ? tail.substring(0, 200) : tail));
            }
        }
    }

    private synchronized void told(Process p, JsonNode n) throws IOException {
        if (process != p) {
            return;
        }
        String kind = n.path("tipo").asText();
        if ("leitura".equals(kind)) {
            read(JSON.treeToValue(n, LiveReading.Reading.class));
        } else if ("andamento".equals(kind)) {
            progress(n);
        } else {
            state.aviso = n.path("texto").isTextual() ? n.path("texto").asText() : null;
            state.versao++;
        }
    }

    /** One reading of the phone, into the match. */
    synchronized void read(LiveReading.Reading r) {
        boolean match = r.n > 0 && !"fora".equals(r.etapa);
        LiveGameModel.Game g = null;
        boolean begins = match && (last == null || last.n != r.n || state.jogo == null);
        if (begins) {
            g = choose(r);
            last = null;
            written.clear();
            zeros.clear();
            state.zero = null;
        } else if (match) {
            g = games.find(state.jogo).orElse(null);
            if (g == null) {           // the user deleted it
                g = fresh();
                last = null;
            }
        }
        if (g != null) {
            catalog.upgrade(g);
            LiveReading.Reading before = last;
            Predicate<LiveGameModel.Game> change = x -> LiveReading.apply(x, before, r, runes);
            if (change.test(g) || begins || g.id == null) {
                games.save(g);
                written.add(new Written(change, g));
            }
            state.jogo = g.id;
            played = !"draft".equals(r.etapa);
            last = r;
        }
        if ("fora".equals(r.etapa) && "partida".equals(state.etapa) && state.jogo != null && games.find(state.jogo).filter(x -> x.progress != null).isPresent()) {
            state.analise = state.jogo;
        } else if ("partida".equals(r.etapa)) {
            state.analise = null;
        }
        state.etapa = r.etapa;
        state.fonte = r.fonte;
        state.previas = "draft".equals(r.etapa) ? r.previas : LiveReading.open();
        state.nossas = "draft".equals(r.etapa) && r.nossas.size() == 5 ? r.nossas : LiveReading.open();
        state.runas = r.cartas == null ? 0 : (int) r.cartas.values().stream().flatMap(List::stream).filter(c -> c.runas.size() == 5).count();
        state.versao++;
    }

    /** A note of how the match goes ({@link LiveProgress}), into the match it is of. */
    synchronized void progress(JsonNode n) {
        LiveGameModel.Game g = last == null || last.n != n.path("n").asInt() || state.jogo == null ? null : games.find(state.jogo).orElse(null);
        if (g == null) {
            return;
        }
        if (n.path("t").asInt() > 0) {
            zeros.add(System.currentTimeMillis() - n.path("t").asInt() * 1000L);
            if (zeros.size() > 15) {
                zeros.remove(0);
            }
            state.zero = zeros.stream().sorted().skip(zeros.size() / 2).findFirst().orElse(null);
        }
        if (shop.isEmpty()) {
            shop = new LinkedHashMap<>();
            planner.itemViews().forEach(i -> shop.put(i.name, i));
        }
        JsonNode bought = n.path("compra");
        if (bought.isObject()) {
            List<Long> ids = new ArrayList<>();
            bought.path("itens").forEach(i -> ids.add(shop.containsKey(i.asText()) ? shop.get(i.asText()).id : null));
            ids.removeIf(java.util.Objects::isNull);
            state.versao++;
            state.compra = Map.of("n", state.versao, "oque", bought.path("oque").asText(), "itens", ids, "em", System.currentTimeMillis());
        }
        catalog.upgrade(g);
        Predicate<LiveGameModel.Game> change = x -> LiveProgress.apply(x, n, shop::get);
        if (change.test(g)) {
            games.save(g);
            written.add(new Written(change, g));
        }
    }

    /** The match for a draft that begins: the one open, when it is empty or already this one; the last draft's, when it fell before the match; else a new one. */
    private LiveGameModel.Game choose(LiveReading.Reading r) {
        LiveGameModel.Game g = games.latest().flatMap(x -> games.find(x.id)).orElse(null);
        if (g != null && !g.id.equals(state.jogo) && Instant.parse(g.updatedAt).isAfter(Instant.now().minus(RECENT)) && LiveReading.fits(g, r)) {
            return g;
        }
        if (g != null && g.id.equals(state.jogo) && !played) {
            LiveGameModel.Game again = fresh();
            again.id = g.id;
            again.name = g.name;
            return again;
        }
        return fresh();
    }

    private static LiveGameModel.Game fresh() {
        LiveGameModel.Game g = new LiveGameModel.Game();
        g.version = LiveGameModel.VERSION;
        g.stage = "draft";
        return g;
    }

    /**
     * A match the screen is about to save, made from an older version of it: what the reader wrote after that version is
     * written again over it, so that neither loses what the other did.
     */
    public synchronized void rebase(LiveGameModel.Game g) {
        if (g.id == null || !g.id.equals(state.jogo) || g.updatedAt == null) {
            return;
        }
        Instant from = Instant.parse(g.updatedAt);
        for (Written w : written) {
            if (w.at.isAfter(from)) {
                w.change.test(g);
            }
        }
    }
}
