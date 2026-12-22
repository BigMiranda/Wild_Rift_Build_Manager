package com.ornnplanner.nucleo;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rodada 38: a field written in an answer and never read from a request. The backend reads it as Jackson's
 * {@code @JsonProperty(access = READ_ONLY)} ({@code seed/NucleoJson}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD})
public @interface ReadOnly {
}
