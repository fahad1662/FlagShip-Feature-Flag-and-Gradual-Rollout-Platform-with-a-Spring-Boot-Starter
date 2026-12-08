package io.flagship.server.service;

import io.flagship.server.domain.Environment;
import io.flagship.server.domain.FlagEntity;
import io.flagship.server.domain.FlagEnvState;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.repo.FlagEnvStateRepository;
import io.flagship.server.repo.FlagRepository;
import io.flagship.server.security.ProjectAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * FR9: lists stale flags with their owners.
 * <ul>
 *   <li>Unused: no environment reported an evaluation for 30 days (or ever, for flags older than 30 days).</li>
 *   <li>Fully rolled out: some environment has served one variation to everyone for 14 days.</li>
 * </ul>
 */
@Service
public class HygieneService {
    public static final Duration UNUSED_AFTER = Duration.ofDays(30);
    public static final Duration ROLLED_OUT_AFTER = Duration.ofDays(14);

    private final FlagRepository flags;
    private final FlagEnvStateRepository states;
    private final ProjectService projects;
    private final ProjectAccess access;
    private final Clock clock;

    public HygieneService(FlagRepository flags, FlagEnvStateRepository states, ProjectService projects,
                          ProjectAccess access, Clock clock) {
        this.flags = flags;
        this.states = states;
        this.projects = projects;
        this.access = access;
        this.clock = clock;
    }

    public record StaleFlag(String key, String name, String owner, String reason, long days, Instant lastEvaluated) {
    }

    @Transactional(readOnly = true)
    public List<StaleFlag> staleFlags(String projectKey) {
        access.require(projectKey, ProjectRole.VIEWER);
        Project p = projects.get(projectKey);
        Instant now = clock.instant();
        List<StaleFlag> out = new ArrayList<>();
        for (FlagEntity f : flags.findByProjectAndArchivedFalseOrderByKey(p)) {
            List<FlagEnvState> envStates = states.findByFlag(f);
            Instant lastEval = envStates.stream().map(FlagEnvState::getLastEvaluatedAt)
                    .filter(java.util.Objects::nonNull).max(Instant::compareTo).orElse(null);
            Instant since = lastEval != null ? lastEval : f.getCreatedAt();
            if (since.isBefore(now.minus(UNUSED_AFTER))) {
                long days = Duration.between(since, now).toDays();
                String reason = lastEval == null ? "never evaluated (created " + days + " days ago)"
                        : "not evaluated for " + days + " days";
                out.add(new StaleFlag(f.getKey(), f.getName(), f.getOwner(), reason, days, lastEval));
                continue;
            }
            for (FlagEnvState s : envStates) {
                if (s.getUniformSince() != null && s.getUniformSince().isBefore(now.minus(ROLLED_OUT_AFTER))) {
                    long days = Duration.between(s.getUniformSince(), now).toDays();
                    Environment env = s.getEnvironment();
                    out.add(new StaleFlag(f.getKey(), f.getName(), f.getOwner(),
                            "fully rolled out to '" + s.getUniformVariation() + "' in " + env.getName() + " for "
                                    + days + " days", days, lastEval));
                    break;
                }
            }
        }
        return out;
    }
}
