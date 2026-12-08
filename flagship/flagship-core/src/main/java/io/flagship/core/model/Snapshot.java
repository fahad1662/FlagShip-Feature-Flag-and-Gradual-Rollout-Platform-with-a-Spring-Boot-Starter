package io.flagship.core.model;

import java.time.Instant;
import java.util.Map;

/**
 * Everything a client needs to evaluate every flag of one project environment locally.
 * The server pushes a new snapshot whenever anything changes; {@link #version()} only grows.
 */
public record Snapshot(String project, String environment, long version, Instant generatedAt,
                       Map<String, Flag> flags, Map<String, Segment> segments) {
    public Snapshot {
        flags = flags == null ? Map.of() : Map.copyOf(flags);
        segments = segments == null ? Map.of() : Map.copyOf(segments);
    }

    public static Snapshot empty() {
        return new Snapshot(null, null, 0, Instant.EPOCH, Map.of(), Map.of());
    }

    public Flag flag(String key) {
        return flags.get(key);
    }

    public Segment segment(String key) {
        return segments.get(key);
    }
}
