package com.ornnplanner.arena;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Data of an orchestrated matchup (arena): the scenario a user writes, and what a run gives back. Plain
 * DTOs, exposed as JSON and stored as JSON (arena_scenario.data).
 */
public final class ArenaModel {
    private ArenaModel() {
    }

    /** A champion in the scenario: a saved build at a game minute, its side and where it starts. */
    public static class Slot {
        /** 0 = blue, 1 = red. */
        public int team;
        public Long buildId;
        /** Game minute of the build (null = its end of match, else its last purchase). */
        public Double minute;
        /** Permanent stacks of the sheet's `acumulos_permanentes` (Nasus, Sion); null = estimated by the minute. */
        public Double permanentStacks;
        /** Start position (null = next to its side's Nexus). */
        public Double x;
        public Double y;
        /** Enemy it focuses when nothing else is ordered: index in the scenario's fighters (null = the nearest). */
        public Integer target;
        /** Uses its abilities on its own when the timeline does not say otherwise (in priority order). */
        public boolean autoAbilities = true;
        public List<String> priority = new ArrayList<>(List.of("R", "3", "1", "2"));
        /**
         * What decides when the timeline gives no order: script (null too: chase, attack, abilities in priority) or
         * tactical (also dodges, retreats, kites, recasts and uses actives and spells).
         */
        public String brain;
        /**
         * Rodada 28: the game plan above the brain (planos_<patch>.yml: trocar_recuar, cutucar_janela, entrar_janela,
         * troca_longa, segurar); null = none. Only a brain with a policy follows it (the script does not).
         */
        public String plan;
        /** Rodada 28: the posture asked of a trained AI (one of {@code Observation.STYLES}); null = its default. */
        public String style;
        /** Rodada 28: measure how it delivers its damage ({@code FighterStats.delivery}). */
        public boolean delivery;
        /**
         * Rodada 28, part 6: a guide of the build's champion: read against the other side's champions (the lane opponent
         * is the one in the same place on its side, else the first), its order, page and spells replace the build's; with
         * no plan asked, the page's plan (the likeliest style with that keystone). Null = the build as it is.
         */
        public Long guideId;
        /** Rodada 34, part 7: the exit of the guide to use, by id (null = the guide picks by the match: its best exit). */
        public String guideExit;
        /** Rodada 35: the player's level (niveis_ia_<patch>.yml; null = no limitation, the fight of today). */
        public String skill;
        /** Rodada 35: the seed of the level's draws (each fighter gets its own from it and its place). */
        public long skillSeed = 1;
        /** Second at which a delayed status turns on (source -> s), instead of its own conditions. */
        public Map<String, Double> activations = new LinkedHashMap<>();
        /**
         * Takes the target its side's plan picks ({@link Scenario#teams}); false = its fixed {@link #target} or the
         * nearest enemy, as before team plans. Ignored when the scenario has no plans.
         */
        public boolean followTeam = true;
        /** A ragdoll instead of a build ({@link #buildId} is then ignored). */
        public Dummy dummy;
        /** Items of the build left out (the lab's value of each item); null = none. */
        public java.util.Set<Long> excludeItems;
        /** A moment of a whole match: only the first steps of the build, at this level, with this share of its health. */
        public Integer matchSteps;
        public Integer matchLevel;
        public Double startHealth;
        /**
         * A build that is not saved (the planner's draft, or Admin › Fichas' champion with no items), used instead of
         * {@link #buildId}: read from a request, never written back (so it is never stored with a scenario).
         */
        @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
        public com.ornnplanner.repo.BuildRepository.Build build;
        /**
         * Items of the build held as other items (original id -> a synthetic item: only its flat stats, or the same gold
         * in pure stats), for the effectiveness reports; never stored.
         */
        @JsonIgnore
        public Map<Long, com.ornnplanner.engine.Model.ItemDef> replaceItems;
        /** Items held differently (passives off, flat stats on top), for the measured value of a passive; never stored. */
        @JsonIgnore
        public Map<Long, com.ornnplanner.engine.Model.ItemEdit> edits;
        /** Rodada 16: hold exactly these items instead of the build's purchases (FighterBuilder.Combatant#holdItems). */
        @JsonIgnore
        public List<Long> holdItems;
        /** Rodada 16: synthetic items of pure stats held on top. */
        @JsonIgnore
        public List<com.ornnplanner.engine.Model.ItemDef> extraItems;
    }

