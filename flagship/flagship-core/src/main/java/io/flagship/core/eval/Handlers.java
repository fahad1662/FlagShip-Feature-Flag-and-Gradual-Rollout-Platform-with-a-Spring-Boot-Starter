package io.flagship.core.eval;

import io.flagship.core.bucketing.BucketingStrategy;
import io.flagship.core.model.Flag;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Segment;
import io.flagship.core.model.Target;
import io.flagship.core.model.TargetingRule;
import io.flagship.core.operators.Values;

import java.util.Map;

/** The five concrete steps of the FR2 evaluation chain. */
public final class Handlers {
    private Handlers() {
    }

    /** Step 1: a killed flag serves its off variation to everyone, no exceptions. */
    public static final class KillSwitch extends EvaluationHandler {
        @Override
        public EvaluationResult handle(Flag flag, EvaluationContext ctx, Map<String, Segment> segments) {
            if (flag.killed()) {
                return serve(flag, flag.offVariation(), Reason.KILL_SWITCH, null, false);
            }
            return passToNext(flag, ctx, segments);
        }
    }

    /** Step 2: users listed by key get their assigned variation. */
    public static final class IndividualTargets extends EvaluationHandler {
        @Override
        public EvaluationResult handle(Flag flag, EvaluationContext ctx, Map<String, Segment> segments) {
            String key = ctx.key();
            if (key != null) {
                for (Target t : flag.targets()) {
                    if (t.userKeys().contains(key)) {
                        return serve(flag, t.variation(), Reason.TARGET_MATCH, null, false);
                    }
                }
            }
            return passToNext(flag, ctx, segments);
        }
    }

    /** Step 3: the first matching segment rule wins; it serves a variation or its own rollout. */
    public static final class SegmentRules extends EvaluationHandler {
        private final BucketingStrategy bucketing;

        public SegmentRules(BucketingStrategy bucketing) {
            this.bucketing = bucketing;
        }

        @Override
        public EvaluationResult handle(Flag flag, EvaluationContext ctx, Map<String, Segment> segments) {
            if (!flag.rules().isEmpty()) {
                MatchingVisitor.Scope scope = new MatchingVisitor.Scope(ctx, segments);
                for (TargetingRule rule : flag.rules()) {
                    if (rule.condition() == null || !MatchingVisitor.INSTANCE.matches(rule.condition(), scope)) {
                        continue;
                    }
                    if (rule.rollout() != null) {
                        String v = Bucketing.pick(bucketing, flag, rule.rollout(), ctx);
                        if (v != null) {
                            return serve(flag, v, Reason.RULE_MATCH, rule.id(), true);
                        }
                        continue; // no bucketing key: let later rules or the default decide
                    }
                    return serve(flag, rule.variation(), Reason.RULE_MATCH, rule.id(), false);
                }
            }
            return passToNext(flag, ctx, segments);
        }
    }

    /** Step 4: the flag-level percentage rollout. */
    public static final class PercentageRollout extends EvaluationHandler {
        private final BucketingStrategy bucketing;

        public PercentageRollout(BucketingStrategy bucketing) {
            this.bucketing = bucketing;
        }

        @Override
        public EvaluationResult handle(Flag flag, EvaluationContext ctx, Map<String, Segment> segments) {
            if (flag.rollout() != null) {
                String v = Bucketing.pick(bucketing, flag, flag.rollout(), ctx);
                if (v != null) {
                    return serve(flag, v, Reason.ROLLOUT, null, true);
                }
            }
            return passToNext(flag, ctx, segments);
        }
    }

    /** Step 5: the environment's default variation. Always answers. */
    public static final class DefaultVariation extends EvaluationHandler {
        @Override
        public EvaluationResult handle(Flag flag, EvaluationContext ctx, Map<String, Segment> segments) {
            return serve(flag, flag.defaultVariation(), Reason.DEFAULT, null, false);
        }
    }

    /** Shared rollout logic so rules and the flag-level rollout bucket the same way. */
    static final class Bucketing {
        private Bucketing() {
        }

        static String pick(BucketingStrategy strategy, Flag flag, Rollout rollout, EvaluationContext ctx) {
            String by = rollout.bucketBy();
            Object keyValue = by == null || by.isBlank() ? ctx.key() : ctx.attribute(by);
            if (keyValue == null) {
                return null;
            }
            String bucketKey = Values.asString(keyValue);
            if (bucketKey.isEmpty()) {
                return null;
            }
            int bucket = strategy.bucket(flag.key(), flag.salt(), bucketKey);
            return rollout.variationFor(bucket);
        }
    }
}
