package io.flagship.server.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/** FR8: a user reached a goal. */
@Entity
@Table(indexes = @Index(columnList = "environmentId, goalKey, userKey"))
public class GoalHit {
    @Id
    @GeneratedValue
    private Long id;

    private Long environmentId;

    @Column(length = 100)
    private String goalKey;

    @Column(length = 200)
    private String userKey;

    private Double goalValue;

    private Instant occurredAt;

    protected GoalHit() {
    }

    public GoalHit(Long environmentId, String goalKey, String userKey, Double goalValue, Instant occurredAt) {
        this.environmentId = environmentId;
        this.goalKey = goalKey;
        this.userKey = userKey;
        this.goalValue = goalValue;
        this.occurredAt = occurredAt;
    }

    public Long getId() { return id; }
    public Long getEnvironmentId() { return environmentId; }
    public String getGoalKey() { return goalKey; }
    public String getUserKey() { return userKey; }
    public Double getGoalValue() { return goalValue; }
    public Instant getOccurredAt() { return occurredAt; }
}