    /**
     * A generic ability pulse of a ragdoll (the attackers and allies of the effectiveness tests): every {@code every}
     * seconds, once its target is within {@code range}, it deals {@code base + ad x AD + ap x AP} of {@code type} to the
     * enemy it faces, or gives that much shield / heal to the ally with the lowest health (itself included).
     */
    public static class Pulse {
        public String name = "Habilidade";
        /** dano | escudo | cura */
        public String kind = "dano";
        /** fisico | magico | verdadeiro */
        public String type = "magico";
        public double base;
        public double ad;
        public double ap;
        public double every = 6;
        public double range = 600;
        /** Seconds a shield lasts, or a control. */
        public double duration = 2.5;
        /**
         * Rodada 14: the control it lands on the target with the hit (null = none): atordoamento | arremesso | lentidao,
         * for {@link #duration} s; a slow cuts {@link #slow} (0..1) of the move speed. Kind "controle" lands it with no damage.
         */
        public String control;
        public double slow = 0.3;
        /** Rodada 15, finishers: extra damage of this share of the target's missing health. */
        public double missingHealth;
        /** Rodada 15: extra damage of this share of the target's max health. */
        public double maxHealth;
        /** Rodada 15, finishers: the hit executes a target left below this share of its max health (0 = never). */
        public double executeBelow;

        public Pulse copy() {
            Pulse p = new Pulse();
            p.name = name;
            p.kind = kind;
            p.type = type;
            p.base = base;
            p.ad = ad;
            p.ap = ap;
            p.every = every;
            p.range = range;
            p.duration = duration;
            p.control = control;
            p.slow = slow;
            p.missingHealth = missingHealth;
            p.maxHealth = maxHealth;
            p.executeBelow = executeBelow;
            return p;
        }
    }

    /**
     * The ragdoll of the lab (the planner's "Boneco de pano" unit): its stats, how it moves, the build it may wear
     * (items and runes of a saved build, at a minute) and, optionally, the on-hit effects of those items applied to the
     * champion it faces, as if it hit every few seconds or already at their most stacks.
     */
    public static class Dummy {
        public Long id;
        public String name;
        public double health = 10000;
        public double armor = 100;
        public double magicResist = 100;
        public double radius = 80;
        public double moveSpeed = 350;
        /**
         * parado | anda (side to side) | foge (away from its attacker) | reage (Flash / Cleanse by the tactical rules) |
         * ataca (walks to the champion and hits it with a basic attack every second)
         */
        public String behavior = "parado";
        /** A saved build whose items and runes it wears (null = none), at this minute (null = the build's end). */
        public Long wearBuildId;
        public Double wearMinute;
        /** Spells it may use when it reacts (Flash, Purificar...). */
        public List<String> spells = new ArrayList<>(List.of("Flash", "Purificar"));
        /** Applies the on-hit effects of the items it wears (shred, Grievous Wounds, shield cut) to the champion it faces. */
        public boolean appliesEffects;
        /** Every this many seconds (as if it hit), or at their most stacks from the start. */
        public double hitEvery = 1;
        public boolean atMax;
        /** Attack Damage of its basic attacks (behavior "ataca": one attack per second, so "in combat" effects start). */
        public double attackDamage;
        /**
         * Role of an effectiveness test ragdoll (atirador, mago, lutador, assassino, tanque, suporte): it decides only its
         * damage pattern and position, never a champion. Null = the lab's ragdoll.
         */
        public String role;
        /** Other stats it holds on top (Ability Power, % Critical Rate, penetrations, % Lifesteal...): stat -> value. */
        public Map<String, Double> stats = new LinkedHashMap<>();
        /** Shop items it wears (catalog ids), with their stats and fight effects, as a champion would. */
        public List<Long> items = new ArrayList<>();
        /** Its attacks per second before the items' attack speed (null = 1 for "ataca", as before). */
        public Double attackSpeed;
        /** Its attack range (null = 0: melee, as before). */
        public Double attackRange;
        /** Its generic ability pulses (damage to the enemy, or shield / heal to an ally). */
        public List<Pulse> pulses = new ArrayList<>();
        /**
         * Never dies (holds at 1 health): the attackers of the effectiveness tests, so the fight lasts until the build
         * tested dies; its health still counts for whatever reads the target's health.
         */
        public boolean immortal;
        /**
         * Rodada 15: no one can target it (attacks, abilities, controls, on-hit effects): the durability tests' attackers,
         * which only measure how much the build takes. Without it, a build fed on them (lifesteal, healing by the target's
         * max health) as on an endless lifebar.
         */
        public boolean untargetable;
        /**
         * Growing resistances (an offensive effectiveness target): armor and magic resist go from their values to this
         * one over {@link #growSeconds} from its first second in combat, and stay (null = fixed).
         */
        public Double growTo;
        public double growSeconds = 5;
        /** Dashes once every this many seconds (0 = never), {@link #dashDistance} units in a direction drawn by {@link #seed}. */
        public double dashEvery;
        public double dashDistance = 300;
        public long seed = 1;

