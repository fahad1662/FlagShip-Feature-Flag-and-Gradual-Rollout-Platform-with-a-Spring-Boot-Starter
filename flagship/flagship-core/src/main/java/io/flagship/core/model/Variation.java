package io.flagship.core.model;

import com.fasterxml.jackson.databind.JsonNode;

/** FR1: a named value a flag can serve, for example {@code on -> true} or {@code blue -> "#0000ff"}. */
public record Variation(String key, JsonNode value, String description) {
    public Variation {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("variation key is required");
        }
    }

    public static Variation of(String key, JsonNode value) {
        return new Variation(key, value, null);
    }
}
