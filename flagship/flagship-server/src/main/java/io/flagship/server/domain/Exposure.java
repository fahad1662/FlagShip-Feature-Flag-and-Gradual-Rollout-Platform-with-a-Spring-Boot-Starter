package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/** FR8: first time a user was assigned a variation of a flag by a split. One row per user and flag. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"environmentId", "flagKey", "userKey"}))
public class Exposure {
    @Id
    @GeneratedValue
    private Long id;

    private Long environmentId;

    @Column(length = 100)
    private String flagKey;

    @Column(length = 100)
    private String variation;

    @Column(length = 200)
    private String userKey;

    private Instant firstSeen;

    protected Exposure() {
    }

    public Exposure(Long environmentId, String flagKey, String variation, String userKey, Instant firstSeen) {
        this.environmentId = environmentId;
        this.flagKey = flagKey;
        this.variation = variation;
        this.userKey = userKey;
        this.firstSeen = firstSeen;
    }

    public Long getId() { return id; }
    public Long getEnvironmentId() { return environmentId; }
    public String getFlagKey() { return flagKey; }
    public String getVariation() { return variation; }
    public String getUserKey() { return userKey; }
    public Instant getFirstSeen() { return firstSeen; }
}
