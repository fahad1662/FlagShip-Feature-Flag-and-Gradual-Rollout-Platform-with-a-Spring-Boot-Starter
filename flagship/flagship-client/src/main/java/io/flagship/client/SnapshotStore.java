package io.flagship.client;

import io.flagship.core.json.FlagShipJson;
import io.flagship.core.model.Snapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * FR6: keeps the last snapshot on local disk so an application can start while the server is down.
 * Writes go to a temp file that is then moved into place, so a crash never leaves a half-written file.
 */
public final class SnapshotStore {
    private static final Logger log = LoggerFactory.getLogger(SnapshotStore.class);
    private final Path file;

    public SnapshotStore(Path file) {
        this.file = file;
    }

    public Path file() {
        return file;
    }

    public Optional<Snapshot> load() {
        if (file == null || !Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(FlagShipJson.mapper().readValue(file.toFile(), Snapshot.class));
        } catch (IOException | RuntimeException e) {
            log.warn("FlagShip: ignoring unreadable snapshot file {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    public void save(Snapshot snapshot) {
        if (file == null) {
            return;
        }
        try {
            Path dir = file.toAbsolutePath().getParent();
            if (dir != null) {
                Files.createDirectories(dir);
            }
            Path tmp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
            FlagShipJson.mapper().writeValue(tmp.toFile(), snapshot);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            log.warn("FlagShip: could not save snapshot to {}: {}", file, e.getMessage());
        }
    }
}
