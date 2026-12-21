package com.ornnplanner.nucleo.navegador;

import com.ornnplanner.arena.ArenaModel;
import com.ornnplanner.nucleo.FightCodec;
import com.ornnplanner.nucleo.Impressao;
import com.ornnplanner.nucleo.Json;
import com.ornnplanner.nucleo.MedidaSaida;
import com.ornnplanner.nucleo.Pedido;
import com.ornnplanner.nucleo.Planejador;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Rodada 36: the fight core in the browser (compiled by TeaVM, profile {@code navegador} of nucleo/pom.xml, run in a
 * Web Worker by frontend/src/caixa/motor.js). {@link #main} puts its functions on the worker's global object; each
 * takes and gives JSON text:
 * <ul>
 *   <li>{@code nucleoSementes(json)}: the seeds every fight shares, {catalogo, mapa, rift?, regras?}, kept;</li>
 *   <li>{@code nucleoLutar(json)}: a request ({@link Pedido#of}, its seeds left out) gives {impressao, resultado, ms};</li>
 *   <li>{@code nucleoImpressao(json)}: the same, only the fingerprints (the parity check);</li>
 *   <li>{@code nucleoMedirUma(json)}: {saida, adversario, nivel, k}, the k-th fight of an exit's series
 *   ({@link MedidaSaida#one}); {@code nucleoResumo(json)}: the rows added up ({@link MedidaSaida#summary});</li>
 *   <li>Rodada 38: {@code nucleoPlanejador(json)}: the planner's data ({@link Planejador}), kept;
 *   {@code nucleoLinhaDoTempo(json)}: a saved build -> its timeline, as the app's {@code /api/planner/calculate}.</li>
 * </ul>
 * Decimal numbers are read by the engine's own {@code parseFloat} (exact), so a request means the same numbers here
 * as in Java.
 */
public final class Motor {
    private Motor() {
    }

    @JSFunctor
    public interface TextFunction extends JSObject {
        String call(String json);
    }

    @JSBody(params = {"name", "fn"}, script = "(typeof self !== 'undefined' ? self : globalThis)[name] = fn;")
    private static native void export(String name, TextFunction fn);

    @JSBody(params = "s", script = "return parseFloat(s);")
    private static native double parseFloat(String s);

    @JSBody(script = "return Date.now();")
    private static native double now();

    private static Pedido seeds;
    private static Planejador planner;

    @SuppressWarnings("unchecked")
    public static void main(String[] args) {
        Json.useDecimals(Motor::parseFloat);
        export("nucleoSementes", Motor::seeds);
        export("nucleoLutar", json -> fight(json, true));
        export("nucleoImpressao", json -> fight(json, false));
        export("nucleoMedirUma", Motor::measureOne);
        export("nucleoResumo", json -> Json.write(MedidaSaida.summary((java.util.List<Object>) Json.parse(json)), true));
        export("nucleoPlanejador", json -> {
            planner = Planejador.of(Json.parse(json));
            return "{\"ok\":true}";
        });
        export("nucleoLinhaDoTempo", json -> Json.write(planner.timeline(Json.parse(json)), true));
    }

    @SuppressWarnings("unchecked")
    private static String seeds(String json) {
        Map<String, Object> m = (Map<String, Object>) Json.parse(json);
        seeds = Pedido.withSeeds(m.get("catalogo"), m.get("mapa"), m.get("rift"), m.get("regras"));
        return "{\"ok\":true}";
    }

    @SuppressWarnings("unchecked")
    private static String measureOne(String json) {
        Map<String, Object> m = (Map<String, Object>) Json.parse(json);
        return Json.write(MedidaSaida.one(m.get("saida"), m.get("adversario"), m.get("nivel"),
                ((Number) m.get("k")).intValue(), seeds), true);
    }

    private static String fight(String json, boolean whole) {
        double t0 = now();
        Pedido p = Pedido.of(Json.parse(json), seeds);
        ArenaModel.Result r = p.run();
        double ms = now() - t0;
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> print = new LinkedHashMap<>();
        print.put("numeros", Impressao.numbers(r));
        print.put("tudo", Impressao.all(r));
        out.put("impressao", print);
        out.put("ms", ms);
        if (whole) {
            out.put("resultado", FightCodec.encArenaModelResult(r));
        }
        return Json.write(out, true);
    }
}
