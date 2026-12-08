package io.flagship.core.model;

/**
 * One band of a percentage rollout. Weights are in thousandths of a percent,
 * so {@code 100_000} is 100% and {@code 10_000} is 10%.
 */
public record WeightedVariation(String variation, int weight) {
    public WeightedVariation {
        if (weight < 0 || weight > Rollout.TOTAL_WEIGHT) {
            throw new IllegalArgumentException("weight must be between 0 and " + Rollout.TOTAL_WEIGHT);
        }
    }
}
