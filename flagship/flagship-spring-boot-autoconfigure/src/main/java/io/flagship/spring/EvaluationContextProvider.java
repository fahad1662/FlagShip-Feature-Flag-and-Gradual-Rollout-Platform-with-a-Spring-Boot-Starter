package io.flagship.spring;

import io.flagship.core.eval.EvaluationContext;

/**
 * Supplies the "current user" for {@code @FeatureFlag} checks. The starter registers a default
 * (Spring Security principal if present, otherwise anonymous). Declare your own bean to add
 * attributes such as country or plan.
 */
@FunctionalInterface
public interface EvaluationContextProvider {
    EvaluationContext currentContext();
}
