package com.ornnplanner.nucleo;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rodada 38: a field read from a request and never written back. The backend reads it as Jackson's
 * {@code @JsonProperty(access = WRITE_ONLY)} ({@code seed/NucleoJson}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD})
public @interface WriteOnly {
}
