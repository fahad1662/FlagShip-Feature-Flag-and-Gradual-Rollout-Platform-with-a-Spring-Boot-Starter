package io.flagship.core.operators;

import java.util.Collection;
import java.util.List;

/**
 * Strategy pattern: one implementation per comparison family. {@link #compile} parses the rule's
 * values once; {@link #test} runs on every evaluation and must not allocate much.
 */
public interface Operator {

    /** Parses rule values into a fast form. Throws {@link IllegalArgumentException} for bad values. */
    Object compile(List<String> values);

    /** Tests one attribute value against the compiled rule values. */
    boolean test(Object attributeValue, Object compiled);

    /** Tests a list-valued attribute (e.g. {@code groups = [admin, beta]}); default is "any element matches". */
    default boolean testCollection(Collection<?> attributeValues, Object compiled) {
        for (Object v : attributeValues) {
            if (v != null && test(v, compiled)) {
                return true;
            }
        }
        return false;
    }
}
