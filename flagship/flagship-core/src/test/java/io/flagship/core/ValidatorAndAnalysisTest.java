package io.flagship.core;

import io.flagship.core.eval.FlagAnalysis;
import io.flagship.core.eval.FlagValidator;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static io.flagship.core.operators.OperatorType.MATCHES;
import static io.flagship.core.rules.Conditions.attr;
import static io.flagship.core.rules.Conditions.inSegment;
import static org.assertj.core.api.Assertions.assertThat;

class ValidatorAndAnalysisTest {
    @Test
    void validFlagHasNoErrors() {
        assertThat(FlagValidator.validate(TestFlags.tenRuleFlag(), Set.of())).isEmpty();
    }

    @Test
    void reportsBadReferencesWeightsRegexAndSegments() {
        Flag bad = Flag.builder("bad flag!", FlagType.BOOLEAN).booleanVariations()
                .defaultVariation("maybe")
                .rule("r1", attr("email", MATCHES, "("), "on")
                .rule("r2", inSegment("ghost"), "on")
                .rollout(new Rollout(java.util.List.of(new io.flagship.core.model.WeightedVariation("on", 10)), null))
                .build();
        assertThat(FlagValidator.validate(bad, Set.of()))
                .anyMatch(e -> e.contains("flag key"))
                .anyMatch(e -> e.contains("'maybe'"))
                .anyMatch(e -> e.contains("regular expression"))
                .anyMatch(e -> e.contains("unknown segment 'ghost'"))
                .anyMatch(e -> e.contains("not 100%"));
    }

    @Test
    void detectsFullyRolledOutFlags() {
        Flag full = Flag.builder("f", FlagType.BOOLEAN).booleanVariations()
                .rollout(Rollout.percentage("on", "off", 100)).build();
        Flag partial = full.withRollout(Rollout.percentage("on", "off", 50));
        assertThat(FlagAnalysis.singleServedVariation(full)).contains("on");
        assertThat(FlagAnalysis.singleServedVariation(partial)).isEmpty();
        assertThat(FlagAnalysis.singleServedVariation(full.withKilled(true))).isEmpty();
    }
}
