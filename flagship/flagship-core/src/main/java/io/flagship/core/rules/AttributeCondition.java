package io.flagship.core.rules;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.flagship.core.operators.OperatorType;

import java.util.List;
import java.util.Objects;

/**
 * Leaf of the rule tree: compares one context attribute with a list of values, for example
 * {@code country in [BD, IN]} or {@code appVersion semver_gte [2.4.0]}. The attribute {@code key}
 * means the user key. If the user has no such attribute, the condition does not match.
 *
 * <p>The operator pre-parses the values (regex patterns, versions, dates) the first time the
 * condition runs and caches them here, so later evaluations do no parsing.
 */
public final class AttributeCondition implements Condition {
    private final String attribute;
    private final OperatorType operator;
    private final List<String> values;

    /** Values pre-parsed by the operator strategy; benign race, the result is always the same. */
    @JsonIgnore
    private volatile Object compiled;

    @JsonCreator
    public AttributeCondition(@JsonProperty("attribute") String attribute,
                              @JsonProperty("operator") OperatorType operator,
                              @JsonProperty("values") List<String> values) {
        this.attribute = Objects.requireNonNull(attribute, "attribute");
        this.operator = Objects.requireNonNull(operator, "operator");
        this.values = values == null ? List.of() : List.copyOf(values);
    }

    public String getAttribute() {
        return attribute;
    }

    public OperatorType getOperator() {
        return operator;
    }

    public List<String> getValues() {
        return values;
    }

    /** Returns the operator's pre-parsed form of {@link #getValues()}, parsing it on first use. */
    @JsonIgnore
    public Object compiledValues() {
        Object c = compiled;
        if (c == null) {
            c = operator.strategy().compile(values);
            compiled = c;
        }
        return c;
    }

    @Override
    public <R, A> R accept(ConditionVisitor<R, A> visitor, A argument) {
        return visitor.visitAttribute(this, argument);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AttributeCondition other && attribute.equals(other.attribute)
                && operator == other.operator && values.equals(other.values);
    }

    @Override
    public int hashCode() {
        return Objects.hash(attribute, operator, values);
    }

    @Override
    public String toString() {
        return attribute + " " + operator.code() + " " + values;
    }
}
