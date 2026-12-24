package com.ornnplanner.arena.fight;

import com.ornnplanner.engine.LevelCurve;
import com.ornnplanner.engine.Stats;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Damage of a champion's abilities read from the game's texts (same reading as the frontend's abilityMath.js): the
 * first "N de Dano Físico/Mágico/Verdadeiro (formula)" of each ability, with the formula's numbers and ratios taken
 * from the rank table ("Dano base: 40, 80, 120, 160", "DdA: 25%, 30%...") and "Nx" after it as the number of hits.
 * Damage based on the target's current or missing health, or a formula the reader does not understand, is left out
 * (the ability then counts as utility in the fight); a % of the target's max health is read ("15%{Vida} máxima do alvo").
 */
public final class AbilityParser {
    private AbilityParser() {
    }

    /** Text markers -> stat code. */
    static final Map<String, String> MARKER_STAT = new LinkedHashMap<>();

    static {
        MARKER_STAT.put("DdA", Stats.ATTACK_DAMAGE);
        MARKER_STAT.put("PdH", Stats.ABILITY_POWER);
        MARKER_STAT.put("Arm", Stats.ARMOR);
        MARKER_STAT.put("RM", Stats.MAGIC_RESIST);
        MARKER_STAT.put("Vida", Stats.MAX_HEALTH);
        MARKER_STAT.put("Mana", Stats.MAX_MANA);
        MARKER_STAT.put("VdM", Stats.MOVE_SPEED);
        MARKER_STAT.put("Crit", "% Critical Rate");
        MARKER_STAT.put("VdA", "% Attack Speed");
        MARKER_STAT.put("Let", "Armor Penetration");
    }

    /** One term of a damage formula: a constant, or ratio x stat (total or bonus), each by ability rank. */
    public static class Term {
        public double[] byRank;
        /** Null for a constant; {@link #TARGET_MAX_HEALTH} for a % of the target's max health. */
        public String stat;
        public boolean bonus;
        public String marker;
    }

    /** Damage of an ability: sum of its terms at a rank, times the hits. */
    public static class Damage {
        /** fisico | magico | verdadeiro */
        public String type;
        public List<Term> terms = new ArrayList<>();
        public int hits = 1;
        /** The text the damage was read from (for the report). */
        public String source;

        public double at(int rank, Map<String, Double> total, Map<String, Double> base) {
            return at(rank, s -> total.getOrDefault(s, 0.0), s -> base.getOrDefault(s, 0.0), 0);
        }

        /** Damage at a rank with the caster's stats (total, base) and the target's max health. */
        public double at(int rank, java.util.function.ToDoubleFunction<String> total,
                         java.util.function.ToDoubleFunction<String> base, double targetMaxHealth) {
            double v = 0;
            for (Term t : terms) {
                double r = t.byRank[Math.max(0, Math.min(t.byRank.length, rank) - 1)];
                if (t.stat == null) {
                    v += r;
                } else if (TARGET_MAX_HEALTH.equals(t.stat)) {
                    v += r * targetMaxHealth;
                } else {
                    double amount = total.applyAsDouble(t.stat) - (t.bonus ? base.applyAsDouble(t.stat) : 0);
                    v += r * amount;
                }
            }
            return v * hits;
        }

        /** Whether part of it scales with the target's max health (shown as "% da Vida do alvo"). */
        public boolean targetBased() {
            return terms.stream().anyMatch(t -> TARGET_MAX_HEALTH.equals(t.stat));
        }
    }

    /** An ability as the fight uses it. */
    public static class Ability {
        public String slot;
        public String name;
        /** Cooldown by rank (s, before haste). */
        public double[] cooldown;
        /** Null when no damage could be read. */
        public Damage damage;
        /** It immobilizes (stun, knock-up, root, pull, suppression, charm, taunt, fear): breaks Brittle. */
        public boolean immobilizes;
        /** It leaves the target Brittle (Ornn). */
        public boolean brittle;
    }

    public static final String TARGET_MAX_HEALTH = "target max health";
    private static final Pattern IMMOBILIZE = Pattern.compile(
            "atordo|arremess\\S* ao ar|enraiz|imobiliz|puxa|suprim|encant|provoc|amedront|temor",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** A number; with "~" before it, one already at the champion's level ({@link LevelText}). */
    private static final String NUM = "~?\\d+(?:\\.\\d{3})*(?:,\\d+)?";
    static final Pattern FORMULA = Pattern.compile(
            "(" + NUM + ")(%?)([^()\\d{}]{0,60}?)\\(([^()]*\\{[^()]*)\\)(\\s*(\\d+)x)?");
    private static final Pattern PLAIN = Pattern.compile("(" + NUM + ")(%?) de (Dano (?:Físico|Mágico|Verdadeiro))");
    private static final Pattern EQUAL = Pattern.compile("(Dano (?:Físico|Mágico|Verdadeiro)) (?:igual|equivalente) a (" + NUM + ")(?!\\s*%| ?mais \\d+%)");
    private static final Pattern TYPE = Pattern.compile("Dano (Físico|Mágico|Verdadeiro)");
    /** "10% da Vida máxima como Dano Mágico" (of the target): a damage by the target's max health. */
    private static final Pattern TARGET_PCT = Pattern.compile(
            "(" + NUM + ")% da Vida máxima(?: do alvo)? como (Dano (?:Físico|Mágico|Verdadeiro))");
    /** Damage only against minions / monsters: not a champion's damage. */
    private static final Pattern NOT_CHAMPIONS = Pattern.compile(
            "^\\s*(?:adicional\\s+)?(?:a|às|aos|contra) (?:tropas|monstros|estruturas)");

    /** The 4 abilities (1, 2, 3, R) of a champion entry of the seed file, as the game's text shows them (level 1). */
    public static List<Ability> abilities(Map<String, Object> champion) {
        return abilities(champion, 0);
    }

    /** The same with the numbers that grow with the champion's level at that level (0: the text as it is). */
    @SuppressWarnings("unchecked")
    public static List<Ability> abilities(Map<String, Object> champion, int level) {
        List<Ability> out = new ArrayList<>();
        List<Map<String, Object>> list = (List<Map<String, Object>>) champion.getOrDefault("habilidades", List.of());
        String[] slots = {"1", "2", "3", "R"};
        for (int i = 0; i < Math.min(4, list.size()); i++) {
            Map<String, Object> a = list.get(i);
            Ability ab = new Ability();
            ab.slot = slots[i];
            ab.name = String.valueOf(a.get("nome"));
            Map<String, Object> table = (Map<String, Object>) a.getOrDefault("niveis", Map.of());
            ab.cooldown = cooldown(a, table);
            String text = String.valueOf(a.getOrDefault("texto", ""));
            ab.damage = damage(level > 0 ? LevelText.at(text, (List<Map<String, Object>>) a.get("por_nivel"), level) : text, table,
                    (List<Map<String, Object>>) a.get("por_posto"), level);
            ab.immobilizes = IMMOBILIZE.matcher(text).find();
            ab.brittle = text.contains("Frág");
            out.add(ab);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static double[] cooldown(Map<String, Object> a, Map<String, Object> table) {
        for (Map.Entry<String, Object> e : table.entrySet()) {
            if (e.getKey().startsWith("Tempo de Recarga") && e.getValue() instanceof List) {
                List<Object> v = (List<Object>) e.getValue();
                double[] out = new double[v.size()];
                for (int i = 0; i < v.size(); i++) {
                    out[i] = parseNum(String.valueOf(v.get(i)));
                }
                return out;
            }
        }
        Object r = a.get("recarga");
        return new double[] {r == null ? 10 : parseNum(String.valueOf(r))};
    }

    /** First damage of the text, or null; {@code ranks} are the ability's {@code por_posto} ({@link #seedRanks}). */
    static Damage damage(String text, Map<String, Object> table, List<Map<String, Object>> ranks, int level) {
        List<Object[]> rows = rows(table);
        Matcher m = FORMULA.matcher(text);
        int firstFormula = Integer.MAX_VALUE;
        Damage found = null;
        while (m.find()) {
            String type = typeNear(text, m.start(), m.end(), m.group(3));
            if (type == null || !m.group(2).isEmpty() || m.group(4).contains(" - ")
                    || NOT_CHAMPIONS.matcher(text.substring(m.end())).find()) {
                continue;
            }
            List<Term> terms = new ArrayList<>();
            boolean ok = true;
            int at = m.start(4);
            for (String raw : m.group(4).split(" \\+ ")) {
                Term t = term(raw.trim(), rows);
                if (t == null) {
                    ok = false;
                    break;
                }
                double[] own = seedRanks(ranks, text, at, level);
                if (own != null) {
                    t.byRank = t.stat == null ? own : java.util.Arrays.stream(own).map(v -> v / 100).toArray();
                }
                terms.add(t);
                at += raw.length() + 3;
            }
            if (!ok) {
                continue;
            }
            found = new Damage();
            found.type = type;
            found.terms = terms;
            found.hits = m.group(6) == null ? 1 : Integer.parseInt(m.group(6));
            found.source = m.group();
            firstFormula = m.start();
            break;
        }
        // A plain "N de Dano X" (or "Dano X igual a N", or "N% da Vida máxima como Dano X") before the first formula
        // wins; damage only against minions or monsters is skipped.
        for (Pattern p : List.of(PLAIN, EQUAL, TARGET_PCT)) {
            Matcher q = p.matcher(text);
            while (q.find() && q.start() < firstFormula) {
                if (NOT_CHAMPIONS.matcher(text.substring(q.end())).find()) {
                    continue;
                }
                Damage d = new Damage();
                Term t = new Term();
                if (p == TARGET_PCT) {
                    d.type = typeOf(q.group(2));
                    double[] pct = byRank(rows, q.group(1), true, "Vida");
                    t.byRank = new double[pct.length];
                    for (int i = 0; i < pct.length; i++) {
                        t.byRank[i] = pct[i] / 100;
                    }
                    t.stat = TARGET_MAX_HEALTH;
                } else {
                    boolean plain = p == PLAIN;
                    if (plain && !q.group(2).isEmpty()) {
                        continue;
                    }
                    d.type = typeOf(plain ? q.group(3) : q.group(1));
                    t.byRank = byRank(rows, plain ? q.group(1) : q.group(2), false, null);
                }
                d.terms.add(t);
                d.source = q.group();
                found = d;
                firstFormula = q.start();
                break;
            }
        }
        return found;
    }

    /**
     * What the seed's {@code por_posto} says of the number at a place of the text: a value per rank, plus what the number
     * still gains with the champion's level ({@code mais_nv15}, one for every rank or one each). Null when it says nothing, the values are not
     * known or they go by another ability's rank ({@code posto_de}), which the caller does not have.
     */
    static double[] seedRanks(List<Map<String, Object>> ranks, String text, int at, int level) {
        if (ranks != null) {
            for (Map<String, Object> e : ranks) {
                if (e.get("valores") != null && e.get("posto_de") == null && text.startsWith(String.valueOf(e.get("trecho")), at)) {
                    double[] out = ((List<?>) e.get("valores")).stream().mapToDouble(v -> ((Number) v).doubleValue()).toArray();
                    Object more = e.get("mais_nv15");
                    for (int i = 0; more != null && i < out.length; i++) {
                        out[i] += LevelCurve.at(0, more instanceof List ? ((List<?>) more).get(i) : more, null, level);
                    }
                    return out;
                }
            }
        }
        return null;
    }

    private static String typeNear(String text, int start, int end, String between) {
        Matcher t = TYPE.matcher(between);
        if (t.find()) {
            return typeOf(t.group());
        }
        // "causando Dano Mágico igual a 80 (...)": the type right before the number
        String before = text.substring(Math.max(0, start - 30), start);
        Matcher b = TYPE.matcher(before);
        String last = null;
        while (b.find()) {
            last = b.group();
        }
        if (last != null && before.substring(before.lastIndexOf(last)).matches("Dano \\S+ (?:igual|equivalente) a\\s*")) {
            return typeOf(last);
        }
        return null;
    }

    private static String typeOf(String s) {
        return s.contains("Físico") ? "fisico" : s.contains("Mágico") ? "magico" : "verdadeiro";
    }

    private static final Pattern RATIO = Pattern.compile(
            "^(" + NUM + ")%\\s*(?:(?:d[aoe]s?|de)\\s+)?(adicion\\w*\\s*)?\\{(\\w+)\\}\\s*(adicion\\w*)?$");

    /** "15%{Vida} máxima do alvo" inside a formula: a % of the target's max health. */
    private static final Pattern TARGET_RATIO = Pattern.compile(
            "^(" + NUM + ")%\\s*(?:d[aoe]\\s+)?\\{Vida\\}\\s*máxima do alvo$");

    static Term term(String raw, List<Object[]> rows) {
        Term t = new Term();
        if (raw.matches(NUM)) {
            t.byRank = byRank(rows, raw, false, null);
            return t;
        }
        Matcher target = TARGET_RATIO.matcher(raw);
        if (target.find()) {
            double[] pct = byRank(rows, target.group(1), true, "Vida");
            t.byRank = new double[pct.length];
            for (int i = 0; i < pct.length; i++) {
                t.byRank[i] = pct[i] / 100;
            }
            t.stat = TARGET_MAX_HEALTH;
            return t;
        }
        Matcher m = RATIO.matcher(raw);
        if (!m.find() || !MARKER_STAT.containsKey(m.group(3)) || raw.contains("{nível}")) {
            return null;
        }
        double[] pct = byRank(rows, m.group(1), true, m.group(3));
        t.byRank = new double[pct.length];
        for (int i = 0; i < pct.length; i++) {
            t.byRank[i] = pct[i] / 100;
        }
        t.marker = m.group(3);
        t.stat = MARKER_STAT.get(m.group(3));
        t.bonus = m.group(2) != null || m.group(4) != null;
        return t;
    }

    @SuppressWarnings("unchecked")
    static List<Object[]> rows(Map<String, Object> table) {
        List<Object[]> rows = new ArrayList<>();
        table.forEach((label, v) -> rows.add(new Object[] {label, v instanceof List ? v : List.of(v)}));
        return rows;
    }

    /** A row that no formula reads: a cost or a cooldown may start with the very number of the damage (Annie's Q: 70). */
    private static final Pattern NOT_A_VALUE = Pattern.compile("(?:^|\\|)(?:Custo|Tempo de Recarga)");

    /** Values of a rank-1 number at every rank, from the first table row starting with it (else the number itself). */
    @SuppressWarnings("unchecked")
    private static double[] byRank(List<Object[]> rows, String number, boolean pct, String labelHint) {
        double value = parseNum(number);
        if (number.charAt(0) == LevelText.MARK) {
            return new double[] {value};   // by level, not by rank
        }
        Object[] chosen = null;
        for (Object[] row : rows) {
            List<Object> vals = (List<Object>) row[1];
            String first = String.valueOf(vals.get(0));
            if (first.contains("%") == pct && Math.abs(parseNum(first) - value) < 1e-6
                    && !NOT_A_VALUE.matcher(String.valueOf(row[0])).find()) {
                if (chosen == null || labelHint != null && String.valueOf(row[0]).contains(labelHint)) {
                    chosen = row;
                }
            }
        }
        if (chosen == null) {
            return new double[] {value};
        }
        List<Object> vals = (List<Object>) chosen[1];
        double[] out = new double[vals.size()];
        for (int i = 0; i < vals.size(); i++) {
            out[i] = parseNum(String.valueOf(vals.get(i)));
        }
        return out;
    }

    /** "1.200" -> 1200, "4,5" -> 4.5, also table values like "4.5" / "75%". */
    static double parseNum(String s) {
        String t = s.trim().replace("%", "").replace("~", "");
        if (t.matches("\\d+(\\.\\d{3})+(,\\d+)?")) {
            return Double.parseDouble(t.replace(".", "").replace(',', '.'));
        }
        return Double.parseDouble(t.replace(',', '.'));
    }
}
