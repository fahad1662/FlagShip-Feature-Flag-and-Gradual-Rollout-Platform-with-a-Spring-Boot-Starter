package io.flagship.core.model;

import java.util.Set;

/** FR2: individual user targeting, for example "users alice and bob always get variation on". */
public record Target(String variation, Set<String> userKeys) {
    public Target {
        userKeys = userKeys == null ? Set.of() : Set.copyOf(userKeys);
    }
}
