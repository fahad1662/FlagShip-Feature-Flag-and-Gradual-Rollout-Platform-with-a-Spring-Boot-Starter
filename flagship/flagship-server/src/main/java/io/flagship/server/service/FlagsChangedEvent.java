package io.flagship.server.service;

import java.util.Set;

/** Observer pattern: published after a change commits; listeners push new snapshots to clients. */
public record FlagsChangedEvent(Set<Long> environmentIds) {
}
