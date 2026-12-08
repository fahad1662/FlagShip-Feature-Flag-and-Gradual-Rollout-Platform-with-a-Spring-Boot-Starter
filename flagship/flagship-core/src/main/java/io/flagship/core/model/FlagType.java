package io.flagship.core.model;

import com.fasterxml.jackson.databind.JsonNode;

/** FR1: the four value types a flag can have. */
public enum FlagType {
    BOOLEAN, STRING, NUMBER, JSON;

    /** Checks that a variation value fits this type. */
    public boolean accepts(JsonNode value) {
        if (value == null || value.isNull()) {
            return false;
        }
        return switch (this) {
            case BOOLEAN -> value.isBoolean();
            case STRING -> value.isTextual();
            case NUMBER -> value.isNumber();
            case JSON -> value.isObject() || value.isArray();
        };
    }
}
