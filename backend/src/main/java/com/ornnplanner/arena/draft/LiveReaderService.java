package com.ornnplanner.arena.draft;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import com.ornnplanner.seed.RuneBook;
import com.ornnplanner.seed.RuneCatalog;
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
import java.util.List;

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
        /** The opponents' champions shown and not confirmed, by card (never the allies'). */
        public List<String> previas = LiveReading.open();
        /** On the loading screen, how many of the ten rune pages were read. */
        public int runas;
        public int versao;
    }

    /** A reading written in the match: which one before it, and the match's moment once it was saved. */
    private static final class Written {
        LiveReading.Reading before;
        LiveReading.Reading now;
        Instant at;
    }

    private final LiveGameRepository games;
    private final DraftCatalog catalog;
    private final RuneBook runes;
    private final Path root;
    private final String python;
    private final State state = new State();
    private final List<Written> written = new ArrayList<>();
    private LiveReading.Reading last;
    private boolean played;
    private Process process;

    public LiveReaderService(LiveGameRepository games, DraftCatalog catalog, RuneCatalog runes,
                             @Value("${planner.project-root:..}") String root, @Value("${planner.python:python}") String python) {
        this.games = games;
        this.catalog = catalog;
        this.runes = runes;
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
        s.runas = state.runas;
        s.versao = state.versao;
        return s;
    }

    public synchronized State start() throws IOException {
        if (state.ligado) {
            return state();
        }
        ProcessBuilder pb = new ProcessBuilder(python, "-u", "-X", "utf8", "tools/aovivo/seguir.py").directory(root.toFile());
        pb.redirectErrorStream(true);
        pb.environment().put("PYTHONIOENCODING", "utf-8");
        Process p = pb.start();
        process = p;
        last = null;
        written.clear();
        state.ligado = true;
        state.etapa = null;
        state.fonte = null;
        state.aviso = null;
        state.jogo = null;
        state.versao++;
        Thread t = new Thread(() -> listen(p), "leitor-do-celular");
        t.setDaemon(true);
        t.start();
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
        } else if (match) {
            g = games.find(state.jogo).orElse(null);
            if (g == null) {           // the user deleted it
                g = fresh();
                last = null;
            }
        }
        if (g != null) {
            catalog.upgrade(g);
            Written w = new Written();
            w.before = last;
            w.now = r;
            if (LiveReading.apply(g, last, r, runes) || begins || g.id == null) {
                games.save(g);
                w.at = Instant.parse(g.updatedAt);
                written.add(w);
            }
            state.jogo = g.id;
            played = !"draft".equals(r.etapa);
            last = r;
        }
        state.etapa = r.etapa;
        state.fonte = r.fonte;
        state.previas = "draft".equals(r.etapa) ? r.previas : LiveReading.open();
        state.runas = r.cartas == null ? 0 : (int) r.cartas.values().stream().flatMap(List::stream).filter(c -> c.runas.size() == 5).count();
        state.versao++;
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
                LiveReading.apply(g, w.before, w.now, runes);
            }
        }
    }
}