        /** Presets: the ragdolls of the lab's first screen. */
        public static List<Dummy> presets() {
            List<Dummy> out = new ArrayList<>();
            out.add(preset("Tanque 100/100", 10000, 100, 100));
            out.add(preset("Mago 40/40", 10000, 40, 40));
            out.add(preset("Atirador 30/30", 2500, 30, 30));
            return out;
        }

        private static Dummy preset(String name, double hp, double armor, double mr) {
            Dummy d = new Dummy();
            d.name = name;
            d.health = hp;
            d.armor = armor;
            d.magicResist = mr;
            return d;
        }

        public Dummy copy(String behavior) {
            Dummy d = new Dummy();
            d.id = id;
            d.name = name;
            d.health = health;
            d.armor = armor;
            d.magicResist = magicResist;
            d.radius = radius;
            d.moveSpeed = moveSpeed;
            d.behavior = behavior;
            d.wearBuildId = wearBuildId;
            d.wearMinute = wearMinute;
            d.spells = new ArrayList<>(spells);
            d.appliesEffects = appliesEffects;
            d.hitEvery = hitEvery;
            d.atMax = atMax;
            d.attackDamage = attackDamage;
            d.role = role;
            d.stats = new LinkedHashMap<>(stats == null ? Map.of() : stats);
            d.items = new ArrayList<>(items == null ? List.of() : items);
            d.attackSpeed = attackSpeed;
            d.attackRange = attackRange;
            d.immortal = immortal;
            d.untargetable = untargetable;
            d.growTo = growTo;
            d.growSeconds = growSeconds;
            d.dashEvery = dashEvery;
            d.dashDistance = dashDistance;
            d.seed = seed;
            d.pulses = new ArrayList<>();
            for (Pulse p : pulses == null ? List.<Pulse>of() : pulses) {
                d.pulses.add(p.copy());
            }
            return d;
        }
    }

    /** How a side picks its targets, shared by every champion of the side that follows it. */
    public static class TeamPlan {
        public static final List<String> FOCUS = List.of("nearest", "lowest_hp", "lowest_effective_hp", "most_damage", "order");

        /** nearest | lowest_hp | lowest_effective_hp | most_damage | order */
        public String focus = "nearest";
        /** Priority of the enemies (fighter indexes): what "order" follows, and the tie-break of the other criteria. */
        public List<Integer> order = new ArrayList<>();
        /** Everyone attacks the side's one target (true), or each applies the criterion from where it stands (false). */
        public boolean shared = true;
        /** Switches to another enemy in reach that is below this fraction of its health (null = never). */
        public Double switchBelow = 0.25;
        /** Does not stack crowd control: waits until an ally's control on the target is about to end before its own. */
        public boolean chainCc = false;
    }

    /** One order of the timeline. */
    public static class Action {
        /** Index of the fighter in the scenario. */
        public int fighter;
        /** Second of the fight it is given. */
        public double time;
        /**
         * ability (slot 1, 2, 3, R) | recast (the ability's second cast) | item (active of an item: `name`) | spell
         * (summoner spell: `name`) | move (to x, y) | attack (focus the target) | stop (hold still).
         */
        public String type;
        public String slot;
        public String name;
        /** Target fighter (index), or a point. */
        public Integer target;
        public Double x;
        public Double y;
        /** K'Sante's Path Maker: seconds charged. */
        public Double charge;
    }

