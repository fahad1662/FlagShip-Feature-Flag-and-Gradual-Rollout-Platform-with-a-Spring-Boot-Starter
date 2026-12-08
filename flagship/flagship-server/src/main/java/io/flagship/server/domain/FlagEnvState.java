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

/** A flag's targeting in one environment (kill switch, targets, rules, rollout, default) plus usage stats. */
@Entity
@org.hibernate.annotations.DynamicUpdate
@Table(name = "flag_env_state", uniqueConstraints = @UniqueConstraint(columnNames = {"flag_id", "environment_id"}))
public class FlagEnvState {
    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private FlagEntity flag;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Environment environment;

    /** JSON of {@link io.flagship.server.service.FlagConfig}. */
    @Column(nullable = false, length = 1_000_000)
    private String configJson;

    private long version = 1;

    private Instant updatedAt = Instant.now();

    private String updatedBy;

    /** FR9: last time any client reported evaluating this flag here. */
    private Instant lastEvaluatedAt;

    private long evaluationCount;

    /** FR9: since when every user gets the same variation (null if not fully rolled out). */
    private Instant uniformSince;

    private String uniformVariation;

    protected FlagEnvState() {
    }

    public FlagEnvState(FlagEntity flag, Environment environment, String configJson, String updatedBy) {
        this.flag = flag;
        this.environment = environment;
        this.configJson = configJson;
        this.updatedBy = updatedBy;
    }

    public Long getId() { return id; }
    public FlagEntity getFlag() { return flag; }
    public Environment getEnvironment() { return environment; }
    public String getConfigJson() { return configJson; }
    public void setConfigJson(String configJson) { this.configJson = configJson; }
    public long getVersion() { return version; }
    public void setVersion(long version) { this.version = version; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public Instant getLastEvaluatedAt() { return lastEvaluatedAt; }
    public void setLastEvaluatedAt(Instant lastEvaluatedAt) { this.lastEvaluatedAt = lastEvaluatedAt; }
    public long getEvaluationCount() { return evaluationCount; }
    public void setEvaluationCount(long evaluationCount) { this.evaluationCount = evaluationCount; }
    public Instant getUniformSince() { return uniformSince; }
    public void setUniformSince(Instant uniformSince) { this.uniformSince = uniformSince; }
    public String getUniformVariation() { return uniformVariation; }
    public void setUniformVariation(String uniformVariation) { this.uniformVariation = uniformVariation; }
}
