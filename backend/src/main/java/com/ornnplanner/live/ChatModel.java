package com.ornnplanner.live;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The two chats' own words turned into one kind of message, pure (docs/ao-vivo-estudio.md). */
final class ChatModel {

    static final class Message {
        public String id;
        /** twitch | youtube. */
        public String de;
        public String autor;
        /** The color the author chose (Twitch), #rrggbb; null = none. */
        public String cor;
        /** dono | mod | inscrito. */
        public List<String> selos = new ArrayList<>();
        /** The text in pieces: {texto} or {emote (Twitch's id), nome}. */
        public List<Map<String, String>> partes = new ArrayList<>();
        public long em;
        /** Who wrote it, only to take their messages off when they are banned: never sent to a page. */
        transient String who;

        String text() {
            StringBuilder s = new StringBuilder();
            partes.forEach(p -> s.append(p.getOrDefault("texto", p.getOrDefault("nome", ""))));
            return s.toString();
        }
    }

    /** One line of Twitch's chat. */
    static final class Line {
        final Map<String, String> tags = new LinkedHashMap<>();
        String nick;
        String command;
        String text;
    }

    private static final Pattern IRC = Pattern.compile("(?:@(\\S+) )?(?::(\\S+) )?(\\S+)(?: ([^:].*?|))?(?: ?:(.*))?", Pattern.DOTALL);
    private static final Pattern CHANNEL = Pattern.compile("(?:https?://)?(?:www\\.|m\\.)?(?:twitch\\.tv/)?@?#?([A-Za-z0-9_]{3,25})/?(?:\\?.*)?");
    private static final Pattern VIDEO = Pattern.compile("(?:[?&]v=|youtu\\.be/|/live/|/shorts/|/video/)([A-Za-z0-9_-]{11})");
    private static final Pattern HANDLE = Pattern.compile("(?:https?://)?(?:www\\.|m\\.)?(?:youtube\\.com/)?@([\\p{L}\\p{N}._-]{3,60})/?.*");
    private static final Pattern CHANNEL_ID = Pattern.compile("(?:.*/channel/)?(UC[A-Za-z0-9_-]{22}).*");

    private ChatModel() {
    }

    /** A Twitch channel's name in what the user wrote (the name or its link); null = not one. */
    static String twitch(String said) {
        Matcher m = CHANNEL.matcher(said == null ? "" : said.trim());
        return m.matches() ? m.group(1).toLowerCase() : null;
    }

    /** {video} | {canal} | {arroba} in what the user wrote of YouTube; empty = not understood. */
    static Map<String, String> youtube(String said) {
        String s = said == null ? "" : said.trim();
        Matcher v = VIDEO.matcher(s);
        if (v.find()) {
            return Map.of("video", v.group(1));
        }
        Matcher c = CHANNEL_ID.matcher(s);
        if (c.matches()) {
            return Map.of("canal", c.group(1));
        }
        Matcher h = HANDLE.matcher(s.startsWith("@") || s.contains("/") || s.isEmpty() ? s : "@" + s);
        return h.matches() ? Map.of("arroba", h.group(1)) : Map.of();
    }

    static Line line(String raw) {
        Matcher m = IRC.matcher(raw.strip());
        Line l = new Line();
        if (!m.matches()) {
            l.command = "";
            return l;
        }
        if (m.group(1) != null) {
            for (String t : m.group(1).split(";")) {
                int i = t.indexOf('=');
                l.tags.put(i < 0 ? t : t.substring(0, i), i < 0 ? "" : value(t.substring(i + 1)));
            }
        }
        l.nick = m.group(2) == null ? null : m.group(2).replaceAll("!.*", "");
        l.command = m.group(3);
        l.text = m.group(5);
        return l;
    }

