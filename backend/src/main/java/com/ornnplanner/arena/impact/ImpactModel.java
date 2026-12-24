package com.ornnplanner.arena.impact;

import com.ornnplanner.engine.BuildData;

import com.ornnplanner.repo.BuildRepository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * "Impacto do patch" (pure): who a patch's changes reach (the dependency graph), the ranking of who won and who lost
 * from the measures of both sides, the phrase of why, the campaigns to redo and the win prediction. No Spring, no fights:
 * {@link ImpactProbe} measures, {@link PatchImpactService} runs both sides.
 */
public final class ImpactModel {

    public static final String DIRECT = "direto";
    public static final String INDIRECT = "indireto";
    public static final String SECOND = "segunda_ordem";
    public static final String EXTRA = "pedido";

    public static final String DEFENSIVE = "indice_defensivo";
    public static final String OFFENSIVE = "indice_ofensivo";
    public static final String DUELS = "duelos";
    public static final String SCORE = "nota";
    public static final String ABILITIES = "habilidades";

    private ImpactModel() {
    }

    // ------------------------------------------------------------------ request and graph

    public static class Request {
        public String from;
        public String to;
        /** rapido | completo */
        public String budget = "completo";
        /** Champions measured too, changed or not (also a check: with identical seeds every Δ is zero). */
        public List<String> extra = new ArrayList<>();
    }

    /** A known build of a champion, as the set of things it uses (items with their components, runes, spells). */
    public static class Usage {
        public String champion;
        /** salvas | descoberta | progressao | meta */
        public String source;
        public Set<String> things = new LinkedHashSet<>();

        public Usage() {
        }

        public Usage(String champion, String source, Set<String> things) {
            this.champion = champion;
            this.source = source;
            this.things = things;
        }
    }

    public static class Affected {
        public String champion;
        /** direto | indireto | segunda_ordem | pedido */
        public String kind;
        /** 1 for a direct; the frequency (0..1) of the most used changed thing for an indirect. */
        public double weight;
        public List<String> because = new ArrayList<>();
    }

    public static class GraphOptions {
        public boolean indirects = true;
        public double minFrequency = 0.25;
        public int maxIndirects = 30;
        public int opponents = 3;
        public Map<String, Double> sourceWeights = new LinkedHashMap<>();
    }

