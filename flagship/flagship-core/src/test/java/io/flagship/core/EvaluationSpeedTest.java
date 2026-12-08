package io.flagship.core;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.FlagEvaluator;
import io.flagship.core.model.Flag;
import io.flagship.core.model.Snapshot;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * QA1 speed check: p99 of one evaluation of a ten-rule flag must be at most 50 µs.
 * This is a coarse in-test measurement (each sample times a batch of 100 calls to hide timer cost);
 * the JMH-style numbers in docs/QUALITY.md come from the same harness run longer.
 */
class EvaluationSpeedTest {
    @Test
    void tenRuleFlagP99IsUnder50Microseconds() {
        Flag flag = TestFlags.tenRuleFlag();
        Snapshot snapshot = new Snapshot("p", "e", 1, Instant.now(), Map.of(flag.key(), flag), Map.of());
        FlagEvaluator evaluator = new FlagEvaluator();
        EvaluationContext[] users = new EvaluationContext[1000];
        for (int i = 0; i < users.length; i++) {
            users[i] = EvaluationContext.builder("user-" + i)
                    .attribute("country", "BD").attribute("plan", "free").attribute("seats", 3)
                    .attribute("email", "user" + i + "@example.com").attribute("appVersion", "2.3.1")
                    .attribute("signupDate", "2024-05-01").attribute("groups", List.of("customers"))
                    .attribute("device", "android").attribute("osVersion", "14.0").attribute("betaOptIn", false)
                    .build();
        }
        long sink = 0;
        for (int i = 0; i < 200_000; i++) { // warm up the JIT
            sink += evaluator.evaluate(snapshot, flag.key(), users[i % users.length]).variation().length();
        }
        int samples = 5_000;
        int batch = 100;
        long[] perCallNanos = new long[samples];
        for (int s = 0; s < samples; s++) {
            long t0 = System.nanoTime();
            for (int i = 0; i < batch; i++) {
                sink += evaluator.evaluate(snapshot, flag.key(), users[(s * batch + i) % users.length]).variation().length();
            }
            perCallNanos[s] = (System.nanoTime() - t0) / batch;
        }
        Arrays.sort(perCallNanos);
        long p50 = perCallNanos[samples / 2];
        long p99 = perCallNanos[(int) (samples * 0.99)];
        System.out.printf("QA1 ten-rule evaluation: p50=%d ns, p99=%d ns (sink %d)%n", p50, p99, sink);
        assertThat(p99).isLessThanOrEqualTo(50_000);
    }
}
