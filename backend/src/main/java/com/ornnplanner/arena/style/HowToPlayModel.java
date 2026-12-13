package com.ornnplanner.arena.style;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rodada 28, part 5 (pure): the "Como jogar" card. Each sentence is a template of the seed (como_jogar_<patch>.yml) in
 * pt and en, filled with measured numbers (the profile fights of part 2, the effectiveness of part 3, the recipe of
 * part 4) or with names from the seeds; a sentence whose field has no measure is left out. Each sentence carries the
 * measure behind it (source, fights, mean, interval) so the screen shows it one click away.
 */
public final class HowToPlayModel {

    private HowToPlayModel() {
    }

    /** One sentence and the measure behind it. */
    public static class Sentence {
        public String kind;
        public String text;
        public String textEn;
        /** fonte (perfil | efetividade | receita | plano), lutas / pares, media, baixo, alto, est. */
        public Map<String, Object> measure = new LinkedHashMap<>();
    }

    public static class CardPhase {
        public String key;
        public String name;
        public String nameEn;
        public List<Sentence> sentences = new ArrayList<>();
    }

    public static class Card {
        public String champion;
        public String styleKey;
        public String styleName;
        /** The champion's likeliest style, because the build or the request did not say which. */
        public boolean probable;
        public String opponent;
        public List<CardPhase> phases = new ArrayList<>();
    }

    /** Everything the card is made from, already looked up (the service fills it). */
    public static class Input {
        public String champion;
        public String styleKey;
        public String styleName;
        public boolean probable;
        public String planName;
        public String planNameEn;
        public String planText;
        public String planTextEn;
        /** My style's profile phases by key (rota_inicio, rota_fim, meio, fim). */
        public Map<String, ThreatProfileModel.Phase> mine = new LinkedHashMap<>();
        /** The effectiveness parts of my style (duelos, equipe, nota_builds). */
        public Map<String, StyleRatingModel.Part> parts = new LinkedHashMap<>();
        public String opponent;
        public Map<String, ThreatProfileModel.Phase> theirs = new LinkedHashMap<>();
        /** The recipe's lines for my group against the opponent's profile (or any profile without one). */
        public List<ResponseModel.Entry> responses = new ArrayList<>();
        /** A profile key of the recipe -> [pt, en] name. */
        public Map<String, String[]> profileNames = new LinkedHashMap<>();
    }

    private static final Pattern FIELD = Pattern.compile("\\{([a-z_]+)}");

