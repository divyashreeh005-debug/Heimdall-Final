package com.heimdall.persistence.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "pull_request_contexts")
public class PullRequestContextEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false, unique = true)
    private ReviewJobEntity job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "repository_id", nullable = false)
    private RepositoryEntity repository;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "pull_request_id", nullable = false)
    private PullRequestEntity pullRequest;

    @Column(name = "pr_number", nullable = false)
    private Integer prNumber;

    @Column(name = "base_sha", length = 64, nullable = false)
    private String baseSha;

    @Column(name = "head_sha", length = 64, nullable = false)
    private String headSha;

    @Column(name = "total_files_changed", nullable = false)
    private int totalFilesChanged = 0;

    @Column(name = "retrieved_files_count", nullable = false)
    private int retrievedFilesCount = 0;

    @Column(name = "total_context_bytes", nullable = false)
    private int totalContextBytes = 0;

    @Column(name = "truncated", nullable = false)
    private boolean truncated = false;

    @Column(name = "truncation_reason", columnDefinition = "TEXT")
    private String truncationReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @OneToMany(mappedBy = "context", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<ContextFileEntryEntity> fileEntries = new ArrayList<>();

    public PullRequestContextEntity() {
    }

    public PullRequestContextEntity(ReviewJobEntity job, RepositoryEntity repository, PullRequestEntity pullRequest,
                                    Integer prNumber, String baseSha, String headSha) {
        this.job = job;
        this.repository = repository;
        this.pullRequest = pullRequest;
        this.prNumber = prNumber;
        this.baseSha = baseSha;
        this.headSha = headSha;
        this.createdAt = Instant.now();
    }

    public void addFileEntry(ContextFileEntryEntity entry) {
        fileEntries.add(entry);
        entry.setContext(this);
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

    public String getBaseSha() {
        return baseSha;
    }

    public void setBaseSha(String baseSha) {
        this.baseSha = baseSha;
    }

    public String getHeadSha() {
        return headSha;
    }

    public void setHeadSha(String headSha) {
        this.headSha = headSha;
    }

    public int getTotalFilesChanged() {
        return totalFilesChanged;
    }

    public void setTotalFilesChanged(int totalFilesChanged) {
        this.totalFilesChanged = totalFilesChanged;
    }

    public int getRetrievedFilesCount() {
        return retrievedFilesCount;
    }

    public void setRetrievedFilesCount(int retrievedFilesCount) {
        this.retrievedFilesCount = retrievedFilesCount;
    }

    public int getTotalContextBytes() {
        return totalContextBytes;
    }

    public void setTotalContextBytes(int totalContextBytes) {
        this.totalContextBytes = totalContextBytes;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public void setTruncated(boolean truncated) {
        this.truncated = truncated;
    }

    public String getTruncationReason() {
        return truncationReason;
    }

    public void setTruncationReason(String truncationReason) {
        this.truncationReason = truncationReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public List<ContextFileEntryEntity> getFileEntries() {
        return fileEntries;
    }

    public void setFileEntries(List<ContextFileEntryEntity> fileEntries) {
        this.fileEntries = fileEntries;
    }
}
