package com.ornnplanner.seed;

import org.springframework.core.io.Resource;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/** Rodada 36: a seed file's tree, for the fight core's classes that are built from one (they read no YAML). */
public final class SeedYaml {
    private SeedYaml() {
    }

    public static Map<String, Object> load(Resource file) {
        try (InputStream in = file.getInputStream()) {
            return new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }
}
