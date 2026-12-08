package io.flagship.core.eval;

import io.flagship.core.model.Flag;
import io.flagship.core.model.Segment;

import java.util.Map;

/**
 * Chain of Responsibility: each FR2 step either answers or passes to the next step.
 * The fixed order is kill switch, individual targets, segment rules, percentage rollout, default.
 */
public abstract class EvaluationHandler {
    private EvaluationHandler next;

    /** Links {@code nextHandler} after this one and returns it, so chains read left to right. */
    public EvaluationHandler linkWith(EvaluationHandler nextHandler) {
        this.next = nextHandler;
        return nextHandler;
    }

    public abstract EvaluationResult handle(Flag flag, EvaluationContext context, Map<String, Segment> segments);

    protected EvaluationResult passToNext(Flag flag, EvaluationContext context, Map<String, Segment> segments) {
        if (next == null) {
            return EvaluationResult.error(flag.key(), flag.version(), "evaluation chain ended without an answer");
        }
        return next.handle(flag, context, segments);
    }

    /** Builds the result for a variation key, or an error result if the flag has no such variation. */
    protected static EvaluationResult serve(Flag flag, String variationKey, Reason reason, String ruleId,
                                            boolean inExperiment) {
        return flag.variation(variationKey)
                .map(v -> new EvaluationResult(flag.key(), v.key(), v.value(), reason, ruleId, flag.version(),
                        inExperiment, null))
                .orElseGet(() -> EvaluationResult.error(flag.key(), flag.version(),
                        "variation '" + variationKey + "' does not exist"));
    }
}
