package com.ornnplanner.service;

import com.ornnplanner.seed.SeedYaml;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * The build's average slow on the enemies, an estimate for the chart: the core's {@link SlowBook} read from the app's
 * seed files ({@code kits_<patch>.yml}, {@code lentidao_<patch>.yml}).
 */
@Component
public class SlowEstimator extends SlowBook {

    public SlowEstimator(@Value("${planner.seed.kits:classpath:seed/kits_7_3h.yml}") Resource kitsFile,
                         @Value("${planner.seed.slows:classpath:seed/lentidao_7_3f.yml}") Resource slowFile) {
        super(SeedYaml.load(kitsFile), SeedYaml.load(slowFile));
    }
}