    public static class Scenario {
        /**
         * Rodada 31, part 3: the precautionary, peel and speed uses of heals and shields for allies (null = on; false =
         * only by the damage already taken, as in Rodada 25).
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Boolean precaution;
        public Long id;
        public String name;
        public String note;
        public List<Slot> fighters = new ArrayList<>();
        public List<Action> actions = new ArrayList<>();
        /** Time limit of the run (s). */
        public double duration = 60;
        /**
         * Plan of each side (blue, red). Null = no plans, as in scenarios saved before them: each champion picks its
         * own target (its fixed one, else the nearest).
         */
        public TeamPlan[] teams;
        /** A side's safe zone at its end of the lane (tower or fountain), or null: nowhere to run. */
        public SafeZone safeZone;
        /** The full map ("Summoner's Rift"); null = the single lane, as every scenario saved before it. */
        public RiftOptions rift;
        /** What each side (blue, red) starts with from the objectives; null = nothing. */
        public ObjectiveBuffs[] objectives;
    }

    /** A fight on the full map: what is on it, and the minute of the match it starts at. */
    public static class RiftOptions {
        public double minute = 10;
        public boolean minions = true;
        public boolean towers = true;
        public boolean jungle = false;
        public boolean plants = true;
        public boolean objectives = true;
        /** Bushes hide; off = everyone sees everyone. */
        public boolean vision = true;
        /** Element of the first drake (infernal, montanha, oceano): the others follow in the order of the rules. */
        public String dragon;
        /** The order of the drakes (the first one is the soul's); null = {@code dragon}, or drawn by {@code dragonSeed}. */
        public List<String> dragons;
        public Long dragonSeed;
        /** The blue side goes for this objective (barao, dragao) while it lives; null = it fights the champions. */
        public String takes;
        /** Structures that fell before this moment (their indexes on the map's list); only those near the fight are put on it. */
        public List<Integer> fallen;
        /** Only towers within this far of the fight's point (a match's fight), around these: {x, y, radius}. */
        public double[] around;
    }

    /** Buffs of objectives: drake stacks by element, the soul, the Elder and the Hand of Baron. */
    public static class ObjectiveBuffs {
        public Map<String, Integer> dragons = new LinkedHashMap<>();
        public String soul;
        public boolean elder;
        public boolean baron;
        /** Rodada 21.a: stacks of Baron's erosion (the planner's reading in the pit; the map's fights make their own). */
        public int erosion;
    }

    /**
     * Where one side is safe: the stretch of the lane from its end (its Nexus) as deep as {@link #depth}. A champion of
     * that side who gets there alive has escaped (it leaves the fight); enemies inside take {@link #damagePerSecond}
     * (a tower), or nothing when it is 0 (only "arrived = escaped").
     */
    public static class SafeZone {
        /** The side it protects (0 = blue, at x = 0; 1 = red, at the far end). */
        public int team;
        public double depth = 1200;
        public double damagePerSecond = 0;
    }

    // ------------------------------------------------------------------ combos

    /** A fact of the observation compared with a value: {@code alvo.controle_restante > 0.3} (see ai.Facts). */
    public static class Condition {
        public String fact;
        /** &lt; | &lt;= | &gt; | &gt;= | == | != */
        public String op = ">";
        public double value;

        public Condition() {
        }

        public Condition(String fact, String op, double value) {
            this.fact = fact;
            this.op = op;
            this.value = value;
        }

        @Override
        public String toString() {
            return fact + " " + op + " " + value;
        }
    }

    /**
     * One step of a combo: an action, and optionally a wait before it until an event of the fight (relative to the
     * event, never to the clock). A move step moves until its event instead.
     */
    public static class ComboStep {
        /** habilidade:S | reconjurar:S | ativo:&lt;name&gt; | atacar | mover:alvo | mover:longe | esperar */
        public String action;
        /**
         * Wait until (before the action): alvo_pousa (the target's knock-up ends in at most delta), alvo_no_chao (on the
         * ground for delta), marca_aplicada, reconjuracao_acertaria / acertaria (the recast / the cast of the step's
         * slot, or {@link #slot}, would hit by the prediction), controle_restante (at most delta), ataque_pronto, tempo
         * (delta seconds). Null = no wait.
         */
        public String until;
        /** The Δ of the wait (s). */
        public double delta;
        /** Calibratable Δ: the search may move it within these bounds. */
        public Double deltaMin;
        public Double deltaMax;
        /** The longest wait (s); then the step goes on anyway. */
        public double max = 2;
        /** The slot a recast wait looks at (null = the step's own). */
        public String slot;

        public ComboStep() {
        }

        public ComboStep(String action) {
            this.action = action;
        }