    /**
     * Who the changes reach: the changed champions (direct), the champions whose known builds use a changed item, rune or
     * spell at least {@code minFrequency} of the time (indirect, by frequency, at most {@code maxIndirects}), the most
     * common lane opponents of the direct ones (second order) and the extra ones asked for. Deterministic.
     */
    public static List<Affected> graph(List<SeedDiff.Change> changes, List<Usage> usages, Map<String, List<String>> laneOpponents,
                                       List<String> extra, GraphOptions o) {
        Map<String, Affected> out = new LinkedHashMap<>();
        Map<String, Set<String>> directWhy = new TreeMap<>();
        Set<String> things = new TreeSet<>();
        for (SeedDiff.Change c : changes) {
            if (SeedDiff.CHAMPION.equals(c.kind)) {
                directWhy.computeIfAbsent(c.name, k -> new TreeSet<>()).add(c.file);
            } else if (!SeedDiff.SYSTEM.equals(c.kind)) {
                things.add(c.name);
            }
        }
        directWhy.forEach((champ, files) -> {
            Affected a = new Affected();
            a.champion = champ;
            a.kind = DIRECT;
            a.weight = 1;
            a.because.add("mudou em " + String.join(", ", files));
            out.put(champ, a);
        });
        if (o.indirects && !things.isEmpty()) {
            Map<String, Double> total = new TreeMap<>();
            Map<String, Map<String, Double>> uses = new TreeMap<>();
            for (Usage u : usages) {
                double w = o.sourceWeights.getOrDefault(u.source, 1.0);
                if (w <= 0 || u.champion == null) {
                    continue;
                }
                total.merge(u.champion, w, Double::sum);
                for (String t : u.things) {
                    if (things.contains(t)) {
                        uses.computeIfAbsent(u.champion, k -> new TreeMap<>()).merge(t, w, Double::sum);
                    }
                }
            }
            List<Affected> indirect = new ArrayList<>();
            uses.forEach((champ, byThing) -> {
                if (out.containsKey(champ)) {
                    return;
                }
                Affected a = new Affected();
                a.champion = champ;
                a.kind = INDIRECT;
                byThing.forEach((t, w) -> {
                    double f = w / total.get(champ);
                    if (f >= o.minFrequency - 1e-12) {
                        a.weight = Math.max(a.weight, f);
                        a.because.add(String.format(Locale.ROOT, "%s em %.0f%% das builds", t, 100 * f));
                    }
                });
                if (!a.because.isEmpty()) {
                    indirect.add(a);
                }
            });
            indirect.sort(Comparator.comparingDouble((Affected a) -> -a.weight).thenComparing(a -> a.champion));
            for (Affected a : indirect.subList(0, Math.min(o.maxIndirects, indirect.size()))) {
                out.put(a.champion, a);
            }
        }
        for (String d : directWhy.keySet()) {
            int n = 0;
            for (String opp : laneOpponents.getOrDefault(d, List.of())) {
                if (n >= o.opponents) {
                    break;
                }
                if (opp.equals(d)) {
                    continue;
                }
                n++;
                Affected a = out.get(opp);
                if (a == null) {
                    a = new Affected();
                    a.champion = opp;
                    a.kind = SECOND;
                    out.put(opp, a);
                }
                if (SECOND.equals(a.kind)) {
                    a.because.add("adversário de rota de " + d);
                }
            }
        }
        for (String e : extra == null ? List.<String>of() : extra) {
            if (e != null && !e.isBlank() && !out.containsKey(e)) {
                Affected a = new Affected();
                a.champion = e;
                a.kind = EXTRA;
                a.weight = 1;
                a.because.add("pedido");
                out.put(e, a);
            }
        }
        return new ArrayList<>(out.values());
    }

    // ------------------------------------------------------------------ the probe

    /** A champion's builds, the same on both sides. */
    public static class Target {
        public String champion;
        public String unit;
        /** The standard build (the newest campaign's, else the progression's most likely). */
        public BuildData.Build build;
        /** The best known build (the newest campaign's best ranked; else the standard). */
        public BuildData.Build best;
        /** campanha <patch> | progressao | salva */
        public String source;
    }

    public static class DuelJob {
        public String a;
        public String b;
        public double minute;

        public DuelJob() {
        }

        public DuelJob(String a, String b, double minute) {
            this.a = a;
            this.b = b;
            this.minute = minute;
        }
    }

    public static class ItemJob {
        public String item;
        /** Whose standard build the item is valued in (null = stats only). */
        public String champion;

        public ItemJob() {
        }

        public ItemJob(String item, String champion) {
            this.item = item;
            this.champion = champion;
        }
    }

    public static class ProbeRequest {
        public List<Target> targets = new ArrayList<>();
        public List<String> indexed = new ArrayList<>();
        public List<String> abilities = new ArrayList<>();
        public List<String> scored = new ArrayList<>();
        public List<DuelJob> duels = new ArrayList<>();
        public List<ItemJob> items = new ArrayList<>();
        public List<Double> minutes = new ArrayList<>();
        public double abilityMinute = 20;
        public double itemMinute = 15;
        public int starts = 3;
        public double duration = 30;
        public String brain = "tactical_stand";
    }

    public static class Ability {
        public String slot;
        public String name;
        public int rank;
        public Double damage;
        public Double cooldown;
    }

