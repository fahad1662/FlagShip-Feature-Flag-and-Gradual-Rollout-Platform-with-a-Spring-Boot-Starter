package io.flagship.core.events;

import java.time.Instant;

/** FR8: a user was assigned a variation by a percentage split. */
public record ExposureEvent(String flagKey, String variation, String userKey, long flagVersion, Instant timestamp) {
}
