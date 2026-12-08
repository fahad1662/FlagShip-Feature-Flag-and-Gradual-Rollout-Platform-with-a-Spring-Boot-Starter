package io.flagship.core.rules;

import java.util.List;
import java.util.Set;

/** Visitor that collects problems in a rule tree (bad regex, bad version, unknown segment) before it is saved. */
public final class ValidatingVisitor implements ConditionVisitor<Void, List<String>> {
    private final Set<String> knownSegments;

    public ValidatingVisitor(Set<String> knownSegments) {
        this.knownSegments = knownSegments;
    }

    @Override
    public Void visitAttribute(AttributeCondition c, List<String> errors) {
        if (c.getAttribute().isBlank()) {
            errors.add("attribute name is empty");
        }
        if (c.getValues().isEmpty()) {
            errors.add("'" + c.getAttribute() + " " + c.getOperator().code() + "' has no values");
        }
        try {
            c.getOperator().strategy().compile(c.getValues());
        } catch (RuntimeException e) {
            errors.add("'" + c + "': " + e.getMessage());
        }
        return null;
    }

    @Override
    public Void visitAnd(AndCondition c, List<String> errors) {
        c.conditions().forEach(x -> x.accept(this, errors));
        return null;
    }

    @Override
    public Void visitOr(OrCondition c, List<String> errors) {
        c.conditions().forEach(x -> x.accept(this, errors));
        return null;
    }

    @Override
    public Void visitNot(NotCondition c, List<String> errors) {
        if (c.condition() == null) {
            errors.add("NOT has no condition");
        } else {
            c.condition().accept(this, errors);
        }
        return null;
    }

    @Override
    public Void visitSegment(SegmentCondition c, List<String> errors) {
        if (knownSegments != null && !knownSegments.contains(c.segment())) {
            errors.add("unknown segment '" + c.segment() + "'");
        }
        return null;
    }
}
