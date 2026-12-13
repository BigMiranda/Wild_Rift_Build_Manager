package com.ornnplanner.arena.style;

import com.ornnplanner.publico.PublicMode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rodada 28, part 5: the "Como jogar" card of a champion in a style, against a lane opponent when there is one. The
 * style comes from the request (a style key), else from the build's keystone (the likeliest style with it), else the
 * champion's likeliest, marked "provável". The numbers are the profile fights, the effectiveness and the recipe.
 */
@Service
@Profile("!" + PublicMode.PROFILE)
public class HowToPlayService {

    private final Map<String, Object> seed;
    private final StyleService styles;
    private final ThreatProfileService threats;
    private final ResponseService responses;

    public HowToPlayService(@Value("${planner.seed.how-to-play:classpath:seed/como_jogar_7_3h.yml}") Resource file,
                            StyleService styles, ThreatProfileService threats, @Lazy ResponseService responses) {
        try (InputStream in = file.getInputStream()) {
            this.seed = new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
        this.styles = styles;
        this.threats = threats;
        this.responses = responses;
    }

    public Map<String, Object> seed() {
        return seed;
    }

    // the recipe as written by the last batch (respostas_<patch>.yml), read again after a minute
    private volatile List<ResponseModel.Entry> recipeCache;
    private volatile String recipeBudget;
    private volatile long recipeAt;

    private List<ResponseModel.Entry> recipe(String budget) {
        long now = System.currentTimeMillis();
        if (recipeCache == null || !budget.equals(recipeBudget) || now - recipeAt > 60_000) {
            recipeCache = responses.written();
            recipeBudget = budget;
            recipeAt = now;
        }
        return recipeCache;
    }

    /** The card: {@code styleKey} or {@code keystone} pick the style (both null: the likeliest); {@code opponent} may be null. */
    @SuppressWarnings("unchecked")
    public HowToPlayModel.Card card(String champion, String styleKey, String keystone, String opponent) {
        ThreatProfileService.ChampionThreat ct = threats.profile(champion);
        ThreatProfileService.StyleProfile sp = null;
        boolean probable = false;
        if (styleKey != null && !styleKey.isBlank()) {
            sp = ct.styles.stream().filter(s -> s.style.key.equals(styleKey)).findFirst().orElse(null);
        }
        if (sp == null && keystone != null && !keystone.isBlank()) {
            // the likeliest style with the build's keystone (ct.styles is the likeliest first)
            sp = ct.styles.stream().filter(s -> keystone.equals(s.style.keystone)).findFirst().orElse(null);
        }
        if (sp == null) {
            sp = ct.profile != null ? ct.profile : ct.styles.isEmpty() ? null : ct.styles.get(0);
            probable = true;
        }
        HowToPlayModel.Input in = new HowToPlayModel.Input();
        in.champion = ct.champion;
        in.probable = probable;
        if (sp != null) {
            StyleService.Style s = sp.style;
            in.styleKey = s.key;
            in.styleName = s.name;
            in.planName = s.planName;
            for (Map<String, Object> p : styles.plans().list()) {
                if (String.valueOf(p.get("chave")).equals(s.plan)) {
                    in.planNameEn = (String) p.get("nome_en");
                    in.planText = (String) p.get("descricao");
                    in.planTextEn = (String) p.getOrDefault("descricao_en", p.get("descricao"));
                }
            }
            sp.phases.forEach(p -> in.mine.put(p.phase, p));
            if (sp.rating != null) {
                in.parts.putAll(sp.rating.parts);
            }
        }
        // the opponent's lane profile (its lane labels and damage type), the recipe's key
        Set<String> oppLane = new HashSet<>();
        if (opponent != null && !opponent.isBlank()) {
            try {
                ThreatProfileService.ChampionThreat ot = threats.profile(opponent);
                in.opponent = ot.champion;
                if (ot.profile != null) {
                    ot.profile.phases.forEach(p -> in.theirs.put(p.phase, p));
                    ot.profile.phases.forEach(p -> p.labels.forEach(l -> in.profileNames.put(l.key, new String[]{l.name, l.nameEn})));
                    if (ot.profile.lanes != null) {
                        ot.profile.lanes.labels.forEach(l -> oppLane.add(l.key));
                    }
                    if (ot.profile.lanes != null && ot.profile.lanes.damageType != null) {
                        oppLane.add(ot.profile.lanes.damageType);
                        in.profileNames.put(ot.profile.lanes.damageType,
                                new String[]{"dano " + ot.profile.lanes.damageType, ot.profile.lanes.damageTypeEn + " damage"});
                    }
                }
            } catch (RuntimeException e) {
                in.opponent = null;   // an unknown opponent: the card without it
            }
        }
        if (sp != null) {
            String group = responses.groupOf(ct.champion, sp.style);
            Set<String> profile = in.opponent == null ? null : oppLane;
            Map<String, Object> r = (Map<String, Object>) seed.getOrDefault("respostas", Map.of());
            String budget = String.valueOf(r.getOrDefault("orcamento", "rapido"));
            List<ResponseModel.Entry> recipe = recipe(budget);
            for (ResponseModel.Entry e : recipe) {
                if (e.group.equals(group) && (profile == null || profile.contains(e.profile))) {
                    in.responses.add(e);
                }
            }
            // the profile names of the recipe's lines when there is no opponent to give them
            if (in.opponent == null) {
                ct.styles.forEach(x -> x.phases.forEach(p -> p.labels.forEach(l -> in.profileNames.putIfAbsent(l.key, new String[]{l.name, l.nameEn}))));
            }
        }
        return HowToPlayModel.card(seed, in);
    }
}
