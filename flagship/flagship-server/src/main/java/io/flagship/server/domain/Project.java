package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;

import java.time.Instant;

/** FR1: a project groups flags, segments and environments of one product. */
@Entity
public class Project {
    @Id
    @GeneratedValue
    private Long id;

    @Column(name = "project_key", nullable = false, unique = true, length = 100)
    private String key;

    @Column(nullable = false)
    private String name;

    @Column(length = 2000)
    private String description;

    private Instant createdAt = Instant.now();

    protected Project() {
    }

    public Project(String key, String name, String description) {
        this.key = key;
        this.name = name;
        this.description = description;
    }

    public Long getId() { return id; }
    public String getKey() { return key; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Instant getCreatedAt() { return createdAt; }
}