    /** One scenario of a report at a minute: its weight and the build's and the reference's raw measures. */
    public static class DefensiveReading {
        public double weight = 1;
        public com.ornnplanner.arena.EffectModel.Measures build;
        public com.ornnplanner.arena.EffectModel.Measures reference;
    }

    public static class OffensiveReading {
        public double weight = 1;
        public com.ornnplanner.arena.OffenseModel.Measures build;
        public com.ornnplanner.arena.OffenseModel.Measures reference;
    }

    public static class Measures {
        /**
         * Minute -> each scenario's raw measures. The app's indices compare the build with the same champion without
         * items, which a change in the champion moves too: the ranking reads both sides against the older side's
         * reference instead, so the Δ is only the build's.
         */
        public Map<String, List<DefensiveReading>> defensiveTests = new LinkedHashMap<>();
        public Map<String, List<OffensiveReading>> offensiveTests = new LinkedHashMap<>();
        /** Minute ("15") -> the basic report's defensive index (the app's, against each side's own reference). */
        public Map<String, Double> defensive = new LinkedHashMap<>();
        /** Minute -> the offensive report's index. */
        public Map<String, Double> offensive = new LinkedHashMap<>();
        public List<Ability> abilities = new ArrayList<>();
        /** The best build's robust score (nota_builds). */
        public Double score;
    }

    public static class ItemMeasure {
        public String item;
        public String champion;
        public int cost;
        /** The gold of its stats (cost x static efficiency). */
        public double statGold;
        public double efficiency;
        /** The estimated gold of its passives in the champion's build at the minute (null = no build). */
        public Double passiveGold;
        /** statGold + passiveGold. */
        public double effective;
    }

    public static class ProbeResult {
        public String patch;
        public Map<String, Measures> champions = new TreeMap<>();
        /** Side a's race (0..100) of each duel, in the request's order (null = could not run). */
        public List<Double> duels = new ArrayList<>();
        /** The same start by start: both patches fight the same starts, so their Δ is read in pairs. */
        public List<double[]> duelStarts = new ArrayList<>();
        public List<ItemMeasure> items = new ArrayList<>();
        /** Seconds and counts of each kind of measure (the next estimate reads them). */
        public Map<String, Double> seconds = new LinkedHashMap<>();
        public Map<String, Integer> counts = new LinkedHashMap<>();
        public List<String> errors = new ArrayList<>();
    }

    // ------------------------------------------------------------------ the ranking

    public static class DuelDelta {
        public String opponent;
        public double minute;
        public Double before;
        public Double after;
        public Double delta;
        /** The standard error of the Δ over the starts (null = not known): a fight turns on little. */
        public Double error;
    }

    public static class AbilityDelta {
        public String slot;
        public String name;
        public int rank;
        public Double damageBefore;
        public Double damageAfter;
        /** % */
        public Double damage;
        public Double cooldownBefore;
        public Double cooldownAfter;
        /** seconds */
        public Double cooldown;
    }

    public static class Row {
        public String champion;
        public String kind;
        public double weight;
        public List<String> because = new ArrayList<>();
        public String role;
        /** Part -> Δ (indices and score in %, duels in race points). */
        public Map<String, Double> parts = new LinkedHashMap<>();
        /** Minute -> Δ% of each index. */
        public Map<String, Double> defensiveByMinute = new LinkedHashMap<>();
        public Map<String, Double> offensiveByMinute = new LinkedHashMap<>();
        public List<AbilityDelta> abilities = new ArrayList<>();
        public List<DuelDelta> duels = new ArrayList<>();
        public Double scoreBefore;
        public Double scoreAfter;
        /** The weighted mean of the parts (null = nothing measured). */
        public Double force;
        /** The standard error of the force that comes from the duels (null = none measured): under twice it, it is luck. */
        public Double noise;
        /** The same of the duels' part alone. */
        public Double duelsNoise;
        /** Δ of the win rate in points, through the calibration (null = no calibration: read the force). */
        public Double predictedWin;
        public String phrase;
        public String buildSource;
        public boolean redoCampaign;
    }

