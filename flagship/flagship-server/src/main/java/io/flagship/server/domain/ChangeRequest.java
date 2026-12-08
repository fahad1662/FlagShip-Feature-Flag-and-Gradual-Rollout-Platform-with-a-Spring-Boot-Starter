package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

import java.time.Instant;

/**
 * FR7: a proposed change: before and after content, diff, author and reason, plus its approval and
 * scheduling state. Applied requests leave a {@link ChangeRecord} (a version).
 */
@Entity
public class ChangeRequest {
    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Project project;

    /** Null for project-wide targets such as segments. */
    @ManyToOne(fetch = FetchType.LAZY)
    private Environment environment;

    @Enumerated(EnumType.STRING)
    private TargetType targetType;

    private String targetKey;

    @Column(length = 1_000_000)
    private String beforeJson;

    @Column(length = 1_000_000)
    private String afterJson;

    @Column(length = 1_000_000)
    private String diff;

    @Column(length = 2000)
    private String reason;

    private String author;

    @Enumerated(EnumType.STRING)
    private ChangeStatus status;

    private String reviewer;

    @Column(length = 2000)
    private String reviewComment;

    private Instant createdAt = Instant.now();
    private Instant reviewedAt;
    private Instant scheduledAt;
    private Instant appliedAt;

    /** Short label such as "Kill switch on" or "Restore version 4". */
    private String summary;

    protected ChangeRequest() {
    }

    public ChangeRequest(Project project, Environment environment, TargetType targetType, String targetKey,
                         String beforeJson, String afterJson, String diff, String summary, String reason,
                         String author) {
        this.project = project;
        this.environment = environment;
        this.targetType = targetType;
        this.targetKey = targetKey;
        this.beforeJson = beforeJson;
        this.afterJson = afterJson;
        this.diff = diff;
        this.summary = summary;
        this.reason = reason;
        this.author = author;
    }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public Environment getEnvironment() { return environment; }
    public TargetType getTargetType() { return targetType; }
    public String getTargetKey() { return targetKey; }
    public String getBeforeJson() { return beforeJson; }
    public String getAfterJson() { return afterJson; }
    public String getDiff() { return diff; }
    public String getReason() { return reason; }
    public String getAuthor() { return author; }
    public ChangeStatus getStatus() { return status; }
    public void setStatus(ChangeStatus status) { this.status = status; }
    public String getReviewer() { return reviewer; }
    public void setReviewer(String reviewer) { this.reviewer = reviewer; }
    public String getReviewComment() { return reviewComment; }
    public void setReviewComment(String reviewComment) { this.reviewComment = reviewComment; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getScheduledAt() { return scheduledAt; }
    public void setScheduledAt(Instant scheduledAt) { this.scheduledAt = scheduledAt; }
    public Instant getAppliedAt() { return appliedAt; }
    public void setAppliedAt(Instant appliedAt) { this.appliedAt = appliedAt; }
    public String getSummary() { return summary; }
}
