package io.flagship.core.eval;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Outcome of one evaluation.
 *
 * @param variation    served variation key, or null when the flag is missing or broken
 * @param value        served value, or null in the same cases
 * @param ruleId       id of the matched rule for {@link Reason#RULE_MATCH}
 * @param inExperiment true when the user was assigned by a percentage split; only these
 *                     assignments are random, so only they count as experiment exposures (FR8)
 */
public record EvaluationResult(String flagKey, String variation, JsonNode value, Reason reason, String ruleId,
                               long flagVersion, boolean inExperiment, String errorMessage) {

    public static EvaluationResult notFound(String flagKey) {
        return new EvaluationResult(flagKey, null, null, Reason.FLAG_NOT_FOUND, null, 0, false, "flag not found");
    }

    public static EvaluationResult error(String flagKey, long version, String message) {
        return new EvaluationResult(flagKey, null, null, Reason.ERROR, null, version, false, message);
    }

    public boolean isSuccess() {
        return value != null;
    }
}
