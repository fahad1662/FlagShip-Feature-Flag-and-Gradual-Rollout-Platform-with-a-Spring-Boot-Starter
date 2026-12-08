package io.flagship.core.events;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What a client sends to {@code POST /sdk/v1/events}: exposures and goals for experiments (FR8)
 * plus evaluation counts per flag since the last batch, which feed flag hygiene (FR9).
 */
public record EventBatch(String clientId, Instant sentAt, List<ExposureEvent> exposures, List<GoalEvent> goals,
                         Map<String, Long> evaluations) {
    public EventBatch {
        exposures = exposures == null ? List.of() : List.copyOf(exposures);
        goals = goals == null ? List.of() : List.copyOf(goals);
        evaluations = evaluations == null ? Map.of() : Map.copyOf(evaluations);
    }

    public boolean isEmpty() {
        return exposures.isEmpty() && goals.isEmpty() && evaluations.isEmpty();
    }
}
