package io.flagship.client;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Snapshot;
import io.flagship.core.rules.Condition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static io.flagship.core.operators.OperatorType.*;
import static io.flagship.core.rules.Conditions.*;
import static org.assertj.core.api.Assertions.assertThat;

/** QA1 memory: the client adds at most 20 MB of heap with 1,000 flags (10 rules each) loaded. */
class ClientFootprintTest {
    @TempDir
    Path tmp;

    @Test
    void thousandFlagsFitInTwentyMegabytes() throws Exception {
        Map<String, Flag> flags = new HashMap<>();
        for (int i = 0; i < 1000; i++) {
            var b = Flag.builder("flag-" + i, FlagType.BOOLEAN).booleanVariations().target("on", "qa-" + i, "staff-" + i);
            for (int r = 0; r < 10; r++) {
                Condition c = and(attr("country", IN, "BD", "IN", "US", "C" + r),
                        attr("appVersion", SEMVER_GTE, "2." + r + ".0"),
                        attr("email", MATCHES, "^user" + r + "[0-9]+@example\\.com$"));
                b.rule("rule-" + r, c, "on");
            }
            flags.put("flag-" + i, b.rollout(Rollout.percentage("on", "off", i % 100)).build());
        }
        Path file = tmp.resolve("big.json");
        FlagShipJson.mapper().writeValue(file.toFile(), new Snapshot("p", "e", 1, Instant.now(), flags, Map.of()));
        flags = null;

        long before = usedHeapAfterGc();
        FlagShipClient client = FlagShipClient.start(ClientConfig.builder("http://localhost:1", "k")
                .snapshotFile(file).offline(true).build());
        // evaluate every flag once so regex and version caches are filled too
        EvaluationContext ctx = EvaluationContext.builder("u1").attribute("country", "BD")
                .attribute("appVersion", "1.0.0").attribute("email", "x@y.z").build();
        for (int i = 0; i < 1000; i++) {
            client.isEnabled("flag-" + i, ctx);
        }
        long after = usedHeapAfterGc();
        long mb = (after - before) / (1024 * 1024);
        System.out.printf("QA1 heap with 1,000 flags x 10 rules: %.1f MB%n", (after - before) / (1024.0 * 1024.0));
        assertThat(client.currentSnapshot().flags()).hasSize(1000);
        assertThat(mb).isLessThan(20);
        client.close();
    }

    private static long usedHeapAfterGc() throws InterruptedException {
        for (int i = 0; i < 4; i++) {
            System.gc();
            Thread.sleep(100);
        }
        return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
    }
}