    public static class RankOptions {
        public Map<String, Double> weights = new LinkedHashMap<>();
        public double phraseThreshold = 0.5;
        public double campaignThreshold = 3.0;
        /** Role -> real win per simulated win (Rodada 21.b), when calibrated. */
        public Map<String, Double> slopes = new LinkedHashMap<>();
        /** Champion -> role (the calibration's key). */
        public Map<String, String> roles = new LinkedHashMap<>();
    }

    /** Δ% of a over b (null when either is missing or b is ~0). */
    static Double pct(Double b, Double a) {
        if (b == null || a == null || !Double.isFinite(b) || !Double.isFinite(a) || Math.abs(b) < 1e-9) {
            return null;
        }
        return 100 * (a - b) / Math.abs(b);
    }

    static Double mean(List<Double> xs) {
        double s = 0;
        int n = 0;
        for (Double x : xs) {
            if (x != null && Double.isFinite(x)) {
                s += x;
                n++;
            }
        }
        return n == 0 ? null : s / n;
    }

    /**
     * The ranking: one row per affected champion with the Δ of every measure, the force, the phrase of why and the
     * prediction; sorted by the force (biggest gain first; unmeasured ones last), then by name. Deterministic.
     */
    public static List<Row> rank(List<Affected> affected, ProbeRequest req, ProbeResult before, ProbeResult after,
                                 Map<String, Target> targets, RankOptions o) {
        Map<String, List<DuelDelta>> duels = new TreeMap<>();
        for (int i = 0; i < req.duels.size(); i++) {
            DuelJob j = req.duels.get(i);
            Double b = i < before.duels.size() ? before.duels.get(i) : null;
            Double a = i < after.duels.size() ? after.duels.get(i) : null;
            DuelDelta d = new DuelDelta();
            d.opponent = j.b;
            d.minute = j.minute;
            d.before = b;
            d.after = a;
            d.delta = b == null || a == null ? null : a - b;
            d.error = i < before.duelStarts.size() && i < after.duelStarts.size() ? pairedError(before.duelStarts.get(i), after.duelStarts.get(i)) : null;
            duels.computeIfAbsent(j.a, k -> new ArrayList<>()).add(d);
            // the opponent's view of the same duel (second order): the race the other way round
            DuelDelta r = new DuelDelta();
            r.opponent = j.a;
            r.minute = j.minute;
            r.before = b == null ? null : 100 - b;
            r.after = a == null ? null : 100 - a;
            r.delta = d.delta == null ? null : -d.delta;
            r.error = d.error;
            duels.computeIfAbsent(j.b + "|reverso", k -> new ArrayList<>()).add(r);
        }
        List<Row> rows = new ArrayList<>();
        for (Affected af : affected) {
            Row row = new Row();
            row.champion = af.champion;
            row.kind = af.kind;
            row.weight = af.weight;
            row.because = af.because;
            row.role = o.roles.get(af.champion);
            Target t = targets.get(af.champion);
            row.buildSource = t == null ? null : t.source;
            Measures mb = before.champions.get(af.champion);
            Measures ma = after.champions.get(af.champion);
            if (mb != null && ma != null) {
                List<Double> def = new ArrayList<>();
                List<Double> off = new ArrayList<>();
                for (String m : mb.defensiveTests.keySet()) {
                    Double d = defensiveDelta(mb.defensiveTests.get(m), ma.defensiveTests.get(m));
                    row.defensiveByMinute.put(m, d);
                    def.add(d);
                }
                for (String m : mb.offensiveTests.keySet()) {
                    Double d = offensiveDelta(mb.offensiveTests.get(m), ma.offensiveTests.get(m));
                    row.offensiveByMinute.put(m, d);
                    off.add(d);
                }
                put(row.parts, DEFENSIVE, mean(def));
                put(row.parts, OFFENSIVE, mean(off));
                for (Ability x : mb.abilities) {
                    Ability y = null;
                    for (Ability z : ma.abilities) {
                        if (z.slot.equals(x.slot)) {
                            y = z;
                        }
                    }
                    AbilityDelta d = new AbilityDelta();
                    d.slot = x.slot;
                    d.name = y != null ? y.name : x.name;
                    d.rank = y != null ? y.rank : x.rank;
                    d.damageBefore = x.damage;
                    d.damageAfter = y == null ? null : y.damage;
                    d.damage = pct(x.damage, d.damageAfter);
                    d.cooldownBefore = x.cooldown;
                    d.cooldownAfter = y == null ? null : y.cooldown;
                    d.cooldown = x.cooldown == null || d.cooldownAfter == null ? null : d.cooldownAfter - x.cooldown;
                    row.abilities.add(d);
                }
                List<Double> through = new ArrayList<>();
                for (AbilityDelta d : row.abilities) {
                    through.add(throughput(d));
                }
                put(row.parts, ABILITIES, mean(through));
                row.scoreBefore = mb.score;
                row.scoreAfter = ma.score;
                put(row.parts, SCORE, pct(mb.score, ma.score));
            }
            List<DuelDelta> mine = new ArrayList<>(duels.getOrDefault(af.champion, List.of()));
            if (mine.isEmpty() && SECOND.equals(af.kind)) {
                mine.addAll(duels.getOrDefault(af.champion + "|reverso", List.of()));
            }
            row.duels = mine;
            List<Double> dd = new ArrayList<>();
            for (DuelDelta d : mine) {
                dd.add(d.delta);
            }
            put(row.parts, DUELS, mean(dd));
            double s = 0;
            double w = 0;
            for (Map.Entry<String, Double> p : row.parts.entrySet()) {
                double pw = o.weights.getOrDefault(p.getKey(), 1.0);
                if (pw > 0) {
                    s += pw * p.getValue();
                    w += pw;
                }
            }
            row.force = w > 0 ? s / w : null;
            row.duelsNoise = meanError(mine);
            double dw = o.weights.getOrDefault(DUELS, 1.0);
            row.noise = row.duelsNoise == null || w <= 0 || dw <= 0 ? null : row.duelsNoise * dw / w;
            Double slope = row.role == null ? null : o.slopes.get(row.role);
            row.predictedWin = row.force == null || slope == null ? null : slope * row.force;
            Double score = row.parts.get(SCORE);
            row.redoCampaign = !SECOND.equals(af.kind) && (score != null ? Math.abs(score) >= o.campaignThreshold
                    : row.force != null && Math.abs(row.force) >= o.campaignThreshold);
            row.phrase = phrase(row, o.phraseThreshold);
            rows.add(row);
        }
        rows.sort(Comparator.comparing((Row r) -> r.force == null)
                .thenComparingDouble(r -> r.force == null ? 0 : -round(r.force, 6))
                .thenComparing(r -> r.champion));
        return rows;
    }

