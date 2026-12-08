package io.flagship.server.api;

import io.flagship.core.eval.EvaluationContext;
import io.flagship.core.eval.EvaluationResult;
import io.flagship.core.model.Rollout;
import io.flagship.core.model.Segment;
import io.flagship.server.api.ApiDtos.*;
import io.flagship.server.domain.ChangeStatus;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.domain.TargetType;
import io.flagship.server.security.ProjectAccess;
import io.flagship.server.service.ChangeService;
import io.flagship.server.service.ExperimentService;
import io.flagship.server.service.FlagConfig;
import io.flagship.server.service.FlagService;
import io.flagship.server.service.HygieneService;
import io.flagship.server.service.InvalidChangeException;
import io.flagship.server.service.ProjectService;
import io.flagship.server.service.SegmentService;
import io.flagship.server.repo.ChangeRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/**
 * Admin REST API (HTTP Basic). Mirrors what the web app does, for scripts and CI pipelines.
 * Role checks use method security; change-control rules (approval, reasons) live in the services.
 */
@RestController
@RequestMapping("/api")
public class AdminApiController {
    private final ProjectService projects;
    private final FlagService flags;
    private final SegmentService segments;
    private final ChangeService changes;
    private final ChangeRequestRepository changeRequests;
    private final ExperimentService experiments;
    private final HygieneService hygiene;
    private final ProjectAccess access;

    public AdminApiController(ProjectService projects, FlagService flags, SegmentService segments,
                              ChangeService changes, ChangeRequestRepository changeRequests,
                              ExperimentService experiments, HygieneService hygiene, ProjectAccess access) {
        this.projects = projects;
        this.flags = flags;
        this.segments = segments;
        this.changes = changes;
        this.changeRequests = changeRequests;
        this.experiments = experiments;
        this.hygiene = hygiene;
        this.access = access;
    }

    // ---- projects and environments

    @GetMapping("/projects")
    public List<ProjectDto> projects() {
        return projects.visibleProjects().stream().map(ProjectDto::of).toList();
    }

    @PostMapping("/projects")
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectDto createProject(@RequestBody ProjectDto body) {
        return ProjectDto.of(projects.create(body.key(), body.name(), body.description()));
    }

    @GetMapping("/projects/{projectKey}/environments")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public List<EnvironmentDto> environments(@PathVariable String projectKey) {
        boolean showKeys = access.has(projectKey, ProjectRole.EDITOR);
        return projects.environments(projects.get(projectKey)).stream()
                .map(e -> EnvironmentDto.of(e, showKeys)).toList();
    }

    @GetMapping("/projects/{projectKey}/members")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public List<Map<String, String>> members(@PathVariable String projectKey) {
        return projects.members(projectKey).stream()
                .map(m -> Map.of("username", m.getUser().getUsername(), "role", m.getRole().name())).toList();
    }

    @PutMapping("/projects/{projectKey}/members/{username}")
    @PreAuthorize("@access.has(#projectKey, 'ADMIN')")
    public Map<String, String> setMember(@PathVariable String projectKey, @PathVariable String username,
                                         @RequestBody MemberRequest body) {
        var m = projects.setMember(projectKey, username, ProjectRole.valueOf(body.role().toUpperCase()));
        return Map.of("username", username, "role", m.getRole().name());
    }

    // ---- flags

    @GetMapping("/projects/{projectKey}/flags")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public List<FlagDto> flags(@PathVariable String projectKey) {
        return flags.list(projectKey, false).stream().map(FlagDto::of).toList();
    }

    @PostMapping("/projects/{projectKey}/flags")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public FlagDto createFlag(@PathVariable String projectKey, @RequestBody CreateFlagRequest body) {
        if (body.type() == null) {
            throw new InvalidChangeException("type is required (BOOLEAN, STRING, NUMBER or JSON)");
        }
        flags.create(projectKey, body.key(), body.name(), body.description(), body.type(), body.variations(), body.owner());
        return FlagDto.of(flags.get(projectKey, body.key()));
    }

