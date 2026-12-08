package io.flagship.spring;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.client.ClientStatus;
import io.flagship.client.FlagChangeListener;
import io.flagship.client.FlagClient;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;

/**
 * Forwards everything except {@link #close()}: the container closes the raw client bean itself,
 * so closing the exposed bean (Spring infers {@code close} on AutoCloseable beans) must not do it twice.
 */
final class NonClosingFlagClient implements FlagClient {
    private final FlagClient delegate;

    NonClosingFlagClient(FlagClient delegate) {
        this.delegate = delegate;
    }

    @Override public EvaluationResult evaluate(String k, EvaluationContext c) { return delegate.evaluate(k, c); }
    @Override public boolean boolValue(String k, EvaluationContext c, boolean d) { return delegate.boolValue(k, c, d); }
    @Override public String stringValue(String k, EvaluationContext c, String d) { return delegate.stringValue(k, c, d); }
    @Override public double numberValue(String k, EvaluationContext c, double d) { return delegate.numberValue(k, c, d); }
    @Override public JsonNode jsonValue(String k, EvaluationContext c, JsonNode d) { return delegate.jsonValue(k, c, d); }
    @Override public void track(String g, EvaluationContext c, Double v) { delegate.track(g, c, v); }
    @Override public void addChangeListener(FlagChangeListener l) { delegate.addChangeListener(l); }
    @Override public void removeChangeListener(FlagChangeListener l) { delegate.removeChangeListener(l); }
    @Override public ClientStatus status() { return delegate.status(); }
    @Override public void close() { /* owned by the raw client bean */ }
}