    /** The standard error of the mean Δ of the same starts fought with the two patches; null under two starts. */
    static Double pairedError(double[] before, double[] after) {
        if (before == null || after == null || before.length != after.length || before.length < 2) {
            return null;
        }
        int n = before.length;
        double mean = 0;
        for (int i = 0; i < n; i++) {
            mean += (after[i] - before[i]) / n;
        }
        double s = 0;
        for (int i = 0; i < n; i++) {
            s += Math.pow(after[i] - before[i] - mean, 2);
        }
        return Math.sqrt(s / (n - 1) / n);
    }

    /** The standard error of the mean of the duels' Δ, each duel on its own. */
    private static Double meanError(List<DuelDelta> duels) {
        double s = 0;
        int n = 0;
        for (DuelDelta d : duels) {
            if (d.error != null) {
                s += d.error * d.error;
                n++;
            }
        }
        return n == 0 ? null : Math.sqrt(s) / n;
    }

    /** The app's defensive score of a scenario (the "por_vida" rate): how much of the reference's rate the build cancels. */
    static double defensiveScore(double reference, double build) {
        return 100 * (reference - build) / Math.max(Math.abs(reference), 0.01);
    }

    /** The weighted defensive index; {@code refs} (null = each reading's own) is a common reference per scenario. */
    public static Double defensiveIndex(List<DefensiveReading> l, List<DefensiveReading> refs) {
        double s = 0;
        double w = 0;
        for (int i = 0; l != null && i < l.size(); i++) {
            DefensiveReading r = l.get(i);
            DefensiveReading ref = refs == null ? r : i < refs.size() ? refs.get(i) : null;
            if (ref == null || r.build == null || ref.reference == null) {
                continue;
            }
            double x = defensiveScore(ref.reference.healthRate, r.build.healthRate);
            if (Double.isFinite(x)) {
                s += r.weight * x;
                w += r.weight;
            }
        }
        return w > 0 ? s / w : null;
    }

