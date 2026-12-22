package com.ornnplanner.nucleo;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Rodada 38: a type whose JSON may carry fields it does not know (an older or newer save), skipped when read. The
 * backend reads it as Jackson's {@code @JsonIgnoreProperties(ignoreUnknown = true)} ({@code seed/NucleoJson}).
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface IgnoreUnknown {
}
