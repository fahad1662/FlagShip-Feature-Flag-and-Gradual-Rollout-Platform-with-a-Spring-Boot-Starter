package io.flagship.server.service.command;

import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.FlagEntity;
import io.flagship.server.domain.FlagEnvState;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.SegmentEntity;
import io.flagship.server.domain.TargetType;
import io.flagship.server.repo.EnvironmentRepository;
import io.flagship.server.repo.FlagEnvStateRepository;
import io.flagship.server.repo.FlagRepository;
import io.flagship.server.repo.SegmentRepository;
import io.flagship.server.service.FlagConfig;
import io.flagship.server.service.NotFoundException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Set;
import java.util.stream.Collectors;

/** Builds commands, including re-building them from stored change requests and versions. */
@Component
public class CommandFactory {
    private final FlagRepository flags;
    private final FlagEnvStateRepository states;
    private final SegmentRepository segments;
    private final EnvironmentRepository environments;
    private final Clock clock;

    public CommandFactory(FlagRepository flags, FlagEnvStateRepository states, SegmentRepository segments,
                          EnvironmentRepository environments, Clock clock) {
        this.flags = flags;
        this.states = states;
        this.segments = segments;
        this.environments = environments;
        this.clock = clock;
    }

    public FlagEnvState state(Project project, Environment env, String flagKey) {
        FlagEntity flag = flags.findByProjectAndKey(project, flagKey)
                .orElseThrow(() -> new NotFoundException("flag " + flagKey + " not found"));
        return states.findByFlagAndEnvironment(flag, env)
                .orElseThrow(() -> new NotFoundException("flag " + flagKey + " has no config in " + env.getKey()));
    }

    public FlagConfigCommand flagConfig(FlagEnvState state, FlagConfig config, String summary) {
        return new FlagConfigCommand(state, config, summary, segmentKeys(state.getFlag().getProject()), clock);
    }

    public ChangeCommand fromContent(Project project, Environment env, TargetType type, String key, String content,
                                     String summary) {
        return switch (type) {
            case FLAG_CONFIG -> new FlagConfigCommand(state(project, env, key), content, summary,
                    segmentKeys(project), clock);
            case SEGMENT -> {
                SegmentEntity s = segments.findByProjectAndKey(project, key)
                        .orElseThrow(() -> new NotFoundException("segment " + key + " not found"));
                yield segment(s, content, summary);
            }
        };
    }

    public ChangeCommand fromRequest(ChangeRequest r) {
        return fromContent(r.getProject(), r.getEnvironment(), r.getTargetType(), r.getTargetKey(), r.getAfterJson(),
                r.getSummary());
    }

    public SegmentCommand segment(SegmentEntity s, String content, String summary) {
        Set<String> others = segmentKeys(s.getProject());
        others.remove(s.getKey()); // a segment may not refer to itself
        return new SegmentCommand(s, content, summary, others,
                environments.findByProjectOrderBySortOrder(s.getProject()), clock);
    }

    private Set<String> segmentKeys(Project project) {
        return segments.findByProjectOrderByKey(project).stream().map(SegmentEntity::getKey)
                .collect(Collectors.toCollection(java.util.HashSet::new));
    }
}
