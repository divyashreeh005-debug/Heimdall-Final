package com.heimdall.persistence.entity;

import com.heimdall.service.risk.RiskDecision;
import com.heimdall.service.risk.RiskLevel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "risk_assessments")
public class RiskAssessmentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private ReviewJobEntity job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private RepositoryEntity repository;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", length = 32, nullable = false)
    private RiskDecision decision;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", length = 32, nullable = false)
    private RiskLevel riskLevel;

    @Column(name = "risk_score", nullable = false)
    private int riskScore;

    @Column(name = "decision_reasons", columnDefinition = "TEXT", nullable = false)
    private String decisionReasons;

    @Column(name = "contributing_finding_ids", columnDefinition = "TEXT")
    private String contributingFindingIds;

    @Column(name = "applied_rule_identifiers", columnDefinition = "TEXT", nullable = false)
    private String appliedRuleIdentifiers;

    @Column(name = "commit_sha", length = 64, nullable = false)
    private String commitSha;

    @Column(name = "engine_version", length = 32, nullable = false)
    private String engineVersion;

    @Column(name = "is_current", nullable = false)
    private boolean isCurrent = true;

    @Column(name = "assessed_at", nullable = false)
    private Instant assessedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public RiskAssessmentEntity() {
    }

    public RiskAssessmentEntity(ReviewJobEntity job, RepositoryEntity repository, RiskDecision decision,
                                RiskLevel riskLevel, int riskScore, String decisionReasons,
                                String contributingFindingIds, String appliedRuleIdentifiers,
                                String commitSha, String engineVersion, boolean isCurrent, Instant assessedAt) {
        this.job = job;
        this.repository = repository;
        this.decision = decision;
        this.riskLevel = riskLevel;
        this.riskScore = riskScore;
        this.decisionReasons = decisionReasons;
        this.contributingFindingIds = contributingFindingIds;
        this.appliedRuleIdentifiers = appliedRuleIdentifiers;
        this.commitSha = commitSha;
        this.engineVersion = engineVersion;
        this.isCurrent = isCurrent;
        this.assessedAt = assessedAt;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public ReviewJobEntity getJob() {
        return job;
    }

    public void setJob(ReviewJobEntity job) {
        this.job = job;
    }

    public RepositoryEntity getRepository() {
        return repository;
    }

    public void setRepository(RepositoryEntity repository) {
        this.repository = repository;
    }

    public RiskDecision getDecision() {
        return decision;
    }

    public void setDecision(RiskDecision decision) {
        this.decision = decision;
    }

    public RiskLevel getRiskLevel() {
        return riskLevel;
    }

    public void setRiskLevel(RiskLevel riskLevel) {
        this.riskLevel = riskLevel;
    }

    public int getRiskScore() {
        return riskScore;
    }

    public void setRiskScore(int riskScore) {
        this.riskScore = riskScore;
    }

    public String getDecisionReasons() {
        return decisionReasons;
    }

    public void setDecisionReasons(String decisionReasons) {
        this.decisionReasons = decisionReasons;
    }

    public String getContributingFindingIds() {
        return contributingFindingIds;
    }

    public void setContributingFindingIds(String contributingFindingIds) {
        this.contributingFindingIds = contributingFindingIds;
    }

    public String getAppliedRuleIdentifiers() {
        return appliedRuleIdentifiers;
    }

    public void setAppliedRuleIdentifiers(String appliedRuleIdentifiers) {
        this.appliedRuleIdentifiers = appliedRuleIdentifiers;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public void setCommitSha(String commitSha) {
        this.commitSha = commitSha;
    }

    public String getEngineVersion() {
        return engineVersion;
    }

    public void setEngineVersion(String engineVersion) {
        this.engineVersion = engineVersion;
    }

    public boolean isCurrent() {
        return isCurrent;
    }

    public void setCurrent(boolean current) {
        isCurrent = current;
    }

    public Instant getAssessedAt() {
        return assessedAt;
    }

    public void setAssessedAt(Instant assessedAt) {
        this.assessedAt = assessedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