    @GetMapping("/projects/{projectKey}/flags/{flagKey}")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public FlagDto flag(@PathVariable String projectKey, @PathVariable String flagKey) {
        return FlagDto.of(flags.get(projectKey, flagKey));
    }

    @PatchMapping("/projects/{projectKey}/flags/{flagKey}")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public FlagDto updateFlag(@PathVariable String projectKey, @PathVariable String flagKey,
                              @RequestBody UpdateFlagRequest body) {
        flags.updateDefinition(projectKey, flagKey, body.name(), body.description(), body.owner(), body.variations());
        return FlagDto.of(flags.get(projectKey, flagKey));
    }

    @PostMapping("/projects/{projectKey}/flags/{flagKey}/archive")
    @PreAuthorize("@access.has(#projectKey, 'ADMIN')")
    public void archive(@PathVariable String projectKey, @PathVariable String flagKey) {
        flags.setArchived(projectKey, flagKey, true);
    }

    @GetMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/config")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public FlagConfig config(@PathVariable String projectKey, @PathVariable String envKey, @PathVariable String flagKey) {
        return flags.config(projectKey, envKey, flagKey);
    }

    @PutMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/config")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public ChangeDto updateConfig(@PathVariable String projectKey, @PathVariable String envKey,
                                  @PathVariable String flagKey, @RequestBody ConfigChangeRequest body) {
        return ChangeDto.of(flags.updateConfig(projectKey, envKey, flagKey, body.config(), body.summary(),
                body.reason(), body.scheduledAt()));
    }

    @PostMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/kill")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public ChangeDto kill(@PathVariable String projectKey, @PathVariable String envKey, @PathVariable String flagKey,
                          @RequestBody(required = false) ReasonRequest body) {
        return ChangeDto.of(flags.setKilled(projectKey, envKey, flagKey, true,
                body == null || body.reason() == null ? "Emergency kill" : body.reason()));
    }

    @PostMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/unkill")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public ChangeDto unkill(@PathVariable String projectKey, @PathVariable String envKey, @PathVariable String flagKey,
                            @RequestBody ReasonRequest body) {
        return ChangeDto.of(flags.setKilled(projectKey, envKey, flagKey, false, body.reason()));
    }

    @PostMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/rollout")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public ChangeDto rollout(@PathVariable String projectKey, @PathVariable String envKey, @PathVariable String flagKey,
                             @RequestBody RolloutRequest body) {
        Rollout r = body.rollout() != null ? body.rollout()
                : body.percent() == null ? null
                : Rollout.percentage(body.onVariation() == null ? "on" : body.onVariation(),
                body.offVariation() == null ? "off" : body.offVariation(), body.percent());
        return ChangeDto.of(flags.setRollout(projectKey, envKey, flagKey, r, body.reason(), body.scheduledAt()));
    }

    @PostMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/preview")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public EvaluationResult preview(@PathVariable String projectKey, @PathVariable String envKey,
                                    @PathVariable String flagKey, @RequestBody PreviewRequest body) {
        return flags.preview(projectKey, envKey, flagKey,
                EvaluationContext.builder(body.userKey()).attributes(body.attributes()).build());
    }

    @PostMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/preview/digest")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public FlagService.Digest digest(@PathVariable String projectKey, @PathVariable String envKey,
                                     @PathVariable String flagKey, @RequestBody DigestRequest body) {
        return flags.digest(projectKey, envKey, flagKey, body.prefix() == null ? "user-" : body.prefix(),
                body.count() == null ? 1_000_000 : body.count());
    }

    @GetMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/versions")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    @Transactional(readOnly = true)
    public List<VersionDto> versions(@PathVariable String projectKey, @PathVariable String envKey,
                                     @PathVariable String flagKey) {
        Project p = projects.get(projectKey);
        return changes.history(p, projects.environment(p, envKey), TargetType.FLAG_CONFIG, flagKey).stream()
                .map(VersionDto::of).toList();
    }

    @PostMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/versions/{version}/restore")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public ChangeDto restore(@PathVariable String projectKey, @PathVariable String envKey, @PathVariable String flagKey,
                             @PathVariable long version, @RequestBody(required = false) ReasonRequest body) {
        return ChangeDto.of(flags.restore(projectKey, envKey, flagKey, version, body == null ? null : body.reason()));
    }

    @GetMapping("/projects/{projectKey}/environments/{envKey}/flags/{flagKey}/experiment")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public ExperimentService.Report experiment(@PathVariable String projectKey, @PathVariable String envKey,
                                               @PathVariable String flagKey, @RequestParam String goal) {
        return experiments.report(projectKey, envKey, flagKey, goal);
    }

    @GetMapping("/projects/{projectKey}/stale-flags")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public List<HygieneService.StaleFlag> stale(@PathVariable String projectKey) {
        return hygiene.staleFlags(projectKey);
    }

    // ---- segments

    @GetMapping("/projects/{projectKey}/segments")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    public List<Segment> segments(@PathVariable String projectKey) {
        return segments.list(projectKey).stream().map(SegmentService.SegmentView::segment).toList();
    }

    @PostMapping("/projects/{projectKey}/segments")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createSegment(@PathVariable String projectKey, @RequestBody Segment body,
                                             @RequestParam(defaultValue = "Create segment") String reason) {
        var change = segments.create(projectKey, body, reason);
        return change == null ? Map.of("key", body.key()) : Map.of("key", body.key(), "change", ChangeDto.of(change));
    }

    @PutMapping("/projects/{projectKey}/segments/{segmentKey}")
    @PreAuthorize("@access.has(#projectKey, 'EDITOR')")
    public ChangeDto updateSegment(@PathVariable String projectKey, @PathVariable String segmentKey,
                                   @RequestBody Segment body, @RequestParam String reason) {
        if (!segmentKey.equals(body.key())) {
            throw new InvalidChangeException("segment key in body must match the URL");
        }
        return ChangeDto.of(segments.update(projectKey, body, reason));
    }

    // ---- change requests

    @GetMapping("/projects/{projectKey}/changes")
    @PreAuthorize("@access.has(#projectKey, 'VIEWER')")
    @Transactional(readOnly = true)
    public List<ChangeDto> changes(@PathVariable String projectKey, @RequestParam(required = false) ChangeStatus status) {
        Project p = projects.get(projectKey);
        var list = status == null ? changeRequests.findTop50ByProjectOrderByCreatedAtDesc(p)
                : changeRequests.findByProjectAndStatusInOrderByCreatedAtDesc(p, EnumSet.of(status));
        return list.stream().map(ChangeDto::of).toList();
    }

    @PostMapping("/changes/{id}/approve")
    @Transactional
    public ChangeDto approve(@PathVariable Long id, @RequestBody(required = false) ReviewRequest body) {
        return ChangeDto.of(changes.approve(id, body == null ? null : body.comment()));
    }

    @PostMapping("/changes/{id}/reject")
    @Transactional
    public ChangeDto reject(@PathVariable Long id, @RequestBody(required = false) ReviewRequest body) {
        return ChangeDto.of(changes.reject(id, body == null ? null : body.comment()));
    }

    @PostMapping("/changes/{id}/cancel")
    @Transactional
    public ChangeDto cancel(@PathVariable Long id) {
        return ChangeDto.of(changes.cancel(id));
    }

    @PostMapping("/changes/{id}/rollback")
    @Transactional
    public ChangeDto rollback(@PathVariable Long id, @RequestBody(required = false) ReasonRequest body) {
        return ChangeDto.of(changes.rollback(id, body == null ? null : body.reason()));
    }
}
