package io.flagship.core.rules;

/** Matches when the user is in the named segment. Unknown segments match nobody. */
public record SegmentCondition(String segment) implements Condition {
    @Override
    public <R, A> R accept(ConditionVisitor<R, A> visitor, A argument) {
        return visitor.visitSegment(this, argument);
    }
}
