package com.ornnplanner.arena.signature;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.ArenaService;
import com.ornnplanner.arena.ArenaSetup;
import com.ornnplanner.arena.ai.ActionSpace;
import com.ornnplanner.arena.ai.Policy;
import com.ornnplanner.arena.league.LeagueModel;
import com.ornnplanner.arena.league.LeagueService;
import com.ornnplanner.engine.BuildData;
import com.ornnplanner.engine.Model;
import com.ornnplanner.seed.NucleoJson;
import com.ornnplanner.seed.SeedYaml;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Rodada 40: the fights of a champion's signature. The champion alone, with the items it holds at a minute, against
 * ragdolls: how its damage is made ({@code dano:*}), how long each way of surviving holds it ({@code abate:*}), how long
 * it stands when everything hits ({@code resiste:*}), how many hits of each pattern reach it, fighting and fleeing
 * ({@code evita:*}), and what it takes off an ally under attack ({@code aliado}). One <b>cell</b> is a champion, a
 * minute and one build drawn: the cost grows with the champions, never with their pairs. Every number is raw: the
 * reading is {@link SignatureModel}'s. No rule of the fight changes for it.
 */
@Component
public class SignatureFights {

    private static final double X = 4000;
    /** Unlimited room for the ragdolls that only count hits. */
    private static final double ENDLESS = 1e7;
    /** The patterns of attack whose hits are counted. */
    public static final List<String> PATTERNS = List.of("corpo", "distancia", "mirada", "area", "certeira");
    /** What takes everything: name -> {type, burst or steady, flat / share of max health / basic attacks}. */
    static final Map<String, String[]> TAKES = new LinkedHashMap<>();

    static {
        TAKES.put("fisico_explosao", new String[] {"fisico", "explosao", "fixa"});
        TAKES.put("fisico_continuo", new String[] {"fisico", "continuo", "fixa"});
        TAKES.put("ataques", new String[] {"fisico", "ataque", "fixa"});
        TAKES.put("magico_explosao", new String[] {"magico", "explosao", "fixa"});
        TAKES.put("magico_continuo", new String[] {"magico", "continuo", "fixa"});
        TAKES.put("verdadeiro_continuo", new String[] {"verdadeiro", "continuo", "fixa"});
        TAKES.put("magico_vida_max", new String[] {"magico", "continuo", "vida"});
        TAKES.put("verdadeiro_vida_max", new String[] {"verdadeiro", "continuo", "vida"});
    }

    private final ArenaService arena;
    private final LeagueService league;
    private final Map<String, Object> seed;

    public SignatureFights(ArenaService arena, LeagueService league,
                           @Value("${planner.seed.signature:classpath:seed/assinatura_7_3i.yml}") Resource file) {
        this.arena = arena;
        this.league = league;
        this.seed = SeedYaml.load(file);
    }

    public Map<String, Object> seed() {
        return seed;
    }

    /** The champion with the items its natural progression holds at the minute ({@code sample} draws the build). */
    public ArenaSetup.Slot slot(String champion, double minute, int sample) {
        LeagueModel.Bout b = new LeagueModel.Bout();
        b.player = champion;
        b.opponent = champion;
        b.minute = minute;
        ArenaSetup.Slot s = league.slot(champion, 0, b, List.of(), 7919L * (sample + 1) + Math.round(minute), "tactical");
        BuildData.Build build = NucleoJson.mapper().convertValue(s.build, BuildData.Build.class);
        build.goldPerMin = num(map(seed.get("ritmo")).get("ouro"));
        build.xpPerMin = num(map(seed.get("ritmo")).get("xp"));
        build.matchEnd = Math.ceil(minute) + 1;   // the build's timeline reaches the minute, and with it the level
        s.build = build;
        return s;
    }

    /**
     * The same champion with one item more, and {@code health} on top (what a stacking item gave in the real matches):
     * its cell beside the one without it is what the item brings, on both sides, against anyone.
     */
    public ArenaSetup.Slot with(ArenaSetup.Slot s, long item, double health) {
        s.holdItems = new ArrayList<>(s.holdItems);
        if (!s.holdItems.contains(item)) {
            s.holdItems.add(item);
        }
        if (health > 0) {
            Model.ItemDef d = new Model.ItemDef();
            d.id = -9_000_000 - item;
            d.name = "Acúmulos";
            d.group = d.name;
            d.section = "aprimorado";
            d.stats.add(Model.StatLine.flat("Max Health", health));
            s.extraItems = List.of(d);
        }
        return s;
    }

