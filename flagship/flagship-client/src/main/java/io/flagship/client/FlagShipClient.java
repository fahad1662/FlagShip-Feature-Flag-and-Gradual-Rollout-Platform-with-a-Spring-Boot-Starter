package io.flagship.client;

import com.fasterxml.jackson.databind.JsonNode;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.flagship.core.eval.FlagEvaluator;
import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Flag;
import io.flagship.core.model.Snapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The FlagShip client. It is a local, caching proxy of the server's rules:
 * <ul>
 *   <li>evaluation reads an immutable in-memory {@link Snapshot} (one volatile read, no locks, no I/O);</li>
 *   <li>a background thread keeps the snapshot fresh over Server-Sent Events, with polling while the
 *       stream is down (FR5);</li>
 *   <li>every new snapshot is saved to disk, and startup loads that file first and waits at most
 *       2 seconds for the server (FR6).</li>
 * </ul>
 * Create one per application and share it; it is thread-safe.
 */
public final class FlagShipClient implements FlagClient {
    private static final Logger log = LoggerFactory.getLogger(FlagShipClient.class);

    private final ClientConfig config;
    private final FlagEvaluator evaluator = new FlagEvaluator();
    private final AtomicReference<Snapshot> snapshot = new AtomicReference<>(Snapshot.empty());
    private final List<FlagChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final SnapshotStore store;
    private final ServerApi api;
    private final EventProcessor events;
    private final ScheduledExecutorService scheduler;

    /** Derived in {@link #connection()} from the facts below, so racing threads can't leave it stale. */
    private volatile boolean started;
    private volatile boolean offlineMode;
    private volatile boolean streamConnected;
    private volatile long lastPollOkNanos;
    private volatile ClientStatus.Source source = ClientStatus.Source.NONE;
    private volatile Instant lastSync;
    private volatile boolean closed;
    private volatile InputStream currentStream;
    private volatile long lastStreamDataNanos;
    private Thread streamThread;

    private FlagShipClient(ClientConfig config, Snapshot staticSnapshot) {
        this.config = config;
        this.store = new SnapshotStore(config == null ? null : config.snapshotFile());
        boolean remote = config != null && !config.offline() && staticSnapshot == null;
        this.api = remote ? new ServerApi(config) : null;
        this.events = remote && config.sendEvents()
                ? new EventProcessor(api, config.eventBatchSize(), config.eventQueueCapacity(), UUID.randomUUID().toString())
                : null;
        this.scheduler = remote ? Executors.newScheduledThreadPool(1, r -> {
            Thread t = new Thread(r, "flagship-scheduler");
            t.setDaemon(true);
            return t;
        }) : null;
        if (staticSnapshot != null) {
            snapshot.set(staticSnapshot);
            source = ClientStatus.Source.STATIC;
            offlineMode = true;
            started = true;
        }
    }

    /** Creates and starts a client. Returns within {@link ClientConfig#startupTimeout()} (at most 2 s). */
    public static FlagShipClient start(ClientConfig config) {
        FlagShipClient client = new FlagShipClient(config, null);
        client.startup();
        return client;
    }

    /** A client that only ever serves the given snapshot. Useful in unit tests of application code. */
    public static FlagShipClient ofSnapshot(Snapshot fixed) {
        return new FlagShipClient(null, fixed);
    }

    private void startup() {
        store.load().ifPresent(disk -> {
            snapshot.set(disk);
            source = ClientStatus.Source.DISK;
            log.info("FlagShip: loaded snapshot v{} with {} flags from {}", disk.version(), disk.flags().size(), store.file());
        });
        if (api == null) {
            offlineMode = true;
            started = true;
            return;
        }
        // Initial fetch, bounded by the startup timeout. If it is late we start anyway and apply it when it lands.
        Duration timeout = config.startupTimeout();
        try {
            api.fetchSnapshot(0, timeout).thenAccept(s -> {
                        lastPollOkNanos = System.nanoTime();
                        s.ifPresent(this::applySnapshot);
                    })
                    .get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("FlagShip: server did not answer within {} ms; starting from the {} snapshot",
                    timeout.toMillis(), source == ClientStatus.Source.DISK ? "saved" : "empty");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("FlagShip: server unreachable at startup ({}); starting from the {} snapshot",
                    rootMessage(e), source == ClientStatus.Source.DISK ? "saved" : "empty");
        }
        started = true;
        long pollMs = config.pollInterval().toMillis();
        scheduler.scheduleWithFixedDelay(this::pollTick, pollMs, pollMs, TimeUnit.MILLISECONDS);
        if (events != null) {
            long flushMs = config.eventFlushInterval().toMillis();
            scheduler.scheduleWithFixedDelay(this::flushEvents, flushMs, flushMs, TimeUnit.MILLISECONDS);
            scheduler.scheduleWithFixedDelay(() -> {
                if (events.shouldFlushEarly()) {
                    flushEvents();
                }
            }, 1, 1, TimeUnit.SECONDS);
        }
        if (config.streaming()) {
            streamThread = Thread.ofPlatform().daemon().name("flagship-stream").start(this::streamLoop);
        }
    }

