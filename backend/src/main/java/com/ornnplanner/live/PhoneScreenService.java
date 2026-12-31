package com.ornnplanner.live;

import com.ornnplanner.arena.draft.ImportedMatchService;
import com.ornnplanner.publico.PublicMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * The phone's screen inside the app, in scrcpy's place (local only, docs/ao-vivo-estudio.md): runs scrcpy's own program on
 * the phone (the file of the user's scrcpy), passes the picture and the sound to the pages that draw them, and the user's
 * hand back. While it is on it connects again by itself whenever the phone comes back to the cable. It never touches the
 * phone by itself: each touch sent is one the user just made on the picture.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class PhoneScreenService {

    private static final Logger LOG = LoggerFactory.getLogger(PhoneScreenService.class);
    private static final String ON_PHONE = "/data/local/tmp/forja-tela.jar";
    /** A page this many packets behind waits for the next whole picture. */
    private static final int BEHIND = 240;
    /** ms after a fall at which adb itself is started again, when it lists no phone at all. */
    private static final long[] BLIND = {6_000, 25_000};
    /** Without a live, the phone is looked for at this pace (ms) after a while of not being there. */
    private static final long SLOW = 5_000;

    /** What each quality asks of the phone: longest side, pictures a second, bits a second. */
    private static final Map<String, int[]> QUALITY = Map.of(
            "leve", new int[]{1600, 30, 4_000_000}, "normal", new int[]{1920, 60, 8_000_000}, "alta", new int[]{2400, 60, 16_000_000});

    public static class State {
        public boolean ligado;
        /** esperando (no phone on the PC) | abrindo | aberto; null = off. */
        public String etapa;
        public String aviso;
        /** How many times it connected again by itself. */
        public int voltas;
        public int largura;
        public int altura;
        public String qualidade;
        /** The phone's sound comes too. */
        public boolean som;
        /** And the phone goes on playing it. */
        public boolean somNoCelular;
        /** It turns on by itself when the live starts. */
        public boolean comLive;
        /** The live is on, as OBS says. */
        public boolean aoVivo;
    }

    /** A page that draws the picture. */
    public final class Viewer {
        private final LinkedBlockingDeque<PhoneStream.Packet> queue = new LinkedBlockingDeque<>();
        private final boolean sound;
        private boolean lost;
        private volatile boolean gone;

        private Viewer(boolean sound) {
            this.sound = sound;
        }

        private void offer(PhoneStream.Packet p) {
            if (p.kind == PhoneStream.SOUND && (!sound || ImportedMatchService.collecting())) {
                return;
            }
            boolean picture = p.kind == PhoneStream.KEY || p.kind == PhoneStream.DELTA;
            if (picture && !lost && queue.size() > BEHIND) {
                queue.removeIf(x -> x.kind == PhoneStream.DELTA || x.kind == PhoneStream.KEY || x.kind == PhoneStream.SOUND);
                lost = true;
            }
            if (lost && p.kind == PhoneStream.KEY) {
                lost = false;
            }
            if (!lost || !picture) {
                queue.add(p);
            }
        }

        /** Writes until the page closes; an empty packet now and then finds out that it did. */
        public void writeTo(OutputStream out) throws IOException {
            try {
                while (!gone) {
                    PhoneStream.Packet p = queue.poll(2, TimeUnit.SECONDS);
                    out.write((p == null ? new PhoneStream.Packet(PhoneStream.SOUND, 0, new byte[0]) : p).framed());
                    while ((p = queue.poll()) != null) {
                        out.write(p.framed());
                    }
                    out.flush();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                leave(this);
            }
        }
    }

    private final PhoneTools tools;
    private final LiveSettings settings;
    private final long every;
    private final List<Viewer> viewers = new CopyOnWriteArrayList<>();
    /** What a page that arrives needs to draw at once: the size, the setup and every packet since the last whole picture. */
    private final List<PhoneStream.Packet> since = new ArrayList<>();
    private PhoneStream.Packet size;
    private PhoneStream.Packet setup;
    private State state = new State();
    private Thread keeper;
    private volatile boolean live;
    private boolean byLive;
    private Link link;
    private CompletableFuture<byte[]> wanted;
    private Viewer painter;

    public PhoneScreenService(PhoneTools tools, LiveSettings settings, @Value("${planner.tela.every-ms:1000}") long every) {
        this.tools = tools;
        this.settings = settings;
        this.every = every;
    }

    public synchronized State state() {
        Map<String, Object> s = settings.of("tela");
        State o = new State();
        o.ligado = state.ligado;
        o.etapa = state.etapa;
        o.aviso = state.aviso;
        o.voltas = state.voltas;
        if (size != null) {
            ByteBuffer b = ByteBuffer.wrap(size.data);
            o.largura = b.getInt();
            o.altura = b.getInt();
        }
        o.qualidade = QUALITY.containsKey(String.valueOf(s.get("qualidade"))) ? String.valueOf(s.get("qualidade")) : "normal";
        o.som = !Boolean.FALSE.equals(s.get("som"));
        o.somNoCelular = Boolean.TRUE.equals(s.get("somNoCelular"));
        o.comLive = Boolean.TRUE.equals(s.get("comLive"));
        o.aoVivo = live;
        return o;
    }

    /** Changes the settings; one that the phone's program takes only at its start makes it start again. */
    public State settings(Map<String, Object> patch) {
        State before = state();
        settings.change("tela", patch);
        State now = state();
        boolean again = !before.qualidade.equals(now.qualidade) || before.som != now.som || before.somNoCelular != now.somNoCelular;
        synchronized (this) {
            if (again && link != null) {
                link.close();
            }
        }
        return state();
    }

    public synchronized State start() {
        if (state.ligado) {
            return state();
        }
        state = new State();
        byLive = false;
        Path scrcpy = tools.scrcpy();
        Path program = scrcpy == null ? null : scrcpy.resolveSibling("scrcpy-server");
        if (program == null || !Files.isRegularFile(program)) {
            state.aviso = "Não achei o scrcpy, de onde sai o programa que mostra a tela. Diga onde ele está em planner.scrcpy, no application.properties.";
            return state();
        }
        Path adb = tools.adb(scrcpy);
        state.ligado = true;
        state.etapa = "esperando";
        keeper = new Thread(() -> keep(scrcpy, program, adb), "tela-do-celular");
        keeper.setDaemon(true);
        keeper.start();
        return state();
    }

    @PreDestroy
    public synchronized State stop() {
        Thread t = keeper;
        keeper = null;
        if (link != null) {
            link.close();
            link = null;
        }
        if (t != null) {
            t.interrupt();
        }
        state = new State();
        forget();
        // the pages take their picture off; when only the cable slips, the last one stays until the phone is back
        viewers.forEach(v -> v.offer(new PhoneStream.Packet(PhoneStream.SIZE, 0, new byte[8])));
        return state();
    }

    /** What OBS says of the live: with "comLive", the screen comes with it and leaves with it. */
    public synchronized void live(boolean on) {
        if (on == live) {
            return;
        }
        live = on;
        if (on && !state.ligado && state().comLive) {
            start();
            byLive = true;
        } else if (!on && byLive) {
            stop();
        }
    }

    // ------------------------------------------------------------------ the pages

    public Viewer watch(boolean sound) {
        Viewer v = new Viewer(sound);
        synchronized (since) {
            if (size != null) {
                v.offer(size);
            }
            if (setup != null) {
                v.offer(setup);
            }
            v.queue.addAll(since);
            viewers.add(v);
        }
        return v;
    }

    private void leave(Viewer v) {
        v.gone = true;
        viewers.remove(v);
    }

    private void show(PhoneStream.Packet p) {
        synchronized (since) {
            if (p.kind == PhoneStream.SIZE) {
                size = p;
                since.clear();
            } else if (p.kind == PhoneStream.SETUP) {
                setup = p;
                since.clear();
            } else if (p.kind == PhoneStream.KEY) {
                since.clear();
                since.add(p);
            } else if (p.kind == PhoneStream.DELTA) {
                since.add(p);
            }
            viewers.forEach(v -> v.offer(p));
        }
    }

    private void forget() {
        synchronized (since) {
            size = null;
            setup = null;
            since.clear();
        }
    }

    /**
     * What the phone shows now, as a JPEG drawn by one of the pages that already decode it (the reader's eyes,
     * tools/aovivo/janela.py); null = off, or no page drawing it.
     */
    public byte[] picture() throws InterruptedException {
        List<Viewer> order = new ArrayList<>(viewers);
        java.util.Collections.reverse(order);
        synchronized (this) {
            if (!"aberto".equals(state.etapa)) {
                return null;
            }
            if (painter != null && order.remove(painter)) {
                order.add(0, painter);
            }
        }
        for (Viewer v : order) {
            CompletableFuture<byte[]> f = new CompletableFuture<>();
            synchronized (this) {
                wanted = f;
            }
            v.queue.addFirst(new PhoneStream.Packet(PhoneStream.WANTED, 0, new byte[0]));
            try {
                byte[] out = f.get(700, TimeUnit.MILLISECONDS);
                painter = v;
                return out;
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                painter = null;
            }
        }
        return null;
    }

    public synchronized void drawn(byte[] jpeg) {
        if (wanted != null) {
            wanted.complete(jpeg);
            wanted = null;
        }
    }

    /** One of the user's touches: {a: 0 down | 1 up | 2 move, d: finger, x, y (0-1 of the picture)}. */
    public static class Touch {
        public int a;
        public int d;
        public double x;
        public double y;
    }

    /** The user's hand on the picture, in order. False = there is no phone to pass it to. */
    public boolean touch(List<Touch> touches) throws IOException {
        Link to;
        int w;
        int h;
        synchronized (this) {
            if (link == null || size == null || !"aberto".equals(state.etapa)) {
                return false;
            }
            to = link;
            ByteBuffer b = ByteBuffer.wrap(size.data);
            w = b.getInt();
            h = b.getInt();
        }
        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
        for (Touch t : touches) {
            if (t.a < PhoneStream.DOWN || t.a > PhoneStream.MOVE || t.d < 0 || t.d > 9) {
                throw new IllegalArgumentException("Toque ilegível.");
            }
            all.write(PhoneStream.touch(t.a, t.d, within(t.x, w), within(t.y, h), w, h));
        }
        to.send(all.toByteArray());
        return true;
    }

    private static int within(double part, int size) {
        return (int) Math.max(0, Math.min(size - 1, Math.floor(part * size)));
    }

    /** The two buttons beside the picture: voltar, or the phone's own display (apagar | acender). */
    public boolean press(String what) throws IOException {
        Link to;
        synchronized (this) {
            to = "aberto".equals(state.etapa) ? link : null;
        }
        byte[] m = "voltar".equals(what) ? PhoneStream.back() : "apagar".equals(what) ? PhoneStream.display(false) : "acender".equals(what) ? PhoneStream.display(true) : null;
        if (m == null) {
            throw new IllegalArgumentException("Botão desconhecido.");
        }
        if (to == null) {
            return false;
        }
        to.send(m);
        return true;
    }

    // ------------------------------------------------------------------ the phone

    /** One connection with the phone's program; closing any part of it ends it all. */
    private static final class Link {
        private final List<Socket> sockets = new ArrayList<>();
        private Process program;
        private Socket hand;
        private volatile boolean closed;

        void send(byte[] m) throws IOException {
            synchronized (this) {
                hand.getOutputStream().write(m);
                hand.getOutputStream().flush();
            }
        }

        synchronized void add(Socket s) throws IOException {
            if (closed) {
                s.close();
                throw new IOException("fechado");
            }
            sockets.add(s);
        }

        void close() {
            closed = true;
            for (Socket s : new ArrayList<>(sockets)) {
                try {
                    s.close();
                } catch (IOException e) {
                    // it is over anyway
                }
            }
            if (program != null) {
                program.destroy();
            }
        }
    }

    private boolean mine() {
        return keeper == Thread.currentThread();
    }

    private void keep(Path scrcpy, Path program, Path adb) {
        boolean opened = false;
        int failed = 0;
        long goneAt = System.currentTimeMillis();
        int asked = 0;
        try {
            while (true) {
                if (!tools.phone(adb)) {
                    tell("esperando", null);
                    // a cable that only blinked can leave adb blind to a phone Windows still sees
                    if (opened && asked < BLIND.length && System.currentTimeMillis() - goneAt >= BLIND[asked]) {
                        asked++;
                        tools.lookAgain(adb);
                        continue;
                    }
                    // on air every second counts; else, after a minute without it, no hurry
                    Thread.sleep(live || System.currentTimeMillis() - goneAt < 60_000 ? every : Math.max(every, SLOW));
                    continue;
                }
                tell("abrindo", null);
                Link l = new Link();
                synchronized (this) {
                    if (!mine()) {
                        return;
                    }
                    link = l;
                }
                boolean worked = false;
                String why = null;
                try {
                    worked = play(l, scrcpy, program, adb, opened);
                } catch (IOException e) {
                    why = e.getMessage();
                    LOG.info("A tela do celular caiu: {}", why);
                } finally {
                    l.close();
                    forget();
                }
                synchronized (this) {
                    if (!mine()) {
                        return;
                    }
                    link = null;
                    worked |= "aberto".equals(state.etapa);
                }
                opened |= worked;
                failed = worked ? 0 : failed + 1;
                goneAt = System.currentTimeMillis();
                asked = 0;
                if (failed >= 5) {
                    finish("A tela do celular não abriu. Confira se ele está desbloqueado e aceitou a depuração USB." + (why == null ? "" : " (" + why + ")"));
                    return;
                }
                tell("esperando", null);
                Thread.sleep(every);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** From the program's start to its end; true = the picture came. */
    private boolean play(Link l, Path scrcpy, Path program, Path adb, boolean again) throws IOException, InterruptedException {
        State want = state();
        int[] q = QUALITY.get(want.qualidade);
        String id = String.format("%08x", ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE));
        PhoneTools.run(List.of(adb.toString(), "push", program.toString(), ON_PHONE));
        String version = version(scrcpy);
        String port = PhoneTools.run(List.of(adb.toString(), "forward", "tcp:0", "localabstract:scrcpy_" + id)).get(0).trim();
        try {
            List<String> c = new ArrayList<>(List.of(adb.toString(), "shell", "CLASSPATH=" + ON_PHONE, "app_process", "/", "com.genymobile.scrcpy.Server", version,
                    "scid=" + id, "log_level=warn", "tunnel_forward=true", "clipboard_autosync=false", "stay_awake=true",
                    "max_size=" + q[0], "max_fps=" + q[1], "video_bit_rate=" + q[2], "video_codec=h264", "video_codec_options=i-frame-interval=2"));
            c.addAll(!want.som ? List.of("audio=false") : want.somNoCelular ? List.of("audio_codec=raw", "audio_source=playback", "audio_dup=true") : List.of("audio_codec=raw"));
            Process p = new ProcessBuilder(c).redirectErrorStream(true).start();
            l.program = p;
            StringBuilder said = new StringBuilder();
            daemon("tela-do-celular-fala", () -> {
                byte[] b = new byte[2048];
                try (InputStream in = p.getInputStream()) {
                    for (int n = in.read(b); n >= 0; n = in.read(b)) {
                        synchronized (said) {
                            said.append(new String(b, 0, n, java.nio.charset.StandardCharsets.UTF_8));
                            said.setLength(Math.min(said.length(), 2000));
                        }
                    }
                } catch (IOException e) {
                    // it ended
                }
            });
            Socket first = first(l, Integer.parseInt(port), p, said);
            Socket sound = want.som ? connect(l, Integer.parseInt(port)) : null;
            l.hand = connect(l, Integer.parseInt(port));
            daemon("tela-do-celular-resposta", () -> drain(l.hand));
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(first.getInputStream(), 1 << 16));
            in.readFully(new byte[64]);       // the phone's name: not kept
            in.readInt();                     // the codec: the one asked for
            if (sound != null) {
                daemon("tela-do-celular-som", () -> listen(sound));
            }
            boolean opened = false;
            while (!l.closed) {
                PhoneStream.Packet packet = PhoneStream.read(in, false);
                show(packet);
                if (!opened && packet.kind == PhoneStream.KEY) {
                    opened = true;
                    synchronized (this) {
                        if (mine()) {
                            state.etapa = "aberto";
                            state.aviso = null;
                            state.voltas += again ? 1 : 0;
                        }
                    }
                }
            }
            return opened;
        } finally {
            new ProcessBuilder(adb.toString(), "forward", "--remove", "tcp:" + port).start();
        }
    }

    /** The first channel says a byte once the program is really there: until then the cable accepts and closes. */
    private Socket first(Link l, int port, Process p, StringBuilder said) throws IOException, InterruptedException {
        for (int i = 0; i < 100 && !l.closed; i++) {
            if (!p.isAlive()) {
                synchronized (said) {
                    throw new IOException(said.toString().trim().lines().reduce((a, b) -> b).orElse("o programa do celular fechou"));
                }
            }
            Socket s = new Socket(InetAddress.getLoopbackAddress(), port);
            s.setTcpNoDelay(true);
            if (s.getInputStream().read() == 0) {
                l.add(s);
                return s;
            }
            s.close();
            Thread.sleep(100);
        }
        throw new IOException("o celular não respondeu");
    }

    private static Socket connect(Link l, int port) throws IOException {
        Socket s = new Socket(InetAddress.getLoopbackAddress(), port);
        s.setTcpNoDelay(true);
        l.add(s);
        return s;
    }

    private void listen(Socket s) {
        try {
            DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(s.getInputStream(), 1 << 15));
            int codec = in.readInt();
            if (codec == 0 || codec == 1) {
                // the phone does not give its sound (an old Android, or it refused): the picture goes on
                synchronized (this) {
                    state.aviso = "O celular não entregou o som. A imagem continua.";
                }
                return;
            }
            while (true) {
                show(PhoneStream.read(in, true));
            }
        } catch (IOException e) {
            // the picture's channel says when it is over
        }
    }

    private static void drain(Socket s) {
        try {
            byte[] b = new byte[1024];
            InputStream in = s.getInputStream();
            while (in.read(b) >= 0) {
                // the phone's clipboard and answers: not used, not kept
            }
        } catch (IOException e) {
            // it ended
        }
    }

    private static void daemon(String name, Runnable what) {
        Thread t = new Thread(what, name);
        t.setDaemon(true);
        t.start();
    }

    /** The user's scrcpy's version, which its program on the phone demands; only the protocol known here. */
    private static String version(Path scrcpy) throws IOException, InterruptedException {
        String first = PhoneTools.run(List.of(scrcpy.toString(), "--version")).stream().findFirst().orElse("");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("scrcpy (\\d+(?:\\.\\d+)*)").matcher(first);
        if (!m.find() || !m.group(1).startsWith(PhoneStream.SPEAKS)) {
            throw new IOException("este scrcpy não é da versão 4: " + first);
        }
        return m.group(1);
    }

    private synchronized void tell(String stage, String why) {
        if (mine()) {
            state.etapa = stage;
            state.aviso = why;
        }
    }

    private synchronized void finish(String why) {
        if (mine()) {
            keeper = null;
            link = null;
            state = new State();
            state.aviso = why;
        }
    }
}
