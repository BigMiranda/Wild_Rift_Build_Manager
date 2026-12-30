package com.ornnplanner.live;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** YouTube's chat against a stand-in server: nothing leaves this computer. */
class ChatServiceTest {

    @TempDir
    Path dir;
    private ChatService chat;
    private HttpServer server;

    static LiveSettings settings() {
        SingleConnectionDataSource ds = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE aprendizado (chave TEXT PRIMARY KEY, valor TEXT, atualizado TEXT)");
        return new LiveSettings(jdbc);
    }

    @AfterEach
    void end() {
        if (chat != null) {
            chat.close();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    private ChatService service(Path key) throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);
            return t;
        }));
        server.start();
        chat = new ChatService(settings(), key.toString(), "ws://127.0.0.1:1", "http://127.0.0.1:" + server.getAddress().getPort());
        return chat;
    }

    private ChatService.State until(Predicate<ChatService.State> ok) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 10_000; System.currentTimeMillis() < end && !ok.test(chat.state()); Thread.sleep(20)) {
            // it comes by itself
        }
        return chat.state();
    }

    @Test
    void theLiveOfTheChannelIsFoundAndItsChatComesAsItIsWritten() throws Exception {
        Path key = Files.writeString(dir.resolve("chave.txt"), "chave-de-teste-0123456789\n");
        ChatService c = service(key);
        List<String> asked = new CopyOnWriteArrayList<>();
        server.createContext("/", x -> {
            asked.add(x.getRequestURI() + " " + x.getRequestHeaders().getFirst("x-goog-api-key"));
            String p = x.getRequestURI().getPath();
            if (p.endsWith("/stream")) {
                x.sendResponseHeaders(200, 0);
                OutputStream out = x.getResponseBody();
                out.write(("[{\"nextPageToken\":\"p2\",\"items\":[" + message("1", "oi") + "," + message("2", "!comando") + "," + message("3", "sai") + "]}").getBytes(StandardCharsets.UTF_8));
                out.flush();
                try {
                    Thread.sleep(300);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                out.write(",\n{\"items\":[{\"snippet\":{\"type\":\"messageDeletedEvent\",\"messageDeletedDetails\":{\"deletedMessageId\":\"3\"}}}]}]".getBytes(StandardCharsets.UTF_8));
                out.close();
                return;
            }
            byte[] b = (p.endsWith("/channels") ? "{\"items\":[{\"contentDetails\":{\"relatedPlaylists\":{\"uploads\":\"UU1\"}}}]}"
                    : p.endsWith("/playlistItems") ? "{\"items\":[{\"contentDetails\":{\"videoId\":\"velho\"}},{\"contentDetails\":{\"videoId\":\"agora\"}}]}"
                    : "{\"items\":[{\"id\":\"velho\"},{\"id\":\"agora\",\"liveStreamingDetails\":{\"activeLiveChatId\":\"chat1\"}}]}").getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        c.change(Map.of("youtube", "@canal", "ligado", true));
        assertEquals("aberto", until(s -> "aberto".equals(s.estadoYoutube)).estadoYoutube);
        for (int i = 0; i < 300 && c.texts().size() != 1; i++) {
            Thread.sleep(20);
        }
        Thread.sleep(400);
        assertEquals(List.of("oi"), c.texts(), "o comando não aparece e a apagada sai");
        assertTrue(asked.stream().allMatch(a -> a.endsWith(" chave-de-teste-0123456789")));
        assertTrue(asked.stream().noneMatch(a -> a.split(" ")[0].contains("chave")), "a chave nunca vai no endereço");
    }

    private static String message(String id, String text) {
        return "{\"id\":\"" + id + "\",\"snippet\":{\"type\":\"textMessageEvent\",\"hasDisplayContent\":true,\"displayMessage\":\"" + text
                + "\"},\"authorDetails\":{\"displayName\":\"Ana\",\"channelId\":\"UCx\"}}";
    }

    @Test
    void withoutAKeyItSaysWhereToPutIt() throws Exception {
        ChatService c = service(dir.resolve("nao-ha.txt"));
        c.change(Map.of("youtube", "@canal", "ligado", true));
        ChatService.State s = until(x -> x.avisoYoutube != null);
        assertTrue(s.avisoYoutube.contains("nao-ha.txt"));
        assertFalse(s.chave);
    }

    @Test
    void aRefusedKeyStopsAndSaysSo() throws Exception {
        ChatService c = service(Files.writeString(dir.resolve("chave.txt"), "chave-de-teste-0123456789"));
        server.createContext("/", x -> {
            byte[] b = "{\"error\":{\"errors\":[{\"reason\":\"quotaExceeded\"}]}}".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(403, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        c.change(Map.of("youtube", "@canal", "ligado", true));
        assertTrue(until(x -> x.avisoYoutube != null).avisoYoutube.contains("cota"));
    }

    @Test
    void whatIsNotAChannelIsRefused() throws Exception {
        ChatService c = service(dir.resolve("x"));
        assertThrows(IllegalArgumentException.class, () -> c.change(Map.of("twitch", "não é um canal")));
        assertEquals("", c.change(Map.of("twitch", "")).twitch);
    }
}
