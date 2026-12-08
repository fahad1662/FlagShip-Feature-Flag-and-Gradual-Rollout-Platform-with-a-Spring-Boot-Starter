package io.flagship.core.operators;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.Date;

/** Converts attribute values from the evaluation context into strings, numbers and instants. */
public final class Values {
    private Values() {
    }

    /** String form used by string operators. Whole numbers print without ".0" so 5 and 5.0 both read "5". */
    public static String asString(Object value) {
        if (value instanceof String s) {
            return s;
        }
        if (value instanceof Double || value instanceof Float) {
            double d = ((Number) value).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e15) {
                return Long.toString((long) d);
            }
        }
        return String.valueOf(value);
    }

    /** Returns the number, or NaN when the value isn't numeric. */
    public static double asNumber(Object value) {
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        if (value instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
        }
        return Double.NaN;
    }

    /** Returns the instant, or null when the value isn't a date. Numbers are epoch milliseconds. */
    public static Instant asInstant(Object value) {
        return switch (value) {
            case Instant i -> i;
            case Date d -> d.toInstant();
            case OffsetDateTime o -> o.toInstant();
            case ZonedDateTime z -> z.toInstant();
            case LocalDate ld -> ld.atStartOfDay(ZoneOffset.UTC).toInstant();
            case LocalDateTime ldt -> ldt.toInstant(ZoneOffset.UTC);
            case Number n -> Instant.ofEpochMilli(n.longValue());
            case String s -> parseInstant(s);
            default -> null;
        };
    }

    /**
     * Parses ISO-8601 instants ("2026-01-01T10:00:00Z"), offset date-times and plain dates (UTC midnight).
     * Picks the parser from the text's shape so the hot path never throws and catches exceptions.
     */
    public static Instant parseInstant(String s) {
        String t = s.trim();
        try {
            if (t.length() == 10) {
                return LocalDate.parse(t).atStartOfDay(ZoneOffset.UTC).toInstant();
            }
            int tIndex = t.indexOf('T');
            if (tIndex < 0) {
                return null;
            }
            char last = t.charAt(t.length() - 1);
            if (last == 'Z' || last == 'z') {
                return Instant.parse(t);
            }
            String time = t.substring(tIndex);
            if (time.indexOf('+') >= 0 || time.indexOf('-') >= 0) {
                return OffsetDateTime.parse(t).toInstant();
            }
            return LocalDateTime.parse(t).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
