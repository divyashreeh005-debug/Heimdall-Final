package com.heimdall.persistence.entity;

import com.heimdall.common.JobStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.FetchType;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "review_jobs", uniqueConstraints = {
        @UniqueConstraint(name = "uk_review_jobs_repo_pr_sha", columnNames = { "repository_id", "pr_number",
                "head_sha" })
})
public class ReviewJobEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "pr_number", nullable = false)
    private Integer prNumber;

    @Column(name = "head_sha", length = 64, nullable = false)
    private String headSha;

    @Column(name = "base_sha", length = 64, nullable = false)
    private String baseSha;

    @Column(name = "trigger_event", length = 64, nullable = false)
    private String triggerEvent;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "delivery_id", nullable = false)
    private WebhookDeliveryEntity delivery;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private JobStatus status = JobStatus.QUEUED;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "diff_content", columnDefinition = "TEXT")
    private String diffContent;

    @Column(name = "diff_size_bytes")
    private Integer diffSizeBytes;

    @Column(name = "diff_truncated", nullable = false)
    private boolean diffTruncated = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "requested_by_user_id")
    private UUID requestedByUserId;

    @Column(name = "selected_agents", length = 255)
    private String selectedAgents;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private RepositoryEntity repository;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "pull_request_id", nullable = false)
    private PullRequestEntity pullRequest;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "review_job_selected_files", joinColumns = @JoinColumn(name = "review_job_id"))
    @Column(name = "file_path", nullable = false, length = 1024)
    @OrderColumn(name = "selection_order")
    private List<String> selectedFiles = new ArrayList<>();

    public ReviewJobEntity() {
    }

    public ReviewJobEntity(RepositoryEntity repository, PullRequestEntity pullRequest, Integer prNumber,
            String headSha, String baseSha, String triggerEvent, WebhookDeliveryEntity delivery) {
        this.repository = repository;
        this.pullRequest = pullRequest;
        this.prNumber = prNumber;
        this.headSha = headSha;
        this.baseSha = baseSha;
        this.triggerEvent = triggerEvent;
        this.delivery = delivery;
        this.status = JobStatus.QUEUED;
        this.attemptCount = 0;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public RepositoryEntity getRepository() {
        return repository;
    }

    public void setRepository(RepositoryEntity repository) {
        this.repository = repository;
    }

    public PullRequestEntity getPullRequest() {
        return pullRequest;
    }

    public void setPullRequest(PullRequestEntity pullRequest) {
        this.pullRequest = pullRequest;
    }

    public Integer getPrNumber() {
        return prNumber;
    }

    public void setPrNumber(Integer prNumber) {
        this.prNumber = prNumber;
    }

    public String getHeadSha() {
        return headSha;
    }

    public void setHeadSha(String headSha) {
        this.headSha = headSha;
    }

    public String getBaseSha() {
        return baseSha;
    }

    public void setBaseSha(String baseSha) {
        this.baseSha = baseSha;
    }

    public String getTriggerEvent() {
        return triggerEvent;
    }

    public void setTriggerEvent(String triggerEvent) {
        this.triggerEvent = triggerEvent;
    }

    public WebhookDeliveryEntity getDelivery() {
        return delivery;
    }

    public void setDelivery(WebhookDeliveryEntity delivery) {
        this.delivery = delivery;
    }

    public JobStatus getStatus() {
        return status;
    }

    public void setStatus(JobStatus status) {
        this.status = status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getDiffContent() {
        return diffContent;
    }

    public void setDiffContent(String diffContent) {
        this.diffContent = diffContent;
    }

    public Integer getDiffSizeBytes() {
        return diffSizeBytes;
    }

    public void setDiffSizeBytes(Integer diffSizeBytes) {
        this.diffSizeBytes = diffSizeBytes;
    }

    public boolean isDiffTruncated() {
        return diffTruncated;
    }

    public void setDiffTruncated(boolean diffTruncated) {
        this.diffTruncated = diffTruncated;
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

    public UUID getRequestedByUserId() {
        return requestedByUserId;
    }

    public void setRequestedByUserId(UUID requestedByUserId) {
        this.requestedByUserId = requestedByUserId;
    }

    public String getSelectedAgents() {
        return selectedAgents;
    }

    public void setSelectedAgents(String selectedAgents) {
        this.selectedAgents = selectedAgents;
    }

    public List<String> getSelectedFiles() {
        return selectedFiles;
    }

    public void setSelectedFiles(List<String> selectedFiles) {
        this.selectedFiles = selectedFiles == null ? new ArrayList<>() : new ArrayList<>(selectedFiles);
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}