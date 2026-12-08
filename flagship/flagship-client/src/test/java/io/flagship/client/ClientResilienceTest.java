package io.flagship.client;

import com.fasterxml.jackson.databind.node.BooleanNode;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Flag;
import io.flagship.core.model.FlagType;
import io.flagship.core.model.Snapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** FR6: never wait more than 2 s at startup; start from the saved snapshot when the server is unreachable. */
class ClientResilienceTest {
    @TempDir
    Path tmp;

    private Path savedSnapshot() throws Exception {
        Flag f = Flag.builder("checkout", FlagType.BOOLEAN).booleanVariations().defaultVariation("on").build();
        Snapshot s = new Snapshot("demo", "production", 12, Instant.now(), Map.of(f.key(), f), Map.of());
        Path file = tmp.resolve("snapshot.json");
        FlagShipJson.mapper().writeValue(file.toFile(), s);
        return file;
    }

    @Test
    void startsFromDiskWithinTwoSecondsWhenServerHangs() throws Exception {
        Path file = savedSnapshot();
        // A "black hole" server: accepts connections and never answers.
        try (ServerSocket blackHole = new ServerSocket(0)) {
            List<Socket> held = new ArrayList<>();
            Thread acceptor = Thread.ofVirtual().start(() -> {
                try {
                    while (true) {
                        held.add(blackHole.accept());
                    }
                } catch (Exception ignored) {
                    // socket closed
                }
            });
            long t0 = System.nanoTime();
            try (FlagShipClient client = FlagShipClient.start(ClientConfig.builder("http://localhost:" + blackHole.getLocalPort(), "k")
                    .snapshotFile(file).startupTimeout(Duration.ofSeconds(10)) // capped to 2 s by design
                    .build())) {
                long ms = Duration.ofNanos(System.nanoTime() - t0).toMillis();
                assertThat(ms).isLessThan(2_500);
                assertThat(client.status().source()).isEqualTo(ClientStatus.Source.DISK);
                assertThat(client.isEnabled("checkout", EvaluationContext.of("u1"))).isTrue();
            }
            acceptor.interrupt();
        }
    }

    @Test
    void startsFromDiskWhenServerIsDown() throws Exception {
        Path file = savedSnapshot();
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) {
            closedPort = s.getLocalPort();
        }
        long t0 = System.nanoTime();
        try (FlagShipClient client = FlagShipClient.start(ClientConfig.builder("http://localhost:" + closedPort, "k")
                .snapshotFile(file).build())) {
            assertThat(Duration.ofNanos(System.nanoTime() - t0).toMillis()).isLessThan(2_500);
            assertThat(client.isEnabled("checkout", EvaluationContext.of("u1"))).isTrue();
            assertThat(client.status().snapshotVersion()).isEqualTo(12);
            // unknown flags and wrong types fall back to the caller's default, no exception
            assertThat(client.stringValue("checkout", EvaluationContext.of("u1"), "dflt")).isEqualTo("dflt");
            assertThat(client.boolValue("missing", null, true)).isTrue();
        }
    }

    @Test
    void startsEmptyWithoutSnapshotAndReturnsDefaults() throws Exception {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0)) {
            closedPort = s.getLocalPort();
        }
        try (FlagShipClient client = FlagShipClient.start(ClientConfig.builder("http://localhost:" + closedPort, "k")
                .snapshotFile(tmp.resolve("none.json")).build())) {
            assertThat(client.boolValue("checkout", EvaluationContext.of("u"), false)).isFalse();
            assertThat(client.status().source()).isEqualTo(ClientStatus.Source.NONE);
        }
    }

    @Test
    void resilientDecoratorSwallowsFailures() {
        FlagClient broken = new ResilientFlagClient(FlagShipClient.ofSnapshot(Snapshot.empty())) {
        };
        FlagClient throwing = new ResilientFlagClient(new ThrowingClient());
        assertThat(throwing.boolValue("x", EvaluationContext.of("u"), true)).isTrue();
        assertThat(throwing.stringValue("x", EvaluationContext.of("u"), "d")).isEqualTo("d");
        assertThat(throwing.jsonValue("x", EvaluationContext.of("u"), BooleanNode.TRUE)).isEqualTo(BooleanNode.TRUE);
        assertThat(throwing.evaluate("x", EvaluationContext.of("u")).reason().name()).isEqualTo("ERROR");
        throwing.track("goal", EvaluationContext.of("u"));
        assertThat(broken.isEnabled("x", EvaluationContext.of("u"))).isFalse();
    }

    private static final class ThrowingClient implements FlagClient {
        @Override public io.flagship.core.eval.EvaluationResult evaluate(String k, EvaluationContext c) { throw new IllegalStateException("boom"); }
        @Override public boolean boolValue(String k, EvaluationContext c, boolean d) { throw new IllegalStateException("boom"); }
        @Override public String stringValue(String k, EvaluationContext c, String d) { throw new IllegalStateException("boom"); }
        @Override public double numberValue(String k, EvaluationContext c, double d) { throw new IllegalStateException("boom"); }
        @Override public com.fasterxml.jackson.databind.JsonNode jsonValue(String k, EvaluationContext c, com.fasterxml.jackson.databind.JsonNode d) { throw new IllegalStateException("boom"); }
        @Override public void track(String g, EvaluationContext c, Double v) { throw new IllegalStateException("boom"); }
        @Override public void addChangeListener(FlagChangeListener l) { }
        @Override public void removeChangeListener(FlagChangeListener l) { }
        @Override public ClientStatus status() { return null; }
        @Override public void close() { }
    }
}
