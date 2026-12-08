package io.flagship.spring.actuate;

import io.flagship.client.ClientStatus;
import io.flagship.client.FlagClient;
import io.flagship.client.FlagShipClient;
import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.flagship.core.model.Flag;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.lang.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * FR4: {@code GET /actuator/flagship} lists loaded flags and the last sync time;
 * {@code GET /actuator/flagship/{flag}?user=alice} shows how a flag evaluates for a user.
 */
@Endpoint(id = "flagship")
public class FlagShipEndpoint {
    private final FlagShipClient raw;
    private final FlagClient client;

    public FlagShipEndpoint(FlagShipClient raw, FlagClient client) {
        this.raw = raw;
        this.client = client;
    }

    @ReadOperation
    public Map<String, Object> status() {
        ClientStatus s = raw.status();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("connection", s.connection());
        body.put("snapshotSource", s.source());
        body.put("snapshotVersion", s.snapshotVersion());
        body.put("lastSync", s.lastSync());
        body.put("snapshotGeneratedAt", s.snapshotGeneratedAt());
        body.put("droppedEvents", s.droppedEvents());
        List<Map<String, Object>> flags = new ArrayList<>();
        raw.currentSnapshot().flags().values().stream()
                .sorted((a, b) -> a.key().compareTo(b.key()))
                .forEach(f -> flags.add(describe(f)));
        body.put("flagCount", flags.size());
        body.put("flags", flags);
        return body;
    }

    @ReadOperation
    public Map<String, Object> flag(@Selector String flagKey, @Nullable String user) {
        Flag f = raw.currentSnapshot().flag(flagKey);
        Map<String, Object> body = new LinkedHashMap<>();
        if (f == null) {
            body.put("key", flagKey);
            body.put("loaded", false);
            return body;
        }
        body.putAll(describe(f));
        body.put("rules", f.rules().size());
        body.put("rollout", f.rollout());
        if (user != null) {
            EvaluationResult r = client.evaluate(flagKey, EvaluationContext.of(user));
            body.put("evaluation", Map.of("user", user, "variation", String.valueOf(r.variation()),
                    "reason", r.reason(), "value", String.valueOf(r.value())));
        }
        return body;
    }

    private static Map<String, Object> describe(Flag f) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", f.key());
        m.put("type", f.type());
        m.put("version", f.version());
        m.put("killed", f.killed());
        m.put("defaultVariation", f.defaultVariation());
        return m;
    }
}
