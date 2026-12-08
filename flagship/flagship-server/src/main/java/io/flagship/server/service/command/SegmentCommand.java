package io.flagship.server.service.command;

import io.flagship.core.model.Segment;
import io.flagship.core.rules.ValidatingVisitor;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.SegmentEntity;
import io.flagship.server.domain.TargetType;
import io.flagship.server.service.Json;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Changes a project-wide segment; every environment of the project gets a new snapshot. */
public final class SegmentCommand implements ChangeCommand {
    private final SegmentEntity segment;
    private final String newContent;
    private final String summary;
    private final Set<String> otherSegmentKeys;
    private final List<Environment> environments;
    private final Clock clock;

    public SegmentCommand(SegmentEntity segment, String newContent, String summary, Set<String> otherSegmentKeys,
                          List<Environment> environments, Clock clock) {
        this.segment = segment;
        this.newContent = newContent;
        this.summary = summary;
        this.otherSegmentKeys = otherSegmentKeys;
        this.environments = environments;
        this.clock = clock;
    }

    @Override public Project project() { return segment.getProject(); }
    @Override public Environment environment() { return null; }
    @Override public TargetType targetType() { return TargetType.SEGMENT; }
    @Override public String targetKey() { return segment.getKey(); }
    @Override public String currentContent() { return segment.getDefinitionJson(); }
    @Override public String newContent() { return newContent; }
    @Override public String summary() { return summary; }

    @Override
    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        Segment s;
        try {
            s = Json.read(newContent, Segment.class);
        } catch (RuntimeException e) {
            return List.of(e.getMessage());
        }
        if (!segment.getKey().equals(s.key())) {
            errors.add("segment key cannot change");
        }
        if (s.condition() != null) {
            s.condition().accept(new ValidatingVisitor(otherSegmentKeys), errors);
        }
        return errors;
    }

    @Override
    public long execute(String actor) {
        long version = segment.getVersion() + 1;
        segment.setDefinitionJson(newContent);
        segment.setVersion(version);
        segment.setUpdatedAt(clock.instant());
        return version;
    }

    @Override
    public ChangeCommand inverse() {
        return new SegmentCommand(segment, segment.getDefinitionJson(), "Undo: " + summary, otherSegmentKeys,
                environments, clock);
    }

    @Override
    public List<Environment> affectedEnvironments() {
        return environments;
    }
}
