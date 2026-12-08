package io.flagship.server;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** FR7 and FR10: approval by a second person, versions, restore, scheduling, roles. */
class ChangeControlTest extends ServerTestBase {

    @Test
    void productionChangeNeedsASecondPerson() {
        String flag = newFlag();
        JsonNode change = rollout("alice", "production", flag, 10);
        assertThat(change.get("status").asText()).isEqualTo("PENDING_APPROVAL");
        long id = change.get("id").asLong();

        // the author cannot approve, a viewer cannot approve
        assertThat(call("alice", HttpMethod.POST, "/api/changes/" + id + "/approve", null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call("victor", HttpMethod.POST, "/api/changes/" + id + "/approve", null).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        // config unchanged while pending
        assertThat(ok(call("bob", HttpMethod.GET, envPath("production", flag) + "/config", null)).get("rollout").isNull()).isTrue();

        JsonNode approved = ok(call("bob", HttpMethod.POST, "/api/changes/" + id + "/approve", Map.of("comment", "lgtm")));
        assertThat(approved.get("status").asText()).isEqualTo("APPLIED");
        assertThat(approved.get("reviewer").asText()).isEqualTo("bob");

        JsonNode versions = ok(call("victor", HttpMethod.GET, envPath("production", flag) + "/versions", null));
        assertThat(versions.get(0).get("version").asLong()).isEqualTo(2);
        assertThat(versions.get(0).get("author").asText()).isEqualTo("alice");
        assertThat(versions.get(0).get("approvedBy").asText()).isEqualTo("bob");
        assertThat(versions.get(0).get("reason").asText()).isEqualTo("ramp 10.0");
        assertThat(versions.get(0).get("diff").asText()).contains("+").contains("\"weight\" : 10000");
    }

    @Test
    void killSwitchSkipsApprovalButTurningItBackOnDoesNot() {
        String flag = newFlag();
        JsonNode kill = ok(call("alice", HttpMethod.POST, envPath("production", flag) + "/kill", Map.of("reason", "500s")));
        assertThat(kill.get("status").asText()).isEqualTo("APPLIED");
        assertThat(ok(call("alice", HttpMethod.GET, envPath("production", flag) + "/config", null)).get("killed").asBoolean()).isTrue();

        JsonNode unkill = ok(call("alice", HttpMethod.POST, envPath("production", flag) + "/unkill", Map.of("reason", "fixed")));
        assertThat(unkill.get("status").asText()).isEqualTo("PENDING_APPROVAL");
    }

    @Test
    void anyVersionCanBeRestoredInOneAction() {
        String flag = newFlag();
        assertThat(rollout("alice", "development", flag, 30).get("status").asText()).isEqualTo("APPLIED");
        assertThat(rollout("alice", "development", flag, 60).get("status").asText()).isEqualTo("APPLIED");

        JsonNode restored = ok(call("alice", HttpMethod.POST, envPath("development", flag) + "/versions/2/restore",
                Map.of("reason", "back to 30%")));
        assertThat(restored.get("status").asText()).isEqualTo("APPLIED");
        JsonNode cfg = ok(call("alice", HttpMethod.GET, envPath("development", flag) + "/config", null));
        assertThat(cfg.at("/rollout/weights/0/weight").asInt()).isEqualTo(30_000);

        ok(call("alice", HttpMethod.POST, envPath("development", flag) + "/versions/1/restore", null));
        assertThat(ok(call("alice", HttpMethod.GET, envPath("development", flag) + "/config", null)).get("rollout").isNull()).isTrue();
    }

    @Test
    void appliedChangeCanBeRolledBack() {
        String flag = newFlag();
        long id = rollout("alice", "staging", flag, 50).get("id").asLong();
        JsonNode rb = ok(call("alice", HttpMethod.POST, "/api/changes/" + id + "/rollback", null));
        assertThat(rb.get("status").asText()).isEqualTo("APPLIED");
        assertThat(ok(call("alice", HttpMethod.GET, envPath("staging", flag) + "/config", null)).get("rollout").isNull()).isTrue();
    }

    @Test
    void scheduledChangeRunsAtItsTime() {
        String flag = newFlag();
        JsonNode change = ok(call("alice", HttpMethod.POST, envPath("development", flag) + "/rollout",
                Map.of("percent", 25, "reason", "night ramp", "scheduledAt", Instant.now().plusSeconds(2).toString())));
        assertThat(change.get("status").asText()).isEqualTo("SCHEDULED");
        await().atMost(java.time.Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(call("alice", HttpMethod.GET, envPath("development", flag) + "/config", null)
                        .getBody().at("/rollout/weights/0/weight").asInt()).isEqualTo(25_000));
    }

    @Test
    void invalidTargetingIsRejectedWithEveryProblem() {
        String flag = newFlag();
        Map<String, Object> config = Map.of(
                "killed", false, "offVariation", "off", "defaultVariation", "nope",
                "rules", List.of(Map.of("id", "r1", "variation", "on", "condition",
                        Map.of("type", "attribute", "attribute", "email", "operator", "matches", "values", List.of("(")))),
                "rollout", Map.of("weights", List.of(Map.of("variation", "on", "weight", 5))));
        var r = call("alice", HttpMethod.PUT, envPath("development", flag) + "/config", Map.of("config", config, "reason", "x"));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(r.getBody().get("details").toString()).contains("nope").contains("regular expression").contains("not 100%");
    }

    @Test
    void rolesAreEnforcedPerProject() {
        String flag = newFlag();
        assertThat(call("victor", HttpMethod.POST, envPath("development", flag) + "/kill", Map.of("reason", "x"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call("victor", HttpMethod.POST, "/api/projects/demo/flags", Map.of("key", "x1", "type", "BOOLEAN"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(call("alice", HttpMethod.PUT, "/api/projects/demo/members/victor", Map.of("role", "ADMIN"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        // viewers see environments but not SDK keys
        JsonNode envs = ok(call("victor", HttpMethod.GET, "/api/projects/demo/environments", null));
        assertThat(envs.get(0).get("sdkKey").isNull()).isTrue();
        assertThat(ok(call("alice", HttpMethod.GET, "/api/projects/demo/environments", null)).get(0).get("sdkKey").asText())
                .startsWith("sdk-demo-");
        assertThat(rest.getForEntity(base() + "/api/projects", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void reasonIsRequired() {
        String flag = newFlag();
        var r = call("alice", HttpMethod.POST, envPath("development", flag) + "/rollout", Map.of("percent", 5));
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
