package io.flagship.server.service;

import io.flagship.core.model.Flag;
import io.flagship.core.model.Segment;
import io.flagship.core.model.Snapshot;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.FlagEnvState;
import io.flagship.server.domain.SegmentEntity;
import io.flagship.server.repo.EnvironmentRepository;
import io.flagship.server.repo.FlagEnvStateRepository;
import io.flagship.server.repo.SegmentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Builds the snapshot of an environment (every flag plus every segment) and caches it with its
 * serialized JSON, so serving thousands of polls or SSE subscribers costs one build per change.
 */
@Service
public class SnapshotService {
    /** A built snapshot and its JSON, shared by every subscriber. */
    public record Cached(Snapshot snapshot, String json) {
    }

    private final EnvironmentRepository environments;
    private final FlagEnvStateRepository states;
    private final SegmentRepository segments;
    private final Clock clock;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();

    public SnapshotService(EnvironmentRepository environments, FlagEnvStateRepository states,
                           SegmentRepository segments, Clock clock) {
        this.environments = environments;
        this.states = states;
        this.segments = segments;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Cached get(Long environmentId) {
        Cached c = cache.get(environmentId);
        if (c != null) {
            return c;
        }
        return rebuild(environmentId);
    }

    /**
     * Rebuilds after a change. Never replaces a cached snapshot with an older one. Runs in its own
     * transaction because it is called from after-commit listeners.
     */
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public Cached rebuild(Long environmentId) {
        Environment env = environments.findById(environmentId)
                .orElseThrow(() -> new NotFoundException("environment " + environmentId));
        Map<String, Flag> flags = new HashMap<>();
        for (FlagEnvState s : states.findActiveByEnvironment(env)) {
            FlagConfig config = Json.read(s.getConfigJson(), FlagConfig.class);
            flags.put(s.getFlag().getKey(), FlagMapper.toFlag(s.getFlag(), config, s.getVersion()));
        }
        Map<String, Segment> segs = new HashMap<>();
        for (SegmentEntity s : segments.findByProjectOrderByKey(env.getProject())) {
            segs.put(s.getKey(), Json.read(s.getDefinitionJson(), Segment.class));
        }
        Snapshot snapshot = new Snapshot(env.getProject().getKey(), env.getKey(), env.getSnapshotVersion(),
                clock.instant(), flags, segs);
        Cached built = new Cached(snapshot, Json.write(snapshot));
        return cache.merge(environmentId, built,
                (old, fresh) -> fresh.snapshot().version() >= old.snapshot().version() ? fresh : old);
    }
}
