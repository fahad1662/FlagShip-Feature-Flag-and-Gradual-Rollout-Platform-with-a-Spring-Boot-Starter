package io.flagship.core.operators;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** The concrete operator strategies. Each is stateless and shared. */
final class Operators {
    private Operators() {
    }

    /** equals / in: the attribute equals one of the values. */
    static final class OneOf implements Operator {
        @Override
        public Object compile(List<String> values) {
            return Set.copyOf(new HashSet<>(values));
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean test(Object attributeValue, Object compiled) {
            return ((Set<String>) compiled).contains(Values.asString(attributeValue));
        }
    }

    /** contains: substring for text attributes, membership for list attributes. */
    static final class Contains implements Operator {
        @Override
        public Object compile(List<String> values) {
            return values.toArray(String[]::new);
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            String s = Values.asString(attributeValue);
            for (String v : (String[]) compiled) {
                if (s.contains(v)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean testCollection(Collection<?> attributeValues, Object compiled) {
            for (Object a : attributeValues) {
                String s = Values.asString(a);
                for (String v : (String[]) compiled) {
                    if (s.equals(v)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    static final class StartsWith implements Operator {
        @Override
        public Object compile(List<String> values) {
            return values.toArray(String[]::new);
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            String s = Values.asString(attributeValue);
            for (String v : (String[]) compiled) {
                if (s.startsWith(v)) {
                    return true;
                }
            }
            return false;
        }
    }

    static final class EndsWith implements Operator {
        @Override
        public Object compile(List<String> values) {
            return values.toArray(String[]::new);
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            String s = Values.asString(attributeValue);
            for (String v : (String[]) compiled) {
                if (s.endsWith(v)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** matches: the attribute matches one of the regular expressions (search, not full match). */
    static final class Regex implements Operator {
        @Override
        public Object compile(List<String> values) {
            Pattern[] patterns = new Pattern[values.size()];
            for (int i = 0; i < patterns.length; i++) {
                try {
                    patterns[i] = Pattern.compile(values.get(i));
                } catch (PatternSyntaxException e) {
                    throw new IllegalArgumentException("invalid regular expression '" + values.get(i) + "'");
                }
            }
            return patterns;
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            String s = Values.asString(attributeValue);
            for (Pattern p : (Pattern[]) compiled) {
                if (p.matcher(s).find()) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Semantic-version comparisons; {@code check} receives {@code compare(attribute, value)}. */
    static final class SemVerCompare implements Operator {
        private final IntPredicate check;

        SemVerCompare(IntPredicate check) {
            this.check = check;
        }

        @Override
        public Object compile(List<String> values) {
            return values.stream().map(SemVer::parse).toArray(SemVer[]::new);
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            SemVer actual = SemVer.tryParse(Values.asString(attributeValue));
            if (actual == null) {
                return false;
            }
            for (SemVer v : (SemVer[]) compiled) {
                if (check.test(actual.compareTo(v))) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Numeric comparisons. */
    static final class NumberCompare implements Operator {
        private final IntPredicate check;

        NumberCompare(IntPredicate check) {
            this.check = check;
        }

        @Override
        public Object compile(List<String> values) {
            double[] nums = new double[values.size()];
            for (int i = 0; i < nums.length; i++) {
                nums[i] = Values.asNumber(values.get(i));
                if (Double.isNaN(nums[i])) {
                    throw new IllegalArgumentException("not a number: '" + values.get(i) + "'");
                }
            }
            return nums;
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            double actual = Values.asNumber(attributeValue);
            if (Double.isNaN(actual)) {
                return false;
            }
            for (double v : (double[]) compiled) {
                if (check.test(Double.compare(actual, v))) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Date comparisons (before / after). */
    static final class DateCompare implements Operator {
        private final IntPredicate check;

        DateCompare(IntPredicate check) {
            this.check = check;
        }

        @Override
        public Object compile(List<String> values) {
            Instant[] instants = new Instant[values.size()];
            for (int i = 0; i < instants.length; i++) {
                instants[i] = Values.parseInstant(values.get(i));
                if (instants[i] == null) {
                    throw new IllegalArgumentException("not an ISO-8601 date: '" + values.get(i) + "'");
                }
            }
            return instants;
        }

        @Override
        public boolean test(Object attributeValue, Object compiled) {
            Instant actual = Values.asInstant(attributeValue);
            if (actual == null) {
                return false;
            }
            for (Instant v : (Instant[]) compiled) {
                if (check.test(actual.compareTo(v))) {
                    return true;
                }
            }
            return false;
        }
    }
}
