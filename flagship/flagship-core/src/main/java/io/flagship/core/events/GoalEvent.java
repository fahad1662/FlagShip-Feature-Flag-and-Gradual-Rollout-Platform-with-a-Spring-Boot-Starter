package io.flagship.core.events;

import java.time.Instant;

/** FR8: a user reached a goal, such as "checkout-completed". {@code value} is optional (e.g. order amount). */
public record GoalEvent(String goalKey, String userKey, Double value, Instant timestamp) {
}
