package io.flagship.core.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A flag as seen by one environment: its variations plus that environment's targeting.
 * This is the unit the server ships to clients inside a {@link Snapshot}.
 *
 * @param killed           FR2 kill switch; when true everyone gets {@code offVariation}
 * @param offVariation     variation served when the kill switch is on
 * @param defaultVariation FR1 default for this environment, served when nothing else matched
 * @param salt             optional extra input to the bucketing hash; change it to reshuffle a rollout
 */
public record Flag(String key, FlagType type, List<Variation> variations, boolean killed, String offVariation,
                   List<Target> targets, List<TargetingRule> rules, Rollout rollout, String defaultVariation,
                   long version, String salt) {

    public Flag {
        variations = variations == null ? List.of() : List.copyOf(variations);
        targets = targets == null ? List.of() : List.copyOf(targets);
        rules = rules == null ? List.of() : List.copyOf(rules);
    }

    @JsonIgnore
    public Optional<Variation> variation(String variationKey) {
        if (variationKey == null) {
            return Optional.empty();
        }
        for (Variation v : variations) {
            if (v.key().equals(variationKey)) {
                return Optional.of(v);
            }
        }
        return Optional.empty();
    }

    @JsonIgnore
    public Map<String, Variation> variationsByKey() {
        Map<String, Variation> map = new HashMap<>();
        variations.forEach(v -> map.put(v.key(), v));
        return map;
    }

    public Flag withKilled(boolean newKilled) {
        return new Flag(key, type, variations, newKilled, offVariation, targets, rules, rollout, defaultVariation,
                version, salt);
    }

    public Flag withRollout(Rollout newRollout) {
        return new Flag(key, type, variations, killed, offVariation, targets, rules, newRollout, defaultVariation,
                version, salt);
    }

    public Flag withVersion(long newVersion) {
        return new Flag(key, type, variations, killed, offVariation, targets, rules, rollout, defaultVariation,
                newVersion, salt);
    }

    public static FlagBuilder builder(String key, FlagType type) {
        return new FlagBuilder(key, type);
    }
}
