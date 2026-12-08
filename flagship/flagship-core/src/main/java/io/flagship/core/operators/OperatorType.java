package io.flagship.core.operators;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

/**
 * FR2: the attribute operators. Each constant pairs a JSON code with its {@link Operator} strategy.
 * Negated operators ({@code not_in}, {@code not_contains}...) reuse the positive strategy and flip
 * the answer, so "groups not_contains admin" is true only if no group is admin.
 */
public enum OperatorType {
    EQUALS("equals", "=", new Operators.OneOf(), false),
    NOT_EQUALS("not_equals", "≠", new Operators.OneOf(), true),
    IN("in", "in", new Operators.OneOf(), false),
    NOT_IN("not_in", "not in", new Operators.OneOf(), true),
    CONTAINS("contains", "contains", new Operators.Contains(), false),
    NOT_CONTAINS("not_contains", "does not contain", new Operators.Contains(), true),
    STARTS_WITH("starts_with", "starts with", new Operators.StartsWith(), false),
    ENDS_WITH("ends_with", "ends with", new Operators.EndsWith(), false),
    MATCHES("matches", "matches regex", new Operators.Regex(), false),
    SEMVER_EQ("semver_eq", "= version", new Operators.SemVerCompare(c -> c == 0), false),
    SEMVER_GT("semver_gt", "> version", new Operators.SemVerCompare(c -> c > 0), false),
    SEMVER_GTE("semver_gte", "≥ version", new Operators.SemVerCompare(c -> c >= 0), false),
    SEMVER_LT("semver_lt", "< version", new Operators.SemVerCompare(c -> c < 0), false),
    SEMVER_LTE("semver_lte", "≤ version", new Operators.SemVerCompare(c -> c <= 0), false),
    GT("gt", ">", new Operators.NumberCompare(c -> c > 0), false),
    GTE("gte", "≥", new Operators.NumberCompare(c -> c >= 0), false),
    LT("lt", "<", new Operators.NumberCompare(c -> c < 0), false),
    LTE("lte", "≤", new Operators.NumberCompare(c -> c <= 0), false),
    BEFORE("before", "before", new Operators.DateCompare(c -> c < 0), false),
    AFTER("after", "after", new Operators.DateCompare(c -> c > 0), false);

    private final String code;
    private final String label;
    private final Operator strategy;
    private final boolean negated;

    OperatorType(String code, String label, Operator strategy, boolean negated) {
        this.code = code;
        this.label = label;
        this.strategy = strategy;
        this.negated = negated;
    }

    @JsonValue
    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public Operator strategy() {
        return strategy;
    }

    public boolean negated() {
        return negated;
    }

    @JsonCreator
    public static OperatorType fromCode(String code) {
        String c = code.trim().toLowerCase(Locale.ROOT);
        for (OperatorType t : values()) {
            if (t.code.equals(c) || t.name().equalsIgnoreCase(c)) {
                return t;
            }
        }
        throw new IllegalArgumentException("unknown operator '" + code + "'");
    }
}
