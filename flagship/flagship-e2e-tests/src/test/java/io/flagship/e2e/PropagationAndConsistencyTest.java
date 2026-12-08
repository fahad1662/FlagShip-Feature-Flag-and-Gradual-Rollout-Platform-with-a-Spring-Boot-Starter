package io.flagship.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.client.ClientConfig;
import io.flagship.client.ClientStatus;
import io.flagship.client.FlagShipClient;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/** QA3 (kill switch reaches 50 instances within 5 s at p95) and QA4 (1,000,000-user consistency, sticky ramp). */
class PropagationAndConsistencyTest {
    @TempDir
    static Path tmp;
    static TestServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = new TestServer(tmp).start();
    }

    @AfterAll
    static void stopServer() {
        server.close();
    }

    private static FlagShipClient client(String name) {
        return FlagShipClient.start(ClientConfig.builder(server.url(), "sdk-demo-development")
                .snapshotFile(tmp.resolve(name + ".json")).sendEvents(false).build());
    }

    static void await(Duration max, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + max.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not met within " + max);
            }
            Thread.sleep(20);
        }
    }

    @Test
    void killSwitchReaches50InstancesWithin5SecondsAtP95() throws Exception {
        String flag = server.newFlag();
        server.rollout("development", flag, 100);
        List<FlagShipClient> clients = new ArrayList<>();
        Map<Integer, Long> seenAt = new ConcurrentHashMap<>();
        try {
            for (int i = 0; i < 50; i++) {
                FlagShipClient c = client("qa3-" + i);
                int idx = i;
                c.addChangeListener((keys, version) -> {
                    if (keys.contains(flag) && c.currentSnapshot().flag(flag).killed()) {
                        seenAt.putIfAbsent(idx, System.nanoTime());
                    }
                });
                clients.add(c);
            }
            await(Duration.ofSeconds(20), () -> clients.stream().allMatch(c ->
                    c.status().connection() == ClientStatus.Connection.STREAMING
                            && c.isEnabled(flag, EvaluationContext.of("u"))));

            long t0 = System.nanoTime();
            server.kill("development", flag);
            await(Duration.ofSeconds(10), () -> seenAt.size() == 50);

            long[] ms = seenAt.values().stream().mapToLong(t -> TimeUnit.NANOSECONDS.toMillis(t - t0)).sorted().toArray();
            long p50 = ms[24];
            long p95 = ms[(int) Math.ceil(0.95 * 50) - 1];
            System.out.printf("QA3 kill switch to 50 instances: p50=%d ms, p95=%d ms, max=%d ms%n", p50, p95, ms[49]);
            assertThat(p95).isLessThan(5_000);
            for (FlagShipClient c : clients) {
                assertThat(c.isEnabled(flag, EvaluationContext.of("anyone"))).isFalse();
            }
        } finally {
            clients.forEach(FlagShipClient::close);
        }
    }

    @Test
    void clientMatchesServerPreviewForOneMillionUsersAndRampIsSticky() throws Exception {
        int users = 1_000_000;
        String flag = server.newFlag();
        try (FlagShipClient client = client("qa4")) {
            JsonNode change = server.rollout("development", flag, 10);
            assertThat(change.get("status").asText()).isEqualTo("APPLIED");
            await(Duration.ofSeconds(5), () -> client.currentSnapshot().flag(flag) != null
                    && client.currentSnapshot().flag(flag).rollout() != null);

            // 1) server preview digest vs the starter's own evaluations, user by user
            JsonNode serverDigest = server.api("POST", "/api/projects/demo/environments/development/flags/" + flag
                    + "/preview/digest", Map.of("prefix", "user-", "count", users));
            BitSet onAt10 = new BitSet(users);
            String clientDigest = digest(client, flag, users, onAt10);
            System.out.printf("QA4 server digest %s, client digest %s, on at 10%%: %d%n",
                    serverDigest.get("sha256").asText(), clientDigest, onAt10.cardinality());
            assertThat(clientDigest).isEqualTo(serverDigest.get("sha256").asText());
            assertThat(onAt10.cardinality()).isEqualTo(serverDigest.at("/counts/on").asInt());

            // 2) ramp 10% -> 20%: everyone from the first 10% stays in
            long v = client.currentSnapshot().version();
            server.rollout("development", flag, 20);
            await(Duration.ofSeconds(5), () -> client.currentSnapshot().version() > v);
            BitSet onAt20 = new BitSet(users);
            String digest20 = digest(client, flag, users, onAt20);
            BitSet lost = (BitSet) onAt10.clone();
            lost.andNot(onAt20);
            System.out.printf("QA4 ramp 10%%->20%%: %d -> %d users on, %d dropped out%n",
                    onAt10.cardinality(), onAt20.cardinality(), lost.cardinality());
            assertThat(lost.cardinality()).isZero();
            assertThat(digest20).isEqualTo(server.api("POST", "/api/projects/demo/environments/development/flags/" + flag
                    + "/preview/digest", Map.of("prefix", "user-", "count", users)).get("sha256").asText());
        }
    }

    /** Same digest format as the server: SHA-256 over "variation\n" for user-0 .. user-(n-1). */
    private static String digest(FlagShipClient client, String flag, int users, BitSet on) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        for (int i = 0; i < users; i++) {
            EvaluationResult r = client.evaluate(flag, EvaluationContext.of("user-" + i));
            String variation = String.valueOf(r.variation());
            if ("on".equals(variation)) {
                on.set(i);
            }
            sha.update(variation.getBytes(StandardCharsets.UTF_8));
            sha.update((byte) '\n');
        }
        return HexFormat.of().formatHex(sha.digest());
    }

    @SuppressWarnings("unused")
    private static String join(long[] a) {
        return Arrays.toString(a);
    }
}
