package com.ornnplanner.seed;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.introspect.Annotated;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.NopAnnotationIntrospector;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.ornnplanner.nucleo.Hidden;
import com.ornnplanner.nucleo.Omit;

/**
 * Rodada 36: the fight core's own JSON marks read as Jackson's ({@link Omit} = {@code @JsonInclude}, {@link Hidden} =
 * {@code @JsonIgnore}), so the app writes the core's types as it did when they carried Jackson's. Every mapper of the
 * app registers it ({@link #mapper()}; Spring's own takes the bean in {@link NucleoBeans}).
 */
public class NucleoJson extends SimpleModule {

    public NucleoJson() {
        super("nucleo");
    }

    /** A new mapper with the core's marks. */
    public static ObjectMapper mapper() {
        return new ObjectMapper().registerModule(new NucleoJson());
    }

    @Override
    public void setupModule(SetupContext context) {
        super.setupModule(context);
        context.insertAnnotationIntrospector(new NopAnnotationIntrospector() {
            @Override
            public JsonInclude.Value findPropertyInclusion(Annotated a) {
                Omit omit = a.getAnnotation(Omit.class);
                if (omit == null) {
                    return JsonInclude.Value.empty();
                }
                switch (omit.value()) {
                    case NULL:
                        return JsonInclude.Value.construct(JsonInclude.Include.NON_NULL, null);
                    case EMPTY:
                        return JsonInclude.Value.construct(JsonInclude.Include.NON_EMPTY, null);
                    default:
                        return JsonInclude.Value.construct(JsonInclude.Include.NON_DEFAULT, null);
                }
            }

            @Override
            public boolean hasIgnoreMarker(AnnotatedMember m) {
                return m.hasAnnotation(Hidden.class);
            }
        });
    }
}
