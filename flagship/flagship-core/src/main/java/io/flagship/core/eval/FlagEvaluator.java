package io.flagship.core.eval;

import io.flagship.core.bucketing.BucketingStrategy;
import io.flagship.core.bucketing.Murmur3Bucketing;
import io.flagship.core.model.Flag;
import io.flagship.core.model.Segment;
import io.flagship.core.model.Snapshot;

import java.util.Map;

/**
 * The one evaluator used by both the server's preview and the client. It is pure (same input, same
 * output), thread-safe and never throws, which is what QA2 and QA4 rely on.
 */
public final class FlagEvaluator {
    private final EvaluationHandler chain;

    public FlagEvaluator() {
        this(Murmur3Bucketing.INSTANCE);
    }

    public FlagEvaluator(BucketingStrategy bucketing) {
        EvaluationHandler first = new Handlers.KillSwitch();
        first.linkWith(new Handlers.IndividualTargets())
                .linkWith(new Handlers.SegmentRules(bucketing))
                .linkWith(new Handlers.PercentageRollout(bucketing))
                .linkWith(new Handlers.DefaultVariation());
        this.chain = first;
    }

    public EvaluationResult evaluate(Snapshot snapshot, String flagKey, EvaluationContext context) {
        Flag flag = snapshot == null ? null : snapshot.flag(flagKey);
        if (flag == null) {
            return EvaluationResult.notFound(flagKey);
        }
        return evaluate(flag, context, snapshot.segments());
    }

    public EvaluationResult evaluate(Flag flag, EvaluationContext context, Map<String, Segment> segments) {
        try {
            return chain.handle(flag, context == null ? EvaluationContext.anonymous() : context,
                    segments == null ? Map.of() : segments);
        } catch (RuntimeException e) {
            return EvaluationResult.error(flag.key(), flag.version(), e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }
}
