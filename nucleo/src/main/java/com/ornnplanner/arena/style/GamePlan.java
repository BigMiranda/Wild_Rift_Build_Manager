package com.ornnplanner.arena.style;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Rodada 28: a game plan resolved for one fighter, the layer of the brain above the posture. The posture says how much
 * to risk; the plan says when to go in and when to leave ({@code planos_<patch>.yml}). The arena opens and closes the
 * plan's window from the resource read here (the sheet's {@code recurso_de_troca} and {@code escudo_passivo}, the
 * keystone's {@code janela}, the abilities); nothing here names a champion, item or rune.
 *
 * <p>Pure: built once per fighter, read by the arena on every decision.
 */
public final class GamePlan {

    public static final String TRADE = "troca";
    public static final String POKE = "cutucada";
    public static final String COMBO = "combo";
    public static final String NONE = "nenhum";
    public static final String REACH = "alcance";
    /** Rodada 34, part 3: waits for the opponent to spend its key resource and goes in while it is on cooldown. */
    public static final String PUNISH = "punir";

    public static final String FROM_SHIELD = "escudo_passiva";
    public static final String FROM_RUNE = "runa";
    public static final String FROM_ABILITY = "habilidade";

    public String key;
    public String name;
    /** troca | cutucada | combo | nenhum | alcance. */
    public String resource = NONE;
    public double tradeShort = 1;
    public double windowMax = 4;
    public double backMin = 1.5;
    public double backMargin = 150;
    public double fightBackAfter = 2;
    public double healthThreshold = 0.25;
    public double answerMargin = 50;
    /** Cornered: the last blow is recent enough to count as pressure (s); the fight-back window closes this long unhit. */
    public double pressedWithin = 1.6;
    public double freeAfter = 2.5;
    /** The trade resource: escudo_passiva, runa or habilidade (for {@link #TRADE}). */
    public String tradeSource;
    /** The ability whose cooldown is the trade resource (habilidade), or null. */
    public String tradeSlot;
    /** The keystone with a window of this plan's kind (its readiness is the resource, or part of it), or null. */
    public String rune;
    /** The ability that pokes (for {@link #POKE}), or null. */
    public String pokeSlot;
    /** The damaging abilities of the combo (for {@link #COMBO}). */
    public List<String> comboSlots = new ArrayList<>();
    /** Keeps a resource reserve (only sheets with {@code recurso: {tipo: mana}}): the slots whose cost it keeps. */
    public List<String> reserveSlots = new ArrayList<>();
    /** Why the plan reads what it reads (for the report and the doc). */
    public List<String> notes = new ArrayList<>();
    /** Rodada 34, part 3 (punir): what counts as the opponent's key resource, in order (avanco, salto, feitico). */
    public List<String> punishKinds = new ArrayList<>();
    /** The summoner spell read as a key resource when the kinds name "feitico" (the seed's `feitico_alvo`). */
    public String punishSpell;

