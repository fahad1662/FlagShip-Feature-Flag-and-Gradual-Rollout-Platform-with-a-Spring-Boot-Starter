package io.flagship.core.rules;

/** Matches when its child does not. */
public record NotCondition(Condition condition) implements Condition {
    @Override
    public <R, A> R accept(ConditionVisitor<R, A> visitor, A argument) {
        return visitor.visitNot(this, argument);
    }
}
