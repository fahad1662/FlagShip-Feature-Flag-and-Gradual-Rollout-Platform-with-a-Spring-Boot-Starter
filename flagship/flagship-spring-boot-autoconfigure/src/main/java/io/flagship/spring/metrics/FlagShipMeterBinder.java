package io.flagship.spring.metrics;

import io.flagship.client.ClientStatus;
import io.flagship.client.FlagShipClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

import java.time.Duration;
import java.time.Instant;

/** Gauges describing the client's sync state, plus a counter of flag changes received. */
public class FlagShipMeterBinder implements MeterBinder {
    private final FlagShipClient client;

    public FlagShipMeterBinder(FlagShipClient client) {
        this.client = client;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("flagship.flags.loaded", client, c -> c.currentSnapshot().flags().size())
                .description("Flags in the current snapshot").register(registry);
        Gauge.builder("flagship.snapshot.version", client, c -> c.currentSnapshot().version())
                .description("Version of the current snapshot").register(registry);
        Gauge.builder("flagship.sync.age", client, FlagShipMeterBinder::secondsSinceSync)
                .description("Seconds since the server last confirmed the snapshot (-1 if never)")
                .baseUnit("seconds").register(registry);
        Gauge.builder("flagship.stream.connected", client,
                        c -> c.status().connection() == ClientStatus.Connection.STREAMING ? 1 : 0)
                .description("1 while the Server-Sent Events stream is connected").register(registry);
        Gauge.builder("flagship.events.dropped", client, c -> c.status().droppedEvents())
                .description("Events dropped because the queue was full or the server was unreachable")
                .register(registry);
        Counter changes = Counter.builder("flagship.flag.changes")
                .description("Flag changes received from the server").register(registry);
        client.addChangeListener((keys, version) -> changes.increment(keys.size()));
    }

    private static double secondsSinceSync(FlagShipClient c) {
        Instant last = c.status().lastSync();
        return last == null ? -1 : Duration.between(last, Instant.now()).toMillis() / 1000.0;
    }
}
