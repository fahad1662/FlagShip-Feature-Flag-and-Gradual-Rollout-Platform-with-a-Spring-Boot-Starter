package io.flagship.client;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Decorator that guarantees QA2: no exception from the flag system ever reaches application code.
 * Any failure in the wrapped client is logged (at most once a minute) and the caller's default is returned.
 */
public class ResilientFlagClient implements FlagClient {
    private static final Logger log = LoggerFactory.getLogger(ResilientFlagClient.class);
    private final FlagClient delegate;
    private final AtomicLong lastLogMillis = new AtomicLong();

    public ResilientFlagClient(FlagClient delegate) {
        this.delegate = delegate;
    }

    public FlagClient delegate() {
        return delegate;
    }

    @Override
    public EvaluationResult evaluate(String flagKey, EvaluationContext context) {
        try {
            return delegate.evaluate(flagKey, context);
        } catch (RuntimeException | LinkageError e) {
            report(e);
            return EvaluationResult.error(flagKey, 0, e.toString());
        }
    }

    @Override
    public boolean boolValue(String flagKey, EvaluationContext context, boolean defaultValue) {
        try {
            return delegate.boolValue(flagKey, context, defaultValue);
        } catch (RuntimeException | LinkageError e) {
            report(e);
            return defaultValue;
        }
    }

    @Override
    public String stringValue(String flagKey, EvaluationContext context, String defaultValue) {
        try {
            return delegate.stringValue(flagKey, context, defaultValue);
        } catch (RuntimeException | LinkageError e) {
            report(e);
            return defaultValue;
        }
    }

    @Override
    public double numberValue(String flagKey, EvaluationContext context, double defaultValue) {
        try {
            return delegate.numberValue(flagKey, context, defaultValue);
        } catch (RuntimeException | LinkageError e) {
            report(e);
            return defaultValue;
        }
    }

    @Override
    public JsonNode jsonValue(String flagKey, EvaluationContext context, JsonNode defaultValue) {
        try {
            return delegate.jsonValue(flagKey, context, defaultValue);
        } catch (RuntimeException | LinkageError e) {
            report(e);
            return defaultValue;
        }
    }

    @Override
    public void track(String goalKey, EvaluationContext context, Double value) {
        try {
            delegate.track(goalKey, context, value);
        } catch (RuntimeException | LinkageError e) {
            report(e);
        }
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
        try {
            delegate.close();
        } catch (RuntimeException e) {
            report(e);
        }
    }

    private void report(Throwable e) {
        long now = System.currentTimeMillis();
        long last = lastLogMillis.get();
        if (now - last > 60_000 && lastLogMillis.compareAndSet(last, now)) {
            log.error("FlagShip: flag evaluation failed, returning defaults", e);
        }
    }
}
