package io.flagship.server.service;

import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Target;
import io.flagship.core.model.TargetingRule;
import io.flagship.core.model.Variation;

import java.util.List;

/**
 * A flag's targeting in one environment, as stored and versioned (FR7). Together with the flag's
 * variations it becomes the {@link Flag} shipped to clients.
 */
public record FlagConfig(boolean killed, String offVariation, List<Target> targets, List<TargetingRule> rules,
                         Rollout rollout, String defaultVariation, String salt) {

    public FlagConfig {
        targets = targets == null ? List.of() : List.copyOf(targets);
        rules = rules == null ? List.of() : List.copyOf(rules);
    }

    public Flag toFlag(String key, FlagType type, List<Variation> variations, long version) {
        return new Flag(key, type, variations, killed, offVariation, targets, rules, rollout, defaultVariation,
                version, salt);
    }

    public FlagConfig withKilled(boolean value) {
        return new FlagConfig(value, offVariation, targets, rules, rollout, defaultVariation, salt);
    }

    public FlagConfig withRollout(Rollout value) {
        return new FlagConfig(killed, offVariation, targets, rules, value, defaultVariation, salt);
    }

    /** Initial targeting for a new flag: off variation served to everyone. */
    public static FlagConfig initial(List<Variation> variations, FlagType type) {
        String off = type == FlagType.BOOLEAN && variations.stream().anyMatch(v -> v.key().equals("off"))
                ? "off" : variations.getFirst().key();
        return new FlagConfig(false, off, List.of(), List.of(), null, off, null);
    }
}
