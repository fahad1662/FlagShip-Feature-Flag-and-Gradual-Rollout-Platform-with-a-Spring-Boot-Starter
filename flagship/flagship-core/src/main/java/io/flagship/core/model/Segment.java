package io.flagship.core.model;

import io.flagship.core.rules.Condition;

import java.util.Set;

/**
 * A reusable, named audience such as "beta testers" or "Bangladesh mobile users".
 * Excluded users never match, included users always match, and everyone else is checked
 * against the condition.
 */
public record Segment(String key, String name, String description, Set<String> included, Set<String> excluded,
                      Condition condition) {
    public Segment {
        included = included == null ? Set.of() : Set.copyOf(included);
        excluded = excluded == null ? Set.of() : Set.copyOf(excluded);
    }
}