    // ---------------------------------------------------------------- evaluation (hot path)

    @Override
    public EvaluationResult evaluate(String flagKey, EvaluationContext context) {
        EvaluationContext ctx = context == null ? EvaluationContext.anonymous() : context;
        EvaluationResult result = evaluator.evaluate(snapshot.get(), flagKey, ctx);
        if (events != null) {
            events.recordEvaluation(result, ctx);
        }
        return result;
    }

    @Override
    public boolean boolValue(String flagKey, EvaluationContext context, boolean defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && v.isBoolean() ? v.booleanValue() : defaultValue;
    }

    @Override
    public String stringValue(String flagKey, EvaluationContext context, String defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && v.isTextual() ? v.textValue() : defaultValue;
    }

    @Override
    public double numberValue(String flagKey, EvaluationContext context, double defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && v.isNumber() ? v.doubleValue() : defaultValue;
    }

    @Override
    public JsonNode jsonValue(String flagKey, EvaluationContext context, JsonNode defaultValue) {
        JsonNode v = evaluate(flagKey, context).value();
        return v != null && (v.isObject() || v.isArray()) ? v : defaultValue;
    }

    @Override
    public void track(String goalKey, EvaluationContext context, Double value) {
        if (events != null) {
            events.recordGoal(goalKey, context, value);
        }
    }

    @Override
    public void addChangeListener(FlagChangeListener listener) {
        listeners.add(listener);
    }

    @Override
    public void removeChangeListener(FlagChangeListener listener) {
        listeners.remove(listener);
    }

    /** The snapshot currently used for evaluation. */
    public Snapshot currentSnapshot() {
        return snapshot.get();
    }

    private ClientStatus.Connection connection() {
        if (closed) {
            return ClientStatus.Connection.CLOSED;
        }
        if (!started) {
            return ClientStatus.Connection.INITIALIZING;
        }
        if (offlineMode) {
            return ClientStatus.Connection.OFFLINE;
        }
        if (streamConnected) {
            return ClientStatus.Connection.STREAMING;
        }
        long pollWindow = config.pollInterval().toNanos() * 2 + TimeUnit.SECONDS.toNanos(5);
        boolean recentPoll = lastPollOkNanos != 0 && System.nanoTime() - lastPollOkNanos < pollWindow;
        return recentPoll ? ClientStatus.Connection.POLLING : ClientStatus.Connection.OFFLINE;
    }

    @Override
    public ClientStatus status() {
        Snapshot s = snapshot.get();
        Map<String, Long> versions = new TreeMap<>();
        s.flags().forEach((k, f) -> versions.put(k, f.version()));
        return new ClientStatus(connection(), source, s.version(), lastSync, s.generatedAt(), versions,
                events == null ? 0 : events.droppedCount());
    }

    // ---------------------------------------------------------------- synchronisation

