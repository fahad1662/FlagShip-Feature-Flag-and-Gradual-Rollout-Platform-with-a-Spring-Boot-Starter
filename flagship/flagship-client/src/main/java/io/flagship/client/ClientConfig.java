package io.flagship.client;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

/** Client settings, built with {@link #builder(String, String)}. Defaults match FR5/FR6. */
public final class ClientConfig {
    private final URI serverUrl;
    private final String sdkKey;
    private final Path snapshotFile;
    private final Duration startupTimeout;
    private final boolean streaming;
    private final Duration pollInterval;
    private final Duration streamIdleTimeout;
    private final Duration requestTimeout;
    private final boolean sendEvents;
    private final Duration eventFlushInterval;
    private final int eventBatchSize;
    private final int eventQueueCapacity;
    private final boolean offline;

    private ClientConfig(Builder b) {
        this.serverUrl = b.serverUrl;
        this.sdkKey = b.sdkKey;
        this.snapshotFile = b.snapshotFile;
        this.startupTimeout = b.startupTimeout.compareTo(Duration.ofSeconds(2)) > 0 ? Duration.ofSeconds(2) : b.startupTimeout;
        this.streaming = b.streaming;
        this.pollInterval = b.pollInterval;
        this.streamIdleTimeout = b.streamIdleTimeout;
        this.requestTimeout = b.requestTimeout;
        this.sendEvents = b.sendEvents;
        this.eventFlushInterval = b.eventFlushInterval;
        this.eventBatchSize = b.eventBatchSize;
        this.eventQueueCapacity = b.eventQueueCapacity;
        this.offline = b.offline;
    }

    public static Builder builder(String serverUrl, String sdkKey) {
        return new Builder(serverUrl, sdkKey);
    }

    public URI serverUrl() { return serverUrl; }
    public String sdkKey() { return sdkKey; }
    public Path snapshotFile() { return snapshotFile; }
    /** Never more than 2 seconds (FR6), whatever was configured. */
    public Duration startupTimeout() { return startupTimeout; }
    public boolean streaming() { return streaming; }
    public Duration pollInterval() { return pollInterval; }
    public Duration streamIdleTimeout() { return streamIdleTimeout; }
    public Duration requestTimeout() { return requestTimeout; }
    public boolean sendEvents() { return sendEvents; }
    public Duration eventFlushInterval() { return eventFlushInterval; }
    public int eventBatchSize() { return eventBatchSize; }
    public int eventQueueCapacity() { return eventQueueCapacity; }
    public boolean offline() { return offline; }

    public static final class Builder {
        private final URI serverUrl;
        private final String sdkKey;
        private Path snapshotFile;
        private Duration startupTimeout = Duration.ofSeconds(2);
        private boolean streaming = true;
        private Duration pollInterval = Duration.ofSeconds(30);
        private Duration streamIdleTimeout = Duration.ofSeconds(45);
        private Duration requestTimeout = Duration.ofSeconds(5);
        private boolean sendEvents = true;
        private Duration eventFlushInterval = Duration.ofSeconds(10);
        private int eventBatchSize = 500;
        private int eventQueueCapacity = 10_000;
        private boolean offline;

        private Builder(String serverUrl, String sdkKey) {
            String url = Objects.requireNonNull(serverUrl, "serverUrl");
            this.serverUrl = URI.create(url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
            this.sdkKey = Objects.requireNonNull(sdkKey, "sdkKey");
        }

        public Builder snapshotFile(Path value) { this.snapshotFile = value; return this; }
        public Builder startupTimeout(Duration value) { this.startupTimeout = value; return this; }
        public Builder streaming(boolean value) { this.streaming = value; return this; }
        public Builder pollInterval(Duration value) { this.pollInterval = value; return this; }
        public Builder streamIdleTimeout(Duration value) { this.streamIdleTimeout = value; return this; }
        public Builder requestTimeout(Duration value) { this.requestTimeout = value; return this; }
        public Builder sendEvents(boolean value) { this.sendEvents = value; return this; }
        public Builder eventFlushInterval(Duration value) { this.eventFlushInterval = value; return this; }
        public Builder eventBatchSize(int value) { this.eventBatchSize = value; return this; }
        public Builder eventQueueCapacity(int value) { this.eventQueueCapacity = value; return this; }
        /** Never contact the server; evaluate only from the snapshot file. Handy for tests. */
        public Builder offline(boolean value) { this.offline = value; return this; }

        public ClientConfig build() {
            return new ClientConfig(this);
        }
    }
}
