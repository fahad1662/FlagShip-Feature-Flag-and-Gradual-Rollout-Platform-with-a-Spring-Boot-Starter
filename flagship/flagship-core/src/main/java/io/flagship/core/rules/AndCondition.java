package io.flagship.core.rules;

import java.util.List;

/** Matches when every child matches. An empty AND matches everyone. */
public record AndCondition(List<Condition> conditions) implements Condition {
    public AndCondition {
        conditions = conditions == null ? List.of() : List.copyOf(conditions);
    }

    @Override
    public <R, A> R accept(ConditionVisitor<R, A> visitor, A argument) {
        return visitor.visitAnd(this, argument);
    }
}
