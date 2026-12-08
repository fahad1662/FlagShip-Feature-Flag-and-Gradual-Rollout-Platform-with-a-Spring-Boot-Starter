package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/** A reusable audience shared by all environments of a project. */
@Entity
@Table(name = "segment", uniqueConstraints = @UniqueConstraint(columnNames = {"project_id", "segment_key"}))
public class SegmentEntity {
    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Project project;

    @Column(name = "segment_key", nullable = false, length = 100)
    private String key;

    /** JSON of {@link io.flagship.core.model.Segment}. */
    @Column(nullable = false, length = 1_000_000)
    private String definitionJson;

    private long version = 1;

    private Instant updatedAt = Instant.now();

    protected SegmentEntity() {
    }

    public SegmentEntity(Project project, String key, String definitionJson) {
        this.project = project;
        this.key = key;
        this.definitionJson = definitionJson;
    }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public String getKey() { return key; }
    public String getDefinitionJson() { return definitionJson; }
    public void setDefinitionJson(String definitionJson) { this.definitionJson = definitionJson; }
    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
