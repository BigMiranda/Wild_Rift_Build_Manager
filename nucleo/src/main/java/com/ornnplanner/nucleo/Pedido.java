package com.ornnplanner.nucleo;

import com.ornnplanner.arena.Arena;
import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.arena.fight.CombatCatalog;
import com.ornnplanner.arena.rift.RiftMap;
import com.ornnplanner.arena.rift.RiftRules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rodada 36: a fight as the core receives it, whole: the combat catalog and the lane's map (the seeds' trees), each
 * fighter ready ({@link Arena.Input}: stats, effects, sheet, brain, level, plan), the orders, the length and the
 * {@link Arena}'s options. {@link #tree()} and {@link #of(Object)} are its JSON; {@link #run()} is the fight, the same
 * code the app runs. The catalog and the map may be left out of the tree and given once ({@link #withSeeds}): they are
 * the heavy part and the same for every fight of a site.
 */
public final class Pedido {

    public CombatCatalog catalog;
    public Map<String, Object> map;
    public List<Arena.Input> inputs = new ArrayList<>();
    public List<ArenaModel.Action> actions = new ArrayList<>();
    public double duration = 60;
    public boolean frames = true;
    /** Null = the arena's default (on). */
    public Boolean precaution;
    public Integer stopWhenDead;
    public Double stopWhenQuiet;
    public Integer holdAtOne;
    public boolean recordOrders;
    public boolean effectValues;
    public boolean abilityValues;
    public ArenaModel.SafeZone safeZone;
    /** The full map: its geometry and rules (trees of mapa_ / objetivos_), and what is on it; null = the lane. */
    public RiftMap rift;
    public RiftRules rules;
    public ArenaModel.RiftOptions riftOptions;
    public ArenaModel.ObjectiveBuffs[] objectives;

    /** The fight. */
    public ArenaModel.Result run() {
        Arena a = new Arena(catalog, map);
        if (!frames) {
            a.withoutFrames();
        }
        if (precaution != null) {
            a.withPrecaution(precaution);
        }
        if (stopWhenDead != null) {
            a.stopWhenDead(stopWhenDead);
        }
        if (stopWhenQuiet != null) {
            a.stopWhenQuiet(stopWhenQuiet);
        }
        if (holdAtOne != null) {
            a.holdAtOne(holdAtOne);
        }
        if (recordOrders) {
            a.recordOrders();
        }
        if (effectValues) {
            a.withEffectValues();
        }
        if (abilityValues) {
            a.withAbilityValues();
        }
        if (safeZone != null) {
            a.withSafeZone(safeZone);
        }
        if (riftOptions != null) {
            a.withRift(rift, rules, riftOptions);
        }
        if (objectives != null) {
            a.withObjectives(rules, objectives);
        }
        return a.run(inputs, actions, duration);
    }

    /** The request as a tree; {@code seeds} = with the catalog and the map. */
    public Map<String, Object> tree(boolean seeds) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (seeds) {
            m.put("catalogo", catalog == null ? null : catalog.tree());
            m.put("mapa", map);
        }
        m.put("entradas", FightCodecBase.list(inputs, FightCodec::encArenaInput));
        m.put("acoes", FightCodecBase.list(actions, FightCodec::encArenaModelAction));
        m.put("duracao", duration);
        m.put("quadros", frames);
        m.put("precaucao", precaution);
        m.put("paraQuandoMorrer", stopWhenDead);
        m.put("paraQuandoQuieto", stopWhenQuiet);
        m.put("seguraEmUm", holdAtOne);
        m.put("gravaOrdens", recordOrders);
        m.put("valoresEfeitos", effectValues);
        m.put("valoresHabilidades", abilityValues);
        m.put("zonaSegura", FightCodec.encArenaModelSafeZone(safeZone));
        if (riftOptions != null || objectives != null) {
            m.put("rift", rift == null ? null : rift.tree());
            m.put("regras", rules == null ? null : rules.root);
            m.put("riftOpcoes", FightCodec.encArenaModelRiftOptions(riftOptions));
            List<Object> obj = null;
            if (objectives != null) {
                obj = new ArrayList<>();
                for (ArenaModel.ObjectiveBuffs b : objectives) {
                    obj.add(FightCodec.encArenaModelObjectiveBuffs(b));
                }
            }
            m.put("objetivos", obj);
        }
        return m;
    }

    public Map<String, Object> tree() {
        return tree(true);
    }

    /** A request from its tree; the catalog and the map, when the tree has none, from {@code seeds} (may be null). */
    @SuppressWarnings("unchecked")
    public static Pedido of(Object tree, Pedido seeds) {
        Map<String, Object> m = (Map<String, Object>) tree;
        Pedido p = new Pedido();
        Object cat = m.get("catalogo");
        p.catalog = cat != null ? new CombatCatalog((Map<String, Object>) cat) : seeds == null ? null : seeds.catalog;
        Object map = m.get("mapa");
        p.map = map != null ? (Map<String, Object>) map : seeds == null ? null : seeds.map;
        p.inputs = FightCodecBase.toList(m.get("entradas"), FightCodec::decArenaInput);
        p.actions = FightCodecBase.toList(m.get("acoes"), FightCodec::decArenaModelAction);
        if (p.actions == null) {
            p.actions = new ArrayList<>();
        }
        if (m.containsKey("duracao")) {
            p.duration = FightCodecBase.dbl(m.get("duracao"));
        }
        if (m.containsKey("quadros")) {
            p.frames = FightCodecBase.bool(m.get("quadros"));
        }
        p.precaution = FightCodecBase.boolOrNull(m.get("precaucao"));
        p.stopWhenDead = FightCodecBase.intOrNull(m.get("paraQuandoMorrer"));
        p.stopWhenQuiet = FightCodecBase.dblOrNull(m.get("paraQuandoQuieto"));
        p.holdAtOne = FightCodecBase.intOrNull(m.get("seguraEmUm"));
        p.recordOrders = FightCodecBase.bool(m.get("gravaOrdens"));
        p.effectValues = FightCodecBase.bool(m.get("valoresEfeitos"));
        p.abilityValues = FightCodecBase.bool(m.get("valoresHabilidades"));
        p.safeZone = FightCodec.decArenaModelSafeZone(m.get("zonaSegura"));
        Object rift = m.get("rift");
        if (rift != null) {
            p.rift = seeds != null && seeds.rift != null && seeds.rift.tree() == rift ? seeds.rift : new RiftMap((Map<String, Object>) rift);
        } else if (seeds != null) {
            p.rift = seeds.rift;
        }
        Object rules = m.get("regras");
        p.rules = rules != null ? new RiftRules((Map<String, Object>) rules) : seeds == null ? null : seeds.rules;
        p.riftOptions = FightCodec.decArenaModelRiftOptions(m.get("riftOpcoes"));
        List<Object> obj = (List<Object>) m.get("objetivos");
        if (obj != null) {
            p.objectives = new ArenaModel.ObjectiveBuffs[obj.size()];
            for (int i = 0; i < obj.size(); i++) {
                p.objectives[i] = FightCodec.decArenaModelObjectiveBuffs(obj.get(i));
            }
        }
        return p;
    }

    public static Pedido of(Object tree) {
        return of(tree, null);
    }

    /** The seeds every fight of a site shares (catalog, lane map, and the full map's geometry and rules if any). */
    @SuppressWarnings("unchecked")
    public static Pedido withSeeds(Object catalog, Object map, Object rift, Object rules) {
        Pedido p = new Pedido();
        p.catalog = catalog == null ? null : new CombatCatalog((Map<String, Object>) catalog);
        p.map = (Map<String, Object>) map;
        p.rift = rift == null ? null : new RiftMap((Map<String, Object>) rift);
        p.rules = rules == null ? null : new RiftRules((Map<String, Object>) rules);
        return p;
    }
}
