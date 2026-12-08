package io.flagship.core;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.flagship.core.eval.FlagEvaluator;
import io.flagship.core.eval.Reason;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.flagship.core.operators.OperatorType.EQUALS;
import static io.flagship.core.rules.Conditions.attr;
import static org.assertj.core.api.Assertions.assertThat;

/** FR2: kill switch, then targets, then rules, then rollout, then default. */
class EvaluationOrderTest {
    private final FlagEvaluator evaluator = new FlagEvaluator();


    private static Flag flag(boolean killed) {
        return Flag.builder("f", FlagType.BOOLEAN).booleanVariations()
                .killed(killed)
                .target("off", "targeted-off")
                .rule("pro", attr("plan", EQUALS, "pro"), "on")
                .rollout(Rollout.percentage("on", "off", 100))
                .build();
    }

    private EvaluationResult eval(Flag f, EvaluationContext ctx) {
        return evaluator.evaluate(f, ctx, Map.of());
    }

    @Test
    void killSwitchBeatsEverything() {
        var r = eval(flag(true), EvaluationContext.builder("targeted-off").attribute("plan", "pro").build());
        assertThat(r.reason()).isEqualTo(Reason.KILL_SWITCH);
        assertThat(r.value().asBoolean()).isFalse();
    }

    @Test
    void targetBeatsRule() {
        var r = eval(flag(false), EvaluationContext.builder("targeted-off").attribute("plan", "pro").build());
        assertThat(r.reason()).isEqualTo(Reason.TARGET_MATCH);
        assertThat(r.variation()).isEqualTo("off");
    }

    @Test
    void ruleBeatsRollout() {
        var r = eval(flag(false), EvaluationContext.builder("someone").attribute("plan", "pro").build());
        assertThat(r.reason()).isEqualTo(Reason.RULE_MATCH);
        assertThat(r.ruleId()).isEqualTo("pro");
    }

    @Test
    void rolloutBeatsDefault() {
        var r = eval(flag(false), EvaluationContext.of("someone"));
        assertThat(r.reason()).isEqualTo(Reason.ROLLOUT);
        assertThat(r.inExperiment()).isTrue();
        assertThat(r.variation()).isEqualTo("on");
    }

    @Test
    void anonymousUsersSkipRolloutAndGetDefault() {
        var r = eval(flag(false), EvaluationContext.anonymous());
        assertThat(r.reason()).isEqualTo(Reason.DEFAULT);
        assertThat(r.variation()).isEqualTo("off");
    }

    @Test
    void brokenFlagReturnsErrorInsteadOfThrowing() {
        Flag broken = Flag.builder("b", FlagType.BOOLEAN).booleanVariations().defaultVariation("missing").build();
        var r = eval(broken, EvaluationContext.of("x"));
        assertThat(r.reason()).isEqualTo(Reason.ERROR);
        assertThat(r.value()).isNull();
    }

    @Test
    void unknownFlagIsNotFound() {
        assertThat(evaluator.evaluate(io.flagship.core.model.Snapshot.empty(), "nope", EvaluationContext.of("x")).reason())
                .isEqualTo(Reason.FLAG_NOT_FOUND);
    }
}
