package io.flagship.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.flagship.server.FlagShipServerApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

/** Starts and stops a real FlagShip server (file database, fixed port so it can be restarted). */
final class TestServer implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private final HttpClient http = HttpClient.newHttpClient();
    private final Path dataDir;
    final int port;
    private ConfigurableApplicationContext context;

    TestServer(Path dataDir) throws Exception {
        this.dataDir = dataDir;
        try (ServerSocket s = new ServerSocket(0)) {
            this.port = s.getLocalPort();
        }
    }

    TestServer start() {
        // Command-line arguments, because they win over any application.yml on the test classpath
        // (the sample app's yml is on it too).
        context = new SpringApplicationBuilder(FlagShipServerApplication.class).run(
                "--server.port=" + port,
                "--spring.datasource.url=jdbc:h2:file:" + dataDir.resolve("db").toAbsolutePath() + ";DB_CLOSE_ON_EXIT=FALSE",
                "--spring.jpa.hibernate.ddl-auto=update",
                "--spring.jpa.open-in-view=false",
                "--spring.threads.virtual.enabled=true",
                "--spring.mvc.async.request-timeout=-1",
                "--flagship.seed-demo=true",
                "--flagship.enabled=false", // the starter is on this classpath; the server itself needs no client
                "--flagship.sse.heartbeat=2s",
                "--flagship.scheduler.interval=1s",
                "--server.shutdown=immediate",
                "--spring.main.banner-mode=off",
                "--logging.level.root=WARN");
        return this;
    }

    void stop() {
        if (context != null) {
            context.close();
            context = null;
        }
    }

    String url() {
        return "http://localhost:" + port;
    }

    JsonNode api(String method, String path, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url() + path))
                .header("Authorization", "Basic " + Base64.getEncoder().encodeToString("alice:alice123".getBytes(StandardCharsets.UTF_8)))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + r.statusCode() + " " + path + ": " + r.body());
        }
        return r.body().isEmpty() ? null : JSON.readTree(r.body());
    }

    String newFlag() throws Exception {
        String key = "e2e-" + UUID.randomUUID().toString().substring(0, 8);
        api("POST", "/api/projects/demo/flags", Map.of("key", key, "type", "BOOLEAN"));
        return key;
    }

    JsonNode kill(String env, String flag) throws Exception {
        return api("POST", "/api/projects/demo/environments/" + env + "/flags/" + flag + "/kill", Map.of("reason", "e2e"));
    }

    JsonNode rollout(String env, String flag, double percent) throws Exception {
        return api("POST", "/api/projects/demo/environments/" + env + "/flags/" + flag + "/rollout",
                Map.of("percent", percent, "reason", "e2e ramp"));
    }

    @Override
    public void close() {
        stop();
    }
}
