package io.flagship.core.model;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import io.flagship.core.rules.Condition;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Fluent builder for {@link Flag}, used by tests, seed data and the sample app. */
public final class FlagBuilder {
    private final String key;
    private final FlagType type;
    private final List<Variation> variations = new ArrayList<>();
    private final List<Target> targets = new ArrayList<>();
    private final List<TargetingRule> rules = new ArrayList<>();
    private boolean killed;
    private String offVariation;
    private Rollout rollout;
    private String defaultVariation;
    private long version = 1;
    private String salt;

    FlagBuilder(String key, FlagType type) {
        this.key = key;
        this.type = type;
    }

    /** Adds {@code on=true} and {@code off=false}, with {@code off} as default and kill-switch variation. */
    public FlagBuilder booleanVariations() {
        variations.add(Variation.of("on", BooleanNode.TRUE));
        variations.add(Variation.of("off", BooleanNode.FALSE));
        offVariation = "off";
        defaultVariation = "off";
        return this;
    }

    public FlagBuilder variation(String variationKey, JsonNode value) {
        variations.add(Variation.of(variationKey, value));
        return this;
    }

    public FlagBuilder killed(boolean value) {
        this.killed = value;
        return this;
    }

    public FlagBuilder offVariation(String value) {
        this.offVariation = value;
        return this;
    }

    public FlagBuilder target(String variation, String... userKeys) {
        targets.add(new Target(variation, Set.of(userKeys)));
        return this;
    }

    public FlagBuilder rule(String id, Condition condition, String variation) {
        rules.add(new TargetingRule(id, null, condition, variation, null));
        return this;
    }

    public FlagBuilder rule(String id, Condition condition, Rollout ruleRollout) {
        rules.add(new TargetingRule(id, null, condition, null, ruleRollout));
        return this;
    }

    public FlagBuilder rollout(Rollout value) {
        this.rollout = value;
        return this;
    }

    public FlagBuilder defaultVariation(String value) {
        this.defaultVariation = value;
        return this;
    }

    public FlagBuilder version(long value) {
        this.version = value;
        return this;
    }

    public FlagBuilder salt(String value) {
        this.salt = value;
        return this;
    }

    public Flag build() {
        return new Flag(key, type, variations, killed, offVariation, targets, rules, rollout, defaultVariation,
                version, salt);
    }
}
