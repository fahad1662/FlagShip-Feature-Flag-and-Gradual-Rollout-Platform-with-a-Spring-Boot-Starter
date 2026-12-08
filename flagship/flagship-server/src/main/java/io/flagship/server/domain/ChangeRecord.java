package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/** FR7: one version of a flag configuration or segment, with diff, author and reason. Append-only. */
@Entity
@Table(indexes = @Index(columnList = "project_id, targetType, targetKey, environment_id, version"))
public class ChangeRecord {
    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    private Environment environment;

    @Enumerated(EnumType.STRING)
    private TargetType targetType;

    private String targetKey;

    private long version;

    @Column(length = 1_000_000)
    private String contentJson;

    @Column(length = 1_000_000)
    private String diff;

    private String summary;

    private String author;

    private String approvedBy;

    @Column(length = 2000)
    private String reason;

    private Long changeRequestId;

    private Instant createdAt = Instant.now();

    protected ChangeRecord() {
    }

    public ChangeRecord(Project project, Environment environment, TargetType targetType, String targetKey,
                        long version, String contentJson, String diff, String summary, String author,
                        String approvedBy, String reason, Long changeRequestId) {
        this.project = project;
        this.environment = environment;
        this.targetType = targetType;
        this.targetKey = targetKey;
        this.version = version;
        this.contentJson = contentJson;
        this.diff = diff;
        this.summary = summary;
        this.author = author;
        this.approvedBy = approvedBy;
        this.reason = reason;
        this.changeRequestId = changeRequestId;
    }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public Environment getEnvironment() { return environment; }
    public TargetType getTargetType() { return targetType; }
    public String getTargetKey() { return targetKey; }
    public long getVersion() { return version; }
    public String getContentJson() { return contentJson; }
    public String getDiff() { return diff; }
    public String getSummary() { return summary; }
    public String getAuthor() { return author; }
    public String getApprovedBy() { return approvedBy; }
    public String getReason() { return reason; }
    public Long getChangeRequestId() { return changeRequestId; }
    public Instant getCreatedAt() { return createdAt; }
}