    private static String value(String v) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c != '\\' || i + 1 == v.length()) {
                s.append(c);
                continue;
            }
            char n = v.charAt(++i);
            s.append(n == 's' ? ' ' : n == ':' ? ';' : n == 'r' || n == 'n' ? ' ' : n);
        }
        return s.toString();
    }

    static Message twitch(Line l, long now) {
        Message m = new Message();
        m.de = "twitch";
        m.id = "t" + l.tags.getOrDefault("id", String.valueOf(now));
        m.autor = l.tags.getOrDefault("display-name", "").isBlank() ? l.nick : l.tags.get("display-name");
        String color = l.tags.getOrDefault("color", "");
        m.cor = color.matches("#[0-9A-Fa-f]{6}") ? color : null;
        String badges = l.tags.getOrDefault("badges", "");
        if (badges.contains("broadcaster/")) {
            m.selos.add("dono");
        }
        if ("1".equals(l.tags.get("mod"))) {
            m.selos.add("mod");
        }
        if ("1".equals(l.tags.get("subscriber"))) {
            m.selos.add("inscrito");
        }
        m.who = "t" + l.tags.getOrDefault("user-id", l.nick);
        m.em = now;
        String text = l.text == null ? "" : l.text;
        if (text.startsWith("\u0001ACTION ")) {
            // "/me does this": the emotes are counted from the text inside
            text = text.substring(8).replace("\u0001", "");
        }
        m.partes = pieces(text, l.tags.getOrDefault("emotes", ""));
        return m;
    }

    /** The text cut where Twitch says its emotes are ("25:0-4,12-16/1902:6-10", in code points). */
    static List<Map<String, String>> pieces(String text, String emotes) {
        int[] cp = text.codePoints().toArray();
        TreeMap<Integer, int[]> spots = new TreeMap<>();
        Map<Integer, String> ids = new LinkedHashMap<>();
        for (String e : emotes.isBlank() ? new String[0] : emotes.split("/")) {
            String[] two = e.split(":");
            for (String r : two.length == 2 && two[0].matches("[A-Za-z0-9_]+") ? two[1].split(",") : new String[0]) {
                String[] ab = r.split("-");
                if (ab.length == 2 && ab[0].matches("\\d{1,5}") && ab[1].matches("\\d{1,5}")) {
                    int a = Integer.parseInt(ab[0]);
                    int b = Integer.parseInt(ab[1]);
                    if (a <= b && b < cp.length) {
                        spots.put(a, new int[]{a, b});
                        ids.put(a, two[0]);
                    }
                }
            }
        }
        List<Map<String, String>> out = new ArrayList<>();
        int at = 0;
        for (int[] s : spots.values()) {
            if (s[0] < at) {
                continue;
            }
            if (s[0] > at) {
                out.add(Map.of("texto", new String(cp, at, s[0] - at)));
            }
            out.add(Map.of("emote", ids.get(s[0]), "nome", new String(cp, s[0], s[1] - s[0] + 1)));
            at = s[1] + 1;
        }
        if (at < cp.length) {
            out.add(Map.of("texto", new String(cp, at, cp.length - at)));
        }
        return out;
    }

    /** A YouTube message with words in it; null = another kind of event. */
    static Message youtube(JsonNode item, long now) {
        JsonNode s = item.path("snippet");
        JsonNode a = item.path("authorDetails");
        String text = s.path("displayMessage").asText("");
        if (!s.path("hasDisplayContent").asBoolean(true) || text.isBlank() || a.path("displayName").asText("").isBlank()) {
            return null;
        }
        Message m = new Message();
        m.de = "youtube";
        m.id = "y" + item.path("id").asText();
        m.autor = a.path("displayName").asText();
        if (a.path("isChatOwner").asBoolean()) {
            m.selos.add("dono");
        }
        if (a.path("isChatModerator").asBoolean()) {
            m.selos.add("mod");
        }
        if (a.path("isChatSponsor").asBoolean()) {
            m.selos.add("inscrito");
        }
        m.who = "y" + a.path("channelId").asText();
        m.partes.add(Map.of("texto", text));
        m.em = now;
        return m;
    }
}
