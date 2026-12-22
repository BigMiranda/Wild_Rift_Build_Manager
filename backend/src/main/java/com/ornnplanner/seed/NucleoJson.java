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
 * {@code @JsonIgnore}, Rodada 38: {@code WriteOnly} / {@code ReadOnly} = write- / read-only access, {@code IgnoreUnknown} = unknown fields skipped), so the app writes the core's types as it did when they carried Jackson's. Every mapper of the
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
            public com.fasterxml.jackson.annotation.JsonProperty.Access findPropertyAccess(Annotated a) {
                if (a.hasAnnotation(com.ornnplanner.nucleo.WriteOnly.class)) {
                    return com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY;
                }
                return a.hasAnnotation(com.ornnplanner.nucleo.ReadOnly.class)
                        ? com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY : null;
            }

            @Override
            public com.fasterxml.jackson.annotation.JsonIgnoreProperties.Value findPropertyIgnoralByName(
                    com.fasterxml.jackson.databind.cfg.MapperConfig<?> config, Annotated a) {
                return a.hasAnnotation(com.ornnplanner.nucleo.IgnoreUnknown.class)
                        ? com.fasterxml.jackson.annotation.JsonIgnoreProperties.Value.forIgnoreUnknown(true)
                        : com.fasterxml.jackson.annotation.JsonIgnoreProperties.Value.empty();
            }

            @Override
            public boolean hasIgnoreMarker(AnnotatedMember m) {
                return m.hasAnnotation(Hidden.class);
            }
        });
    }
}
