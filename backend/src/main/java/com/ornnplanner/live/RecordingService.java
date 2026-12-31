package com.ornnplanner.live;

import com.ornnplanner.arena.draft.AfterMatchService;
import com.ornnplanner.arena.draft.LikelyService;
import com.ornnplanner.arena.draft.LiveGameModel;
import com.ornnplanner.arena.draft.LiveGameRepository;
import com.ornnplanner.arena.draft.LiveReaderService;
import com.ornnplanner.publico.PublicMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A video for each match (local only, docs/ao-vivo-estudio.md): while the user keeps it on, OBS records from the loading
 * screen to a little after the end, as the phone's reader sees them, and the file takes the match's name. A recording the
 * user started is never touched, and no video is ever deleted.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class RecordingService {

    private static final Logger LOG = LoggerFactory.getLogger(RecordingService.class);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH'h'mm");
    private static final List<String> VIDEOS = List.of(".mp4", ".mkv", ".mov", ".m4v", ".ts", ".flv");
    /** ms the recording goes on after the match is seen to end, for its last scene. */
    static final long TAIL = 8_000;
    /** ms OBS has to obey. */
    static final long ANSWER = 10_000;
    /** ms to wait for OBS to let go of the file. */
    static final long RELEASE = 120_000;
    /** How many videos the list remembers. */
    private static final int KEPT = 300;

    public static class State {
        public boolean ligado;
        /** Where OBS records, as its own settings say, else as the user told; and in which format. */
        public String pasta;
        public String formato;
        /** The app is recording the match being played. */
        public boolean gravando;
        public String aviso;
        /** [{id, nome, jogo, inicio, segundos, zero (the video's second at the match's 0:00, null = unknown), existe}], newest first. */
        public List<Map<String, Object>> videos = new ArrayList<>();
    }

    /** One recording of the app's, from the order to its name. */
    private static final class Mine {
        long game;
        long asked;
        long from;
        long out;
        boolean stopping;
        Long zero;
        long ended;
    }

    private final LiveSettings settings;
    private final ObsLinkService obs;
    private final Supplier<LiveReaderService.State> reader;
    private final LiveGameRepository games;
    private final Function<LiveGameModel.Game, String> title;
    private final LongFunction<Boolean> collected;
    private final Supplier<ObsFiles.Recording> where;
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "gravacoes");
        t.setDaemon(true);
        return t;
    });
    private Mine mine;
    /** The match whose recording the user stopped: not started again. */
    private Long done;
    private String warning;

    @org.springframework.beans.factory.annotation.Autowired
    public RecordingService(LiveSettings settings, ObsLinkService obs, LiveReaderService reader, LiveGameRepository games, LikelyService likely, AfterMatchService after, ObsFiles files) {
        this(settings, obs, reader::state, games, likely::title, id -> {
            Map<String, Object> real = after.of(id);
            return real == null ? null : (Boolean) real.get("venceu");
        }, files::recording);
    }

    RecordingService(LiveSettings settings, ObsLinkService obs, Supplier<LiveReaderService.State> reader, LiveGameRepository games,
                     Function<LiveGameModel.Game, String> title, LongFunction<Boolean> collected, Supplier<ObsFiles.Recording> where) {
        this.settings = settings;
        this.obs = obs;
        this.reader = reader;
        this.games = games;
        this.title = title;
        this.collected = collected;
        this.where = where;
    }

    /** Once the database is ready. */
    @EventListener(ApplicationReadyEvent.class)
    public void begin() {
        clock.scheduleWithFixedDelay(() -> {
            try {
                tick(System.currentTimeMillis());
            } catch (RuntimeException e) {
                LOG.warn("A gravação das partidas falhou", e);
            }
        }, 2, 1, TimeUnit.SECONDS);
    }

    @PreDestroy
    void end() {
        clock.shutdownNow();
    }

    public State state() {
        State s = new State();
        Map<String, Object> set = settings.of("gravacoes");
        s.ligado = Boolean.TRUE.equals(set.get("ligado"));
        ObsFiles.Recording told = where.get();
        s.pasta = folder(told);
        s.formato = told == null ? null : told.format;
        synchronized (this) {
            s.gravando = mine != null && mine.from > 0 && mine.ended == 0;
            s.aviso = warning;
        }
        List<Map<String, Object>> all = list();
        for (int i = all.size() - 1; i >= 0; i--) {
            Map<String, Object> v = named(all.get(i));
            Path file = Path.of(String.valueOf(v.get("arquivo")));
            Map<String, Object> x = new LinkedHashMap<>(v);
            x.remove("arquivo");
            x.put("nome", stem(file));
            x.put("existe", Files.isRegularFile(file));
            s.videos.add(x);
        }
        return s;
    }

    private String folder(ObsFiles.Recording told) {
        return told != null && Files.isDirectory(Path.of(told.folder)) ? told.folder : (String) settings.of("gravacoes").get("pasta");
    }

    /** {ligado, pasta}. */
    public State change(Map<String, Object> patch) {
        Map<String, Object> next = new LinkedHashMap<>();
        if (patch.get("ligado") instanceof Boolean) {
            next.put("ligado", patch.get("ligado"));
        }
        if (patch.get("pasta") != null) {
            try {
                Path p = Path.of(String.valueOf(patch.get("pasta")).trim());
                if (!p.isAbsolute() || !Files.isDirectory(p)) {
                    throw new IllegalArgumentException("Não achei a pasta das gravações: " + p);
                }
                next.put("pasta", p.toString());
            } catch (InvalidPathException e) {
                throw new IllegalArgumentException("Não entendi a pasta das gravações.");
            }
        }
        settings.change("gravacoes", next);
        synchronized (this) {
            warning = null;
        }
        return state();
    }

    /** A video of the list; null = none, or its file is not there any more. */
    public Path video(long id) {
        return list().stream().filter(v -> ((Number) v.get("id")).longValue() == id).map(v -> Path.of(String.valueOf(v.get("arquivo"))))
                .filter(Files::isRegularFile).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------ the match and OBS, once a second

    synchronized void tick(long now) {
        LiveReaderService.State seen = reader.get();
        ObsLinkService.State o = obs.state();
        boolean playing = ("carregamento".equals(seen.etapa) || "partida".equals(seen.etapa)) && seen.jogo != null;
        if (mine == null) {
            boolean on = Boolean.TRUE.equals(settings.of("gravacoes").get("ligado"));
            if (!on || !playing || seen.jogo.equals(done) || !o.ligado) {
                return;
            }
            if (o.gravando) {
                done = seen.jogo;        // the user's own recording
                return;
            }
            if (!o.controla) {
                warning = "O OBS está aberto, mas não deixa o app gravar. Na fonte da página de controle, escolha a última opção das permissões da página.";
            } else if (obs.order("gravar")) {
                warning = null;
                mine = new Mine();
                mine.game = seen.jogo;
                mine.asked = now;
            }
            return;
        }
        Mine m = mine;
        if (m.from == 0) {
            if (o.gravando) {
                m.from = o.desde > 0 ? o.desde : now;
            } else if (now - m.asked > ANSWER) {
                warning = "O OBS não começou a gravar. Confira a pasta e o formato de gravação nele.";
                done = m.game;
                mine = null;
            }
            return;
        }
        if (m.ended == 0) {
            if (seen.zero != null && seen.jogo != null && seen.jogo == m.game) {
                m.zero = seen.zero;
            }
            if (o.ligado && !o.gravando) {
                m.ended = now;
                done = m.game;
            } else {
                boolean same = playing && seen.jogo == m.game;
                m.out = same ? 0 : m.out == 0 ? now : m.out;
                if (m.out > 0 && !m.stopping && now - m.out >= TAIL) {
                    m.stopping = obs.order("parar");
                }
                return;
            }
        }
        if (keep(m) || now - m.ended > RELEASE) {
            mine = null;
        }
    }

    /** Gives the video its name; false = OBS still holds the file. */
    private boolean keep(Mine m) {
        String folder = folder(where.get());
        if (folder == null) {
            warning = "Gravei, mas não sei em que pasta. Diga a pasta das gravações em Gravar cada partida.";
            return true;
        }
        try {
            Path file = newest(Path.of(folder), m.from);
            if (file == null) {
                warning = "Não achei o vídeo da partida em " + folder + ".";
                return false;
            }
            Path to = rename(file, name(m.game, m.from));
            if (to == null) {
                return false;
            }
            Map<String, Object> v = new LinkedHashMap<>();
            v.put("id", m.from);
            v.put("arquivo", to.toString());
            v.put("jogo", m.game);
            v.put("inicio", m.from);
            v.put("segundos", (m.ended - m.from) / 1000);
            v.put("zero", m.zero == null ? null : (m.zero - m.from) / 1000.0);
            v.put("resultado", won(m.game));
            List<Map<String, Object>> all = list();
            all.add(v);
            settings.change("videos", Map.of("lista", all.subList(Math.max(0, all.size() - KEPT), all.size())));
            warning = null;
            return true;
        } catch (IOException e) {
            warning = "Não consegui dar nome ao vídeo: " + e.getMessage();
            return false;
        }
    }

    private Path newest(Path folder, long from) throws IOException {
        List<String> known = list().stream().map(v -> String.valueOf(v.get("arquivo"))).collect(Collectors.toList());
        Path best = null;
        long at = from - 2_000;
        try (Stream<Path> in = Files.list(folder)) {
            for (Path p : in.collect(Collectors.toList())) {
                String n = p.getFileName().toString().toLowerCase();
                if (VIDEOS.stream().anyMatch(n::endsWith) && !known.contains(p.toString()) && Files.getLastModifiedTime(p).toMillis() >= at) {
                    at = Files.getLastModifiedTime(p).toMillis();
                    best = p;
                }
            }
        }
        return best;
    }

    /** The file under a new name in its own folder, never over another; null = it is still being written. */
    private static Path rename(Path file, String name) {
        String all = file.getFileName().toString();
        String kind = all.substring(all.lastIndexOf('.'));
        Path to = file.resolveSibling(name + kind);
        for (int i = 2; Files.exists(to) && !to.equals(file); i++) {
            to = file.resolveSibling(name + " " + i + kind);
        }
        try {
            return to.equals(file) ? file : Files.move(file, to);
        } catch (IOException e) {
            return null;
        }
    }

    /** "2026-12-30 14h05 Ornn x Shen (vitória)": champions only, nobody's name. */
    private String name(long game, long from) {
        StringBuilder s = new StringBuilder(WHEN.format(Instant.ofEpochMilli(from).atZone(ZoneId.systemDefault())));
        LiveGameModel.Game g = games.find(game).orElse(null);
        String who = g == null ? null : title.apply(g);
        s.append(' ').append(who == null ? "partida" : who);
        Boolean won = won(game);
        if (won != null) {
            s.append(won ? " (vitória)" : " (derrota)");
        }
        return s.toString().replaceAll("[\\\\/:*?\"<>|]", "");
    }

    private Boolean won(long game) {
        Boolean told = collected.apply(game);
        return told != null ? told : games.find(game).map(g -> g.progress == null ? null : (Boolean) g.progress.get("venceu")).orElse(null);
    }

    /** The result is often only known once the match is collected: the name takes it then. */
    private Map<String, Object> named(Map<String, Object> v) {
        long game = ((Number) v.get("jogo")).longValue();
        if (v.get("resultado") != null) {
            return v;
        }
        Boolean won = won(game);
        Path file = Path.of(String.valueOf(v.get("arquivo")));
        if (won == null || !Files.isRegularFile(file)) {
            return v;
        }
        Path to = rename(file, name(game, ((Number) v.get("inicio")).longValue()));
        if (to == null) {
            return v;
        }
        synchronized (this) {
            List<Map<String, Object>> all = list();
            for (Map<String, Object> x : all) {
                if (x.get("id").equals(v.get("id"))) {
                    x.put("arquivo", to.toString());
                    x.put("resultado", won);
                    v = x;
                }
            }
            settings.change("videos", Map.of("lista", all));
        }
        return v;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> list() {
        List<Map<String, Object>> out = new ArrayList<>();
        ((List<Map<String, Object>>) settings.of("videos").getOrDefault("lista", List.of())).forEach(v -> out.add(new LinkedHashMap<>(v)));
        return out;
    }

    private static String stem(Path p) {
        String n = p.getFileName().toString();
        return n.contains(".") ? n.substring(0, n.lastIndexOf('.')) : n;
    }
}
