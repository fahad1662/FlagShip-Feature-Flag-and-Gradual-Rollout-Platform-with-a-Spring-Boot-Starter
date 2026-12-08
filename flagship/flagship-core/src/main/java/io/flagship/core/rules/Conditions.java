package io.flagship.core.rules;

import io.flagship.core.operators.OperatorType;

import java.util.List;

/** Short factory methods for building rule trees in code. */
public final class Conditions {
    private Conditions() {
    }

    public static AttributeCondition attr(String attribute, OperatorType operator, String... values) {
        return new AttributeCondition(attribute, operator, List.of(values));
    }

    public static AndCondition and(Condition... conditions) {
        return new AndCondition(List.of(conditions));
    }

    public static OrCondition or(Condition... conditions) {
        return new OrCondition(List.of(conditions));
    }

    public static NotCondition not(Condition condition) {
        return new NotCondition(condition);
    }

    public static SegmentCondition inSegment(String segmentKey) {
        return new SegmentCondition(segmentKey);
    }
}
