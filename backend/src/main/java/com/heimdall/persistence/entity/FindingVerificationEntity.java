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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "finding_verifications",
        uniqueConstraints = @UniqueConstraint(name = "uk_finding_verifications_finding", columnNames = {"finding_id"})
)
public class FindingVerificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "finding_id", nullable = false)
    private ReviewFindingEntity finding;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private ReviewJobEntity job;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private VerificationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_method", length = 64, nullable = false)
    private VerificationMethod verificationMethod;

    @Column(name = "reason", columnDefinition = "TEXT", nullable = false)
    private String reason;

    @Column(name = "evidence_references", columnDefinition = "TEXT")
    private String evidenceReferences;

    @Column(name = "commit_sha", length = 64, nullable = false)
    private String commitSha;

    @Column(name = "verifier_version", length = 32, nullable = false)
    private String verifierVersion;

    @Column(name = "changed_line_overlap", nullable = false)
    private boolean changedLineOverlap = false;

    @Column(name = "context_truncated", nullable = false)
    private boolean contextTruncated = false;

    @Column(name = "verified_at", nullable = false)
    private Instant verifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public FindingVerificationEntity() {
    }

    public FindingVerificationEntity(ReviewFindingEntity finding, ReviewJobEntity job, VerificationStatus status,
                                     VerificationMethod verificationMethod, String reason, String evidenceReferences,
                                     String commitSha, String verifierVersion, boolean changedLineOverlap,
                                     boolean contextTruncated, Instant verifiedAt) {
        this.finding = finding;
        this.job = job;
        this.status = status;
        this.verificationMethod = verificationMethod;
        this.reason = reason;
        this.evidenceReferences = evidenceReferences;
        this.commitSha = commitSha;
        this.verifierVersion = verifierVersion;
        this.changedLineOverlap = changedLineOverlap;
        this.contextTruncated = contextTruncated;
        this.verifiedAt = verifiedAt;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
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

    public VerificationStatus getStatus() {
        return status;
    }

    public void setStatus(VerificationStatus status) {
        this.status = status;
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

    public String getEvidenceReferences() {
        return evidenceReferences;
    }

    public void setEvidenceReferences(String evidenceReferences) {
        this.evidenceReferences = evidenceReferences;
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

    public boolean isChangedLineOverlap() {
        return changedLineOverlap;
    }

    public void setChangedLineOverlap(boolean changedLineOverlap) {
        this.changedLineOverlap = changedLineOverlap;
    }

    public boolean isContextTruncated() {
        return contextTruncated;
    }

    public void setContextTruncated(boolean contextTruncated) {
        this.contextTruncated = contextTruncated;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public void setVerifiedAt(Instant verifiedAt) {
        this.verifiedAt = verifiedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
