package com.ornnplanner.arena.guide;

import com.ornnplanner.engine.BuildData;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.ornnplanner.repo.BuildRepository;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rodada 28, part 6: the profile conditions and the pre-match block. An old guide (no block) reads as before; the same
 * guide against two profiles reads two branches; the profile is read once, lazily; the block's first line that holds is
 * the match's. Writes the fixture the frontend's mirror checks (frontend/test/guia-pre-partida.json; {@code
 * -Dguide.write=true} writes it again, otherwise the Java side must still give what it holds).
 */
class GuidePreMatchTest {

    private static final ObjectMapper JSON = com.ornnplanner.seed.NucleoJson.mapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    static final File FIXTURE = new File("../frontend/test/guia-pre-partida.json");

    static Guide.Condition cond(String type, String value, Integer count) {
        Guide.Condition c = new Guide.Condition();
        c.type = type;
        c.value = value;
        c.count = count;
        return c;
    }

    static Guide.Enemy enemy(String champion, String... profile) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = champion;
        e.profile = profile == null ? null : new ArrayList<>(List.of(profile));
        return e;
    }

    static Guide.PreMatch line(Guide.Condition c, String keystone, String... spells) {
        Guide.PreMatch p = new Guide.PreMatch();
        p.cond = c;
        p.runePage = new BuildData.RunePage();
        p.runePage.keystone = keystone;
        p.spells = new ArrayList<>(List.of(spells));
        return p;
    }

    @Test
    void anOldGuideHasNoBlockAndReadsAsBefore() throws Exception {
        String old = "{\"id\":3,\"unitCode\":\"ORNN\",\"name\":\"velha\",\"nodes\":[{\"kind\":\"decisao\",\"decision\":\"item\",\"itemId\":5}]}";
        GuideService.View v = JSON.readValue(old, GuideService.View.class);
        assertTrue(v.prePartida.isEmpty());
        Guide.Context ctx = new Guide.Context();
        assertNull(Guide.preMatch(v.prePartida, ctx));
        assertNull(Guide.preMatch(null, ctx));
        assertTrue(Guide.reducePre(v.prePartida, ctx, Guide.DRAFT).isEmpty());
        // the block is written and read back under its pt name
        v.prePartida.add(line(null, "Aperto dos Mortos-Vivos", "Flash", "Incendiar"));
        String back = JSON.writeValueAsString(v);
        assertTrue(back.contains("\"pre_partida\""), back);
        assertEquals("Aperto dos Mortos-Vivos", JSON.readValue(back, GuideService.View.class).prePartida.get(0).runePage.keystone);
    }

    @Test
    void theSameGuideAgainstTwoProfilesReadsTwoBranches() {
        Guide.Node c = new Guide.Node();
        c.kind = "condicao";
        c.cond = cond("adversario_perfil", "contato_repetitivo,sustento", null);
        c.then.add(GuideGraphTest.item(10));
        c.otherwise.add(GuideGraphTest.item(20));
        List<Guide.Node> tree = List.of(c);
        Guide.Context melee = new Guide.Context();
        melee.laneOpponent = enemy("A", "contato_repetitivo", "físico");
        Guide.Context poke = new Guide.Context();
        poke.laneOpponent = enemy("B", "cutucada", "mágico");
        assertEquals(10L, Guide.read(tree, melee).get(0).itemId);
        assertEquals(20L, Guide.read(tree, poke).get(0).itemId);
        assertNotEquals(Guide.trace(tree, melee), Guide.trace(tree, poke));
        assertEquals("adversário de rota com perfil contato repetitivo ou sustento", Guide.describe(c.cond));
        // the enemies' count
        Guide.Context team = new Guide.Context();
        team.enemies.add(enemy("X", "sustento"));
        team.enemies.add(enemy("Y", "explosao"));
        assertTrue(Guide.holds(cond("inimigos_perfil", "sustento", 1), team));
        assertFalse(Guide.holds(cond("inimigos_perfil", "sustento", 2), team));
    }

    @Test
    void theProfileIsReadOnceAndOnlyWhenAConditionNeedsIt() {
        AtomicInteger asked = new AtomicInteger();
        Guide.Context ctx = new Guide.Context();
        ctx.laneOpponent = enemy("Garen", (String[]) null);
        ctx.enemies.add(ctx.laneOpponent);
        ctx.profiles = champion -> {
            asked.incrementAndGet();
            return List.of("contato_repetitivo", "sustento");
        };
        assertTrue(Guide.holds(cond("adversario_mecanica", "cura", null), ctx) || asked.get() == 0);
        assertEquals(0, asked.get());   // a mechanic condition never asks the profile
        assertTrue(Guide.holds(cond("adversario_perfil", "sustento", null), ctx));
        assertTrue(Guide.holds(cond("inimigos_perfil", "contato_repetitivo", 1), ctx));
        assertEquals(1, asked.get());
        // no reader (the public version): the condition reads false and nothing is kept
        Guide.Context none = new Guide.Context();
        none.laneOpponent = enemy("Garen", (String[]) null);
        assertFalse(Guide.holds(cond("adversario_perfil", "sustento", null), none));
        assertNull(none.laneOpponent.profile);
    }

    @Test
    void theFirstLineThatHoldsIsTheMatchsAndTheDraftReducesTheBlock() {
        List<Guide.PreMatch> block = List.of(
                line(cond("adversario_perfil", "cutucada", null), "Cometa Arcano", "Flash", "Barreira"),
                line(cond("ouro", "frente", null), "Eletrocutar", "Flash", "Incendiar"),
                line(null, "Aperto dos Mortos-Vivos", "Flash", "Teleporte"));
        Guide.Context melee = new Guide.Context();
        melee.laneOpponent = enemy("A", "contato_repetitivo");
        Guide.Context poke = new Guide.Context();
        poke.laneOpponent = enemy("B", "cutucada");
        assertEquals("Aperto dos Mortos-Vivos", Guide.preMatch(block, melee).runePage.keystone);
        assertEquals("Cometa Arcano", Guide.preMatch(block, poke).runePage.keystone);
        poke.goldDiff = 300;
        assertEquals("Cometa Arcano", Guide.preMatch(block, poke).runePage.keystone);   // in order: the first one
        // reduced to the draft: the profile line is decided, the gold line stays (the game decides it), the last ends it
        List<Guide.PreMatch> melee2 = Guide.reducePre(block, melee, Guide.DRAFT);
        assertEquals(2, melee2.size());
        assertEquals("ouro", melee2.get(0).cond.type);
        assertNull(melee2.get(1).cond);
        List<Guide.PreMatch> poke2 = Guide.reducePre(block, poke, Guide.DRAFT);
        assertEquals(1, poke2.size());
        assertNull(poke2.get(0).cond);
        assertEquals("adversário de rota com perfil cutucada", poke2.get(0).note);
    }

    @Test
    void theAssemblyTriesTheProfileConditions() {
        Guide.Context ctx = new Guide.Context();
        ctx.laneOpponent = enemy("A", "contato_repetitivo", "físico");
        ctx.enemies.add(ctx.laneOpponent);
        ctx.enemies.add(enemy("B", "sustento"));
        ctx.enemies.add(enemy("C", "sustento", "explosao"));
        List<String> keys = new ArrayList<>();
        GuideAssembly.conditionsOf(ctx).forEach(c -> keys.add(c.type + "|" + c.value + "|" + c.count));
        assertTrue(keys.contains("adversario_perfil|contato_repetitivo|null"), keys.toString());
        assertTrue(keys.contains("inimigos_perfil|sustento|2"), keys.toString());
        assertFalse(keys.contains("inimigos_perfil|sustento|3"), keys.toString());
        assertTrue(keys.stream().noneMatch(k -> k.startsWith("aliados_")));   // my team not told
        // the guide tree: a branch can follow my own team
        ctx.allies = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Guide.Enemy a = enemy("T" + i);
            a.championClass = "Tanque";
            a.damage = "fisico";
            ctx.allies.add(a);
        }
        List<String> mine = new ArrayList<>();
        GuideAssembly.conditionsOf(ctx).forEach(c -> mine.add(c.type + "|" + c.value + "|" + c.count));
        assertTrue(mine.containsAll(List.of("aliados_classe|Tanque|1", "aliados_classe|Tanque|2", "aliados_dano|fisico|2")), mine.toString());
        // a context without profiles (the public version) offers none
        Guide.Context bare = new Guide.Context();
        bare.laneOpponent = enemy("A", (String[]) null);
        assertTrue(GuideAssembly.conditionsOf(bare).stream().noneMatch(c -> c.type.endsWith("_perfil")));
    }

    /** The guide tree: my team and my purpose pick a branch; untold, the draft leaves theirs open. */
    @Test
    void myTeamAndMyPurposePickABranch() {
        Guide.Node team = new Guide.Node();
        team.kind = "condicao";
        team.cond = cond("aliados_classe", "Atirador", 1);
        team.then.add(GuideGraphTest.item(1));
        team.otherwise.add(GuideGraphTest.item(2));
        Guide.Node why = new Guide.Node();
        why.kind = "condicao";
        why.cond = cond("proposito", "controle_e_protecao", null);
        why.then.add(GuideGraphTest.item(3));
        why.otherwise.add(GuideGraphTest.item(4));
        List<Guide.Node> tree = List.of(team, why);
        assertEquals("controle_e_protecao", Guide.mainPurpose(tree));
        assertNull(Guide.mainPurpose(List.of(team)));
        Guide.Context ctx = new Guide.Context();
        // nothing told: read as "não", and the draft keeps both open
        assertEquals(List.of(2L, 4L), ids(Guide.read(tree, ctx)));
        team.id = "t";
        why.id = "w";
        assertTrue(Guide.answers(tree, ctx, Guide.known(ctx)).isEmpty());
        assertEquals(2, Guide.reduce(tree, ctx, Guide.known(ctx)).stream().filter(n -> "condicao".equals(n.kind)).count());
        Guide.Enemy carry = enemy("Jinx");
        carry.championClass = "Atirador";
        ctx.allies = new ArrayList<>(List.of(carry));
        ctx.purpose = "controle_e_protecao";
        assertEquals(List.of(1L, 3L), ids(Guide.read(tree, ctx)));
        assertEquals(List.of(1L, 3L), ids(Guide.reduce(tree, ctx, Guide.known(ctx))));
        assertEquals(Map.of("t", true, "w", true), Guide.answers(tree, ctx, Guide.known(ctx)));
        assertEquals("aliados Atirador", Guide.describe(team.cond));
        assertEquals("propósito controle e protecao", Guide.describe(why.cond));
    }

    private static List<Long> ids(List<Guide.Node> nodes) {
        List<Long> out = new ArrayList<>();
        nodes.forEach(n -> out.add(n.itemId));
        return out;
    }

    // ------------------------------------------------------------------ the JS mirror's fixture

    private static final String[] PROFILES = {"contato_repetitivo", "cutucada", "explosao", "sustento", "iniciador", "físico", "mágico"};
    private static final String[] TYPES = {"adversario_perfil", "inimigos_perfil", "inimigos_dano", "adversario_mecanica",
            "estilo", "rota", "ouro", "minuto", "aliados_classe", "aliados_dano", "aliados_mecanica", "aliados_subclasse", "proposito"};

    static Guide.Enemy randomEnemy(Random r, int i) {
        Guide.Enemy e = new Guide.Enemy();
        e.champion = "C" + i;
        e.damage = r.nextBoolean() ? "fisico" : "magico";
        e.mechanics = new ArrayList<>(r.nextBoolean() ? List.of("cura") : List.of("projeteis"));
        e.championClass = r.nextBoolean() ? "Tanque" : "Atirador";
        e.subclasses = new ArrayList<>(List.of(r.nextBoolean() ? "Vanguarda" : "Assassino"));
        e.profile = new ArrayList<>();
        for (String p : PROFILES) {
            if (r.nextInt(3) == 0) {
                e.profile.add(p);
            }
        }
        return e;
    }

    static Guide.Condition randomCond(Random r) {
        String t = TYPES[r.nextInt(TYPES.length)];
        switch (t) {
            case "adversario_perfil":
                return cond(t, PROFILES[r.nextInt(PROFILES.length)] + (r.nextBoolean() ? "," + PROFILES[r.nextInt(PROFILES.length)] : ""), null);
            case "inimigos_perfil":
                return cond(t, PROFILES[r.nextInt(PROFILES.length)], 1 + r.nextInt(3));
            case "inimigos_dano":
                return cond(t, r.nextBoolean() ? "fisico" : "magico", 1 + r.nextInt(4));
            case "adversario_mecanica":
                return cond(t, r.nextBoolean() ? "cura" : "projeteis", null);
            case "aliados_classe":
                return cond(t, r.nextBoolean() ? "Tanque" : "Atirador", 1 + r.nextInt(3));
            case "aliados_subclasse":
                return cond(t, r.nextBoolean() ? "Vanguarda" : "Assassino,Especialista", 1 + r.nextInt(3));
            case "aliados_dano":
                return cond(t, r.nextBoolean() ? "fisico" : "magico", 1 + r.nextInt(4));
            case "aliados_mecanica":
                return cond(t, r.nextBoolean() ? "cura" : "projeteis", 1 + r.nextInt(3));
            case "proposito":
                return cond(t, r.nextBoolean() ? "controle_e_protecao" : "anti_carregador", null);
            case "estilo":
                return cond(t, r.nextBoolean() ? "padrao" : "agressivo", null);
            case "rota":
                return cond(t, r.nextBoolean() ? "Barão" : "Meio", null);
            case "ouro":
                return cond(t, r.nextBoolean() ? "frente" : "atras", null);
            default: {
                Guide.Condition c = cond(t, null, null);
                c.op = r.nextBoolean() ? ">=" : "<";
                c.number = (double) (5 + r.nextInt(15));
                return c;
            }
        }
    }

    /**
     * Rodada 38: the old block as the top of the tree takes the same runes and spells as the block, in every case of the
     * fixture; the new nodes' ids come from the line's place (the JS mirror gives the same ones).
     */
    @Test
    @SuppressWarnings("unchecked")
    void theOldBlockAsTheTopOfTheTreeTakesTheSameLine() {
        for (Map<String, Object> c : cases()) {
            List<Guide.PreMatch> block = (List<Guide.PreMatch>) c.get("block");
            Map<String, Object> cx = (Map<String, Object>) c.get("ctx");
            Guide.Context ctx = new Guide.Context();
            ctx.enemies = (List<Guide.Enemy>) cx.get("enemies");
            ctx.laneOpponent = ctx.enemies.get((Integer) cx.get("laneOpponent"));
            ctx.allies = (List<Guide.Enemy>) cx.get("allies");
            ctx.purpose = (String) cx.get("purpose");
            ctx.style = (String) cx.get("style");
            ctx.lane = (String) cx.get("lane");
            ctx.goldDiff = ((Number) cx.get("goldDiff")).doubleValue();
            ctx.minute = ((Number) cx.get("minute")).doubleValue();
            List<Guide.Node> after = List.of(GuideGraphTest.item(7));
            List<Guide.Node> tree = Guide.absorbPre(after, block);
            List<Guide.Node> path = Guide.read(tree, ctx);
            BuildData.RunePage page = Guide.pageOn(path);
            Guide.PreMatch taken = Guide.preMatch(block, ctx);
            assertEquals(c.get("taken"), page == null ? null : page.keystone);
            assertEquals(taken == null ? null : taken.spells, Guide.spellsOn(path));
            assertEquals(7L, path.get(path.size() - 1).itemId);   // what the tree had comes after, for every line
        }
        List<Guide.PreMatch> block = List.of(line(cond("ouro", "frente", null), "A", "Flash"), line(null, "B", "Flash", "Incendiar"),
                line(cond("ouro", "atras", null), "C"));
        List<Guide.Node> tree = Guide.absorbPre(List.of(), block);
        assertEquals(1, tree.size());
        assertEquals("pre1", tree.get(0).id);
        assertEquals(List.of("pre1r", "pre1f"), List.of(tree.get(0).then.get(0).id, tree.get(0).then.get(1).id));
        assertEquals(List.of("pre2r", "pre2f"), List.of(tree.get(0).otherwise.get(0).id, tree.get(0).otherwise.get(1).id));
        assertEquals(2, tree.get(0).otherwise.size());   // the line after the one without a condition never ran
        assertTrue(Guide.absorbPre(null, null).isEmpty());
        // a spells step is its own kind of step
        assertTrue(Guide.sameStep(tree.get(0).then.get(1), Guide.absorbPre(List.of(), block).get(0).then.get(1)));
        assertFalse(Guide.sameStep(tree.get(0).then.get(1), tree.get(0).otherwise.get(1)));
    }

    /** Random blocks against random contexts: the line each takes and the block each reduces to. */
    static List<Map<String, Object>> cases() {
        Random r = new Random(28_6);
        List<Map<String, Object>> out = new ArrayList<>();
        for (int k = 0; k < 60; k++) {
            List<Guide.PreMatch> block = new ArrayList<>();
            int n = 1 + r.nextInt(4);
            for (int i = 0; i < n; i++) {
                block.add(line(i == n - 1 && r.nextBoolean() ? null : randomCond(r), "K" + i, "Flash"));
            }
            Guide.Context ctx = new Guide.Context();
            for (int i = 0; i < 5; i++) {
                ctx.enemies.add(randomEnemy(r, i));
            }
            ctx.laneOpponent = ctx.enemies.get(r.nextInt(5));
            if (r.nextInt(4) > 0) {   // a match that does not tell my team: those conditions read false
                ctx.allies = new ArrayList<>();
                for (int i = 5; i < 9; i++) {
                    ctx.allies.add(randomEnemy(r, i));
                }
            }
            ctx.purpose = r.nextInt(3) == 0 ? null : r.nextBoolean() ? "controle_e_protecao" : "anti_carregador";
            ctx.style = r.nextBoolean() ? "padrao" : "agressivo";
            ctx.lane = r.nextBoolean() ? "Barão" : "Meio";
            ctx.goldDiff = r.nextInt(3) - 1;
            ctx.minute = r.nextInt(25);
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("block", block);
            Map<String, Object> cx = new LinkedHashMap<>();
            cx.put("enemies", ctx.enemies);
            cx.put("laneOpponent", ctx.enemies.indexOf(ctx.laneOpponent));
            cx.put("allies", ctx.allies);
            cx.put("purpose", ctx.purpose);
            cx.put("style", ctx.style);
            cx.put("lane", ctx.lane);
            cx.put("goldDiff", ctx.goldDiff);
            cx.put("minute", ctx.minute);
            c.put("ctx", cx);
            Guide.PreMatch taken = Guide.preMatch(block, ctx);
            c.put("taken", taken == null ? null : taken.runePage.keystone);
            List<String> reduced = new ArrayList<>();
            Guide.reducePre(block, ctx, Guide.DRAFT).forEach(p -> reduced.add(p.runePage.keystone + (p.cond == null ? "" : ":" + p.cond.type)));
            c.put("reduced", reduced);
            out.add(c);
        }
        return out;
    }

    @Test
    @SuppressWarnings("unchecked")
    void theFixtureOfTheJsMirrorIsCurrent() throws Exception {
        List<Map<String, Object>> cases = cases();
        if (Boolean.getBoolean("guide.write") || !FIXTURE.exists()) {
            Map<String, Object> doc = new LinkedHashMap<>();
            doc.put("_", "Rodada 28, parte 6: gerado por GuidePreMatchTest (-Dguide.write=true); lido por frontend/test/guidePreMatch.test.mjs");
            doc.put("cases", cases);
            JSON.copy().enable(SerializationFeature.INDENT_OUTPUT).writeValue(FIXTURE, doc);
        }
        Map<String, Object> doc = JSON.readValue(FIXTURE, Map.class);
        List<Map<String, Object>> saved = (List<Map<String, Object>>) doc.get("cases");
        assertEquals(cases.size(), saved.size());
        for (int i = 0; i < cases.size(); i++) {
            assertEquals(cases.get(i).get("taken"), saved.get(i).get("taken"), "caso " + i);
            assertEquals(cases.get(i).get("reduced"), saved.get(i).get("reduced"), "caso " + i);
        }
        // the cases tell the lines apart: some take the first, some a later one, some none
        assertTrue(cases.stream().map(c -> c.get("taken")).distinct().count() >= 3);
    }
}