        public ComboStep(String action, String until, double delta) {
            this.action = action;
            this.until = until;
            this.delta = delta;
        }

        public boolean calibratable() {
            return deltaMin != null && deltaMax != null && deltaMax > deltaMin;
        }

        @Override
        public String toString() {
            return (until == null ? "" : "até " + until + (delta != 0 ? (delta > 0 ? " +" : " ") + delta : "") + " → ") + action;
        }
    }

    /** A combo of a champion: steps, when it may start, when it stops, and how it scored on the bench. */
    public static class Combo {
        public Long id;
        public String champion;
        public String name;
        /** descoberto (found by the search) | manual (typed by the user) */
        public String origin = "manual";
        public boolean active = true;
        /** Score on the bench (higher is better); orders the combos the AI may use. */
        public Double score;
        /** Build and minute it was found for (search), or null. */
        public String build;
        public Long buildId;
        public Double minute;
        public List<ComboStep> steps = new ArrayList<>();
        /** All must hold to start (facts of the observation). */
        public List<Condition> start = new ArrayList<>();
        /** Any of them stops it. */
        public List<Condition> abort = new ArrayList<>();
        /** The longest it may run (s). */
        public double maxTime = 6;
        /** Bench numbers of the last measure (damage, control, marks...). */
        public Map<String, Object> metrics = new LinkedHashMap<>();
        public String note;
        public String createdAt;
        public String updatedAt;
    }

    /**
     * A guideline of the user for a champion: when every condition holds (facts of the observation), prefer / avoid
     * (points on the action's score, {@link #strength}), force (obrigar: chosen when valid) or forbid (proibir: masked)
     * an action. Forbid comes first, then force, then the scores.
     */
    public static class Guideline {
        public String id;
        public List<Condition> when = new ArrayList<>();
        /** preferir | evitar | obrigar | proibir */
        public String effect = "preferir";
        /**
         * habilidade:S | reconjurar:S | atacar | kite | recuar | desviar | flash_fuga | parado | combo:N (1..) |
         * ativo:&lt;name&gt; (all on the current target).
         */
        public String action;
        public double strength = 1;
        /** Training only: points each time it is followed (null = none). */
        public Double reward;
        public String note;
    }

    /** A combo run in a fight: when, how it ended, and its steps. */
    public static class ComboReport {
        public int fighter;
        public String combo;
        public double start;
        public Double end;
        /** done | aborted */
        public String outcome;
        public String reason;
        public List<Event> steps = new ArrayList<>();
        /**
         * What could be done when it ended (what a combo search may append): ready slots (pronto:S), open or coming
         * recasts (reconjurar:S), seconds to the next attack, the target's knock-up / control / mark left.
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> snapshot = new LinkedHashMap<>();
    }

    // ------------------------------------------------------------------ results

    /** A champion in a frame. */
    public static class UnitFrame {
        public double x;
        public double y;
        /** Seconds left in the air, stunned; the slow on it (share): the screen draws them on the champion. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double airLeft;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double stunLeft;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double slow;
        public double hp;
        public double maxHp;
        public double shield;
        /** Short state: idle, move, attack, cast:<slot>, channel:<slot>, dash, stun, air, stasis, dead. */
        public String state;
        public boolean invisible;
        public Double resource;
        /** Seconds left of each cooldown (1, 2, 3, R, items with an active, spells); 0 = ready. */
        public Map<String, Double> cooldowns = new LinkedHashMap<>();
        /** Charges of abilities that keep them (Rumble's harpoons). */
        public Map<String, Integer> charges;
        /** Gold earned in the match (full map only). */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double gold;
        /** Active buffs / debuffs (names). */
        public List<String> marks = new ArrayList<>();
    }

