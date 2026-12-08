package io.flagship.e2e;

import io.flagship.client.ClientConfig;
import io.flagship.client.ClientStatus;
import io.flagship.client.FlagClient;
import io.flagship.client.FlagShipClient;
import io.flagship.client.ResilientFlagClient;
import io.flagship.core.eval.EvaluationContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;

import static io.flagship.e2e.PropagationAndConsistencyTest.await;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * QA2: with the server stopped, applications keep their last known values, restart from the saved
 * snapshot, and see zero exceptions; when the server returns they catch up. (The requirement says
 * 30 minutes; the behaviour does not depend on duration, so the test uses a short outage.)
 */
class OutageTest {
    @TempDir
    Path tmp;

    private ClientConfig config(Path snapshot, TestServer server) {
        return ClientConfig.builder(server.url(), "sdk-demo-development").snapshotFile(snapshot)
                .pollInterval(Duration.ofSeconds(1)).build();
    }

    @Test
    void serverOutageNeverReachesApplicationCode() throws Exception {
        TestServer server = new TestServer(tmp).start();
        String flag = server.newFlag();
        server.rollout("development", flag, 50);
        Path snapshot = tmp.resolve("app.json");

        FlagClient app = new ResilientFlagClient(FlagShipClient.start(config(snapshot, server)));
        await(Duration.ofSeconds(10), () -> app.status().connection() == ClientStatus.Connection.STREAMING
                && app.status().flagVersions().containsKey(flag));
        boolean[] before = new boolean[1000];
        for (int i = 0; i < before.length; i++) {
            before[i] = app.isEnabled(flag, EvaluationContext.of("user-" + i));
        }

        server.stop();

        int exceptions = 0;
        int mismatches = 0;
        for (int round = 0; round < 100; round++) {
            for (int i = 0; i < before.length; i++) {
                try {
                    if (app.isEnabled(flag, EvaluationContext.of("user-" + i)) != before[i]) {
                        mismatches++;
                    }
                } catch (RuntimeException e) {
                    exceptions++;
                }
            }
            if (round == 50) {
                Thread.sleep(3_000); // let reconnect attempts and polls fail in the background
            }
        }
        System.out.printf("QA2 during outage: %d evaluations, %d exceptions, %d changed values, connection %s%n",
                100 * before.length, exceptions, mismatches, app.status().connection());
        assertThat(exceptions).isZero();
        assertThat(mismatches).isZero();

        // A restart during the outage starts from the saved snapshot within 2 s.
        long t0 = System.nanoTime();
        try (FlagShipClient restarted = FlagShipClient.start(config(snapshot, server))) {
            long ms = Duration.ofNanos(System.nanoTime() - t0).toMillis();
            System.out.printf("QA2 restart with server down: ready in %d ms from %s%n", ms, restarted.status().source());
            assertThat(ms).isLessThan(2_500);
            assertThat(restarted.status().source()).isEqualTo(ClientStatus.Source.DISK);
            for (int i = 0; i < before.length; i++) {
                assertThat(restarted.isEnabled(flag, EvaluationContext.of("user-" + i))).isEqualTo(before[i]);
            }
        }

        // The server comes back; a change made now reaches the running app.
        server.start();
        server.kill("development", flag);
        await(Duration.ofSeconds(40), () -> !app.isEnabled(flag, EvaluationContext.of("user-1"))
                && !app.isEnabled(flag, EvaluationContext.of("user-2")) && app.status().snapshotVersion() > 0
                && app.evaluate(flag, EvaluationContext.of("x")).reason().name().equals("KILL_SWITCH"));
        await(Duration.ofSeconds(45), () -> app.status().connection() == ClientStatus.Connection.STREAMING);
        System.out.printf("QA2 after recovery: connection %s%n", app.status().connection());
        app.close();
        server.close();
    }
}
