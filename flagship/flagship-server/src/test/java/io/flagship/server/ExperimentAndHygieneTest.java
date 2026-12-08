package io.flagship.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** FR8 experiment statistics and FR9 stale-flag detection. */
class ExperimentAndHygieneTest extends ServerTestBase {
    private final HttpClient http = HttpClient.newHttpClient();

    private void send(Map<String, Object> batch) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base() + "/sdk/v1/events"))
                .header("Authorization", "Bearer sdk-demo-development").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(batch))).build();
        assertThat(http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(202);
    }

    /** Sends {@code n} exposures for a variation, of which {@code converted} users reach the goal. */
    private void simulate(String flag, String variation, int n, int converted, String prefix) throws Exception {
        List<Map<String, Object>> exposures = new ArrayList<>();
        List<Map<String, Object>> goals = new ArrayList<>();
        Instant t = Instant.now().minusSeconds(60);
        for (int i = 0; i < n; i++) {
            String user = prefix + variation + i;
            exposures.add(Map.of("flagKey", flag, "variation", variation, "userKey", user, "timestamp", t.toString()));
            if (i < converted) {
                goals.add(Map.of("goalKey", "signup", "userKey", user, "timestamp", Instant.now().toString()));
            }
        }
        Map<String, Object> batch = new HashMap<>();
        batch.put("exposures", exposures);
        batch.put("goals", goals);
        send(batch);
    }

    @Test
    void reportsConversionSignificanceAndHealthySplit() throws Exception {
        String flag = newFlag();
        rollout("alice", "development", flag, 50);
        simulate(flag, "off", 1000, 100, "a");  // 10%
        simulate(flag, "on", 1010, 150, "a");   // ~14.9%
        JsonNode r = ok(call("victor", HttpMethod.GET, envPath("development", flag) + "/experiment?goal=signup", null));
        assertThat(r.get("control").asText()).isEqualTo("off");
        assertThat(r.get("srmDetected").asBoolean()).isFalse();
        JsonNode on = null;
        for (JsonNode v : r.get("variations")) {
            if (v.get("variation").asText().equals("on")) {
                on = v;
            }
        }
        assertThat(on.get("converted").asLong()).isEqualTo(150);
        assertThat(on.get("significant").asBoolean()).isTrue();
        assertThat(on.get("pValue").asDouble()).isLessThan(0.01);
        assertThat(on.get("ciLow").asDouble()).isPositive();
    }

    @Test
    void detectsSampleRatioMismatch() throws Exception {
        String flag = newFlag();
        rollout("alice", "development", flag, 50);
        simulate(flag, "off", 1000, 0, "b");
        simulate(flag, "on", 800, 0, "b");
        JsonNode r = ok(call("alice", HttpMethod.GET, envPath("development", flag) + "/experiment?goal=signup", null));
        assertThat(r.get("srmDetected").asBoolean()).isTrue();
        assertThat(r.get("srmPValue").asDouble()).isLessThan(0.001);
    }

    @Test
    void listsStaleFlagsWithOwners() throws Exception {
        String unused = newFlag();
        String rolledOut = newFlag();
        rollout("alice", "development", rolledOut, 100);

        clock.advance(Duration.ofDays(15));
        // rolledOut is still used, unused is not
        send(Map.of("evaluations", Map.of(rolledOut, 10)));
        JsonNode stale = ok(call("victor", HttpMethod.GET, "/api/projects/demo/stale-flags", null));
        assertThat(find(stale, rolledOut)).isNotNull();
        assertThat(find(stale, rolledOut).get("reason").asText()).contains("fully rolled out to 'on'");
        assertThat(find(stale, rolledOut).get("owner").asText()).isEqualTo("alice");
        assertThat(find(stale, unused)).isNull();

        clock.advance(Duration.ofDays(16));
        send(Map.of("evaluations", Map.of(rolledOut, 10)));
        stale = ok(call("victor", HttpMethod.GET, "/api/projects/demo/stale-flags", null));
        assertThat(find(stale, unused).get("reason").asText()).contains("never evaluated");
    }

    private static JsonNode find(JsonNode list, String key) {
        for (JsonNode n : list) {
            if (n.get("key").asText().equals(key)) {
                return n;
            }
        }
        return null;
    }
}
