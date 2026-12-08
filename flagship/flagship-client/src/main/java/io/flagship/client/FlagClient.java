package io.flagship.client;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;

/**
 * What application code talks to. Every method answers from the local snapshot, so calls take
 * microseconds and keep working while the server is down. Typed getters return the supplied
 * default whenever the flag is missing, broken or of another type; they never throw.
 */
public interface FlagClient extends AutoCloseable {

    /** Full result with reason, variation and value. */
    EvaluationResult evaluate(String flagKey, EvaluationContext context);

    boolean boolValue(String flagKey, EvaluationContext context, boolean defaultValue);

    String stringValue(String flagKey, EvaluationContext context, String defaultValue);

    double numberValue(String flagKey, EvaluationContext context, double defaultValue);

    JsonNode jsonValue(String flagKey, EvaluationContext context, JsonNode defaultValue);

    /** Shorthand for {@code boolValue(flagKey, context, false)}. */
    default boolean isEnabled(String flagKey, EvaluationContext context) {
        return boolValue(flagKey, context, false);
    }

    /** Records that the user reached a goal, for experiment reports (FR8). */
    void track(String goalKey, EvaluationContext context, Double value);

    default void track(String goalKey, EvaluationContext context) {
        track(goalKey, context, null);
    }

    /** Observer: called after a new snapshot changes one or more flags. */
    void addChangeListener(FlagChangeListener listener);

    void removeChangeListener(FlagChangeListener listener);

    /** Connection and snapshot status, used by the Actuator endpoint. */
    ClientStatus status();

    @Override
    void close();
}
