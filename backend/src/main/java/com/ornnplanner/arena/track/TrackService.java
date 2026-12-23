package com.ornnplanner.arena.track;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ornnplanner.arena.fight.BuildArchetypes;
import com.ornnplanner.arena.fight.ChampionProfiles;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.engine.Model;
import com.ornnplanner.repo.BuildRepository;
import com.ornnplanner.seed.ItemEffectCatalog;
import com.ornnplanner.service.PlannerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The archetype's track (Rodada 33, part 2) over the real builds read: each player's end-of-match items in
 * {@code partida_importada_jogador.medidas.equipamento}, the author's (the user's seat) marked with its account. The
 * user's corrections of a champion's archetypes live in {@code aprendizado} under {@link #CORRECTIONS}. Cached until a
 * match or a correction changes. Local only (not in the public allow-list).
 */
@Service
public class TrackService {

    public static final String CORRECTIONS = "trilho_correcoes";
    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper();

    private final JdbcTemplate jdbc;
    private final PlannerService planner;
    private final BuildArchetypes archetypes;
    private final LeagueService league;
    private final ChampionProfiles profiles;
    private final TrackModel.Settings settings;
    private final Map<String, String> archetypeOf = new ConcurrentHashMap<>();
    private volatile String cachedKey;
    private volatile Map<String, TrackModel.Track> cached;
    private volatile List<TrackModel.RealBuild> cachedBuilds = List.of();

    @SuppressWarnings("unchecked")
    public TrackService(JdbcTemplate jdbc, PlannerService planner, BuildArchetypes archetypes, LeagueService league, ChampionProfiles profiles,
                        ItemEffectCatalog itemEffects,
                        @Value("${planner.seed.track:classpath:seed/trilho_7_3h.yml}") Resource file) {
        this.jdbc = jdbc;
        this.planner = planner;
        this.archetypes = archetypes;
        this.league = league;
        this.profiles = profiles;
        try (InputStream in = file.getInputStream()) {
            settings = TrackModel.Settings.of((Map<String, Object>) new Yaml().load(in));
            settings.stacking = itemEffects.stacking();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public TrackModel.Settings settings() {
        return settings;
    }

    /** Every champion's track. */
    public synchronized Map<String, TrackModel.Track> tracks() {
        Map<String, List<String>> corrections = corrections();
        String key = jdbc.queryForObject("SELECT COUNT(*) || ':' || COALESCE(MAX(partida_id), 0) FROM partida_importada_jogador", String.class)
                + "|" + corrections
                + "|" + jdbc.queryForObject("SELECT COUNT(*) || ':' || COALESCE(MAX(atualizado_em), '') FROM partida_detalhe_usuario", String.class);
        Map<String, List<String>> paths = paths();
        if (cached != null && key.equals(cachedKey)) {
            return cached;
        }
        Set<String> boots = new HashSet<>();
        Set<String> parts = new HashSet<>();
        Map<String, Model.ItemDef> byName = new HashMap<>();
        for (Model.ItemDef i : planner.referenceData().items.values()) {
            byName.put(i.name, i);
            if (i.boots()) {
                boots.add(i.name);
            }
            if (!i.finished()) {
                parts.add(i.name);
            }
        }
        List<TrackModel.Champion> champions = new ArrayList<>();
        Map<String, TrackModel.Champion> byChampion = new HashMap<>();
        for (ChampionProfiles.Profile p : profiles.all()) {
            TrackModel.Champion c = new TrackModel.Champion();
            c.name = p.name;
            c.cls = classOf(p.name);
            List<String> subs = profiles.subclassesOf(p.name);
            c.subclass = subs.isEmpty() ? null : subs.get(0);
            c.damage = TrackModel.damage(p.physical, p.magic, settings);
            c.barred = barred(p.lanes, byName.values());
            champions.add(c);
            byChampion.put(p.name.toLowerCase(), c);
        }
        List<TrackModel.RealBuild> builds = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT j.partida_id, j.lado, j.n, j.campeao, j.medidas, p.meu_lado, p.meu_indice, p.conta, p.colega "
                + "FROM partida_importada_jogador j JOIN partida_importada p ON p.id = j.partida_id "
                + "WHERE j.medidas IS NOT NULL AND j.campeao IS NOT NULL AND p.resultado IS NOT NULL ORDER BY j.partida_id, j.lado, j.n")) {
            TrackModel.Champion c = byChampion.get(String.valueOf(row.get("campeao")).trim().toLowerCase());
            if (c == null) {
                continue;
            }
            List<String> items = new ArrayList<>();
            try {
                for (JsonNode it : JSON.readTree(String.valueOf(row.get("medidas"))).path("equipamento").path("itens")) {
                    String name = it.path("nome").asText();
                    if (byName.containsKey(name)) {
                        items.add(name);
                    }
                }
            } catch (IOException e) {
                continue;
            }
            items = asBought(items, paths.get(row.get("partida_id") + "|" + row.get("lado") + row.get("n")));
            if (items.size() < settings.minItems) {
                continue;
            }
            TrackModel.RealBuild b = new TrackModel.RealBuild();
            b.match = ((Number) row.get("partida_id")).longValue();
            b.side = String.valueOf(row.get("lado"));
            b.champion = c.name;
            b.cls = c.cls;
            b.subclass = c.subclass;
            b.damage = c.damage;
            b.items = items;
            String mySide = row.get("meu_lado") == null ? "a" : String.valueOf(row.get("meu_lado"));
            // a colleague's build counts as any other player's: the author's own weigh more (TrackModel)
            b.mine = row.get("colega") == null && row.get("meu_indice") != null && mySide.equals(String.valueOf(row.get("lado")))
                    && String.valueOf(row.get("meu_indice")).equals(String.valueOf(row.get("n")));
            b.account = row.get("conta") == null ? "principal" : String.valueOf(row.get("conta"));
            b.archetype = archetype(c.name, items, byName);
            builds.add(b);
        }
        cached = TrackModel.tracks(builds, champions, corrections, boots, parts, settings);
        cachedBuilds = builds;
        cachedKey = key;
        return cached;
    }

    /** The purchase paths the user wrote down ("partida:jogador" -> item names in the order bought). */
    private Map<String, List<String>> paths() {
        Map<String, List<String>> out = new HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT partida_id, jogador, caminho FROM partida_detalhe_usuario")) {
            try {
                List<String> names = new ArrayList<>();
                for (JsonNode it : JSON.readTree(String.valueOf(row.get("caminho"))).path("itens")) {
                    names.add(it.path("nome").asText());
                }
                out.put(row.get("partida_id") + "|" + row.get("jogador"), names);
            } catch (IOException e) {
                // an unreadable path leaves the order read
            }
        }
        return out;
    }

    /** The items read, in the user's order when they wrote one down (what the path does not name stays after). */
    static List<String> asBought(List<String> read, List<String> path) {
        if (path == null) {
            return read;
        }
        List<String> out = new ArrayList<>(read);
        out.sort(Comparator.comparingInt(n -> path.indexOf(n) < 0 ? path.size() : path.indexOf(n)));
        return out;
    }

    /** The real builds the tracks were read from (the page's "when it changes" reads each against its enemies). */
    public synchronized List<TrackModel.RealBuild> realBuilds() {
        tracks();
        return cachedBuilds;
    }

    /** What the tracks were read from: it changes with a match or a correction. */
    public synchronized String key() {
        tracks();
        return cachedKey;
    }

    /** The items of the groups the seed keeps to one lane, for a champion whose first lane is another. */
    private Set<String> barred(List<String> lanes, Collection<Model.ItemDef> items) {
        Set<String> out = new HashSet<>();
        for (Model.ItemDef i : items) {
            for (String g : i.exclusiveGroups == null ? List.<String>of() : i.exclusiveGroups) {
                String only = settings.onlyInLane.get(g);
                if (only != null && lanes != null && !lanes.isEmpty() && !only.equals(lanes.get(0))) {
                    out.add(i.name);
                }
            }
        }
        return out;
    }

    public TrackModel.Track track(String champion) {
        for (Map.Entry<String, TrackModel.Track> e : tracks().entrySet()) {
            if (e.getKey().equalsIgnoreCase(champion)) {
                return e.getValue();
            }
        }
        return null;
    }

    /** A build (item names) against the champion's track; {@code archetype} null = read from the items. */
    public TrackModel.Check check(String champion, List<String> items, String archetype) {
        Map<String, Model.ItemDef> byName = new HashMap<>();
        planner.referenceData().items.values().forEach(i -> byName.put(i.name, i));
        String a = archetype != null ? archetype : archetype(champion, items, byName);
        return TrackModel.check(track(champion), a, items, settings);
    }

    /** The archetype of a set of items held at the end of a match, on the champion (the planner's reading). */
    public String archetype(String champion, List<String> items, Map<String, Model.ItemDef> byName) {
        String unit = league.unitOf(champion);
        String key = unit + "|" + String.join(",", items);
        return archetypeOf.computeIfAbsent(key, k -> {
            BuildData.Build b = new BuildData.Build();
            b.name = champion;
            b.unitCode = unit;
            b.goldPerMin = 700;
            b.xpPerMin = 700;
            b.runePage = new BuildData.RunePage();
            b.steps = new ArrayList<>();
            for (String it : items) {
                Model.ItemDef d = byName.get(it);
                if (d != null) {
                    b.steps.add(new BuildData.Step(d.id, true));
                }
            }
            try {
                BuildArchetypes.Archetype a = archetypes.of(b, null);
                return a == null || a.key == null ? "?" : a.key;
            } catch (RuntimeException e) {
                return "?";
            }
        });
    }

    public Map<String, String> archetypeNames() {
        return archetypes.names();
    }

    public Map<String, List<String>> corrections() {
        List<String> rows = jdbc.queryForList("SELECT valor FROM aprendizado WHERE chave = ?", String.class, CORRECTIONS);
        if (rows.isEmpty()) {
            return new TreeMap<>();
        }
        try {
            return new TreeMap<>(JSON.readValue(rows.get(0), new TypeReference<Map<String, List<String>>>() {
            }));
        } catch (IOException e) {
            return new TreeMap<>();
        }
    }

    /** Sets (or, with an empty list, removes) the user's archetypes of a champion. */
    public synchronized void correct(String champion, List<String> list) {
        Map<String, List<String>> all = corrections();
        if (list == null || list.isEmpty()) {
            all.remove(champion);
        } else {
            all.put(champion, new ArrayList<>(list));
        }
        try {
            jdbc.update("INSERT INTO aprendizado (chave, valor, atualizado) VALUES (?,?,?) "
                    + "ON CONFLICT(chave) DO UPDATE SET valor = excluded.valor, atualizado = excluded.atualizado",
                    CORRECTIONS, JSON.writeValueAsString(all), LocalDateTime.now().toString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        cached = null;
    }

    private String classOf(String champion) {
        try {
            return league.mainClass(champion);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The screen's view: settings, archetype names, every track. */
    public Map<String, Object> view() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("trava", settings.lock);
        out.put("minimo_builds", settings.minBuilds);
        out.put("arquetipos", archetypeNames());
        out.put("trilhos", tracks().values());
        return out;
    }
}
