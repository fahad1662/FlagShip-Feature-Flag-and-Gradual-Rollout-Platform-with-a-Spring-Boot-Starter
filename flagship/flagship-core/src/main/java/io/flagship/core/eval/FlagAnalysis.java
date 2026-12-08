package io.flagship.core.eval;

import io.flagship.core.model.Flag;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Target;
import io.flagship.core.model.TargetingRule;
import io.flagship.core.model.WeightedVariation;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/** Static checks over a flag's configuration, used by FR9 hygiene. */
public final class FlagAnalysis {
    private FlagAnalysis() {
    }

    /**
     * Returns the variation if every possible user gets the same one ("fully rolled out"), otherwise empty.
     * A killed flag is not considered rolled out.
     */
    public static Optional<String> singleServedVariation(Flag flag) {
        if (flag.killed()) {
            return Optional.empty();
        }
        Set<String> reachable = new HashSet<>();
        for (Target t : flag.targets()) {
            if (!t.userKeys().isEmpty()) {
                reachable.add(t.variation());
            }
        }
        for (TargetingRule r : flag.rules()) {
            if (r.rollout() != null) {
                addRollout(reachable, r.rollout());
            } else if (r.variation() != null) {
                reachable.add(r.variation());
            }
        }
        boolean rolloutCoversAll = flag.rollout() != null && flag.rollout().totalWeight() == Rollout.TOTAL_WEIGHT;
        if (flag.rollout() != null) {
            addRollout(reachable, flag.rollout());
        }
        if (!rolloutCoversAll && flag.defaultVariation() != null) {
            reachable.add(flag.defaultVariation());
        }
        return reachable.size() == 1 ? Optional.of(reachable.iterator().next()) : Optional.empty();
    }

    private static void addRollout(Set<String> reachable, Rollout rollout) {
        for (WeightedVariation w : rollout.weights()) {
            if (w.weight() > 0) {
                reachable.add(w.variation());
            }
        }
    }
}
