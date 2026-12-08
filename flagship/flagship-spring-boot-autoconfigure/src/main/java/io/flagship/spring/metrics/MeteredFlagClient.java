package io.flagship.spring.metrics;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.client.ClientStatus;
import io.flagship.client.FlagChangeListener;
import io.flagship.client.FlagClient;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decorator that counts evaluations as {@code flagship.evaluations{flag, variation, reason}}.
 * Counters are cached per (flag, variation, reason), so the hot path is a map lookup and an increment.
 * Typed getters are routed through {@link #evaluate} so every call is counted exactly once.
 */
public class MeteredFlagClient implements FlagClient {
    private final FlagClient delegate;
    private final MeterRegistry registry;
    private final Map<String, Counter> counters = new ConcurrentHashMap<>();

    public MeteredFlagClient(FlagClient delegate, MeterRegistry registry) {
        this.delegate = delegate;
        this.registry = registry;
    }

    @Override
    public EvaluationResult evaluate(String flagKey, EvaluationContext context) {
        EvaluationResult r = delegate.evaluate(flagKey, context);
        String variation = r.variation() == null ? "none" : r.variation();
        String id = flagKey + '\u0000' + variation + '\u0000' + r.reason();
        counters.computeIfAbsent(id, k -> Counter.builder("flagship.evaluations")
                .description("Flag evaluations by flag, variation and reason")
                .tag("flag", flagKey).tag("variation", variation).tag("reason", r.reason().name())
                .register(registry)).increment();
        return r;
    }

    @Override
    public boolean boolValue(String flagKey, EvaluationContext context, boolean defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && v.isBoolean() ? v.booleanValue() : defaultValue;
    }

    @Override
    public String stringValue(String flagKey, EvaluationContext context, String defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && v.isTextual() ? v.textValue() : defaultValue;
    }

    @Override
    public double numberValue(String flagKey, EvaluationContext context, double defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && v.isNumber() ? v.doubleValue() : defaultValue;
    }

    @Override
    public JsonNode jsonValue(String flagKey, EvaluationContext context, JsonNode defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && (v.isObject() || v.isArray()) ? v : defaultValue;
    }

    @Override
    public void track(String goalKey, EvaluationContext context, Double value) {
        delegate.track(goalKey, context, value);
    }

    @Override
    public void addChangeListener(FlagChangeListener listener) {
        delegate.addChangeListener(listener);
    }

    @Override
    public void removeChangeListener(FlagChangeListener listener) {
        delegate.removeChangeListener(listener);
    }

    @Override
    public ClientStatus status() {
        return delegate.status();
    }

    @Override
    public void close() {
        delegate.close();
    }
}
