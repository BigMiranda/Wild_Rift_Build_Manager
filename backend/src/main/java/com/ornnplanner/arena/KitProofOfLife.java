package com.ornnplanner.arena;

import com.ornnplanner.arena.ArenaModel.Dummy;
import com.ornnplanner.arena.ArenaModel.FighterStats;
import com.ornnplanner.arena.ArenaModel.Result;
import com.ornnplanner.arena.ArenaModel.Use;
import com.ornnplanner.arena.fight.AbilityParser;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.fight.Fighter;
import com.ornnplanner.engine.Stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Rodada 21.d, part 1: the proof of life of a sheet, part by part of the kit (basic attack, passive, 1, 2, 3, R), in
 * three scenarios on autopilot: a ragdoll standing still (the preview's), a ragdoll walking side to side (for lines and
 * dashes) and a 2 x 2 with an ally (shields, heals and buffs on allies); a kit with abilities for allies also fights a
 * 2 x 1 with a hurt ally (Rodada 25: each of them has to heal or protect it). For each ability: did it cast, did it hit, is
 * its damage at max rank the game text's (±5%, through {@link AbilityParser}), and is each effect the sheet declares
 * applied (control, slow, shield, heal, summon). A mark per cell: {@code ok} (✔), {@code warn} (⚠) or {@code fail}
 * (✖), with the reason. Generic: no champion by name.
 */
public final class KitProofOfLife {

    public static final List<String> PARTS = List.of("AA", "P", "1", "2", "3", "R");
    public static final String OK = "ok";
    public static final String WARN = "warn";
    public static final String FAIL = "fail";
    /** Seconds of each scenario. */
    public static final double SECONDS = 20;
    /** The champion's level in them: the text is read at it too. */
    static final int LEVEL = 15;
    /** Max ranks of the scenarios (basic abilities 4, ultimate 3). */
    static final int[] MAX_RANKS = {4, 4, 4, 3};

    /** Sheet keys that model a passive (a mark, stacks, stored damage...). */
    static final List<String> PASSIVE_KEYS = List.of("passiva", "marcas", "marcas_ksante", "acumulos", "acumulos_permanentes",
            "armazena", "ao_atacar", "campo_por_acumulos");
    private static final Set<String> CONTROL = Set.of("atordoa", "atordoa_max", "arremessa", "arremessa_demais", "puxa", "empurra",
            "enraiza", "provoca", "amedronta", "encanta", "adormece", "suprime", "polimorfa", "afasta");

    public static class Cell {
        public String mark;
        public String why;
        public int casts;
        public int hits;
        public double damage;
        /** The game text's damage per cast at max rank (null = none read). */
        public Double textDamage;
        public List<String> applied = new ArrayList<>();
        public List<String> missing = new ArrayList<>();
    }

    public static class Row {
        public String champion;
        public Object quality;
        public Map<String, Cell> cells = new LinkedHashMap<>();
        public int fails;
        public int warns;
    }

    private final CombatCatalog catalog;
    private final Map<String, Object> map;
    private final Map<String, Object> kits;
    private final Function<String, Map<String, Object>> champions;

    /** {@code champions}: a champion's entry of the seed by name (for the game text's damage), null when unknown. */
    public KitProofOfLife(CombatCatalog catalog, Map<String, Object> map, Map<String, Object> kits,
                          Function<String, Map<String, Object>> champions) {
        this.catalog = catalog;
        this.map = map;
        this.kits = kits;
        this.champions = champions;
    }

