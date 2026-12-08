package io.flagship.server.service.command;

import io.flagship.core.eval.FlagAnalysis;
import io.flagship.core.eval.FlagValidator;
import io.flagship.core.model.Flag;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.FlagEnvState;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.TargetType;
import io.flagship.server.service.FlagConfig;
import io.flagship.server.service.FlagMapper;
import io.flagship.server.service.Json;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Changes a flag's targeting in one environment. */
public final class FlagConfigCommand implements ChangeCommand {
    private final FlagEnvState state;
    private final String newContent;
    private final String summary;
    private final Set<String> segmentKeys;
    private final Clock clock;

    public FlagConfigCommand(FlagEnvState state, FlagConfig newConfig, String summary, Set<String> segmentKeys, Clock clock) {
        this(state, Json.write(newConfig), summary, segmentKeys, clock);
    }

    FlagConfigCommand(FlagEnvState state, String newContent, String summary, Set<String> segmentKeys, Clock clock) {
        this.state = state;
        this.newContent = newContent;
        this.summary = summary;
        this.segmentKeys = segmentKeys;
        this.clock = clock;
    }

    @Override public Project project() { return state.getFlag().getProject(); }
    @Override public Environment environment() { return state.getEnvironment(); }
    @Override public TargetType targetType() { return TargetType.FLAG_CONFIG; }
    @Override public String targetKey() { return state.getFlag().getKey(); }
    @Override public String currentContent() { return state.getConfigJson(); }
    @Override public String newContent() { return newContent; }
    @Override public String summary() { return summary; }

    private Flag toFlag(String content, long version) {
        return FlagMapper.toFlag(state.getFlag(), Json.read(content, FlagConfig.class), version);
    }

    @Override
    public List<String> validate() {
        return FlagValidator.validate(toFlag(newContent, state.getVersion() + 1), segmentKeys);
    }

    @Override
    public long execute(String actor) {
        long version = state.getVersion() + 1;
        Instant now = clock.instant();
        state.setConfigJson(newContent);
        state.setVersion(version);
        state.setUpdatedAt(now);
        state.setUpdatedBy(actor);
        // FR9: remember since when every user gets the same variation
        Optional<String> single = FlagAnalysis.singleServedVariation(toFlag(newContent, version));
        if (single.isEmpty()) {
            state.setUniformSince(null);
            state.setUniformVariation(null);
        } else if (state.getUniformSince() == null || !single.get().equals(state.getUniformVariation())) {
            state.setUniformSince(now);
            state.setUniformVariation(single.get());
        }
        return version;
    }

    @Override
    public ChangeCommand inverse() {
        return new FlagConfigCommand(state, state.getConfigJson(), "Undo: " + summary, segmentKeys, clock);
    }

    @Override
    public List<Environment> affectedEnvironments() {
        return List.of(state.getEnvironment());
    }
}
