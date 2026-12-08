package io.flagship.core.eval;

import io.flagship.core.model.Segment;
import io.flagship.core.operators.OperatorType;
import io.flagship.core.rules.AndCondition;
import io.flagship.core.rules.AttributeCondition;
import io.flagship.core.rules.Condition;
import io.flagship.core.rules.ConditionVisitor;
import io.flagship.core.rules.NotCondition;
import io.flagship.core.rules.OrCondition;
import io.flagship.core.rules.SegmentCondition;

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;

/** Visitor that decides whether a context matches a rule tree. Stateless, so one shared instance. */
public final class MatchingVisitor implements ConditionVisitor<Boolean, MatchingVisitor.Scope> {
    public static final MatchingVisitor INSTANCE = new MatchingVisitor();

    /** Guards against segments that refer to each other in a loop. */
    static final int MAX_SEGMENT_DEPTH = 8;

    /** Per-evaluation data passed down the tree. */
    public static final class Scope {
        final EvaluationContext context;
        final Map<String, Segment> segments;
        int segmentDepth;

        public Scope(EvaluationContext context, Map<String, Segment> segments) {
            this.context = context;
            this.segments = segments;
        }
    }

    public boolean matches(Condition condition, Scope scope) {
        return condition == null || condition.accept(this, scope);
    }

    @Override
    public Boolean visitAttribute(AttributeCondition c, Scope scope) {
        Object actual = scope.context.attribute(c.getAttribute());
        if (actual == null) {
            return false;
        }
        OperatorType op = c.getOperator();
        Object compiled = c.compiledValues();
        boolean any;
        if (actual instanceof Collection<?> list) {
            any = op.strategy().testCollection(list, compiled);
        } else if (actual instanceof Object[] array) {
            any = op.strategy().testCollection(Arrays.asList(array), compiled);
        } else {
            any = op.strategy().test(actual, compiled);
        }
        return op.negated() != any;
    }

    @Override
    public Boolean visitAnd(AndCondition c, Scope scope) {
        for (Condition child : c.conditions()) {
            if (!child.accept(this, scope)) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Boolean visitOr(OrCondition c, Scope scope) {
        for (Condition child : c.conditions()) {
            if (child.accept(this, scope)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Boolean visitNot(NotCondition c, Scope scope) {
        return c.condition() != null && !c.condition().accept(this, scope);
    }

    @Override
    public Boolean visitSegment(SegmentCondition c, Scope scope) {
        Segment segment = scope.segments == null ? null : scope.segments.get(c.segment());
        if (segment == null || scope.segmentDepth >= MAX_SEGMENT_DEPTH) {
            return false;
        }
        String key = scope.context.key();
        if (key != null) {
            if (segment.excluded().contains(key)) {
                return false;
            }
            if (segment.included().contains(key)) {
                return true;
            }
        }
        if (segment.condition() == null) {
            return false;
        }
        scope.segmentDepth++;
        try {
            return segment.condition().accept(this, scope);
        } finally {
            scope.segmentDepth--;
        }
    }
}
