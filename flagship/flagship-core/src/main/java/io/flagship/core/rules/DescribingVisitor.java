package io.flagship.core.rules;

import java.util.stream.Collectors;

/** Visitor that renders a rule tree as readable text for the admin UI, e.g. {@code country in [BD] AND plan = pro}. */
public final class DescribingVisitor implements ConditionVisitor<String, Void> {
    public static final DescribingVisitor INSTANCE = new DescribingVisitor();

    public static String describe(Condition condition) {
        return condition == null ? "everyone" : condition.accept(INSTANCE, null);
    }

    @Override
    public String visitAttribute(AttributeCondition c, Void unused) {
        String vals = c.getValues().size() == 1 ? c.getValues().getFirst() : c.getValues().toString();
        return c.getAttribute() + " " + c.getOperator().label() + " " + vals;
    }

    @Override
    public String visitAnd(AndCondition c, Void unused) {
        return join(c.conditions().stream().map(x -> wrap(x)).collect(Collectors.joining(" AND ")), "everyone");
    }

    @Override
    public String visitOr(OrCondition c, Void unused) {
        return join(c.conditions().stream().map(x -> wrap(x)).collect(Collectors.joining(" OR ")), "nobody");
    }

    @Override
    public String visitNot(NotCondition c, Void unused) {
        return "NOT " + wrap(c.condition());
    }

    @Override
    public String visitSegment(SegmentCondition c, Void unused) {
        return "in segment '" + c.segment() + "'";
    }

    private String wrap(Condition child) {
        String s = child.accept(this, null);
        boolean compound = (child instanceof AndCondition a && a.conditions().size() > 1)
                || (child instanceof OrCondition o && o.conditions().size() > 1);
        return compound ? "(" + s + ")" : s;
    }

    private static String join(String s, String emptyText) {
        return s.isEmpty() ? emptyText : s;
    }
}
