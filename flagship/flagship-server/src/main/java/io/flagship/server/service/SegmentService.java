package io.flagship.server.service;

import io.flagship.core.model.Segment;
import io.flagship.core.rules.DescribingVisitor;
import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.domain.SegmentEntity;
import io.flagship.server.domain.TargetType;
import io.flagship.server.repo.SegmentRepository;
import io.flagship.server.security.ProjectAccess;
import io.flagship.server.service.command.CommandFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reusable segments (FR10). Edits go through change control like flag targeting. */
@Service
public class SegmentService {
    private final SegmentRepository segments;
    private final ProjectService projects;
    private final ChangeService changes;
    private final CommandFactory commands;
    private final ProjectAccess access;

    public SegmentService(SegmentRepository segments, ProjectService projects, ChangeService changes,
                          CommandFactory commands, ProjectAccess access) {
        this.segments = segments;
        this.projects = projects;
        this.changes = changes;
        this.commands = commands;
        this.access = access;
    }

    public record SegmentView(SegmentEntity entity, Segment segment, String description) {
    }

    @Transactional(readOnly = true)
    public List<SegmentView> list(String projectKey) {
        access.require(projectKey, ProjectRole.VIEWER);
        return segments.findByProjectOrderByKey(projects.get(projectKey)).stream().map(SegmentService::view).toList();
    }

    @Transactional(readOnly = true)
    public SegmentView get(String projectKey, String key) {
        access.require(projectKey, ProjectRole.VIEWER);
        return view(entity(projects.get(projectKey), key));
    }

    private static SegmentView view(SegmentEntity e) {
        Segment s = Json.read(e.getDefinitionJson(), Segment.class);
        return new SegmentView(e, s, DescribingVisitor.describe(s.condition()));
    }

    private SegmentEntity entity(Project p, String key) {
        return segments.findByProjectAndKey(p, key)
                .orElseThrow(() -> new NotFoundException("segment " + key + " not found"));
    }

    /** Creates an empty segment (matches nobody) and then applies {@code definition} as a normal change. */
    @Transactional
    public ChangeRequest create(String projectKey, Segment definition, String reason) {
        access.require(projectKey, ProjectRole.EDITOR);
        Project p = projects.get(projectKey);
        if (definition.key() == null || !definition.key().matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,99}")) {
            throw new InvalidChangeException("segment key must be 1-100 letters, digits, '.', '_' or '-'");
        }
        if (segments.findByProjectAndKey(p, definition.key()).isPresent()) {
            throw new InvalidChangeException("segment " + definition.key() + " already exists");
        }
        Segment empty = new Segment(definition.key(), definition.name(), definition.description(), Set.of(), Set.of(), null);
        String emptyJson = Json.write(empty);
        SegmentEntity e = segments.save(new SegmentEntity(p, definition.key(), emptyJson));
        changes.recordInitialVersion(p, null, TargetType.SEGMENT, e.getKey(), emptyJson, access.requireUsername(),
                "Segment created");
        Set<Long> envIds = new HashSet<>();
        for (Environment env : projects.environments(p)) {
            env.bumpSnapshotVersion();
            envIds.add(env.getId());
        }
        changes.publish(new FlagsChangedEvent(envIds));
        if (definition.equals(empty)) {
            return null;
        }
        return changes.submit(commands.segment(e, Json.write(definition), "Define segment"), reason, null);
    }

    @Transactional
    public ChangeRequest update(String projectKey, Segment definition, String reason) {
        Project p = projects.get(projectKey);
        SegmentEntity e = entity(p, definition.key());
        return changes.submit(commands.segment(e, Json.write(definition), "Update segment"), reason, null);
    }
}