    /** Anything that is not a champion: projectiles, areas, fields, pillars, the elemental. */
    public static class Shape {
        public String id;
        /** circle | rect | cone | line | zone (the outline in {@link #rings}) */
        public String kind;
        public int team;
        /** What it is, shown on hover: "Ruptura Vulcânica (Ornn)", "Pilar de magma"... */
        public String label;
        public double x;
        public double y;
        public Double radius;
        public Double length;
        public Double width;
        /** Direction in radians (rect, cone, line). */
        public Double angle;
        public Double arc;
        /** Zone of the ability (0 = the first of the sheet): zones are told apart on the map. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Integer zone;
        /** The outline in world points: one ring, or two for a form with a hole (the second one is the hole). */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public List<double[][]> rings;
        /** Unit of the full map: what it is, and its health. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public String role;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double hp;
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double maxHp;
        /**
         * What hits (Rodada 10): ataque (a basic attack: a ranged one's missile, a melee one's short segment), avanco (the
         * band of a dash that deals damage), deslocamento (a dash without damage, drawn fainter), contato (what hits on
         * touch while it is active).
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public String hit;
        /** A basic attack's critical share (0 to 1): the screen highlights it. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double crit;
        /** A tower's or Nexus' attack range: the screen draws it on hover, on touch and with a champion inside. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Double reach;
        /** Plates still on a tower. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Integer plates;
    }

    public static class Frame {
        public double t;
        public List<UnitFrame> units = new ArrayList<>();
        public List<Shape> shapes = new ArrayList<>();
    }

    public static class Event {
        public double t;
        public Integer fighter;
        public String text;

        public Event() {
        }

        public Event(double t, Integer fighter, String text) {
            this.t = t;
            this.fighter = fighter;
            this.text = text;
        }
    }

    /** Totals of a fighter over the run. */
    public static class FighterStats {
        public int index;
        public int team;
        public String name;
        public String champion;
        public String build;
        public int level;
        public double minute;
        public double maxHealth;
        public double health;
        public double dealt;
        public double taken;
        /** Damage that reached it before resistances and damage reduction (amplified, before shields): the raw hits. */
        public double rawTaken;
        public double mitigated;
        public double shieldAbsorbed;
        public double healed;
        public double healLost;
        /** Healing that found the health already full: what it could still have taken. */
        public double healOver;
        /**
         * Rodada 25: the healing and shields it gave, by who got them (the game's "Cura e escudo" counts the giver;
         * {@link #healed} and {@link #shieldAbsorbed} above count the one who got them). Descriptive: no fight reads it.
         */
        public Care care = new Care();
        public Double deathTime;
        /**
         * Seconds out of the fight in Guardian Angel's stasis (null = it never revived): the readings of how long it
         * lasted leave them out, since in that time it holds no damage for anyone (Rodada 14).
         */
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        public Double outOfFight;
        /** Rodada 15: its health at each whole second (only when its input asks, {@code Arena.Input.healthTrail}). */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public List<Double> healthTrail;

        /** Rodada 25: healing and shields credited to who gave them (effective healing, no overheal). */
        public static class Care {
            /** Healing on itself (life steal, regeneration, its own abilities and items). */
            public double healSelf;
            /** Healing that reached an ally. */
            public double healAllies;
            /** Damage its own shields absorbed on itself. */
            public double shieldSelf;
            /** Damage its shields absorbed on allies. */
            public double shieldAllies;
            /** Shield it put on itself / on allies (the value given, absorbed or not). */
            public double shieldGivenSelf;
            public double shieldGivenAllies;
            /** Rodada 25, part 2: healing it gave (to itself or allies) over full health, wasted. */
            public double healWasted;
            /**
             * Rodada 31, part 2: the same by source (item, rune, ability, without the owner's prefix): "cura" (effective),
             * "escudo_concedido" (given, absorbed or not) and "escudo_absorvido".
             */
            public Map<String, Map<String, Double>> bySource = new LinkedHashMap<>();
            /**
             * Rodada 31, part 3: the shield it gave by why the brain cast it (dano, perigo, peel, velocidade) and the casts
             * of each reason ("casts:perigo"); an item's ally shield goes under "item".
             */
            public Map<String, Double> byReason = new LinkedHashMap<>();

