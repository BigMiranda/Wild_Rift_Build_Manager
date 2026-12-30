package com.ornnplanner.live;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.publico.PublicMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Twitch's and YouTube's chats in one (local only, docs/ao-vivo-estudio.md), read only. Twitch is read without an account;
 * YouTube asks for the user's own API key, kept in a file of this computer. The last messages stay in memory and nowhere
 * else, and one deleted there is deleted here.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class ChatService {

    private static final Logger LOG = LoggerFactory.getLogger(ChatService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int KEPT = 200;
    /** Bots everybody uses, hidden with the commands. */
    private static final Set<String> BOTS = Set.of("nightbot", "streamelements", "streamlabs", "moobot", "fossabot", "wizebot", "soundalerts", "sery_bot");
    /** What Google gives a key each day, and what each opening of the chat costs. */
    private static final int DAY = 10_000;
    private static final int OPENING = 5;
    /** ms: the chat is not opened again sooner than this, for each opening costs. */
    private static final long PACE = 10_000;

    public static class State {
        public boolean ligado;
        /** As the user wrote them: the channel's name on Twitch; the @, the channel or the live's link on YouTube. */
        public String twitch;
        public String youtube;
        /** Commands (!…) and the known bots do not show. */
        public boolean limpo;
        /** There is a YouTube key in this computer. */
        public boolean chave;
        /** desligado | conectando | aberto | sem_live, of each. */
        public String estadoTwitch = "desligado";
        public String estadoYoutube = "desligado";
        public String avisoTwitch;
        public String avisoYoutube;
        /** How much of YouTube's daily share this app used, 0-100. */
        public int cota;
    }

    private final LiveSettings settings;
    private final Path key;
    private final String twitchAt;
    private final String youtubeAt;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Cast pages = new Cast();
    private final Deque<ChatModel.Message> last = new ArrayDeque<>();
    private final State state = new State();
    private Thread twitch;
    private Thread youtube;
    private int spent;
    private LocalDate day = LocalDate.now();

    public ChatService(LiveSettings settings, @Value("${planner.chat.youtube-key:./data/chave-youtube.txt}") String key,
                       @Value("${planner.chat.twitch:wss://irc-ws.chat.twitch.tv:443}") String twitchAt,
                       @Value("${planner.chat.youtube:https://youtube.googleapis.com/youtube/v3}") String youtubeAt) {
        this.settings = settings;
        this.key = Path.of(key);
        this.twitchAt = twitchAt;
        this.youtubeAt = youtubeAt;
    }

    /** Once the database is ready. */
    @EventListener(ApplicationReadyEvent.class)
    public void begin() {
        if (Boolean.TRUE.equals(settings.of("chat").get("ligado"))) {
            open();
        }
    }

    public synchronized State state() {
        Map<String, Object> s = settings.of("chat");
        State o = new State();
        o.ligado = Boolean.TRUE.equals(s.get("ligado"));
        o.twitch = (String) s.getOrDefault("twitch", "");
        o.youtube = (String) s.getOrDefault("youtube", "");
        o.limpo = !Boolean.FALSE.equals(s.get("limpo"));
        o.chave = secret() != null;
        o.estadoTwitch = state.estadoTwitch;
        o.estadoYoutube = state.estadoYoutube;
        o.avisoTwitch = state.avisoTwitch;
        o.avisoYoutube = state.avisoYoutube;
        o.cota = Math.min(100, 100 * spent / DAY);
        return o;
    }

    /** {ligado, twitch, youtube, limpo}. */
    public State change(Map<String, Object> patch) {
        Map<String, Object> next = new LinkedHashMap<>();
        for (String k : List.of("ligado", "limpo")) {
            if (patch.get(k) instanceof Boolean) {
                next.put(k, patch.get(k));
            }
        }
        for (String k : List.of("twitch", "youtube")) {
            if (patch.get(k) instanceof String) {
                String v = ((String) patch.get(k)).trim();
                if (v.length() > 200 || !v.isEmpty() && ("twitch".equals(k) ? ChatModel.twitch(v) == null : ChatModel.youtube(v).isEmpty())) {
                    throw new IllegalArgumentException("twitch".equals(k) ? "Não entendi o canal da Twitch." : "Não entendi o canal do YouTube: use o @ do canal ou o link da live.");
                }
                next.put(k, v);
            }
        }
        settings.change("chat", next);
        if (next.containsKey("ligado") || next.containsKey("twitch") || next.containsKey("youtube")) {
            close();
            if (state().ligado) {
                open();
            }
        }
        told();
        return state();
    }

    /** First {mensagens, estado}, then {mensagem} | {apagadas: ids} | {estado}. */
    public SseEmitter follow() {
        synchronized (last) {
            return pages.follow(Map.of("mensagens", new ArrayList<>(last), "estado", state()));
        }
    }

    private synchronized void open() {
        String channel = ChatModel.twitch(state().twitch);
        Map<String, String> live = ChatModel.youtube(state().youtube);
        if (channel != null) {
            twitch = daemon("chat-twitch", () -> keepTwitch(channel));
        }
        if (!live.isEmpty()) {
            youtube = daemon("chat-youtube", () -> keepYoutube(live));
        }
    }

    @PreDestroy
    synchronized void close() {
        for (Thread t : Arrays.asList(twitch, youtube)) {
            if (t != null) {
                t.interrupt();
            }
        }
        twitch = null;
        youtube = null;
        state.estadoTwitch = "desligado";
        state.estadoYoutube = "desligado";
        state.avisoTwitch = null;
        state.avisoYoutube = null;
        synchronized (last) {
            last.clear();
            pages.tell(Map.of("mensagens", List.of()));
        }
    }

    private static Thread daemon(String name, Runnable what) {
        Thread t = new Thread(what, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    private void told() {
        pages.tell(Map.of("estado", state()));
    }

    private void say(boolean ofTwitch, String stage, String why) {
        synchronized (this) {
            if (Thread.currentThread() != (ofTwitch ? twitch : youtube)) {
                return;
            }
            if (ofTwitch) {
                state.estadoTwitch = stage;
                state.avisoTwitch = why;
            } else {
                state.estadoYoutube = stage;
                state.avisoYoutube = why;
            }
        }
        told();
    }

    void add(ChatModel.Message m) {
        if (m == null || Boolean.TRUE.equals(state().limpo) && (m.text().startsWith("!") || BOTS.contains(m.autor.toLowerCase()))) {
            return;
        }
        synchronized (last) {
            if (last.stream().anyMatch(x -> x.id.equals(m.id))) {
                return;
            }
            last.addLast(m);
            if (last.size() > KEPT) {
                last.removeFirst();
            }
            pages.tell(Map.of("mensagem", m));
        }
    }

    /** What is on the screen now, in words. */
    List<String> texts() {
        synchronized (last) {
            List<String> out = new ArrayList<>();
            last.forEach(m -> out.add(m.text()));
            return out;
        }
    }

    void remove(Predicate<ChatModel.Message> which) {
        synchronized (last) {
            List<String> ids = new ArrayList<>();
            last.stream().filter(which).forEach(m -> ids.add(m.id));
            if (!ids.isEmpty()) {
                last.removeIf(m -> ids.contains(m.id));
                pages.tell(Map.of("apagadas", ids));
            }
        }
    }

    // ------------------------------------------------------------------ Twitch

    private void keepTwitch(String channel) {
        long wait = 1000;
        try {
            while (true) {
                say(true, "conectando", null);
                CompletableFuture<Void> over = new CompletableFuture<>();
                Ear ear = new Ear(channel, over, Thread.currentThread());
                WebSocket ws = null;
                try {
                    ws = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(10)).buildAsync(URI.create(twitchAt), ear).get(15, TimeUnit.SECONDS);
                    ear.hello(ws);
                    while (!over.isDone()) {
                        // a line that is quiet for too long may be dead: it is asked, and must answer
                        try {
                            over.get(60, TimeUnit.SECONDS);
                        } catch (java.util.concurrent.TimeoutException e) {
                            if (System.currentTimeMillis() - ear.heard > 400_000) {
                                break;
                            }
                            ear.send(ws, "PING :forja");
                        }
                    }
                } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                    LOG.info("O chat da Twitch caiu: {}", String.valueOf(e.getCause()));
                } finally {
                    if (ws != null) {
                        ws.abort();
                    }
                }
                wait = ear.joined ? 1000 : Math.min(30_000, wait * 2);
                say(true, "conectando", wait > 4000 ? "A Twitch não respondeu. Tento de novo sozinho." : null);
                Thread.sleep(wait);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Listens to one connection with Twitch. */
    private final class Ear implements WebSocket.Listener {
        private final String channel;
        private final CompletableFuture<Void> over;
        private final Thread keeper;
        private final StringBuilder rest = new StringBuilder();
        private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);
        private volatile boolean joined;
        private volatile long heard = System.currentTimeMillis();

        Ear(String channel, CompletableFuture<Void> over, Thread keeper) {
            this.channel = channel;
            this.over = over;
            this.keeper = keeper;
        }

        synchronized void send(WebSocket ws, String line) {
            sending = sending.thenCompose(x -> ws.sendText(line + "\r\n", true));
        }

        void hello(WebSocket ws) {
            send(ws, "CAP REQ :twitch.tv/tags twitch.tv/commands");
            send(ws, "NICK justinfan" + ThreadLocalRandom.current().nextInt(10_000, 99_999));
            send(ws, "JOIN #" + channel);
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean whole) {
            heard = System.currentTimeMillis();
            rest.append(data);
            int end;
            while ((end = rest.indexOf("\n")) >= 0) {
                String line = rest.substring(0, end);
                rest.delete(0, end + 1);
                try {
                    take(ws, ChatModel.line(line));
                } catch (RuntimeException e) {
                    LOG.debug("Linha do chat ignorada");
                }
            }
            ws.request(1);
            return null;
        }

        private void take(WebSocket ws, ChatModel.Line l) {
            switch (l.command) {
                case "PING":
                    send(ws, "PONG :" + (l.text == null ? "" : l.text));
                    break;
                case "ROOMSTATE":
                    joined = true;
                    synchronized (ChatService.this) {
                        if (twitch == keeper) {
                            state.estadoTwitch = "aberto";
                            state.avisoTwitch = null;
                        }
                    }
                    told();
                    break;
                case "PRIVMSG":
                    add(ChatModel.twitch(l, System.currentTimeMillis()));
                    break;
                case "CLEARMSG":
                    remove(m -> m.id.equals("t" + l.tags.get("target-msg-id")));
                    break;
                case "CLEARCHAT":
                    String who = l.tags.get("target-user-id");
                    remove(m -> "twitch".equals(m.de) && (who == null || ("t" + who).equals(m.who)));
                    break;
                case "RECONNECT":
                    over.complete(null);
                    break;
                default:
            }
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int code, String reason) {
            over.complete(null);
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            over.complete(null);
        }
    }

    // ------------------------------------------------------------------ YouTube

    /** A refusal the user has to act on; trying again would not help. */
    private static final class Refused extends IOException {
        Refused(String why) {
            super(why);
        }
    }

    private void keepYoutube(Map<String, String> live) {
        String chat = null;
        String page = null;
        long wait = 2000;
        try {
            while (true) {
                try {
                    if (secret() == null) {
                        say(false, "desligado", "Falta a chave do YouTube em " + key.toAbsolutePath().normalize() + ".");
                        Thread.sleep(5000);
                        continue;
                    }
                    if (chat == null) {
                        say(false, "conectando", null);
                        chat = chatOf(live);
                        page = null;
                        if (chat == null) {
                            say(false, "sem_live", null);
                            Thread.sleep(60_000);      // each look costs a little of the day's share
                            continue;
                        }
                    }
                    long from = System.currentTimeMillis();
                    Listened l = listen(chat, page);
                    page = l.next == null ? page : l.next;
                    chat = l.over ? null : chat;
                    wait = 2000;
                    Thread.sleep(Math.max(200, PACE - (System.currentTimeMillis() - from)));
                } catch (Refused e) {
                    say(false, "desligado", e.getMessage());
                    return;
                } catch (IOException e) {
                    LOG.info("O chat do YouTube caiu: {}", e.getMessage());
                    say(false, "conectando", wait > 8000 ? "O YouTube não respondeu. Tento de novo sozinho." : null);
                    Thread.sleep(wait);
                    wait = Math.min(60_000, wait * 2);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The chat of the live on now; null = none. The channel's newest videos are looked at, for searching costs 100 times more. */
    private String chatOf(Map<String, String> live) throws IOException, InterruptedException {
        List<String> videos = new ArrayList<>();
        if (live.containsKey("video")) {
            videos.add(live.get("video"));
        } else {
            String by = live.containsKey("canal") ? "id=" + live.get("canal") : "forHandle=" + encoded("@" + live.get("arroba"));
            JsonNode channel = ask("/channels?part=contentDetails&" + by).path("items").path(0);
            String uploads = channel.path("contentDetails").path("relatedPlaylists").path("uploads").asText("");
            if (uploads.isEmpty()) {
                throw new Refused("Não achei esse canal no YouTube.");
            }
            ask("/playlistItems?part=contentDetails&maxResults=10&playlistId=" + encoded(uploads)).path("items")
                    .forEach(i -> videos.add(i.path("contentDetails").path("videoId").asText()));
        }
        if (videos.isEmpty()) {
            return null;
        }
        for (JsonNode v : ask("/videos?part=liveStreamingDetails&id=" + encoded(String.join(",", videos))).path("items")) {
            String chat = v.path("liveStreamingDetails").path("activeLiveChatId").asText("");
            if (!chat.isEmpty()) {
                return chat;
            }
        }
        return null;
    }

    private static final class Listened {
        String next;
        boolean over;
    }

    /** The chat as it comes, until YouTube closes this turn. */
    private Listened listen(String chat, String page) throws IOException, InterruptedException {
        Listened out = new Listened();
        try (InputStream in = open("/liveChat/messages/stream?part=id,snippet,authorDetails&maxResults=200&liveChatId=" + encoded(chat)
                + (page == null ? "" : "&pageToken=" + encoded(page)), OPENING, Duration.ofMinutes(5))) {
            say(false, "aberto", null);
            JsonParser p = JSON.getFactory().createParser(in);
            for (JsonToken t = p.nextToken(); t != null; t = p.nextToken()) {
                if (t != JsonToken.START_OBJECT) {
                    continue;                         // the list around the answers
                }
                JsonNode n = p.readValueAsTree();
                if (n.has("error")) {
                    throw new IOException(n.path("error").path("message").asText());
                }
                n.path("items").forEach(this::take);
                out.next = n.path("nextPageToken").asText(out.next);
                out.over |= n.hasNonNull("offlineAt");
            }
        }
        return out;
    }

    private void take(JsonNode item) {
        JsonNode s = item.path("snippet");
        String kind = s.path("type").asText();
        if ("messageDeletedEvent".equals(kind)) {
            String id = "y" + s.path("messageDeletedDetails").path("deletedMessageId").asText();
            remove(m -> m.id.equals(id));
        } else if ("userBannedEvent".equals(kind)) {
            String who = "y" + s.path("userBannedDetails").path("bannedUserDetails").path("channelId").asText();
            remove(m -> who.equals(m.who));
        } else {
            add(ChatModel.youtube(item, System.currentTimeMillis()));
        }
    }

    private JsonNode ask(String what) throws IOException, InterruptedException {
        try (InputStream in = open(what, 1, Duration.ofSeconds(20))) {
            return JSON.readTree(in);
        }
    }

    private InputStream open(String what, int cost, Duration most) throws IOException, InterruptedException {
        String secret = secret();
        if (secret == null) {
            throw new IOException("sem chave");
        }
        synchronized (this) {
            if (!day.equals(LocalDate.now())) {
                day = LocalDate.now();
                spent = 0;
            }
            spent += cost;
        }
        // the key goes in a header, never in the address
        HttpResponse<InputStream> r = http.send(HttpRequest.newBuilder(URI.create(youtubeAt + what)).header("x-goog-api-key", secret).timeout(most).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (r.statusCode() == 200) {
            return r.body();
        }
        String why;
        try (InputStream in = r.body()) {
            JsonNode e = JSON.readTree(in).path("error");
            why = e.path("errors").path(0).path("reason").asText(e.path("status").asText());
        } catch (IOException e) {
            why = "";
        }
        if (why.contains("quota") || why.contains("dailyLimit")) {
            throw new Refused("A cota diária do YouTube acabou. Ela volta de madrugada; a Twitch continua.");
        }
        if (r.statusCode() == 400 || r.statusCode() == 401 || r.statusCode() == 403 && !why.toLowerCase().contains("ratelimit") && !why.contains("liveChat")) {
            throw new Refused("O YouTube recusou a chave (" + why + "). Confira se ela está inteira e com a YouTube Data API v3 ativada.");
        }
        if (what.startsWith("/liveChat")) {
            throw new IOException("chat " + r.statusCode() + " " + why);
        }
        throw new IOException(r.statusCode() + " " + why);
    }

    private String secret() {
        try {
            String s = Files.isRegularFile(key) ? Files.readString(key).trim() : "";
            return s.matches("[A-Za-z0-9_-]{20,100}") ? s : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static String encoded(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