    /** The weighted offensive index (the app's: the reference's time to kill over the build's); {@code refs} as above. */
    public static Double offensiveIndex(List<OffensiveReading> l, List<OffensiveReading> refs) {
        double s = 0;
        double w = 0;
        for (int i = 0; l != null && i < l.size(); i++) {
            OffensiveReading r = l.get(i);
            OffensiveReading ref = refs == null ? r : i < refs.size() ? refs.get(i) : null;
            if (ref == null || r.build == null || ref.reference == null) {
                continue;
            }
            double x = com.ornnplanner.arena.OffenseTestService.index(r.build, ref.reference);
            if (Double.isFinite(x)) {
                s += r.weight * x;
                w += r.weight;
            }
        }
        return w > 0 ? s / w : null;
    }

    /**
     * Δ of the defensive index in points, both sides against the older side's reference (the champion without items of
     * the older patch): the Δ is the build's only, not the reference's.
     */
    static Double defensiveDelta(List<DefensiveReading> before, List<DefensiveReading> after) {
        Double b = defensiveIndex(before, before);
        Double a = defensiveIndex(after, before);
        return b == null || a == null ? null : a - b;
    }

    /** Δ% of the offensive index, both sides against the older side's reference. */
    static Double offensiveDelta(List<OffensiveReading> before, List<OffensiveReading> after) {
        return pct(offensiveIndex(before, before), offensiveIndex(after, before));
    }

    /** Δ% of an ability's damage per second of cooldown (its damage alone without a cooldown); null without damage. */
    static Double throughput(AbilityDelta d) {
        if (d.damageBefore == null || d.damageAfter == null || d.damageBefore <= 0) {
            return null;
        }
        double b = d.damageBefore;
        double a = d.damageAfter;
        if (d.cooldownBefore != null && d.cooldownAfter != null && d.cooldownBefore > 0 && d.cooldownAfter > 0) {
            b /= Math.max(0.5, d.cooldownBefore);
            a /= Math.max(0.5, d.cooldownAfter);
        }
        return 100 * (a - b) / b;
    }

    private static void put(Map<String, Double> m, String k, Double v) {
        if (v != null && Double.isFinite(v)) {
            m.put(k, v);
        }
    }