    public List<Row> all() {
        List<Row> out = new ArrayList<>();
        for (String name : kits.keySet()) {
            out.add(check(name));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public Row check(String champion) {
        Map<String, Object> kit = (Map<String, Object>) kits.get(champion);
        Row row = new Row();
        row.champion = champion;
        row.quality = kit == null ? null : kit.get("qualidade");
        if (kit == null) {
            for (String p : PARTS) {
                row.cells.put(p, cell(FAIL, "sem ficha"));
            }
            row.fails = PARTS.size();
            return row;
        }
        Map<String, Object> abilities = kit.get("habilidades") instanceof Map ? (Map<String, Object>) kit.get("habilidades") : Map.of();
        List<Result> runs = new ArrayList<>(List.of(run(champion, kit, "parado", false), run(champion, kit, "anda", false),
                run(champion, kit, "parado", true)));
        Result rescue = null;
        if (abilities.values().stream().anyMatch(a -> a instanceof Map && forAllies((Map<String, Object>) a))) {
            rescue = rescue(champion, kit);
            runs.add(rescue);
        }
        // basic attack
        double attacks = 0;
        for (Result r : runs) {
            attacks += r.fighters.get(0).events.getOrDefault("ataque_acertou", 0.0);
        }
        Cell aa = cell(attacks > 0 ? OK : FAIL, attacks > 0 ? null : "nenhum ataque básico acertou");
        aa.hits = (int) attacks;
        row.cells.put("AA", aa);
        // passive
        String passive = null;
        for (String k : PASSIVE_KEYS) {
            if (kit.get(k) != null) {
                passive = k;
                break;
            }
        }
        row.cells.put("P", passive != null ? cell(OK, "mecânica: " + passive) : cell(WARN, "passiva sem modelo"));
        // abilities
        Map<String, Object> champ = champions == null ? null : champions.apply(champion);
        List<AbilityParser.Ability> parsed = champ == null ? List.of() : AbilityParser.abilities(champ, LEVEL);
        for (String slot : List.of("1", "2", "3", "R")) {
            Map<String, Object> ab = abilities.get(slot) instanceof Map ? (Map<String, Object>) abilities.get(slot) : null;
            AbilityParser.Ability text = null;
            for (AbilityParser.Ability a : parsed) {
                if (slot.equals(a.slot)) {
                    text = a;
                }
            }
            Cell c = ability(slot, ab, text, runs);
            if (ab != null && forAllies(ab) && !FAIL.equals(c.mark) && !caredForAlly(rescue, slot)) {
                c.mark = FAIL;
                c.why = "não curou nem protegeu o aliado ferido no 2 x 1";
            }
            row.cells.put(slot, c);
        }
        for (Cell c : row.cells.values()) {
            if (FAIL.equals(c.mark)) {
                row.fails++;
            } else if (WARN.equals(c.mark)) {
                row.warns++;
            }
        }
        return row;
    }

    @SuppressWarnings("unchecked")
    private Cell ability(String slot, Map<String, Object> ab, AbilityParser.Ability text, List<Result> runs) {
        if (ab == null) {
            return cell(FAIL, "não existe na ficha");
        }
        Cell c = new Cell();
        Set<String> declared = declared(ab);
        Set<String> applied = new LinkedHashSet<>();
        double stillDamage = 0;
        int stillCasts = 0;
        for (int i = 0; i < runs.size(); i++) {
            FighterStats f = runs.get(i).fighters.get(0);
            c.hits += f.events.getOrDefault("habilidade_acertou:" + slot, 0.0).intValue()
                    + f.events.getOrDefault("reconjuracao_acertou:" + slot, 0.0).intValue();
            for (Use u : f.uses) {
                if (!slot.equals(u.key)) {
                    continue;
                }
                c.casts++;
                c.damage += u.damage;
                if (i == 0) {
                    stillCasts++;
                    stillDamage += u.damage;
                }
                if (u.damage > 0) {
                    applied.add("dano");
                }
                if (!u.cc.isEmpty() || u.applied.containsKey("controle")) {
                    applied.add("controle");
                }
                if (u.applied.containsKey("lentidao")) {
                    applied.add("lentidao");
                }
                if (u.shield > 0) {
                    applied.add("escudo");
                }
                if (u.heal > 0) {
                    applied.add("cura");
                }
                if (u.applied.containsKey("invocacao")) {
                    applied.add("invocacao");
                }
                if (u.applied.containsKey("proprio")) {
                    applied.add("proprio");
                }
            }
        }
        c.applied.addAll(applied);
        for (String d : declared) {
            if (!applied.contains(d)) {
                c.missing.add(d);
            }
        }
        if (c.casts == 0) {
            c.mark = FAIL;
            c.why = "nunca conjurou (a IA não usa, ou a forma " + ab.get("forma") + " não é reconhecida)";
            return c;
        }
        if (!c.missing.isEmpty()) {
            c.mark = FAIL;
            c.why = "declarado e não aplicado: " + String.join(", ", c.missing);
            return c;
        }
        List<String> warns = new ArrayList<>();
        if (c.hits == 0 && (declared.contains("dano") || declared.contains("controle"))) {
            warns.add("nunca acertou um campeão");
        }
        if (text != null && text.damage != null && !text.damage.targetBased() && !targetBased(ab) && declared.contains("dano")
                && stillCasts > 0) {
            Map<String, Double> sheet = SCENARIO_STATS;
            c.textDamage = text.damage.at(MAX_RANKS["R".equals(slot) ? 3 : Integer.parseInt(slot) - 1], sheet, sheet);
            double perCast = stillDamage / stillCasts;
            if (c.textDamage > 0 && Math.abs(perCast - c.textDamage) > 0.05 * c.textDamage) {
                warns.add(String.format(java.util.Locale.ROOT, "dano %.0f por conjuração x %.0f do texto", perCast, c.textDamage));
            }
        }
        if (!SHOWN_BY_ITSELF.contains(String.valueOf(ab.get("forma"))) && !drawn(ab, runs)) {
            warns.add("nada desenhado na reprodução quando sai");
        }
        c.mark = warns.isEmpty() ? OK : WARN;
        c.why = warns.isEmpty() ? null : String.join("; ", warns);
        return c;
    }

    /** Who an ability for allies names ({@code alvo}), or its fields that reach allies by themselves. */
    static final Set<String> ALLY_TARGETS = Set.of("aliado", "aliados", "outro_aliado", "proprio_e_aliado", "anexado");

    /** Rodada 25, part 2: an ability for allies (an ally target, a heal of the allies near, a stasis of the allies in its zone). */
    static boolean forAllies(Map<String, Object> ab) {
        return ALLY_TARGETS.contains(String.valueOf(ab.get("alvo"))) || ab.get("cura_aliados") != null
                || ab.get("estase_aliados") != null;
    }

    /** In the 2 x 1, did a use of the slot heal or shield the ally, or put a state on it. */
    private static boolean caredForAlly(Result rescue, String slot) {
        if (rescue == null) {
            return false;
        }
        for (Use u : rescue.fighters.get(0).uses) {
            if (slot.equals(u.key) && (u.allyCare > 0 || u.applied.containsKey("aliado"))) {
                return true;
            }
        }
        return false;
    }

    /** The 2 x 1: the champion behind a hurt ally (half its health) that an attacking ragdoll beats. */
    private Result rescue(String name, Map<String, Object> kit) {
        List<Arena.Input> inputs = new ArrayList<>();
        inputs.add(champion(name, kit));
        Arena.Input ally = ragdoll("Aliado ferido", 0, 1250, 60, "parado", 0);
        ally.f.total.put(Stats.MAX_HEALTH, 4000.0);
        ally.startHealth = 0.5;
        inputs.add(ally);
        Arena.Input attacker = ragdoll("Boneco", 1, 1450, 0, "ataca", 150);
        attacker.target = 1;   // it beats the ally
        inputs.add(attacker);
        return new Arena(catalog, map).run(inputs, List.of(), SECONDS);
    }

    /** Forms the replay shows by themselves (a unit, the champion moving): no shape to look for. */
    static final Set<String> SHOWN_BY_ITSELF = Set.of("invocacao", "piscar", "teleporte", "volta_no_tempo", "elemental", "tudo_ou_nada",
            "anexar");

    /** Whether some shape of the replay carries the ability's name (the map draws it when it goes off). */
    private static boolean drawn(Map<String, Object> ab, List<Result> runs) {
        String name = ab.get("nome") + " (";
        for (Result r : runs) {
            if (r.frames == null) {
                continue;
            }
            for (ArenaModel.Frame f : r.frames) {
                for (ArenaModel.Shape sh : f.shapes) {
                    if (sh.label != null && sh.label.startsWith(name)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether the sheet's damage reads the target's health (the ragdoll's is not a champion's: no text parity). */
    static boolean targetBased(Map<String, Object> ab) {
        String text = String.valueOf(ab.get("dano")) + ab.get("danos") + ab.get("zonas");
        return text.contains("_alvo");
    }

    /** What an ability's sheet says it does: dano, controle, lentidao, escudo, cura, invocacao. */
    @SuppressWarnings("unchecked")
    static Set<String> declared(Map<String, Object> ab) {
        Set<String> out = new LinkedHashSet<>();
        List<Map<String, Object>> parts = new ArrayList<>();
        parts.add(ab);
        if (ab.get("zonas") instanceof List) {
            for (Object z : (List<?>) ab.get("zonas")) {
                if (z instanceof Map) {
                    parts.add((Map<String, Object>) z);
                }
            }
        }
        for (Map<String, Object> p : parts) {
            if ((p.get("dano") != null || p.get("danos") != null) && !Boolean.TRUE.equals(ab.get("sem_dano"))) {
                out.add("dano");
            }
            Object ef = p.get("efeitos");
            if (ef instanceof Map) {
                Map<String, Object> e = (Map<String, Object>) ef;
                if (e.keySet().stream().anyMatch(CONTROL::contains)) {
                    out.add("controle");
                }
                if (e.get("lentidao") != null) {
                    out.add("lentidao");
                }
                if (e.get("escudo_proprio") != null) {
                    out.add("escudo");
                }
                if (e.get("cura_propria") != null || e.get("cura_vida_perdida") != null) {
                    out.add("cura");
                }
            }
        }
        if (ab.get("escudo") != null) {
            out.add("escudo");
        }
        if (ab.get("cura") != null) {
            out.add("cura");
        }
        if (ab.get("invoca") != null || "invocacao".equals(ab.get("forma"))) {
            out.add("invocacao");
        }
        return out;
    }

    /** The stats of the champion in the scenarios (the kit duel's, FichasBaraoTest's). */
    static final Map<String, Double> SCENARIO_STATS = Map.of(Stats.MAX_HEALTH, 3000.0, Stats.ATTACK_DAMAGE, 150.0,
            Stats.ARMOR, 90.0, Stats.MAGIC_RESIST, 63.0, Stats.MOVE_SPEED, 350.0, Stats.ABILITY_POWER, 100.0);

    /** One scenario: the champion on autopilot against a ragdoll (still or walking), with an ally in the 2 x 2. */
    private Result run(String name, Map<String, Object> kit, String behavior, boolean duo) {
        List<Arena.Input> inputs = new ArrayList<>();
        inputs.add(champion(name, kit));
        inputs.add(ragdoll("Boneco", 1, 1450, 0, behavior, duo ? 150 : 0));
        if (duo) {
            Arena.Input ally = ragdoll("Aliado", 0, 900, 120, "parado", 0);
            ally.f.total.put(Stats.MAX_HEALTH, 4000.0);
            inputs.add(ally);
            inputs.add(ragdoll("Boneco 2", 1, 1500, 160, "ataca", 150));
        }
        return new Arena(catalog, map).run(inputs, List.of(), SECONDS);
    }

    /** The champion of the scenarios: level 15, max ranks, the scenario's stats, at x = 1000. */
    private static Arena.Input champion(String name, Map<String, Object> kit) {
        Fighter f = new Fighter();
        f.name = name + " (prova de vida)";
        f.champion = name;
        f.team = 0;
        f.level = LEVEL;
        f.minute = 18;
        for (Map<String, Double> m : List.of(f.total, f.base)) {
            m.putAll(SCENARIO_STATS);
        }
        f.total.put(Stats.ABILITY_HASTE, 20.0);
        f.total.put("% Attack Speed", 30.0);
        f.ranks = MAX_RANKS.clone();
        Arena.Input in = new Arena.Input();
        in.f = f;
        in.build = name;
        in.kit = kit;
        in.x = 1000;
        in.y = 0;
        in.baseAttackSpeed = 0.63;
        return in;
    }

    /** A ragdoll without resistances (the damage read is the raw one), on a side. */
    private static Arena.Input ragdoll(String name, int team, double x, double y, String behavior, double attackDamage) {
        Dummy d = new Dummy();
        d.name = name;
        d.health = 50_000;
        d.armor = 0;
        d.magicResist = 0;
        d.behavior = behavior;
        d.attackDamage = attackDamage;
        d.spells = new ArrayList<>();
        Arena.Input in = ComboBench.dummyInput(d);
        in.f.team = team;
        in.x = x;
        in.y = y;
        return in;
    }

    private static Cell cell(String mark, String why) {
        Cell c = new Cell();
        c.mark = mark;
        c.why = why;
        return c;
    }

    /** The mark as the matrix shows it. */
    public static String symbol(String mark) {
        return OK.equals(mark) ? "✔" : WARN.equals(mark) ? "⚠" : "✖";
    }

    /** The 143 x 6 matrix in Markdown: a row per champion, the marks, and the reasons below the table. */
    public static String matrix(List<Row> rows) {
        return matrix(rows, Set.of());
    }

    /** The same, the user's flagged champions (🚩) first. */
    public static String matrix(List<Row> rows, Set<String> flagged) {
        List<Row> ordered = new ArrayList<>(rows);
        ordered.sort(java.util.Comparator.comparing((Row r) -> !flagged.contains(r.champion)));
        StringBuilder t = new StringBuilder("| campeão | qual. | AA | P | 1 | 2 | 3 | R |\n|---|---|---|---|---|---|---|---|\n");
        StringBuilder why = new StringBuilder();
        int[] count = new int[3];
        for (Row r : ordered) {
            t.append("| ").append(flagged.contains(r.champion) ? "🚩 " : "").append(r.champion).append(" | ")
                    .append(r.quality == null ? "" : r.quality);
            for (String p : PARTS) {
                Cell c = r.cells.get(p);
                t.append(" | ").append(symbol(c.mark));
                count[OK.equals(c.mark) ? 0 : WARN.equals(c.mark) ? 1 : 2]++;
                if (c.why != null && !OK.equals(c.mark)) {
                    why.append("- ").append(r.champion).append(" ").append(p).append(": ").append(symbol(c.mark)).append(' ')
                            .append(c.why).append('\n');
                }
            }
            t.append(" |\n");
        }
        return String.format("✔ %d · ⚠ %d · ✖ %d%n%n", count[0], count[1], count[2]) + t + "\n**Motivos:**\n\n" + why;
    }
}