    /**
     * The plan {@code key} of the seed for a fighter with this sheet and keystone ({@code keystoneWindow} = the keystone's
     * {@code janela}, or null). Null when the seed has no such plan.
     */
    @SuppressWarnings("unchecked")
    public static GamePlan resolve(Map<String, Object> seed, String key, Map<String, Object> kit, String keystone, String keystoneWindow) {
        Map<String, Object> plans = map(seed.get("planos"));
        Map<String, Object> p = plans == null ? null : map(plans.get(key));
        if (p == null) {
            return null;
        }
        GamePlan g = new GamePlan();
        g.key = key;
        g.name = String.valueOf(p.getOrDefault("nome", key));
        g.resource = String.valueOf(p.getOrDefault("recurso", NONE));
        g.tradeShort = num(p.get("troca_curta"), g.tradeShort);
        g.windowMax = num(p.get("janela_max"), g.windowMax);
        g.backMin = num(p.get("recuo_min"), g.backMin);
        g.backMargin = num(p.get("margem_recuo"), g.backMargin);
        g.fightBackAfter = num(p.get("revida_apos"), g.fightBackAfter);
        g.healthThreshold = num(p.get("limiar_vida"), g.healthThreshold);
        g.answerMargin = num(p.get("responde"), g.answerMargin);
        Map<String, Object> cornered = map(seed.get("encurralado"));
        if (cornered != null) {
            g.pressedWithin = num(cornered.get("golpe_recente"), g.pressedWithin);
            g.freeAfter = num(cornered.get("saiu_apos"), g.freeAfter);
        }
        Map<String, Object> abilities = kit == null ? null : map(kit.get("habilidades"));
        switch (g.resource) {
            case TRADE: {
                String own = kit == null || kit.get("recurso_de_troca") == null ? null : String.valueOf(kit.get("recurso_de_troca"));
                if (TRADE.equals(keystoneWindow)) {
                    g.rune = keystone;
                }
                if (own != null && own.startsWith(FROM_ABILITY + ":")) {
                    g.tradeSource = FROM_ABILITY;
                    g.tradeSlot = own.substring(FROM_ABILITY.length() + 1);
                    g.notes.add("recurso de troca: a habilidade " + g.tradeSlot + " (ficha)");
                } else if (FROM_SHIELD.equals(own) && kit.get("escudo_passivo") != null) {
                    g.tradeSource = FROM_SHIELD;
                    g.notes.add("recurso de troca: o escudo da passiva (ficha)");
                } else if (g.rune != null) {
                    g.tradeSource = FROM_RUNE;
                    g.notes.add("recurso de troca: a runa " + g.rune);
                } else {
                    g.tradeSource = FROM_ABILITY;
                    g.tradeSlot = topDamage(abilities);
                    g.notes.add("recurso de troca: a recarga da habilidade de mais dano (" + g.tradeSlot + "), a ficha não diz outro");
                }
                if (g.rune != null && !FROM_RUNE.equals(g.tradeSource)) {
                    g.notes.add("a runa " + g.rune + " gasta também fecha a troca");
                }
                break;
            }
            case POKE: {
                if (POKE.equals(keystoneWindow)) {
                    g.rune = keystone;
                }
                g.pokeSlot = pokeSlot(seed, abilities);
                g.notes.add(g.pokeSlot == null ? "sem habilidade de cutucada na ficha" : "cutuca com a habilidade " + g.pokeSlot
                        + (g.rune != null ? " quando a runa " + g.rune + " está pronta" : ""));
                break;
            }
            case COMBO:
                g.comboSlots = damaging(abilities, true);
                break;
            case PUNISH: {
                Object kinds = p.get("alvo");
                if (kinds instanceof List) {
                    ((List<Object>) kinds).forEach(k -> g.punishKinds.add(String.valueOf(k)));
                }
                if (g.punishKinds.isEmpty()) {
                    g.punishKinds.add("avanco");
                }
                g.punishSpell = p.get("feitico_alvo") == null ? null : String.valueOf(p.get("feitico_alvo"));
                g.notes.add("espera o adversário gastar: " + String.join(", ", g.punishKinds)
                        + (g.punishSpell != null ? " (o feitiço: " + g.punishSpell + ")" : "") + "; sem nenhum, entra no alcance");
                break;
            }
            default:
                break;
        }
        Map<String, Object> res = kit == null ? null : map(kit.get("recurso"));
        if (POKE.equals(g.resource) && res != null && "mana".equals(res.get("tipo"))) {
            List<String> escape = new ArrayList<>();
            Map<String, Object> mob = map(kit.get("mobilidade"));
            if (mob != null) {
                mob.keySet().forEach(escape::add);
            }
            g.reserveSlots = escape.isEmpty() ? damaging(abilities, true) : escape;
            g.notes.add("reserva de mana: o custo de " + String.join(", ", g.reserveSlots));
        }
        return g;
    }

    /** The damaging non-ultimate ability with the highest damage at its top rank (the plan's default trade resource). */
    static String topDamage(Map<String, Object> abilities) {
        String best = "1";
        double top = -1;
        if (abilities == null) {
            return best;
        }
        for (String slot : List.of("1", "2", "3")) {
            Map<String, Object> ab = map(abilities.get(slot));
            Map<String, Object> d = ab == null ? null : map(ab.get("dano"));
            if (d == null) {
                continue;
            }
            double v = last(d.get("base"));
            if (v > top) {
                top = v;
                best = slot;
            }
        }
        return best;
    }

    /** The poking ability: the damaging one with the longest range from the seed's minimum, not an ultimate or a dash. */
    @SuppressWarnings("unchecked")
    static String pokeSlot(Map<String, Object> seed, Map<String, Object> abilities) {
        Map<String, Object> rule = map(seed.get("cutucada"));
        double min = rule == null ? 500 : num(rule.get("alcance_min"), 500);
        List<Object> out = rule == null || !(rule.get("formas_fora") instanceof List) ? List.of() : (List<Object>) rule.get("formas_fora");
        String best = null;
        double top = min - 1e-9;
        if (abilities == null) {
            return null;
        }
        for (String slot : List.of("1", "2", "3")) {
            Map<String, Object> ab = map(abilities.get(slot));
            if (ab == null || ab.get("dano") == null && ab.get("danos") == null || out.contains(String.valueOf(ab.get("forma")))) {
                continue;
            }
            double range = num(ab.get("alcance"), 0);
            if (range >= top) {
                top = range;
                best = slot;
            }
        }
        return best;
    }

    static List<String> damaging(Map<String, Object> abilities, boolean withUltimate) {
        List<String> out = new ArrayList<>();
        if (abilities == null) {
            return out;
        }
        for (String slot : withUltimate ? List.of("1", "2", "3", "R") : List.of("1", "2", "3")) {
            Map<String, Object> ab = map(abilities.get(slot));
            if (ab != null && (ab.get("dano") != null || ab.get("danos") != null)) {
                out.add(slot);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map ? (Map<String, Object>) o : null;
    }

    static double num(Object o, double fallback) {
        return o instanceof Number ? ((Number) o).doubleValue() : fallback;
    }

    @SuppressWarnings("unchecked")
    private static double last(Object o) {
        if (o instanceof List && !((List<Object>) o).isEmpty()) {
            return num(((List<Object>) o).get(((List<Object>) o).size() - 1), 0);
        }
        return num(o, 0);
    }
}
