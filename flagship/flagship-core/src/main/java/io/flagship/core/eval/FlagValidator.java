package io.flagship.core.eval;

import io.flagship.core.model.Flag;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Target;
import io.flagship.core.model.TargetingRule;
import io.flagship.core.model.Variation;
import io.flagship.core.model.WeightedVariation;
import io.flagship.core.rules.ValidatingVisitor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Checks a flag before the server accepts it, so clients never receive a broken configuration. */
public final class FlagValidator {
    private FlagValidator() {
    }

    public static List<String> validate(Flag flag, Set<String> knownSegments) {
        List<String> errors = new ArrayList<>();
        if (flag.key() == null || !flag.key().matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}")) {
            errors.add("flag key must be 1-100 letters, digits, '.', '_' or '-'");
        }
        if (flag.type() == null) {
            errors.add("flag type is required");
        }
        if (flag.variations().size() < 2) {
            errors.add("a flag needs at least two variations");
        }
        Set<String> keys = new HashSet<>();
        for (Variation v : flag.variations()) {
            if (!keys.add(v.key())) {
                errors.add("duplicate variation '" + v.key() + "'");
            }
            if (flag.type() != null && !flag.type().accepts(v.value())) {
                errors.add("variation '" + v.key() + "' is not a " + flag.type() + " value");
            }
        }
        checkRef(errors, keys, flag.defaultVariation(), "default variation");
        checkRef(errors, keys, flag.offVariation(), "kill-switch (off) variation");
        Set<String> seenUsers = new HashSet<>();
        for (Target t : flag.targets()) {
            checkRef(errors, keys, t.variation(), "target variation");
            for (String u : t.userKeys()) {
                if (!seenUsers.add(u)) {
                    errors.add("user '" + u + "' is targeted more than once");
                }
            }
        }
        Set<String> ruleIds = new HashSet<>();
        ValidatingVisitor visitor = new ValidatingVisitor(knownSegments);
        for (TargetingRule r : flag.rules()) {
            String label = "rule '" + r.id() + "'";
            if (r.id() == null || r.id().isBlank()) {
                errors.add("every rule needs an id");
            } else if (!ruleIds.add(r.id())) {
                errors.add("duplicate " + label);
            }
            if (r.condition() == null) {
                errors.add(label + " has no condition");
            } else {
                r.condition().accept(visitor, errors);
            }
            if ((r.variation() == null) == (r.rollout() == null)) {
                errors.add(label + " must serve exactly one of: a variation or a rollout");
            }
            if (r.variation() != null) {
                checkRef(errors, keys, r.variation(), label + " variation");
            }
            if (r.rollout() != null) {
                checkRollout(errors, keys, r.rollout(), label + " rollout");
            }
        }
        if (flag.rollout() != null) {
            checkRollout(errors, keys, flag.rollout(), "rollout");
        }
        return errors;
    }

    private static void checkRollout(List<String> errors, Set<String> keys, Rollout rollout, String label) {
        if (rollout.weights().isEmpty()) {
            errors.add(label + " has no variations");
        }
        for (WeightedVariation w : rollout.weights()) {
            checkRef(errors, keys, w.variation(), label + " variation");
        }
        if (rollout.totalWeight() != Rollout.TOTAL_WEIGHT) {
            errors.add(label + " weights add up to " + rollout.totalWeight() / 1000.0 + "%, not 100%");
        }
    }

    private static void checkRef(List<String> errors, Set<String> keys, String ref, String label) {
        if (ref == null || ref.isBlank()) {
            errors.add(label + " is required");
        } else if (!keys.contains(ref)) {
            errors.add(label + " '" + ref + "' is not a variation of this flag");
        }
    }
}