            public void add(String source, String what, double v) {
                if (v > 0 && source != null) {
                    int bar = source.indexOf('|');
                    bySource.computeIfAbsent(bar >= 0 ? source.substring(bar + 1) : source, k -> new LinkedHashMap<>())
                            .merge(what, v, Double::sum);
                }
            }
        }
        /** Rodada 28, part 8: what its guide read ("condition: sim / não", the pre-match line); null without a guide. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public String guide;
        /** Rodada 28: its game plan (null = none) and each window it opened: {de, ate, abriu, fechou, gasto}. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public String plan;
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Map<String, Object>> planWindows = new ArrayList<>();
        /**
         * Rodada 28: how it delivered its damage to enemy champions (only when its input asks, {@code Arena.Input.delivery}):
         * by kind, from out of their reach, the best 3 s, after the first 5 s, trades, time in melee, dashes in and out.
         */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Map<String, Double> delivery;
        /** Where it ended the fight. */
        public double endX;
        public double endY;
        /** Gold and experience earned on the full map. */
        public double goldEarned;
        public double xpEarned;
        /** When it reached its side's safe zone alive (null = never). */
        public Double escapedAt;
        public Map<String, Double> damageBySource = new LinkedHashMap<>();
        /** Item actives and summoner spells it can use (name -> cooldown, s). */
        public Map<String, Double> actives = new LinkedHashMap<>();
        /** What the arena knows of the champion's abilities (kit sheet, or read from the game's text). */
        public List<Map<String, Object>> abilities = new ArrayList<>();
        public List<String> notes = new ArrayList<>();
        /** Structured events of the fight, counted by key (see {@link ArenaEvents}); never change the fight. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> events = new LinkedHashMap<>();
        /** The events in words, for the report. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public String eventSummary;
        /** Damage dealt by type after resistances (fisico, magico, verdadeiro). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> damageByType = new LinkedHashMap<>();
        /** Rodada 25, part 3: damage dealt to each enemy champion (by its name): who hit whom. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> dealtTo = new LinkedHashMap<>();
        /** Damage dealt by how it got there: reflexo (thorns), aura_queimadura (auras, burns), golpes (attacks, abilities, procs). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> dealtByKind = new LinkedHashMap<>();
        /** Spans [from, to] (s) it spent immobilized (stun, knock-up, displacement). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<double[]> controlSpans = new ArrayList<>();
        /** Its stats as the fight starts (health, resistances, damage, penetration), by the fight's own rules. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> startStats = new LinkedHashMap<>();
        /** Its shields as the fight starts (any, magic, physical). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> startShields = new LinkedHashMap<>();
        /** Items of its build in slot order ({name, id}), its runes (keystone first) and spells, for the report. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Map<String, Object>> items = new ArrayList<>();
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<String> runes = new ArrayList<>();
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<String> spells = new ArrayList<>();
        /** Damage dealt by source and type after resistances (source -> fisico | magico | verdadeiro -> damage). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Map<String, Double>> damageBySourceType = new LinkedHashMap<>();
        /**
         * What each item and rune effect is worth as the fight starts ({source, text, value, type}; only with
         * {@code Arena.withEffectValues}): the planner's view of the passives.
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Map<String, Object>> effectValues = new ArrayList<>();
        /**
         * The champion's abilities read with its stats as the fight starts, by the fight's own sheet formulas
         * ({@code Arena.withAbilityValues}): the planner's "Campeão: passiva e habilidades".
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Map<String, Object>> abilityValues = new ArrayList<>();
        /** Second of each activation of its runes and items, by source (all parts of one activation count once). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, List<Double>> procTimes = new LinkedHashMap<>();
        /** Seconds left of each ability's cooldown at the end (0 = ready). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> cooldownsLeft = new LinkedHashMap<>();
        /** Each use of an ability, item active or spell and what it did (only with frames, for the cooldown card). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Use> uses = new ArrayList<>();
        /**
         * Its effective stats over the fight (frames only), written only when they change: the first point has them all,
         * the next ones only what changed. Keys: {@link #TRACKED}.
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<StatPoint> statTrack = new ArrayList<>();
        /** When each conditional effect (planner effects, delayed stats, forms) turned on and off (frames only). */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Toggle> toggles = new ArrayList<>();
        /** The planner's sheet at the minute with every fight-decided conditional on / off, in the keys of statTrack. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> sheetOn = new LinkedHashMap<>();
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> sheetOff = new LinkedHashMap<>();
    }

    /**
     * Stats followed over the fight: max health, armor, magic resist, attack damage, ability power, attacks per second,
     * move speed (slows and speed-ups included), shield left and damage reduction (0..1) on now.
     */
    public static final List<String> TRACKED = List.of("Max Health", "Armor", "Magic Resistance", "Attack Damage",
            "Ability Power", "attackSpeed", "moveSpeed", "shield", "damageReduction");

    /** Stats at a second of the fight: all of them in the first point, then only the ones that changed. */
    public static class StatPoint {
        public double t;
        public Map<String, Double> v = new LinkedHashMap<>();
    }

    /** A conditional effect turning on or off. */
    public static class Toggle {
        public double t;
        public String source;
        public boolean on;

        public Toggle() {
        }

