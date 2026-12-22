package com.ornnplanner.arena.draft;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/**
 * Rodada 20: the draft's seed ({@code draft_7_3f.yml}) read from the file; the rules are the core's {@link DraftBook}
 * (Rodada 38), so the box's draft runs the same ones.
 */
@Component
public class DraftCatalog extends DraftBook {

    @org.springframework.beans.factory.annotation.Autowired
    public DraftCatalog(@Value("${planner.seed.draft:classpath:seed/draft_7_3f.yml}") Resource file) {
        super(read(file));
    }

    /** For tests: a seed already read. */
    public DraftCatalog(Map<String, Object> seed) {
        super(seed);
    }

    private static Map<String, Object> read(Resource file) {
        try (InputStream in = file.getInputStream()) {
            return new Yaml().load(in);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read seed file " + file, e);
        }
    }
}
