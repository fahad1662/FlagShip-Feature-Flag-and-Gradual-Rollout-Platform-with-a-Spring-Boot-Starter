package io.flagship.server.domain;

import io.flagship.core.model.FlagType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * FR1: the environment-independent part of a flag: key, type, variations and owner.
 * Targeting lives per environment in {@link FlagEnvState}.
 */
@Entity
@Table(name = "flag", uniqueConstraints = @UniqueConstraint(columnNames = {"project_id", "flag_key"}))
public class FlagEntity {
    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Project project;

    @Column(name = "flag_key", nullable = false, length = 100)
    private String key;

    private String name;

    @Column(length = 2000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FlagType type;

    /** JSON array of variations: [{"key":"on","value":true}, ...]. */
    @Column(nullable = false, length = 1_000_000)
    private String variationsJson;

    /** FR9: who to ask before cleaning the flag up. */
    private String owner;

    private boolean archived;

    private Instant createdAt = Instant.now();

    protected FlagEntity() {
    }

    public FlagEntity(Project project, String key, String name, String description, FlagType type,
                      String variationsJson, String owner) {
        this.project = project;
        this.key = key;
        this.name = name;
        this.description = description;
        this.type = type;
        this.variationsJson = variationsJson;
        this.owner = owner;
    }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public String getKey() { return key; }
    public String getName() { return name == null || name.isBlank() ? key : name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public FlagType getType() { return type; }
    public String getVariationsJson() { return variationsJson; }
    public void setVariationsJson(String variationsJson) { this.variationsJson = variationsJson; }
    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }
    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