        public Toggle(double t, String source, boolean on) {
            this.t = t;
            this.source = source;
            this.on = on;
        }
    }

    /** One use of an ability (key "1", "2", "3", "R"), item active or spell (its name), and what it did. */
    public static class Use {
        public double t;
        public String key;
        public String name;
        /** Damage dealt after resistances, in total and by target champion. */
        public double damage;
        public Map<String, Double> targets = new LinkedHashMap<>();
        /** Immobilizes applied ("atordoamento 1,00s em Rumble"). */
        public List<String> cc = new ArrayList<>();
        /** Shield given (on the user or allies). */
        public double shield;
        /** Rodada 21.d: health healed (on the user or allies) and the effects it applied, counted by kind (controle,
         * lentidao, invocacao, proprio), for the sheets' proof of life. */
        public double heal;
        /** Rodada 25, part 2: heal and shield it gave to allies other than the user (the proof of life's 2 x 1). */
        @JsonInclude(JsonInclude.Include.NON_DEFAULT)
        public double allyCare;
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Double> applied = new LinkedHashMap<>();
        /** Targets hit by each zone of the ability. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public Map<String, Integer> zones = new LinkedHashMap<>();
    }

    /**
     * The same fight without one item of one champion (the item's stats, effects and triggers out): what the item was
     * worth in that fight. The deltas are the fight with the item minus this.
     */
    public static class ItemValue {
        public int fighter;
        public String item;
        public Long itemId;
        /** Winner of the fight without the item (0, 1, -1 = none). */
        public int winner;
        public double duration;
        /** Damage the champion dealt, seconds it stayed alive, and health left of its side and of the other. */
        public double dealt;
        public double alive;
        public double teamHealth;
        public double enemyHealth;
    }

    /** A conditional effect of the planner in the run: when it counts, and what it did. */
    public static class TriggerReport {
        public int fighter;
        public String key;
        public String source;
        public String effect;
        /** item | loja | runa | campeao */
        public String kind;
        /** The trigger ("quando"), "fixo" when set by hand, "estatico" / "modelado" / "nunca". */
        public String mode;
        /** How the arena counts it, in words. */
        public String how;
        /** The build's own switch for it (what the planner counts). */
        public boolean buildOn;
        public int activations;
        public Double first;
        public double activeSeconds;
        /** Shields it gave and health it restored. */
        public double shield;
        public double healed;
        /** What it adds when on (stats; shields / heals as effective stats). */
        public Map<String, Double> delta = new LinkedHashMap<>();
    }

    public static class Result {
        /** 0, 1, or -1 when both sides still stand at the time limit. */
        public int winner = -1;
        public double duration;
        public double frameEvery;
        public List<FighterStats> fighters = new ArrayList<>();
        public List<Frame> frames = new ArrayList<>();
        public List<Event> events = new ArrayList<>();
        /** Static terrain (map walls) for drawing. */
        public List<Shape> terrain = new ArrayList<>();
        /** The full map's drawing (walls, bushes, lanes...); null on the single lane. */
        @JsonInclude(JsonInclude.Include.NON_NULL)
        public Map<String, Object> world;
        public double mapLength;
        public double mapWidth;
        /** Orders of the timeline that could not be done (not ready, dead, out of range...), with why. */
        public List<Event> skipped = new ArrayList<>();
        /** What each item, rune, ability and spell did (same ledger as the quick matchup). */
        public List<com.ornnplanner.arena.fight.Ledger> ledger = new ArrayList<>();
        /** Every conditional effect of the builds (items, shop lines, runes, champion) and how it went. */
        public List<TriggerReport> triggers = new ArrayList<>();
        /**
         * Casts, recasts, actives and spells a policy (tactical or learned) chose and did, as orders of the timeline:
         * the fight can be turned into an editable timeline.
         */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Action> policyOrders = new ArrayList<>();
        /** One mark per basic attack that landed, for the time strip: {t, fighter, critical share}. Computed once per run. */
        public List<double[]> attackMarks = new ArrayList<>();
        /** What a learned policy chose, each time its choice changed, with its three best scores. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<Event> decisions = new ArrayList<>();
        /** Combos run, with their steps and how each ended. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<ComboReport> combos = new ArrayList<>();
        /** What the automatic brain picked for each slot that has it, and why. */
        @JsonInclude(JsonInclude.Include.NON_EMPTY)
        public List<AutoBrain.Choice> brainChoices = new ArrayList<>();
    }
}
