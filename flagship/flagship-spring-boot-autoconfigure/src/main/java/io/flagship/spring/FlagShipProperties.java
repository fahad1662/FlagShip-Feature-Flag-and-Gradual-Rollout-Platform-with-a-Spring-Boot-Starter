package io.flagship.spring;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Typed configuration for the starter (FR4). Only {@code flagship.server-url} and
 * {@code flagship.sdk-key} are needed; everything else has a sensible default.
 *
 * <pre>
 * flagship:
 *   server-url: http://localhost:8080
 *   sdk-key: sdk-dev-xxxxxxxx
 * </pre>
 */
@ConfigurationProperties(prefix = "flagship")
public class FlagShipProperties {

    /** Turn the starter off entirely (no client bean, no aspect, no endpoint). */
    private boolean enabled = true;

    /** Base URL of the FlagShip server. */
    private String serverUrl = "http://localhost:8080";

    /** SDK key of the project environment (shown on the environment page of the admin app). */
    private String sdkKey;

    /**
     * Where the last snapshot is saved for offline starts. Defaults to
     * {@code ~/.flagship/snapshot-<hash of sdk key>.json}.
     */
    private Path snapshotFile;

    /** How long startup may wait for the server. Values above 2 seconds are capped at 2 seconds (FR6). */
    private Duration startupTimeout = Duration.ofSeconds(2);

    /** Timeout for polling and event requests. */
    private Duration requestTimeout = Duration.ofSeconds(5);

    /** Never contact the server; serve only the snapshot file. */
    private boolean offline = false;

    private final Streaming streaming = new Streaming();
    private final Polling polling = new Polling();
    private final Events events = new Events();
    private final Aspect aspect = new Aspect();

    public static class Streaming {
        /** Receive changes over Server-Sent Events. When false, only polling is used. */
        private boolean enabled = true;
        /** Reconnect if the stream has been silent (no heartbeat) for this long. */
        private Duration idleTimeout = Duration.ofSeconds(45);

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public Duration getIdleTimeout() { return idleTimeout; }
        public void setIdleTimeout(Duration idleTimeout) { this.idleTimeout = idleTimeout; }
    }

    public static class Polling {
        /** Poll interval used while the stream is down. */
        private Duration interval = Duration.ofSeconds(30);

        public Duration getInterval() { return interval; }
        public void setInterval(Duration interval) { this.interval = interval; }
    }

    public static class Events {
        /** Send exposure, goal and usage events (experiments and flag hygiene). */
        private boolean enabled = true;
        private Duration flushInterval = Duration.ofSeconds(10);
        private int batchSize = 500;
        private int queueCapacity = 10_000;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public Duration getFlushInterval() { return flushInterval; }
        public void setFlushInterval(Duration flushInterval) { this.flushInterval = flushInterval; }
        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
    }

    public static class Aspect {
        /** Register the aspect behind {@code @FeatureFlag}. */
        private boolean enabled = true;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getServerUrl() { return serverUrl; }
    public void setServerUrl(String serverUrl) { this.serverUrl = serverUrl; }
    public String getSdkKey() { return sdkKey; }
    public void setSdkKey(String sdkKey) { this.sdkKey = sdkKey; }
    public Path getSnapshotFile() { return snapshotFile; }
    public void setSnapshotFile(Path snapshotFile) { this.snapshotFile = snapshotFile; }
    public Duration getStartupTimeout() { return startupTimeout; }
    public void setStartupTimeout(Duration startupTimeout) { this.startupTimeout = startupTimeout; }
    public Duration getRequestTimeout() { return requestTimeout; }
    public void setRequestTimeout(Duration requestTimeout) { this.requestTimeout = requestTimeout; }
    public boolean isOffline() { return offline; }
    public void setOffline(boolean offline) { this.offline = offline; }
    public Streaming getStreaming() { return streaming; }
    public Polling getPolling() { return polling; }
    public Events getEvents() { return events; }
    public Aspect getAspect() { return aspect; }
}
