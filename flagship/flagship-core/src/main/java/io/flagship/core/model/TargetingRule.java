package io.flagship.core.model;

import io.flagship.core.rules.Condition;

/**
 * FR2: a segment rule. When {@link #condition()} matches, the rule serves either a fixed
 * {@link #variation()} or a percentage {@link #rollout()}.
 */
public record TargetingRule(String id, String description, Condition condition, String variation, Rollout rollout) {
}
