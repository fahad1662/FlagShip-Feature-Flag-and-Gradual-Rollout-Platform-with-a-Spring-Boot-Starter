package io.flagship.client;

import io.flagship.core.events.EventBatch;
import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Snapshot;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/** The three SDK endpoints of the server, over the JDK HTTP client. */
final class ServerApi {
    static final String USER_AGENT = "FlagShip-Java/1.0";

    private final URI base;
    private final String authHeader;
    private final Duration requestTimeout;
    private final HttpClient http;

    ServerApi(ClientConfig config) {
        this.base = config.serverUrl();
        this.authHeader = "Bearer " + config.sdkKey();
        this.requestTimeout = config.requestTimeout();
        this.http = HttpClient.newBuilder()
                .connectTimeout(config.startupTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /** Fetches the snapshot; completes with empty when the server answers 304 Not Modified. */
    CompletableFuture<Optional<Snapshot>> fetchSnapshot(long knownVersion, Duration timeout) {
        HttpRequest.Builder req = HttpRequest.newBuilder(base.resolve("/sdk/v1/snapshot"))
                .timeout(timeout)
                .header("Authorization", authHeader)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET();
        if (knownVersion > 0) {
            req.header("If-None-Match", "\"" + knownVersion + "\"");
        }
        return http.sendAsync(req.build(), HttpResponse.BodyHandlers.ofByteArray()).thenApply(resp -> {
            if (resp.statusCode() == 304) {
                return Optional.<Snapshot>empty();
            }
            if (resp.statusCode() != 200) {
                throw new IllegalStateException("snapshot request failed with HTTP " + resp.statusCode());
            }
            try {
                return Optional.of(FlagShipJson.mapper().readValue(resp.body(), Snapshot.class));
            } catch (IOException e) {
                throw new IllegalStateException("snapshot response is not valid JSON", e);
            }
        });
    }

    /** Opens the SSE stream; the caller reads lines until the connection drops. */
    InputStream openStream() throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(base.resolve("/sdk/v1/stream"))
                .header("Authorization", authHeader)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .GET().build();
        HttpResponse<InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() != 200) {
            resp.body().close();
            throw new IOException("stream request failed with HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    void postEvents(EventBatch batch) throws IOException, InterruptedException {
        byte[] body = FlagShipJson.mapper().writeValueAsBytes(batch);
        HttpRequest req = HttpRequest.newBuilder(base.resolve("/sdk/v1/events"))
                .timeout(requestTimeout)
                .header("Authorization", authHeader)
                .header("User-Agent", USER_AGENT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        HttpResponse<Void> resp = http.send(req, HttpResponse.BodyHandlers.discarding());
        if (resp.statusCode() >= 300) {
            throw new IOException("events request failed with HTTP " + resp.statusCode());
        }
    }
}
