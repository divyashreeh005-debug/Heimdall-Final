package com.heimdall.persistence.entity;

import com.heimdall.common.ChangeType;
import com.heimdall.common.ContextFileStatus;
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
@Table(name = "context_file_entries")
public class ContextFileEntryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "context_id", nullable = false)
    private PullRequestContextEntity context;

    @Column(name = "file_path", length = 512, nullable = false)
    private String filePath;

    @Column(name = "old_file_path", length = 512)
    private String oldFilePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "change_type", length = 32, nullable = false)
    private ChangeType changeType = ChangeType.MODIFIED;

    @Column(name = "language", length = 64)
    private String language;

    @Column(name = "source_content", columnDefinition = "TEXT")
    private String sourceContent;

    @Column(name = "patch_snippet", columnDefinition = "TEXT")
    private String patchSnippet;

    @Column(name = "changed_line_ranges")
    private String changedLineRanges;

    @Column(name = "retrieved_line_ranges")
    private String retrievedLineRanges;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private ContextFileStatus status = ContextFileStatus.RETRIEVED;

    @Column(name = "status_detail", columnDefinition = "TEXT")
    private String statusDetail;

    @Column(name = "byte_size", nullable = false)
    private int byteSize = 0;

    @Column(name = "is_truncated", nullable = false)
    private boolean isTruncated = false;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public ContextFileEntryEntity() {
    }

    public ContextFileEntryEntity(String filePath, String oldFilePath, ChangeType changeType, String language) {
        this.filePath = filePath;
        this.oldFilePath = oldFilePath;
        this.changeType = changeType != null ? changeType : ChangeType.MODIFIED;
        this.language = language;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public PullRequestContextEntity getContext() {
        return context;
    }

    public void setContext(PullRequestContextEntity context) {
        this.context = context;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getOldFilePath() {
        return oldFilePath;
    }

    public void setOldFilePath(String oldFilePath) {
        this.oldFilePath = oldFilePath;
    }

    public ChangeType getChangeType() {
        return changeType;
    }

    public void setChangeType(ChangeType changeType) {
        this.changeType = changeType;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getSourceContent() {
        return sourceContent;
    }

    public void setSourceContent(String sourceContent) {
        this.sourceContent = sourceContent;
    }

    public String getPatchSnippet() {
        return patchSnippet;
    }

    public void setPatchSnippet(String patchSnippet) {
        this.patchSnippet = patchSnippet;
    }

    public String getChangedLineRanges() {
        return changedLineRanges;
    }

    public void setChangedLineRanges(String changedLineRanges) {
        this.changedLineRanges = changedLineRanges;
    }

    public String getRetrievedLineRanges() {
        return retrievedLineRanges;
    }

    public void setRetrievedLineRanges(String retrievedLineRanges) {
        this.retrievedLineRanges = retrievedLineRanges;
    }

    public ContextFileStatus getStatus() {
        return status;
    }

    public void setStatus(ContextFileStatus status) {
        this.status = status;
    }

    public String getStatusDetail() {
        return statusDetail;
    }

    public void setStatusDetail(String statusDetail) {
        this.statusDetail = statusDetail;
    }

    public int getByteSize() {
        return byteSize;
    }

    public void setByteSize(int byteSize) {
        this.byteSize = byteSize;
    }

    public boolean isTruncated() {
        return isTruncated;
    }

    public void setTruncated(boolean truncated) {
        isTruncated = truncated;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
