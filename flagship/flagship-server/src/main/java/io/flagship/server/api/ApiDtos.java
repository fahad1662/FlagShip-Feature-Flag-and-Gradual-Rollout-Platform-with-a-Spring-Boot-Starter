package io.flagship.server.api;

import io.flagship.core.model.FlagType;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Variation;
import io.flagship.server.domain.ChangeRecord;
import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.ChangeStatus;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.TargetType;
import io.flagship.server.service.FlagConfig;
import io.flagship.server.service.FlagService;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Request and response bodies of the admin REST API. */
public final class ApiDtos {
    private ApiDtos() {
    }

    public record ProjectDto(String key, String name, String description) {
        static ProjectDto of(Project p) {
            return new ProjectDto(p.getKey(), p.getName(), p.getDescription());
        }
    }

    public record EnvironmentDto(String key, String name, boolean requireApproval, long snapshotVersion, String sdkKey) {
        static EnvironmentDto of(Environment e, boolean showKey) {
            return new EnvironmentDto(e.getKey(), e.getName(), e.isRequireApproval(), e.getSnapshotVersion(),
                    showKey ? e.getSdkKey() : null);
        }
    }

    public record CreateFlagRequest(String key, String name, String description, FlagType type,
                                    List<Variation> variations, String owner) {
    }

    public record UpdateFlagRequest(String name, String description, String owner, List<Variation> variations) {
    }

    public record FlagDto(String key, String name, String description, FlagType type, String owner, boolean archived,
                          List<Variation> variations, Map<String, EnvState> environments) {
        static FlagDto of(FlagService.FlagView v) {
            Map<String, EnvState> envs = new java.util.LinkedHashMap<>();
            v.environments().forEach((k, e) -> envs.put(k, new EnvState(e.state().getVersion(), e.config(),
                    e.state().getUpdatedAt(), e.state().getUpdatedBy(), e.state().getLastEvaluatedAt())));
            return new FlagDto(v.flag().getKey(), v.flag().getName(), v.flag().getDescription(), v.flag().getType(),
                    v.flag().getOwner(), v.flag().isArchived(), v.variations(), envs);
        }
    }

    public record EnvState(long version, FlagConfig config, Instant updatedAt, String updatedBy, Instant lastEvaluatedAt) {
    }

    public record ConfigChangeRequest(FlagConfig config, String reason, Instant scheduledAt, String summary) {
    }

    public record ReasonRequest(String reason) {
    }

    public record RolloutRequest(Double percent, String onVariation, String offVariation, Rollout rollout,
                                 String reason, Instant scheduledAt) {
    }

    public record ReviewRequest(String comment) {
    }

    public record PreviewRequest(String userKey, Map<String, Object> attributes) {
    }

    public record DigestRequest(String prefix, Integer count) {
    }

    public record MemberRequest(String role) {
    }

    public record ChangeDto(Long id, String project, String environment, TargetType targetType, String targetKey,
                            String summary, String reason, String author, ChangeStatus status, String reviewer,
                            Instant createdAt, Instant scheduledAt, Instant appliedAt, String diff) {
        static ChangeDto of(ChangeRequest c) {
            return new ChangeDto(c.getId(), c.getProject().getKey(),
                    c.getEnvironment() == null ? null : c.getEnvironment().getKey(), c.getTargetType(),
                    c.getTargetKey(), c.getSummary(), c.getReason(), c.getAuthor(), c.getStatus(), c.getReviewer(),
                    c.getCreatedAt(), c.getScheduledAt(), c.getAppliedAt(), c.getDiff());
        }
    }

    public record VersionDto(long version, String summary, String author, String approvedBy, String reason,
                             Instant createdAt, String diff, String content) {
        static VersionDto of(ChangeRecord r) {
            return new VersionDto(r.getVersion(), r.getSummary(), r.getAuthor(), r.getApprovedBy(), r.getReason(),
                    r.getCreatedAt(), r.getDiff(), r.getContentJson());
        }
    }
}
