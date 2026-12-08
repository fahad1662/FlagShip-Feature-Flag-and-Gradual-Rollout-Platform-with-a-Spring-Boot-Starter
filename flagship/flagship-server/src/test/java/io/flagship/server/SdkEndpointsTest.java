package io.flagship.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** FR5 SDK endpoints: polling with ETag, SSE push, events. */
class SdkEndpointsTest extends ServerTestBase {
    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> getSnapshot(String key, String etag) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base() + "/sdk/v1/snapshot"));
        if (key != null) {
            b.header("Authorization", "Bearer " + key);
        }
        if (etag != null) {
            b.header("If-None-Match", etag);
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void snapshotNeedsAValidSdkKeyAndSupportsEtags() throws Exception {
        assertThat(getSnapshot(null, null).statusCode()).isEqualTo(401);
        assertThat(getSnapshot("sdk-wrong", null).statusCode()).isEqualTo(401);
        HttpResponse<String> r = getSnapshot("sdk-demo-staging", null);
        assertThat(r.statusCode()).isEqualTo(200);
        JsonNode snap = json.readTree(r.body());
        assertThat(snap.get("environment").asText()).isEqualTo("staging");
        assertThat(snap.at("/flags/new-checkout/rollout/weights/0/weight").asInt()).isEqualTo(100_000);
        String etag = r.headers().firstValue("ETag").orElseThrow();
        assertThat(getSnapshot("sdk-demo-staging", etag).statusCode()).isEqualTo(304);
    }

    @Test
    void streamPushesEveryChangeWithinSeconds() throws Exception {
        String flag = newFlag();
        HttpRequest req = HttpRequest.newBuilder(URI.create(base() + "/sdk/v1/stream"))
                .header("Authorization", "Bearer sdk-demo-development").header("Accept", "text/event-stream").build();
        HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        assertThat(resp.statusCode()).isEqualTo(200);
        BlockingQueue<JsonNode> snapshots = new LinkedBlockingQueue<>();
        Thread reader = Thread.ofVirtual().start(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String line;
                String event = null;
                while ((line = br.readLine()) != null) {
                    if (line.startsWith("event:")) {
                        event = line.substring(6).trim();
                    } else if (line.startsWith("data:") && "snapshot".equals(event)) {
                        snapshots.add(json.readTree(line.substring(5)));
                    }
                }
            } catch (Exception ignored) {
                // stream closed at the end of the test
            }
        });
        JsonNode first = snapshots.poll(5, TimeUnit.SECONDS);
        assertThat(first).isNotNull();
        assertThat(first.at("/flags/" + flag + "/killed").asBoolean()).isFalse();

        Instant t0 = Instant.now();
        ok(call("alice", HttpMethod.POST, envPath("development", flag) + "/kill", Map.of("reason", "test")));
        JsonNode pushed = null;
        while (pushed == null || !pushed.at("/flags/" + flag + "/killed").asBoolean()) {
            pushed = snapshots.poll(5, TimeUnit.SECONDS);
            assertThat(pushed).as("no push within 5 s").isNotNull();
        }
        Duration took = Duration.between(t0, Instant.now());
        assertThat(took).isLessThan(Duration.ofSeconds(5));
        assertThat(pushed.get("version").asLong()).isGreaterThan(first.get("version").asLong());
        reader.interrupt();
        resp.body().close();
    }

    @Test
    void eventsUpdateUsageAndDeduplicateExposures() throws Exception {
        String flag = newFlag();
        Map<String, Object> batch = Map.of(
                "clientId", "c1",
                "evaluations", Map.of(flag, 42),
                "exposures", List.of(
                        Map.of("flagKey", flag, "variation", "on", "userKey", "u1"),
                        Map.of("flagKey", flag, "variation", "on", "userKey", "u1"),
                        Map.of("flagKey", flag, "variation", "off", "userKey", "u2")),
                "goals", List.of(Map.of("goalKey", "purchase", "userKey", "u1")));
        HttpRequest req = HttpRequest.newBuilder(URI.create(base() + "/sdk/v1/events"))
                .header("Authorization", "Bearer sdk-demo-production").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(batch))).build();
        assertThat(http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(202);
        assertThat(http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(202);

        JsonNode f = ok(call("alice", HttpMethod.GET, "/api/projects/demo/flags/" + flag, null));
        assertThat(f.at("/environments/production/lastEvaluatedAt").isNull()).isFalse();
        JsonNode report = ok(call("alice", HttpMethod.GET, envPath("production", flag) + "/experiment?goal=purchase", null));
        assertThat(report.get("totalExposed").asLong()).isEqualTo(2);
    }
}