    /** Every fight of a cell: fight -> its raw numbers. */
    public Map<String, Map<String, Double>> cell(String champion, double minute, int sample) {
        return cell(slot(champion, minute, sample), minute);
    }

    /** The same for any slot (a build of the user's, held at the minute). */
    public Map<String, Map<String, Double>> cell(ArenaSetup.Slot slot, double minute) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        ArenaSetup.Slot other = new ArenaSetup.Slot();
        other.team = 1;
        other.dummy = new ArenaModel.Dummy();
        sc.fighters = List.of(slot, other);
        Arena.Input me = arena.prepareSlots(sc).get(0);
        me.followTeam = false;
        me.x = X;
        me.y = 0;
        me.delivery = true;
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        damage(me, out);
        kills(me, minute, out);
        takes(me, minute, out);
        avoids(me, out);
        ally(me, minute, out);
        return out;
    }

    /**
     * A real duel of two champions, to check what two signatures say of each other: 1 = the first wins, and the health
     * each side has left. Nothing of a signature reads it.
     */
    public Map<String, Double> duel(String a, String b, double minute, int sample) {
        return duel(slot(a, minute, sample), slot(b, minute, sample));
    }

    public Map<String, Double> duel(ArenaSetup.Slot one, ArenaSetup.Slot other) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        other.team = 1;
        sc.fighters = List.of(one, other);
        List<Arena.Input> in = arena.prepareSlots(sc);
        at(in.get(0), 0);
        at(in.get(1), distance());
        for (Arena.Input i : in) {
            i.followTeam = false;
            i.policy = new com.ornnplanner.arena.ai.StandPolicy(i.priority);   // the signature's too: no one runs away
        }
        ArenaModel.Result r = arena.runPlain(in, 40);
        ArenaModel.FighterStats x = r.fighters.get(0);
        ArenaModel.FighterStats y = r.fighters.get(1);
        double hx = x.deathTime != null ? 0 : x.health / x.maxHealth;
        double hy = y.deathTime != null ? 0 : y.health / y.maxHealth;
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("venceu", hx > hy ? 1.0 : hx < hy ? 0.0 : 0.5);
        m.put("margem", round(hx - hy));
        m.put("duracao", round(r.duration));
        return m;
    }

    /** Seconds the champion stands alone against these five, who all go for it (no one runs): the check of what its signature holds. */
    public double stands(ArenaSetup.Slot one, List<ArenaSetup.Slot> enemies, double seconds) {
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = new ArrayList<>(List.of(one));
        for (ArenaSetup.Slot e : enemies) {
            e.team = 1;
            sc.fighters.add(e);
        }
        List<Arena.Input> in = arena.prepareSlots(sc);
        for (int i = 0; i < in.size(); i++) {
            Arena.Input x = in.get(i);
            at(x, i == 0 ? 0 : distance() + 60 * (i % 2), i == 0 ? 0 : (i - 3) * 110);
            x.followTeam = false;
            x.policy = new com.ornnplanner.arena.ai.StandPolicy(x.priority);
        }
        ArenaModel.FighterStats f = arena.runInputs(in, seconds).fighters.get(0);
        return f.deathTime == null ? seconds : f.deathTime;
    }

    /** A champion ready to fight many times ({@code team} 0 = the one measured): the campaign makes each one once. */
    public Arena.Input ready(ArenaSetup.Slot slot, int team) {
        slot.team = team;
        ArenaSetup.Slot other = new ArenaSetup.Slot();
        other.team = 1 - team;
        other.dummy = new ArenaModel.Dummy();
        ArenaSetup.Scenario sc = new ArenaSetup.Scenario();
        sc.fighters = List.of(slot, other);
        Arena.Input in = arena.prepareSlots(sc).get(0);
        in.followTeam = false;
        in.policy = new com.ornnplanner.arena.ai.StandPolicy(in.priority);
        return in;
    }

    /** As {@link #stands(ArenaSetup.Slot, List, double)}, with champions made by {@link #ready}. */
    public double standsReady(Arena.Input one, List<Arena.Input> enemies, double seconds) {
        List<Arena.Input> in = new ArrayList<>(List.of(at(one.copy(), 0, 0)));
        for (int i = 1; i <= enemies.size(); i++) {
            in.add(at(enemies.get(i - 1).copy(), distance() + 60 * (i % 2), (i - 3) * 110));
        }
        in.forEach(x -> x.policy = new com.ornnplanner.arena.ai.StandPolicy(x.priority));
        ArenaModel.FighterStats f = arena.runInputs(in, seconds).fighters.get(0);
        return f.deathTime == null ? seconds : f.deathTime;
    }

    /** The margin of a duel (the health the first one ends with minus the other's, -1..1), as {@link #duel}. */
    public double marginReady(Arena.Input one, Arena.Input other) {
        List<Arena.Input> in = new ArrayList<>(List.of(at(one.copy(), 0), at(other.copy(), distance())));
        in.forEach(x -> x.policy = new com.ornnplanner.arena.ai.StandPolicy(x.priority));
        ArenaModel.Result r = arena.runPlain(in, 40);
        ArenaModel.FighterStats x = r.fighters.get(0);
        ArenaModel.FighterStats y = r.fighters.get(1);
        return round((x.deathTime != null ? 0 : x.health / x.maxHealth) - (y.deathTime != null ? 0 : y.health / y.maxHealth));
    }

    // ------------------------------------------------------------------ how it deals

    private void damage(Arena.Input me, Map<String, Map<String, Double>> out) {
        Map<String, Object> s = map(seed.get("dano"));
        double hp = num(s.get("vida"));
        double secs = num(s.get("segundos"));
        double res = num(s.get("resistencia"));
        out.put("dano:base", dealt(me, still(hp, 0, 0), secs));
        out.put("dano:dobro", dealt(me, still(num(s.get("vida_dobro")), 0, 0), secs));
        Arena.Input hurt = arena.dummyInput(still(hp, 0, 0));
        hurt.startHealth = num(s.get("ferido"));
        out.put("dano:ferido", dealt(me, hurt, secs));
        Arena.Input hurtTwice = arena.dummyInput(still(num(s.get("vida_dobro")), 0, 0));
        hurtTwice.startHealth = num(s.get("ferido"));
        out.put("dano:dobro_ferido", dealt(me, hurtTwice, secs));
        out.put("dano:resistente", dealt(me, still(hp, res, res), secs));
        ArenaModel.Dummy walks = still(hp, 0, 0);
        walks.behavior = "anda";
        out.put("dano:anda", dealt(me, walks, secs));
        ArenaModel.Dummy dashes = still(hp, 0, 0);
        dashes.dashEvery = num(s.get("avanco_a_cada"));
        out.put("dano:avancos", dealt(me, dashes, secs));
        ArenaModel.Dummy runs = still(hp, 0, 0);
        runs.behavior = "foge";
        out.put("dano:foge", dealt(me, runs, secs));
    }

    private static ArenaModel.Dummy still(double health, double armor, double mr) {
        ArenaModel.Dummy d = new ArenaModel.Dummy();
        d.health = health;
        d.armor = armor;
        d.magicResist = mr;
        d.spells = new ArrayList<>();
        return d;
    }

    private Map<String, Double> dealt(Arena.Input me, ArenaModel.Dummy d, double seconds) {
        return dealt(me, arena.dummyInput(d), seconds);
    }

    private Map<String, Double> dealt(Arena.Input me, Arena.Input target, double seconds) {
        ArenaModel.Result r = fight(seconds, me, at(target, distance()));
        ArenaModel.FighterStats f = r.fighters.get(0);
        Map<String, Double> m = new LinkedHashMap<>();
        for (String t : List.of("fisico", "magico", "verdadeiro")) {
            m.put(t, round(f.damageByType.getOrDefault(t, 0.0)));
        }
        if (f.delivery != null) {
            for (String k : List.of("ataques", "habilidades", "itens", "periodico", "explosao_3s")) {
                m.put(k, f.delivery.getOrDefault(k, 0.0));
            }
        }
        return m;
    }

    // ------------------------------------------------------------------ what each defense buys against it

    private void kills(Arena.Input me, double minute, Map<String, Map<String, Double>> out) {
        Map<String, Object> s = map(seed.get("abate"));
        double secs = num(s.get("segundos"));
        List<?> body = (List<?>) map(s.get("fragil")).get((int) minute);
        double hp = num(body.get(0));
        double armor = num(body.get(1));
        double mr = num(body.get(2));
        out.put("abate:nada", killed(me, arena.dummyInput(still(hp, armor, mr)), secs));
        ArenaModel.Dummy runs = still(hp, armor, mr);
        runs.behavior = "foge";
        out.put("abate:distancia", killed(me, arena.dummyInput(runs), secs));
        ArenaModel.Dummy drains = still(hp, armor, mr);
        drains.behavior = "ataca";   // heals only while its hits land: a control or the distance stops it
        drains.attackDamage = 1;
        drains.attackRange = 550.0;
        drains.attackSpeed = 1.0;
        Arena.Input drain = arena.dummyInput(drains);
        Map<String, Object> bite = ability("aponta", 0.9);
        bite.put("alcance", 600.0);
        bite.put("cura", Map.of("base", num(s.get("cura_por_s")) * hp));
        bite.put("dano", Map.of("tipo", "magico", "base", 1.0));
        bite.put("forma", "alvo");
        out.put("abate:cura", killed(me, sheet(drain, bite, o -> true), secs));
        Map<String, Object> cc = map(s.get("controle"));
        Map<String, Object> stun = ability("zonas", num(cc.get("recarga")));
        stun.put("zonas", List.of(Map.of("forma", "circulo", "raio", num(cc.get("alcance")), "efeitos", Map.of("atordoa", num(cc.get("atordoa"))))));
        double reach = num(cc.get("alcance")) - 50;
        out.put("abate:controle", killed(me, sheet(arena.dummyInput(still(hp, armor, mr)), stun, o -> o.enemy(0).present && o.enemy(0).distance < reach), secs));
        Map<String, Object> im = map(s.get("imune"));
        Map<String, Object> gone = ability("proprio", 60);
        gone.put("nao_selecionavel", num(im.get("segundos")));
        double below = num(im.get("abaixo"));
        out.put("abate:imune", killed(me, sheet(arena.dummyInput(still(hp, armor, mr)), gone, o -> o.self().hp < below * o.self().maxHp), secs));
        Map<String, Object> sh = map(s.get("escudo"));
        Map<String, Object> shield = ability("proprio", 60);
        shield.put("duracao", num(sh.get("segundos")));
        shield.put("escudo", Map.of("base", num(sh.get("parte")) * hp));
        double loss = num(sh.get("perda"));
        out.put("abate:escudo", killed(me, sheet(arena.dummyInput(still(hp, armor, mr)), shield, o -> o.self().recentLoss > loss), secs));
        Map<String, Object> fl = map(s.get("fuga"));
        Map<String, Object> trip = ability("proprio", num(fl.get("recarga")));
        trip.put("carregar", Map.of("min", num(fl.get("canaliza")), "max", num(fl.get("canaliza"))));   // a control breaks it
        trip.put("nao_selecionavel", 60.0);   // gone: out of the fight for good
        double from = num(fl.get("abaixo"));
        out.put("abate:fuga", killed(me, sheet(arena.dummyInput(still(hp, armor, mr)), trip, o -> o.self().hp < from * o.self().maxHp), secs));
    }

    private static Map<String, Object> ability(String form, double cooldown) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("nome", "Defesa");
        a.put("forma", form);
        a.put("recarga", cooldown);
        return a;
    }

    /** A ragdoll that plays one ability of a sheet when its rule says so (it stops being a lab ragdoll: its policy moves it). */
    private static Arena.Input sheet(Arena.Input in, Map<String, Object> ability, Predicate<com.ornnplanner.arena.ai.Observation> when) {
        Map<String, Object> kit = new LinkedHashMap<>(in.kit);
        kit.put("habilidades", Map.of("1", ability));
        in.kit = kit;
        in.f.ranks = new int[] {1, 0, 0, 0};
        in.dummy = null;
        in.autoAbilities = true;   // its policy decides the cast
        in.followTeam = false;
        in.policy = (o, m) -> Policy.Decision.of(m.valid(ActionSpace.cast(0, 0)) && when.test(o) ? ActionSpace.cast(0, 0) : ActionSpace.IDLE);
        return in;
    }

    private Map<String, Double> killed(Arena.Input me, Arena.Input target, double seconds) {
        ArenaModel.Result r = fight(seconds, me, at(target, distance()));
        ArenaModel.FighterStats t = r.fighters.get(1);
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("tempo", round(t.deathTime == null ? seconds : t.deathTime));
        m.put("morreu", t.deathTime == null ? 0.0 : 1.0);
        return m;
    }

    // ------------------------------------------------------------------ how much it holds when everything hits

    private void takes(Arena.Input me, double minute, Map<String, Map<String, Double>> out) {
        Map<String, Object> s = map(seed.get("resiste"));
        double dps = num(map(s.get("dps")).get((int) minute));
        double every = num(s.get("explosao_a_cada"));
        double share = num(s.get("pct_vida"));
        Map<String, Object> bag = map(s.get("saco"));
        Arena.Input stand = me.copy();
        stand.policy = new com.ornnplanner.arena.ai.StandPolicy(stand.priority);
        TAKES.forEach((name, how) -> {
            ArenaModel.Dummy d = still(ENDLESS, 0, 0);
            d.immortal = true;
            d.untargetable = true;
            d.behavior = "ataca";
            d.attackRange = 900.0;
            d.moveSpeed = 700;
            if ("ataque".equals(how[1])) {
                d.attackDamage = dps;
            } else {
                double t = "explosao".equals(how[1]) ? every : 0.5;
                ArenaModel.Pulse p = new ArenaModel.Pulse();
                p.type = how[0];
                p.every = t;
                p.range = 1500;
                if ("vida".equals(how[2])) {
                    p.maxHealth = share * t;
                } else {
                    p.base = dps * t;
                }
                d.pulses.add(p);
            }
            ArenaModel.Dummy punched = still(num(bag.get("vida")), num(bag.get("resistencia")), num(bag.get("resistencia")));
            punched.immortal = true;
            ArenaModel.Pulse mends = new ArenaModel.Pulse();   // always near full health: an item's execute never meets it
            mends.kind = "cura";
            mends.base = ENDLESS;
            mends.every = 0.2;
            punched.pulses.add(mends);
            ArenaModel.Result r = fight(num(s.get("segundos")), stand, at(arena.dummyInput(punched), 250), at(arena.dummyInput(d), 600));
            ArenaModel.FighterStats f = r.fighters.get(0);
            Map<String, Double> m = new LinkedHashMap<>();
            m.put("tempo", round(f.deathTime == null ? num(s.get("segundos")) : f.deathTime));
            m.put("morreu", f.deathTime == null ? 0.0 : 1.0);
            m.put("vida", round(f.maxHealth));
            m.put("bruto", round(f.rawTaken));
            m.put("sofrido", round(f.taken));
            m.put("escudo", round(f.shieldAbsorbed));
            m.put("cura", round(f.healed));
            out.put("resiste:" + name, m);
        });
    }

    // ------------------------------------------------------------------ how many hits reach it

    private void avoids(Arena.Input me, Map<String, Map<String, Double>> out) {
        Map<String, Object> s = map(seed.get("evita"));
        double secs = num(s.get("segundos"));
        Arena.Input hurt = me.copy();
        hurt.startHealth = num(s.get("ferido"));
        for (String p : PATTERNS) {
            ArenaModel.Dummy post = still(ENDLESS, 0, 0);
            Arena.Input stake = at(arena.dummyInput(post), 0);
            stake.f.team = 0;
            double all = fight(secs, stake, at(attacker(p, num(s.get("velocidade"))), distance())).fighters.get(0).rawTaken;
            double fighting = fight(secs, me, at(attacker(p, num(s.get("velocidade"))), distance())).fighters.get(0).rawTaken;
            double fleeing = fight(secs, hurt, at(attacker(p, num(s.get("velocidade"))), distance())).fighters.get(0).rawTaken;
            Map<String, Double> m = new LinkedHashMap<>();
            m.put("total", round(all));
            m.put("lutando", round(fighting));
            m.put("fugindo", round(fleeing));
            out.put("evita:" + p, m);
        }
    }

    /** An attacker with no damage to speak of: each hit is 1 of true damage (1 physical from the basic attacks). */
    private Arena.Input attacker(String pattern, double speed) {
        ArenaModel.Dummy d = still(ENDLESS, 0, 0);
        d.moveSpeed = speed;
        d.behavior = "ataca";
        d.attackSpeed = 1.0;
        d.attackRange = "corpo".equals(pattern) ? 125.0 : 550.0;
        if ("corpo".equals(pattern) || "distancia".equals(pattern)) {
            d.attackDamage = 1;
            return arena.dummyInput(d);
        }
        if ("certeira".equals(pattern)) {
            ArenaModel.Pulse p = new ArenaModel.Pulse();
            p.type = "verdadeiro";
            p.base = 1;
            p.every = 1.5;
            p.range = 650;
            d.pulses.add(p);
            return arena.dummyInput(d);
        }
        Map<String, Object> a = ability("mirada".equals(pattern) ? "linha" : "zonas", 1.5);
        a.put("alcance", 900.0);
        a.put("conjuracao", 0.25);
        a.put("dano", Map.of("tipo", "verdadeiro", "base", 1.0));
        if ("mirada".equals(pattern)) {
            a.put("largura", 140.0);
            a.put("velocidade", 1500.0);
        } else {
            a.put("origem", "ponto");
            a.put("atraso", 0.6);
            a.put("zonas", List.of(Map.of("forma", "circulo", "raio", 220.0)));
        }
        Arena.Input in = sheet(arena.dummyInput(d), a, o -> true);
        in.policy = (o, m) -> Policy.Decision.of(m.valid(ActionSpace.cast(0, 0)) ? ActionSpace.cast(0, 0)
                : m.valid(ActionSpace.attack(0)) ? ActionSpace.attack(0) : ActionSpace.IDLE);   // walks after its target between casts
        return in;
    }

    // ------------------------------------------------------------------ an ally under attack

    private void ally(Arena.Input me, double minute, Map<String, Map<String, Double>> out) {
        Map<String, Object> s = map(seed.get("aliado"));
        double secs = num(s.get("segundos"));
        double dps = num(map(s.get("dps")).get((int) minute));
        ArenaModel.FighterStats alone = fight(secs, friend(num(s.get("vida"))), diver(dps, 0)).fighters.get(0);
        ArenaModel.FighterStats f = fight(secs, me, friend(num(s.get("vida"))), diver(dps, 1)).fighters.get(1);
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("sozinho", round(alone.taken));
        m.put("sofrido", round(f.taken));
        m.put("escudo", round(f.shieldAbsorbed));
        m.put("cura", round(f.healed));
        out.put("aliado", m);
    }

    private Arena.Input friend(double health) {
        Arena.Input in = at(arena.dummyInput(still(health, 0, 0)), -150, 120);
        in.f.team = 0;
        in.startHealth = 0.7;
        return in;
    }

    private Arena.Input diver(double dps, int target) {
        ArenaModel.Dummy d = still(ENDLESS, 80, 80);
        d.behavior = "ataca";
        d.attackRange = 125.0;
        d.attackDamage = dps / 2;
        d.attackSpeed = 2.0;
        d.moveSpeed = 365;
        Arena.Input in = at(arena.dummyInput(d), 400);
        in.target = target;
        return in;
    }

    // ------------------------------------------------------------------ plumbing

    private double distance() {
        return num(seed.get("distancia"));
    }

    private static Arena.Input at(Arena.Input in, double dx) {
        return at(in, dx, 0);
    }

    private static Arena.Input at(Arena.Input in, double dx, double y) {
        in.x = X + dx;
        in.y = y;
        return in;
    }

    private ArenaModel.Result fight(double seconds, Arena.Input... in) {
        List<Arena.Input> all = new ArrayList<>();
        for (Arena.Input i : in) {
            all.add(i.copy());
        }
        return arena.runInputs(all, seconds);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : Map.of();
    }

    static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    static double round(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
