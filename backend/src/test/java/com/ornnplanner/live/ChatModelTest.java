package com.ornnplanner.live;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatModelTest {

    @Test
    void aTwitchLineBecomesAMessage() {
        ChatModel.Line l = ChatModel.line("@badges=broadcaster/1;color=#FF7F50;display-name=Fulano;emotes=25:4-8;id=ab-1;mod=0;subscriber=1;user-id=77 "
                + ":fulano!fulano@fulano.tmi.twitch.tv PRIVMSG #canal :😀oi Kappa: tudo bem?\r");
        assertEquals("PRIVMSG", l.command);
        ChatModel.Message m = ChatModel.twitch(l, 5);
        assertEquals("Fulano", m.autor);
        assertEquals("#FF7F50", m.cor);
        assertEquals(List.of("dono", "inscrito"), m.selos);
        assertEquals("t77", m.who);
        assertEquals(List.of(Map.of("texto", "😀oi "), Map.of("emote", "25", "nome", "Kappa"), Map.of("texto", ": tudo bem?")), m.partes);
        assertEquals("😀oi Kappa: tudo bem?", m.text());
    }

    @Test
    void theOtherLinesKeepWhatMatters() {
        assertEquals("tmi.twitch.tv", ChatModel.line("PING :tmi.twitch.tv").text);
        ChatModel.Line gone = ChatModel.line("@login=x;target-msg-id=ab-1 :tmi.twitch.tv CLEARMSG #canal :oi");
        assertEquals("CLEARMSG", gone.command);
        assertEquals("ab-1", gone.tags.get("target-msg-id"));
        ChatModel.Line all = ChatModel.line("@room-id=1 :tmi.twitch.tv CLEARCHAT #canal");
        assertEquals("CLEARCHAT", all.command);
        assertNull(all.text);
        assertEquals("ROOMSTATE", ChatModel.line("@emote-only=0 :tmi.twitch.tv ROOMSTATE #canal").command);
        assertEquals("RECONNECT", ChatModel.line(":tmi.twitch.tv RECONNECT").command);
        assertEquals("", ChatModel.line("").command);
    }

    @Test
    void brokenEmotePlacesAreLeftAsText() {
        assertEquals(List.of(Map.of("texto", "oi")), ChatModel.pieces("oi", "25:0-9/x:a-b/<b>:0-1"));
    }

    @Test
    void theChannelIsFoundInWhatTheUserWrites() {
        assertEquals("canal_x", ChatModel.twitch("https://www.twitch.tv/Canal_X"));
        assertEquals("canal", ChatModel.twitch("canal"));
        assertNull(ChatModel.twitch("um canal"));
        assertEquals(Map.of("arroba", "meu.canal"), ChatModel.youtube("@meu.canal"));
        assertEquals(Map.of("arroba", "meucanal"), ChatModel.youtube("https://www.youtube.com/@meucanal/live"));
        assertEquals(Map.of("video", "dQw4w9WgXcQ"), ChatModel.youtube("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3"));
        assertEquals(Map.of("video", "dQw4w9WgXcQ"), ChatModel.youtube("https://youtube.com/live/dQw4w9WgXcQ"));
        assertEquals(Map.of("canal", "UC1234567890123456789012"), ChatModel.youtube("https://www.youtube.com/channel/UC1234567890123456789012"));
        assertTrue(ChatModel.youtube("").isEmpty());
    }

    @Test
    void aYoutubeMessageKeepsWhoIsWho() throws Exception {
        ObjectMapper json = new ObjectMapper();
        ChatModel.Message m = ChatModel.youtube(json.readTree("{\"id\":\"z\",\"snippet\":{\"displayMessage\":\"boa!\",\"hasDisplayContent\":true},"
                + "\"authorDetails\":{\"displayName\":\"@ela\",\"channelId\":\"UC1\",\"isChatModerator\":true}}"), 1);
        assertEquals("yz", m.id);
        assertEquals(List.of("mod"), m.selos);
        assertEquals("boa!", m.text());
        assertNull(ChatModel.youtube(json.readTree("{\"id\":\"z\",\"snippet\":{\"hasDisplayContent\":false}}"), 1), "um evento sem texto não é mensagem");
        assertTrue(!json.writeValueAsString(m).contains("UC1"), "quem escreveu não vai para a página");
    }
}
