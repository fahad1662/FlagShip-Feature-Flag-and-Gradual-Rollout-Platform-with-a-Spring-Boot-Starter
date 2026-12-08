package io.flagship.core.rules;

import java.util.List;

/** Matches when at least one child matches. An empty OR matches nobody. */
public record OrCondition(List<Condition> conditions) implements Condition {
    public OrCondition {
        conditions = conditions == null ? List.of() : List.copyOf(conditions);
    }

    @Override
    public <R, A> R accept(ConditionVisitor<R, A> visitor, A argument) {
        return visitor.visitOr(this, argument);
    }
}
