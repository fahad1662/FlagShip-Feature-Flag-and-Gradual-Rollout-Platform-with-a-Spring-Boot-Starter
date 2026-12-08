package io.flagship.core;

import io.flagship.core.bucketing.Murmur3Bucketing;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.FlagEvaluator;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** FR3 and QA4: deterministic, sticky bucketing. */
class StickyRolloutTest {
    private static final int USERS = 1_000_000;
    private final FlagEvaluator evaluator = new FlagEvaluator();

    private static Flag ramp(double percent) {
        return Flag.builder("new-search", FlagType.BOOLEAN).booleanVariations()
                .rollout(Rollout.percentage("on", "off", percent)).build();
    }

    @Test
    void murmurMatchesReferenceVectors() {
        // published MurmurHash3_x86_32 test vectors
        assertThat(Murmur3Bucketing.murmur3_32(new byte[0], 0)).isEqualTo(0);
        assertThat(Murmur3Bucketing.murmur3_32(new byte[0], 1)).isEqualTo(0x514E28B7);
        assertThat(Murmur3Bucketing.murmur3_32("hello".getBytes(StandardCharsets.UTF_8), 0)).isEqualTo(0x248bfa47);
        assertThat(Murmur3Bucketing.murmur3_32("The quick brown fox jumps over the lazy dog".getBytes(StandardCharsets.UTF_8), 0x9747b28c))
                .isEqualTo(0x2FA826CD);
    }

    @Test
    void rampFrom10To20KeepsEveryoneFromTheFirst10Percent() {
        Flag ten = ramp(10);
        Flag twenty = ramp(20);
        int inTen = 0;
        int inTwenty = 0;
        for (int i = 0; i < USERS; i++) {
            EvaluationContext ctx = EvaluationContext.of("user-" + i);
            boolean a = evaluator.evaluate(ten, ctx, Map.of()).value().asBoolean();
            boolean b = evaluator.evaluate(twenty, ctx, Map.of()).value().asBoolean();
            if (a) {
                inTen++;
                assertThat(b).as("user-%d was in the 10%% but left at 20%%", i).isTrue();
            }
            if (b) {
                inTwenty++;
            }
        }
        // distribution sanity: within 0.5 percentage points of the target
        assertThat(inTen / (double) USERS).isBetween(0.095, 0.105);
        assertThat(inTwenty / (double) USERS).isBetween(0.195, 0.205);
    }

    @Test
    void sameUserSameVariationAcrossEvaluatorInstances() {
        Flag f = ramp(50);
        FlagEvaluator other = new FlagEvaluator();
        for (int i = 0; i < 10_000; i++) {
            EvaluationContext ctx = EvaluationContext.of("u" + i);
            assertThat(other.evaluate(f, ctx, Map.of()).variation())
                    .isEqualTo(evaluator.evaluate(f, ctx, Map.of()).variation());
        }
    }

    @Test
    void differentFlagsBucketIndependently() {
        int both = 0;
        for (int i = 0; i < 100_000; i++) {
            int a = Murmur3Bucketing.INSTANCE.bucket("flag-a", null, "u" + i);
            int b = Murmur3Bucketing.INSTANCE.bucket("flag-b", null, "u" + i);
            if (a < 50_000 && b < 50_000) {
                both++;
            }
        }
        assertThat(both / 100_000.0).isBetween(0.24, 0.26);
    }
}
