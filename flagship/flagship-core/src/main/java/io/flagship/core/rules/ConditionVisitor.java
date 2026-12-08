package io.flagship.core.rules;

/**
 * Visitor over the rule tree. {@code A} is an argument passed down the tree so one visitor
 * instance can be reused for every evaluation without allocating.
 */
public interface ConditionVisitor<R, A> {
    R visitAttribute(AttributeCondition condition, A argument);

    R visitAnd(AndCondition condition, A argument);

    R visitOr(OrCondition condition, A argument);

    R visitNot(NotCondition condition, A argument);

    R visitSegment(SegmentCondition condition, A argument);
}
