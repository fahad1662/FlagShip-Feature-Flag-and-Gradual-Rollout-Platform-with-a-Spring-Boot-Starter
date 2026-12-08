package io.flagship.client;

import java.util.Set;

/** Observer pattern: notified on the client's background thread when flags change. Keep it quick. */
@FunctionalInterface
public interface FlagChangeListener {
    void onFlagsChanged(Set<String> changedFlagKeys, long snapshotVersion);
}
