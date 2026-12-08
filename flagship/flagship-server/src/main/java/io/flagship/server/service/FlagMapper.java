package io.flagship.server.service;

import com.fasterxml.jackson.core.type.TypeReference;
import io.flagship.core.model.Flag;
import io.flagship.core.model.Variation;
import io.flagship.server.domain.FlagEntity;

import java.util.List;

/** Joins a flag's definition with one environment's config into the core {@link Flag}. */
public final class FlagMapper {
    private static final TypeReference<List<Variation>> VARIATIONS = new TypeReference<>() {
    };

    private FlagMapper() {
    }

    public static List<Variation> variations(FlagEntity flag) {
        return Json.read(flag.getVariationsJson(), VARIATIONS);
    }

    public static Flag toFlag(FlagEntity flag, FlagConfig config, long version) {
        return config.toFlag(flag.getKey(), flag.getType(), variations(flag), version);
    }
}
