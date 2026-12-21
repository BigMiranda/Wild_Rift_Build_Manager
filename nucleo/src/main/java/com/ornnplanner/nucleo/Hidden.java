package com.ornnplanner.nucleo;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Never in the JSON (the backend reads it as Jackson's {@code @JsonIgnore}, {@code seed/NucleoJson}). */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD})
public @interface Hidden {
}
