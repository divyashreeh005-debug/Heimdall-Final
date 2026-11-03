package com.heimdall.persistence.entity;

import com.heimdall.common.VerificationStatus;
import com.heimdall.service.verification.VerificationMethod;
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
@Table(name = "verification_audit_log")
public class VerificationAuditLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "finding_id", nullable = false)
    private ReviewFindingEntity finding;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private ReviewJobEntity job;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", length = 32)
    private VerificationStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", length = 32, nullable = false)
    private VerificationStatus newStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_method", length = 64, nullable = false)
    private VerificationMethod verificationMethod;

    @Column(name = "reason", columnDefinition = "TEXT", nullable = false)
    private String reason;

    @Column(name = "commit_sha", length = 64, nullable = false)
    private String commitSha;

    @Column(name = "verifier_version", length = 32, nullable = false)
    private String verifierVersion;

    @Column(name = "action", length = 32, nullable = false)
    private String action;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt = Instant.now();

    public VerificationAuditLogEntity() {
    }

    public VerificationAuditLogEntity(ReviewFindingEntity finding, ReviewJobEntity job,
                                      VerificationStatus previousStatus, VerificationStatus newStatus,
                                      VerificationMethod verificationMethod, String reason, String commitSha,
                                      String verifierVersion, String action) {
        this.finding = finding;
        this.job = job;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.verificationMethod = verificationMethod;
        this.reason = reason;
        this.commitSha = commitSha;
        this.verifierVersion = verifierVersion;
        this.action = action;
        this.recordedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public ReviewFindingEntity getFinding() {
        return finding;
    }

    public void setFinding(ReviewFindingEntity finding) {
        this.finding = finding;
    }

    public ReviewJobEntity getJob() {
        return job;
    }

    public void setJob(ReviewJobEntity job) {
        this.job = job;
    }

    public VerificationStatus getPreviousStatus() {
        return previousStatus;
    }

    public void setPreviousStatus(VerificationStatus previousStatus) {
        this.previousStatus = previousStatus;
    }

    public VerificationStatus getNewStatus() {
        return newStatus;
    }

    public void setNewStatus(VerificationStatus newStatus) {
        this.newStatus = newStatus;
    }

    public VerificationMethod getVerificationMethod() {
        return verificationMethod;
    }

    public void setVerificationMethod(VerificationMethod verificationMethod) {
        this.verificationMethod = verificationMethod;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getCommitSha() {
        return commitSha;
    }

    public void setCommitSha(String commitSha) {
        this.commitSha = commitSha;
    }

    public String getVerifierVersion() {
        return verifierVersion;
    }

    public void setVerifierVersion(String verifierVersion) {
        this.verifierVersion = verifierVersion;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public void setRecordedAt(Instant recordedAt) {
        this.recordedAt = recordedAt;
    }
}
