package io.flagship.client;

import java.time.Instant;
import java.util.Map;

/**
 * @param connection    current link to the server
 * @param source        where the current snapshot came from
 * @param lastSync      last time the server confirmed the snapshot (null if never)
 * @param flagVersions  loaded flag keys and their versions
 */
public record ClientStatus(Connection connection, Source source, long snapshotVersion, Instant lastSync,
                           Instant snapshotGeneratedAt, Map<String, Long> flagVersions, long droppedEvents) {

    public enum Connection { INITIALIZING, STREAMING, POLLING, OFFLINE, CLOSED }

    public enum Source { NONE, DISK, SERVER, STATIC }
}
