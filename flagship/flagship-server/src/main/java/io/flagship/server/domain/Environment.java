package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * FR1: development, staging, production... Each has its own SDK key and its own snapshot version,
 * which grows by one on every change that affects the environment.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"project_id", "env_key"}))
public class Environment {
    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Project project;

    @Column(name = "env_key", nullable = false, length = 100)
    private String key;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true, length = 100)
    private String sdkKey;

    /** FR7: changes here need a second person's approval. */
    private boolean requireApproval;

    private int sortOrder;

    private long snapshotVersion = 1;

    protected Environment() {
    }

    public Environment(Project project, String key, String name, String sdkKey, boolean requireApproval, int sortOrder) {
        this.project = project;
        this.key = key;
        this.name = name;
        this.sdkKey = sdkKey;
        this.requireApproval = requireApproval;
        this.sortOrder = sortOrder;
    }

    public long bumpSnapshotVersion() {
        return ++snapshotVersion;
    }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public String getKey() { return key; }
    public String getName() { return name; }
    public String getSdkKey() { return sdkKey; }
    public void setSdkKey(String sdkKey) { this.sdkKey = sdkKey; }
    public boolean isRequireApproval() { return requireApproval; }
    public void setRequireApproval(boolean requireApproval) { this.requireApproval = requireApproval; }
    public int getSortOrder() { return sortOrder; }
    public long getSnapshotVersion() { return snapshotVersion; }
}
