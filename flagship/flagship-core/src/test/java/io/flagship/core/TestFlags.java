package io.flagship.core;

import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.rules.Condition;

import static io.flagship.core.operators.OperatorType.*;
import static io.flagship.core.rules.Conditions.*;

/** Shared flag fixtures. */
public final class TestFlags {
    private TestFlags() {
    }

    /** A realistic flag with ten rules, used by the QA1 speed test. The user matches none, so all ten run. */
    public static Flag tenRuleFlag() {
        var b = Flag.builder("checkout-v2", FlagType.BOOLEAN).booleanVariations()
                .target("on", "alice", "bob", "carol");
        Condition[] rules = {
                attr("country", IN, "US", "CA", "GB"),
                and(attr("plan", EQUALS, "enterprise"), attr("seats", GTE, "100")),
                attr("email", ENDS_WITH, "@flagship.io"),
                attr("appVersion", SEMVER_GTE, "9.0.0"),
                attr("email", MATCHES, "^qa-[0-9]+@"),
                attr("signupDate", BEFORE, "2015-01-01"),
                or(attr("groups", CONTAINS, "staff"), attr("groups", CONTAINS, "beta")),
                and(attr("device", EQUALS, "ios"), attr("osVersion", SEMVER_LT, "12.0")),
                not(attr("country", NOT_IN, "JP")),
                attr("betaOptIn", EQUALS, "true"),
        };
        for (int i = 0; i < rules.length; i++) {
            b.rule("r" + i, rules[i], "on");
        }
        return b.rollout(Rollout.percentage("on", "off", 25)).build();
    }
}