    /** The template with its fields; null when a field has no value (the sentence is left out). */
    public static String fill(String template, Map<String, String> values) {
        if (template == null) {
            return null;
        }
        Matcher m = FIELD.matcher(template);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String v = values.get(m.group(1));
            if (v == null) {
                return null;
            }
            m.appendReplacement(out, Matcher.quoteReplacement(v));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** 12.345 -> "12,3" (pt) or "12.3" (en); whole numbers without decimals. */
    static String num(double v, boolean pt) {
        double r = Math.round(v * 10) / 10.0;
        String s = r == Math.rint(r) ? String.valueOf((long) r) : String.format(Locale.ROOT, "%.1f", r);
        return pt ? s.replace('.', ',') : s;
    }

    @SuppressWarnings("unchecked")
    public static Card card(Map<String, Object> seed, Input in) {
        Card c = new Card();
        c.champion = in.champion;
        c.styleKey = in.styleKey;
        c.styleName = in.styleName;
        c.probable = in.probable;
        c.opponent = in.opponent;
        Map<String, Object> templates = (Map<String, Object>) seed.getOrDefault("modelos", Map.of());
        Map<String, Object> resp = (Map<String, Object>) seed.getOrDefault("respostas", Map.of());
        int maxResponses = resp.get("maximo_por_fase") instanceof Number ? ((Number) resp.get("maximo_por_fase")).intValue() : 3;
        List<Object> responsePhases = (List<Object>) resp.getOrDefault("fases", List.of("rotas"));
        Map<String, Object> phases = (Map<String, Object>) seed.getOrDefault("fases", Map.of());
        for (Map.Entry<String, Object> e : phases.entrySet()) {
            Map<String, Object> def = (Map<String, Object>) e.getValue();
            CardPhase cp = new CardPhase();
            cp.key = e.getKey();
            cp.name = String.valueOf(def.get("nome"));
            cp.nameEn = String.valueOf(def.getOrDefault("nome_en", cp.name));
            List<String> from = new ArrayList<>();
            ((List<Object>) def.getOrDefault("de", List.of())).forEach(x -> from.add(String.valueOf(x)));

            // the plan, from its seed (EST): once, in the first phase (it is the same plan all match)
            if (c.phases.isEmpty()) add(cp, templates, "plano", map("plano", in.planName, "descricao", in.planText), map("plano", in.planNameEn, "descricao", in.planTextEn),
                    measure("plano", null, null, null, null, true));

            // my style's measured fights in the phase
            ThreatProfileModel.Phase mine = merge(from, in.mine);
            if (mine == null || mine.fights == 0) {
                add(cp, templates, "sem_medida", Map.of(), Map.of(), measure("perfil", 0, null, null, null, false));
            } else {
                Map<String, Double> x = mine.measures;
                add(cp, templates, "ritmo",
                        fields(true, "troca_media", x.get("troca_media"), "trocas_por_min", x.get("trocas_por_min"), "corpo", pct(x.get("corpo"))),
                        fields(false, "troca_media", x.get("troca_media"), "trocas_por_min", x.get("trocas_por_min"), "corpo", pct(x.get("corpo"))),
                        measure("perfil", mine.fights, null, null, null, false));
                Map<String, String> pt = fields(true, "venceu", pct(x.get("venceu")), "sobreviveu", pct(x.get("sobreviveu")));
                Map<String, String> en = fields(false, "venceu", pct(x.get("venceu")), "sobreviveu", pct(x.get("sobreviveu")));
                pt.put("lutas", String.valueOf(mine.fights));
                en.put("lutas", String.valueOf(mine.fights));
                add(cp, templates, "resultado", pt, en, measure("perfil", mine.fights, x.get("venceu"), null, null, false));
            }
            StyleRatingModel.Part part = def.get("parte") == null ? null : in.parts.get(String.valueOf(def.get("parte")));
            if (part != null && part.n > 0) {
                Map<String, String> pt = fields(true, "media", part.mean, "baixo", part.low, "alto", part.high);
                Map<String, String> en = fields(false, "media", part.mean, "baixo", part.low, "alto", part.high);
                pt.put("n", String.valueOf(part.n));
                en.put("n", String.valueOf(part.n));
                add(cp, templates, "efetividade", pt, en, measure("efetividade", part.n, part.mean, part.low, part.high, false));
            }

            // the opponent's profile in the phase
            ThreatProfileModel.Phase theirs = in.opponent == null ? null : merge(from, in.theirs);
            if (theirs != null && theirs.fights > 0) {
                List<String> namesPt = new ArrayList<>();
                List<String> namesEn = new ArrayList<>();
                theirs.labels.forEach(l -> {
                    namesPt.add(l.name);
                    namesEn.add(l.nameEn);
                });
                add(cp, templates, "ameaca",
                        map("oponente", in.opponent, "rotulos", namesPt.isEmpty() ? "sem rótulo" : String.join(" · ", namesPt), "tipo", theirs.damageType),
                        map("oponente", in.opponent, "rotulos", namesEn.isEmpty() ? "no label" : String.join(" · ", namesEn), "tipo", theirs.damageTypeEn),
                        measure("perfil", theirs.fights, null, null, null, false));
            }

            // the recipe's responses (measured where the recipe was measured)
            if (responsePhases.stream().anyMatch(p -> String.valueOf(p).equals(cp.key))) {
                int n = 0;
                List<ResponseModel.Entry> sorted = new ArrayList<>(in.responses);
                sorted.sort((a, b) -> Double.compare(Math.abs(b.mean), Math.abs(a.mean)));
                for (ResponseModel.Entry r : sorted) {
                    if (n >= maxResponses || !("entra".equals(r.verdict) || "ruim".equals(r.verdict))) {
                        continue;
                    }
                    String[] names = in.profileNames.getOrDefault(r.profile, new String[]{r.profile.replace('_', ' '), r.profile.replace('_', ' ')});
                    Map<String, String> pt = fields(true, "delta", r.mean, "baixo", r.low, "alto", r.high, "vale", 100 * r.agree);
                    Map<String, String> en = fields(false, "delta", r.mean, "baixo", r.low, "alto", r.high, "vale", 100 * r.agree);
                    pt.put("perfil", names[0]);
                    en.put("perfil", names[1]);
                    pt.put("resposta", r.responseName);
                    en.put("resposta", r.responseName);
                    pt.put("pares", String.valueOf(r.pairs));
                    en.put("pares", String.valueOf(r.pairs));
                    Map<String, Object> mm = measure("receita", r.pairs, r.mean, r.low, r.high, false);
                    mm.put("resposta", r.response);
                    mm.put("perfil", r.profile);
                    mm.put("grupo", r.group);
                    add(cp, templates, "entra".equals(r.verdict) ? "resposta_entra" : "resposta_ruim", pt, en, mm);
                    n++;
                }
            }
            c.phases.add(cp);
        }
        return c;
    }

    /** Several profile phases as one (the lane = early + late lane): means weighted by the fights; labels from the first. */
    static ThreatProfileModel.Phase merge(List<String> keys, Map<String, ThreatProfileModel.Phase> by) {
        ThreatProfileModel.Phase out = null;
        int total = 0;
        Map<String, Double> sums = new LinkedHashMap<>();
        for (String k : keys) {
            ThreatProfileModel.Phase p = by.get(k);
            if (p == null || p.fights == 0) {
                continue;
            }
            if (out == null) {
                out = new ThreatProfileModel.Phase();
                out.phase = k;
                out.labels = p.labels;
                out.damageType = p.damageType;
                out.damageTypeEn = p.damageTypeEn;
            }
            for (Map.Entry<String, Double> e : p.measures.entrySet()) {
                if (e.getValue() != null) {
                    sums.merge(e.getKey(), e.getValue() * p.fights, Double::sum);
                }
            }
            total += p.fights;
        }
        if (out != null) {
            out.fights = total;
            for (Map.Entry<String, Double> e : sums.entrySet()) {
                out.measures.put(e.getKey(), e.getValue() / total);
            }
        }
        return out;
    }

    private static Double pct(Double v) {
        return v == null ? null : 100 * v;
    }

    @SuppressWarnings("unchecked")
    private static void add(CardPhase cp, Map<String, Object> templates, String kind, Map<String, String> pt, Map<String, String> en, Map<String, Object> measure) {
        Map<String, Object> t = (Map<String, Object>) templates.get(kind);
        if (t == null) {
            return;
        }
        String textPt = fill((String) t.get("pt"), pt);
        String textEn = fill((String) t.getOrDefault("en", t.get("pt")), en);
        if (textPt == null) {
            return;
        }
        Sentence s = new Sentence();
        s.kind = kind;
        s.text = textPt;
        s.textEn = textEn == null ? textPt : textEn;
        s.measure = measure;
        cp.sentences.add(s);
    }

    private static Map<String, String> map(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] != null) {
                m.put(kv[i], kv[i + 1]);
            }
        }
        return m;
    }

    private static Map<String, String> fields(boolean pt, Object... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            if (kv[i + 1] instanceof Number) {
                m.put(String.valueOf(kv[i]), num(((Number) kv[i + 1]).doubleValue(), pt));
            }
        }
        return m;
    }

    private static Map<String, Object> measure(String source, Integer n, Double mean, Double low, Double high, boolean est) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fonte", source);
        if (n != null) {
            m.put("lutas", n);
        }
        if (mean != null) {
            m.put("media", Math.round(mean * 1000) / 1000.0);
        }
        if (low != null) {
            m.put("baixo", Math.round(low * 1000) / 1000.0);
        }
        if (high != null) {
            m.put("alto", Math.round(high * 1000) / 1000.0);
        }
        m.put("est", est);
        return m;
    }
}
