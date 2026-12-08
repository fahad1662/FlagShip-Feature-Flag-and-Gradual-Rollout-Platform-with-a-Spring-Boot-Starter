package io.flagship.core.rules;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Composite pattern: a rule is a tree of conditions. Leaves compare one attribute; branches combine
 * children with AND, OR or NOT, or refer to a reusable segment. Operations over the tree
 * (matching, describing, validating) are written as {@link ConditionVisitor}s, so new operations
 * don't require touching the node classes.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = AttributeCondition.class, name = "attribute"),
        @JsonSubTypes.Type(value = AndCondition.class, name = "and"),
        @JsonSubTypes.Type(value = OrCondition.class, name = "or"),
        @JsonSubTypes.Type(value = NotCondition.class, name = "not"),
        @JsonSubTypes.Type(value = SegmentCondition.class, name = "segment")
})
public sealed interface Condition permits AttributeCondition, AndCondition, OrCondition, NotCondition, SegmentCondition {

    <R, A> R accept(ConditionVisitor<R, A> visitor, A argument);
}
