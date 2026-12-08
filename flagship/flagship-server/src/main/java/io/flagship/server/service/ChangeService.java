package io.flagship.server.service;

import io.flagship.server.domain.ChangeRecord;
import io.flagship.server.domain.ChangeRequest;
import io.flagship.server.domain.ChangeStatus;
import io.flagship.server.domain.Environment;
import io.flagship.server.domain.Project;
import io.flagship.server.domain.ProjectRole;
import io.flagship.server.domain.TargetType;
import io.flagship.server.repo.ChangeRecordRepository;
import io.flagship.server.repo.ChangeRequestRepository;
import io.flagship.server.security.ProjectAccess;
import io.flagship.server.service.command.ChangeCommand;
import io.flagship.server.service.command.CommandFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * FR7 change control. Every change goes through {@link #submit}: it is validated, diffed and then
 * either applied at once, held for a second person's approval, or scheduled. Applying a change writes
 * a new version (a {@link ChangeRecord}) and, after commit, tells subscribers (Observer) so clients
 * receive the new snapshot.
 *
 * <p>Emergency rule: turning a kill switch <em>on</em> never waits for approval, because a bad feature
 * must be stoppable in seconds. Turning it back off follows the normal rules.
 */
@Service
public class ChangeService {
    private static final Logger log = LoggerFactory.getLogger(ChangeService.class);

    private final ChangeRequestRepository requests;
    private final ChangeRecordRepository records;
    private final CommandFactory commands;
    private final DiffService diffs;
    private final ProjectAccess access;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ChangeService(ChangeRequestRepository requests, ChangeRecordRepository records, CommandFactory commands,
                         DiffService diffs, ProjectAccess access, ApplicationEventPublisher events, Clock clock) {
        this.requests = requests;
        this.records = records;
        this.commands = commands;
        this.diffs = diffs;
        this.access = access;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Submits a change by the current user.
     *
     * @param scheduledAt when to apply it, or null for as soon as allowed
     */
    @Transactional
    public ChangeRequest submit(ChangeCommand command, String reason, Instant scheduledAt) {
        String author = access.requireUsername();
        access.require(command.project().getKey(), ProjectRole.EDITOR);
        if (reason == null || reason.isBlank()) {
            throw new InvalidChangeException("a reason is required for every change");
        }
        List<String> errors = command.validate();
        if (!errors.isEmpty()) {
            throw new InvalidChangeException(errors);
        }
        String before = command.currentContent();
        String after = command.newContent();
        String diff = diffs.diff(before, after);
        if (diff.isEmpty()) {
            throw new InvalidChangeException("nothing changed");
        }
        ChangeRequest req = new ChangeRequest(command.project(), command.environment(), command.targetType(),
                command.targetKey(), before, after, diff, command.summary(), reason.trim(), author);
        boolean future = scheduledAt != null && scheduledAt.isAfter(clock.instant());
        req.setScheduledAt(scheduledAt);
        if (needsApproval(command) && !isEmergencyKill(command)) {
            req.setStatus(ChangeStatus.PENDING_APPROVAL);
            return requests.save(req);
        }
        if (future) {
            req.setStatus(ChangeStatus.SCHEDULED);
            return requests.save(req);
        }
        requests.save(req);
        apply(req, command, null);
        return req;
    }

    @Transactional
    public ChangeRequest approve(Long id, String comment) {
        ChangeRequest req = load(id);
        String reviewer = access.requireUsername();
        access.require(req.getProject().getKey(), ProjectRole.APPROVER);
        if (req.getStatus() != ChangeStatus.PENDING_APPROVAL) {
            throw new InvalidChangeException("change #" + id + " is " + req.getStatus() + ", not pending");
        }
        if (reviewer.equals(req.getAuthor())) {
            throw new AccessDeniedException("a change must be approved by someone other than its author");
        }
        req.setReviewer(reviewer);
        req.setReviewComment(comment);
        req.setReviewedAt(clock.instant());
        if (req.getScheduledAt() != null && req.getScheduledAt().isAfter(clock.instant())) {
            req.setStatus(ChangeStatus.SCHEDULED);
            return req;
        }
        apply(req, commands.fromRequest(req), reviewer);
        return req;
    }

    @Transactional
    public ChangeRequest reject(Long id, String comment) {
        ChangeRequest req = load(id);
        String reviewer = access.requireUsername();
        access.require(req.getProject().getKey(), ProjectRole.APPROVER);
        if (req.getStatus() != ChangeStatus.PENDING_APPROVAL && req.getStatus() != ChangeStatus.SCHEDULED) {
            throw new InvalidChangeException("change #" + id + " is " + req.getStatus());
        }
        req.setStatus(ChangeStatus.REJECTED);
        req.setReviewer(reviewer);
        req.setReviewComment(comment);
        req.setReviewedAt(clock.instant());
        return req;
    }

    @Transactional
    public ChangeRequest cancel(Long id) {
        ChangeRequest req = load(id);
        String user = access.requireUsername();
        if (!user.equals(req.getAuthor()) && !access.has(req.getProject().getKey(), ProjectRole.ADMIN)) {
            throw new AccessDeniedException("only the author or an admin can cancel a change");
        }
        if (req.getStatus() != ChangeStatus.PENDING_APPROVAL && req.getStatus() != ChangeStatus.SCHEDULED) {
            throw new InvalidChangeException("change #" + id + " is " + req.getStatus());
        }
        req.setStatus(ChangeStatus.CANCELLED);
        return req;
    }

    /** FR7: restores any earlier version in one action (subject to the same approval rules). */
    @Transactional
    public ChangeRequest restore(Project project, Environment env, TargetType type, String key, long version,
                                 String reason) {
        ChangeRecord rec = records.findVersion(project, type, key, env, version)
                .orElseThrow(() -> new NotFoundException("version " + version + " of " + key + " not found"));
        ChangeCommand cmd = commands.fromContent(project, env, type, key, rec.getContentJson(),
                "Restore version " + version);
        return submit(cmd, reason == null || reason.isBlank() ? "Restore version " + version : reason, null);
    }

    /** Undoes an applied change (Command.inverse), as long as nothing changed the target since. */
    @Transactional
    public ChangeRequest rollback(Long id, String reason) {
        ChangeRequest req = load(id);
        if (req.getStatus() != ChangeStatus.APPLIED) {
            throw new InvalidChangeException("only applied changes can be rolled back");
        }
        ChangeCommand applied = commands.fromContent(req.getProject(), req.getEnvironment(), req.getTargetType(),
                req.getTargetKey(), req.getBeforeJson(), "Roll back change #" + id);
        if (!Objects.equals(applied.currentContent(), req.getAfterJson())) {
            throw new InvalidChangeException("the target changed after change #" + id + "; restore a version instead");
        }
        return submit(applied, reason == null || reason.isBlank() ? "Roll back change #" + id : reason, null);
    }

    /** Applies scheduled changes whose time has come. Called by the scheduler. */
    @Transactional
    public int applyDue() {
        List<Long> due = requests.findDueIds(clock.instant());
        for (Long id : due) {
            ChangeRequest req = load(id);
            apply(req, commands.fromRequest(req), req.getReviewer());
            log.info("Applied scheduled change #{} to {} {}", id, req.getTargetType(), req.getTargetKey());
        }
        return due.size();
    }

    private void apply(ChangeRequest req, ChangeCommand command, String approvedBy) {
        // Optimistic check: the request was made against `before`; refuse if someone changed it since.
        if (!Objects.equals(command.currentContent(), req.getBeforeJson())) {
            req.setStatus(ChangeStatus.CONFLICT);
            log.info("Change #{} conflicts with a newer change to {}", req.getId(), req.getTargetKey());
            return;
        }
        long version = command.execute(req.getAuthor());
        Set<Long> envIds = command.affectedEnvironments().stream()
                .peek(Environment::bumpSnapshotVersion)
                .map(Environment::getId)
                .collect(Collectors.toSet());
        records.save(new ChangeRecord(req.getProject(), req.getEnvironment(), req.getTargetType(), req.getTargetKey(),
                version, command.newContent(), req.getDiff(), req.getSummary(), req.getAuthor(), approvedBy,
                req.getReason(), req.getId()));
        req.setStatus(ChangeStatus.APPLIED);
        req.setAppliedAt(clock.instant());
        events.publishEvent(new FlagsChangedEvent(envIds));
    }

    private boolean needsApproval(ChangeCommand command) {
        if (command.targetType() == TargetType.SEGMENT) {
            // a segment change reaches every environment, so it needs approval if any of them does
            return command.affectedEnvironments().stream().anyMatch(Environment::isRequireApproval);
        }
        return command.environment() != null && command.environment().isRequireApproval();
    }

    private static boolean isEmergencyKill(ChangeCommand command) {
        if (command.targetType() != TargetType.FLAG_CONFIG) {
            return false;
        }
        FlagConfig before = Json.read(command.currentContent(), FlagConfig.class);
        FlagConfig after = Json.read(command.newContent(), FlagConfig.class);
        return !before.killed() && after.killed() && before.withKilled(true).equals(after);
    }

    /** Lets other services notify subscribers of non-versioned changes (new flag, archive, variations). */
    public void publish(FlagsChangedEvent event) {
        events.publishEvent(event);
    }

    public ChangeRequest load(Long id) {
        return requests.findById(id).orElseThrow(() -> new NotFoundException("change #" + id + " not found"));
    }

    @Transactional(readOnly = true)
    public List<ChangeRecord> history(Project project, Environment env, TargetType type, String key) {
        return records.history(project, type, key, env);
    }

    /** Records the first version of a newly created target, so it can be restored later. */
    @Transactional
    public void recordInitialVersion(Project project, Environment env, TargetType type, String key, String content,
                                     String author, String reason) {
        records.save(new ChangeRecord(project, env, type, key, 1, content, diffs.diff("", content), "Created",
                author, null, reason, null));
    }
}
