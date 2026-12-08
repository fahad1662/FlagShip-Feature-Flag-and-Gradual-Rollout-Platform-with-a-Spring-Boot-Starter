package io.flagship.server.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.flagship.core.json.FlagShipJson;

/** JSON helpers. Stored content is compact; diffs use a pretty, key-sorted form so they stay readable. */
public final class Json {
    private static final ObjectMapper COMPACT = FlagShipJson.create()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);
    private static final ObjectMapper PRETTY = FlagShipJson.create()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .enable(SerializationFeature.INDENT_OUTPUT);

    private Json() {
    }

    public static String write(Object value) {
        try {
            return COMPACT.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String pretty(String json) {
        if (json == null || json.isBlank()) {
            return "";
        }
        try {
            return PRETTY.writeValueAsString(COMPACT.readTree(json));
        } catch (JsonProcessingException e) {
            return json;
        }
    }

    public static <T> T read(String json, Class<T> type) {
        try {
            return COMPACT.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new InvalidChangeException("invalid JSON: " + e.getOriginalMessage());
        }
    }

    public static <T> T read(String json, TypeReference<T> type) {
        try {
            return COMPACT.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new InvalidChangeException("invalid JSON: " + e.getOriginalMessage());
        }
    }

    public static ObjectMapper mapper() {
        return COMPACT;
    }
}