    /** Applies a server snapshot if it is newer, saves it, and notifies listeners. */
    synchronized void applySnapshot(Snapshot incoming) {
        lastSync = Instant.now();
        Snapshot current = snapshot.get();
        boolean newer = incoming.version() > current.version();
        boolean replacesNonServer = source != ClientStatus.Source.SERVER; // e.g. disk copy from an older database
        if (!newer && !(replacesNonServer && incoming.version() != current.version())) {
            if (source != ClientStatus.Source.SERVER && incoming.version() == current.version()) {
                source = ClientStatus.Source.SERVER;
            }
            return;
        }
        snapshot.set(incoming);
        source = ClientStatus.Source.SERVER;
        Set<String> changed = changedKeys(current, incoming);
        log.debug("FlagShip: snapshot v{} applied, {} flags changed", incoming.version(), changed.size());
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.execute(() -> store.save(incoming));
        } else {
            store.save(incoming);
        }
        if (!changed.isEmpty()) {
            for (FlagChangeListener l : listeners) {
                try {
                    l.onFlagsChanged(changed, incoming.version());
                } catch (RuntimeException e) {
                    log.warn("FlagShip: change listener failed", e);
                }
            }
        }
    }

    private static Set<String> changedKeys(Snapshot before, Snapshot after) {
        Set<String> keys = new HashSet<>(before.flags().keySet());
        keys.addAll(after.flags().keySet());
        boolean segmentsChanged = !before.segments().equals(after.segments());
        Set<String> changed = new HashSet<>();
        for (String k : keys) {
            Flag a = before.flag(k);
            Flag b = after.flag(k);
            if (a == null || b == null || segmentsChanged || !a.equals(b)) {
                changed.add(k);
            }
        }
        return changed;
    }

    private void pollTick() {
        if (closed) {
            return;
        }
        long idleNanos = System.nanoTime() - lastStreamDataNanos;
        if (streamConnected) {
            if (idleNanos > config.streamIdleTimeout().toNanos()) {
                log.info("FlagShip: stream silent for {} s, reconnecting", TimeUnit.NANOSECONDS.toSeconds(idleNanos));
                closeQuietly(currentStream);
            }
            return; // the stream keeps us current
        }
        try {
            Optional<Snapshot> s = api.fetchSnapshot(snapshot.get().version(), config.requestTimeout())
                    .get(config.requestTimeout().toMillis() + 500, TimeUnit.MILLISECONDS);
            lastSync = Instant.now();
            lastPollOkNanos = System.nanoTime();
            s.ifPresent(this::applySnapshot);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.debug("FlagShip: poll failed: {}", rootMessage(e));
        }
    }

    private void streamLoop() {
        long backoffMs = 500;
        while (!closed) {
            try (InputStream in = api.openStream()) {
                currentStream = in;
                lastStreamDataNanos = System.nanoTime();
                streamConnected = true;
                backoffMs = 500;
                readEvents(in);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                if (!closed) {
                    log.debug("FlagShip: stream error: {}", rootMessage(e));
                }
            } finally {
                currentStream = null;
                streamConnected = false;
            }
            if (closed) {
                return;
            }
            // Poll once right away so a change made while the stream was down is not missed.
            scheduler.execute(this::pollTick);
            try {
                long jitter = ThreadLocalRandom.current().nextLong(backoffMs / 2 + 1);
                Thread.sleep(backoffMs + jitter);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            backoffMs = Math.min(backoffMs * 2, 30_000);
        }
    }

    /** Minimal SSE parser: "event:" and "data:" lines, dispatched on a blank line; ":" lines are heartbeats. */
    private void readEvents(InputStream in) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String eventName = "message";
        StringBuilder data = new StringBuilder();
        String line;
        while (!closed && (line = reader.readLine()) != null) {
            lastStreamDataNanos = System.nanoTime();
            if (line.isEmpty()) {
                if (!data.isEmpty()) {
                    dispatch(eventName, data.toString());
                }
                eventName = "message";
                data.setLength(0);
            } else if (line.startsWith(":")) {
                // heartbeat comment
            } else if (line.startsWith("event:")) {
                eventName = line.substring(6).trim();
            } else if (line.startsWith("data:")) {
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                data.append(line.startsWith("data: ") ? line.substring(6) : line.substring(5));
            }
        }
    }

    private void dispatch(String eventName, String data) {
        if (!"snapshot".equals(eventName)) {
            return;
        }
        try {
            applySnapshot(FlagShipJson.mapper().readValue(data, Snapshot.class));
        } catch (IOException | RuntimeException e) {
            log.warn("FlagShip: ignoring malformed snapshot event: {}", e.getMessage());
        }
    }

    private void flushEvents() {
        try {
            events.flush();
        } catch (RuntimeException e) {
            log.debug("FlagShip: event flush failed: {}", e.getMessage());
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        closeQuietly(currentStream);
        if (streamThread != null) {
            streamThread.interrupt();
        }
        if (scheduler != null) {
            scheduler.shutdown();
            try {
                if (events != null) {
                    // last best-effort flush, bounded so shutdown never hangs
                    Thread flusher = Thread.ofPlatform().daemon().start(events::flush);
                    flusher.join(2_000);
                }
                scheduler.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (IOException ignored) {
                // closing a dead connection
            }
        }
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
    }

    /** For tests and diagnostics: a readable one-line status. */
    @Override
    public String toString() {
        ClientStatus s = status();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("connection", s.connection());
        m.put("source", s.source());
        m.put("version", s.snapshotVersion());
        m.put("flags", s.flagVersions().size());
        return "FlagShipClient" + m;
    }
}
