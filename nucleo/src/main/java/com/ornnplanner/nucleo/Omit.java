package com.ornnplanner.nucleo;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Leave a field out of the JSON when it is null, empty or its type's default. The core knows no JSON library: the
 * backend reads this as Jackson's {@code @JsonInclude} ({@code seed/NucleoJson}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD})
public @interface Omit {
    When value();

    enum When { NULL, EMPTY, DEFAULT }
}