    static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }

    /** "Rek'Sai: R +43% de dano (rank 3); +6 pts na corrida contra o Jax aos 8 min; índice ofensivo +5% aos 15 min". */
    static String phrase(Row r, double threshold) {
        List<Object[]> bits = new ArrayList<>();   // {|Δ|, text}
        for (AbilityDelta a : r.abilities) {
            if (a.damage != null && Math.abs(a.damage) >= threshold) {
                bits.add(new Object[] {Math.abs(a.damage), String.format(Locale.ROOT, "%s (%s) %s de dano (rank %d)",
                        slotName(a.slot), a.name, signed(a.damage, "%"), a.rank)});
            }
            if (a.cooldown != null && Math.abs(a.cooldown) >= 0.05) {
                // a second of cooldown is worth a lot: weigh it as 10% of a change
                bits.add(new Object[] {10 * Math.abs(a.cooldown), String.format(Locale.ROOT, "%s (%s) %s s de recarga",
                        slotName(a.slot), a.name, signed(a.cooldown, ""))});
            }
        }
        for (DuelDelta d : r.duels) {
            if (d.delta != null && Math.abs(d.delta) >= Math.max(threshold, d.error == null ? 0 : 2 * d.error)) {
                bits.add(new Object[] {Math.abs(d.delta), String.format(Locale.ROOT, "%s pts na corrida contra %s aos %.0f min",
                        signed(d.delta, ""), d.opponent, d.minute)});
            }
        }
        for (Map.Entry<String, Double> e : r.defensiveByMinute.entrySet()) {
            if (e.getValue() != null && Math.abs(e.getValue()) >= threshold) {
                bits.add(new Object[] {Math.abs(e.getValue()), "índice defensivo " + signed(e.getValue(), " pts") + " aos " + e.getKey() + " min"});
            }
        }
        for (Map.Entry<String, Double> e : r.offensiveByMinute.entrySet()) {
            if (e.getValue() != null && Math.abs(e.getValue()) >= threshold) {
                bits.add(new Object[] {Math.abs(e.getValue()), "índice ofensivo " + signed(e.getValue(), "%") + " aos " + e.getKey() + " min"});
            }
        }
        Double score = r.parts.get(SCORE);
        if (score != null && Math.abs(score) >= threshold) {
            bits.add(new Object[] {Math.abs(score), "nota da melhor build " + signed(score, "%")});
        }
        bits.sort(Comparator.comparingDouble((Object[] b) -> -(Double) b[0]).thenComparing(b -> (String) b[1]));
        StringBuilder sb = new StringBuilder(r.champion).append(": ");
        if (bits.isEmpty()) {
            return sb.append(r.force == null ? "nada medido" : "nada mudou além do limiar").toString();
        }
        for (int i = 0; i < Math.min(3, bits.size()); i++) {
            if (i > 0) {
                sb.append("; ");
            }
            sb.append(bits.get(i)[1]);
        }
        return sb.toString();
    }

    static String slotName(String slot) {
        switch (slot) {
            case "1":
                return "Q";
            case "2":
                return "W";
            case "3":
                return "E";
            default:
                return slot;
        }
    }

    static String signed(double v, String unit) {
        String s = Math.abs(v) >= 10 || unit.isEmpty() && Math.abs(v) >= 1 ? String.format(Locale.ROOT, "%.0f", Math.abs(v))
                : String.format(Locale.ROOT, "%.1f", Math.abs(v));
        return (v >= 0 ? "+" : "−") + s.replace('.', ',') + unit;
    }

    // ------------------------------------------------------------------ the check against the meta

    /** Pearson's correlation (NaN with fewer than 3 pairs or no spread). */
    public static double pearson(double[] x, double[] y) {
        int n = Math.min(x.length, y.length);
        if (n < 3) {
            return Double.NaN;
        }
        double mx = 0;
        double my = 0;
        for (int i = 0; i < n; i++) {
            mx += x[i];
            my += y[i];
        }
        mx /= n;
        my /= n;
        double sxy = 0;
        double sxx = 0;
        double syy = 0;
        for (int i = 0; i < n; i++) {
            sxy += (x[i] - mx) * (y[i] - my);
            sxx += (x[i] - mx) * (x[i] - mx);
            syy += (y[i] - my) * (y[i] - my);
        }
        return sxx <= 0 || syy <= 0 ? Double.NaN : sxy / Math.sqrt(sxx * syy);
    }
}
