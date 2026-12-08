package io.flagship.core.model;

import java.util.ArrayList;
import java.util.List;

/**
 * FR2/FR3: a percentage rollout. Users are placed in a bucket from 0 to 99,999 by hashing the
 * flag key and the user key. The bands are laid out in list order, so raising the first band
 * from 10% to 20% only adds users; nobody already in the first 10% leaves it.
 *
 * @param weights  bands in order; weights must add up to {@link #TOTAL_WEIGHT}
 * @param bucketBy context attribute used for bucketing; {@code null} or {@code "key"} means the user key
 */
public record Rollout(List<WeightedVariation> weights, String bucketBy) {
    public static final int TOTAL_WEIGHT = 100_000;

    public Rollout {
        weights = weights == null ? List.of() : List.copyOf(weights);
    }

    public int totalWeight() {
        int sum = 0;
        for (WeightedVariation w : weights) {
            sum += w.weight();
        }
        return sum;
    }

    /** Returns the variation whose band contains the bucket, or {@code null} if weights don't cover it. */
    public String variationFor(int bucket) {
        int upper = 0;
        for (WeightedVariation w : weights) {
            upper += w.weight();
            if (bucket < upper) {
                return w.variation();
            }
        }
        return null;
    }

    /** Convenience for the common boolean ramp: {@code percent}% get {@code onVariation}, the rest {@code offVariation}. */
    public static Rollout percentage(String onVariation, String offVariation, double percent) {
        int on = (int) Math.round(percent * 1000);
        List<WeightedVariation> list = new ArrayList<>();
        list.add(new WeightedVariation(onVariation, on));
        list.add(new WeightedVariation(offVariation, TOTAL_WEIGHT - on));
        return new Rollout(list, null);
    }
}
