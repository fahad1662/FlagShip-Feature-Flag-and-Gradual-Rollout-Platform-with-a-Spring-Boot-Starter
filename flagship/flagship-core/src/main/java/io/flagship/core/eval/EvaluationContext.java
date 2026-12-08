package io.flagship.core.eval;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Who a flag is being evaluated for: a user key plus attributes used by rules.
 * Immutable; build one with {@link #builder(String)} (Builder pattern).
 *
 * <pre>{@code
 * EvaluationContext ctx = EvaluationContext.builder("user-42")
 *         .attribute("country", "BD")
 *         .attribute("appVersion", "2.4.1")
 *         .build();
 * }</pre>
 */
public final class EvaluationContext {
    /** Attribute name that rules use to refer to the user key. */
    public static final String KEY_ATTRIBUTE = "key";

    private static final EvaluationContext ANONYMOUS = new EvaluationContext(null, Map.of());

    private final String key;
    private final Map<String, Object> attributes;

    private EvaluationContext(String key, Map<String, Object> attributes) {
        this.key = key;
        this.attributes = attributes;
    }

    public static Builder builder(String key) {
        return new Builder(key);
    }

    public static EvaluationContext of(String key) {
        return new EvaluationContext(key, Map.of());
    }

    /** A context with no user key. Targets and rollouts are skipped; rules may still match attributes. */
    public static EvaluationContext anonymous() {
        return ANONYMOUS;
    }

    public String key() {
        return key;
    }

    public Map<String, Object> attributes() {
        return attributes;
    }

    /** Returns the attribute, with {@code key} meaning the user key, or null if absent. */
    public Object attribute(String name) {
        if (KEY_ATTRIBUTE.equals(name)) {
            return key;
        }
        return attributes.get(name);
    }

    public Builder toBuilder() {
        Builder b = new Builder(key);
        b.attributes.putAll(attributes);
        return b;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof EvaluationContext c && Objects.equals(key, c.key) && attributes.equals(c.attributes);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, attributes);
    }

    @Override
    public String toString() {
        return "EvaluationContext{key=" + key + ", attributes=" + attributes + "}";
    }

    public static final class Builder {
        private String key;
        private final Map<String, Object> attributes = new LinkedHashMap<>();

        private Builder(String key) {
            this.key = key;
        }

        public Builder key(String value) {
            this.key = value;
            return this;
        }

        public Builder attribute(String name, Object value) {
            Objects.requireNonNull(name, "attribute name");
            if (value == null) {
                attributes.remove(name);
            } else {
                attributes.put(name, value);
            }
            return this;
        }

        public Builder attributes(Map<String, ?> values) {
            if (values != null) {
                values.forEach(this::attribute);
            }
            return this;
        }

        public EvaluationContext build() {
            return new EvaluationContext(key, Collections.unmodifiableMap(new LinkedHashMap<>(attributes)));
        }
    }
}
