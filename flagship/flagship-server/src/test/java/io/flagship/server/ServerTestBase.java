package io.flagship.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Boots the real server on a random port with the demo data and an in-memory database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {FlagShipServerApplication.class, ServerTestBase.ClockConfig.class})
@ActiveProfiles("test")
public abstract class ServerTestBase {

    @TestConfiguration(proxyBeanMethods = false)
    public static class ClockConfig {
        @Bean
        @Primary
        public MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected TestRestTemplate rest;

    @Autowired
    protected MutableClock clock;

    protected final ObjectMapper json = new ObjectMapper().findAndRegisterModules();

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    protected String base() {
        return "http://localhost:" + port;
    }

    protected ResponseEntity<JsonNode> call(String user, HttpMethod method, String path, Object body) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setBasicAuth(user, user + "123");
        return rest.exchange(base() + path, method, new HttpEntity<>(body, h), JsonNode.class);
    }

    protected JsonNode ok(ResponseEntity<JsonNode> r) {
        assertThat(r.getStatusCode().is2xxSuccessful()).as("HTTP %s: %s", r.getStatusCode(), r.getBody()).isTrue();
        return r.getBody();
    }

    /** Creates a fresh boolean flag in project demo and returns its key. */
    protected String newFlag() {
        String key = "f-" + UUID.randomUUID().toString().substring(0, 8);
        ok(call("alice", HttpMethod.POST, "/api/projects/demo/flags", Map.of("key", key, "type", "BOOLEAN")));
        return key;
    }

    protected String envPath(String env, String flag) {
        return "/api/projects/demo/environments/" + env + "/flags/" + flag;
    }

    protected JsonNode rollout(String user, String env, String flag, double percent) {
        return call(user, HttpMethod.POST, envPath(env, flag) + "/rollout",
                Map.of("percent", percent, "reason", "ramp " + percent)).getBody();
    }
}
