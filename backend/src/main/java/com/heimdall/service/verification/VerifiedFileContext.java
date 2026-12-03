package com.heimdall.service.verification;

import com.heimdall.common.ChangeType;
import com.heimdall.common.ContextFileStatus;
import com.heimdall.persistence.entity.ContextFileEntryEntity;
import com.heimdall.service.agent.AgentContextFile;

public record VerifiedFileContext(
        String filePath,
        ChangeType changeType,
        String language,
        String changedLineRanges,
        String retrievedLineRanges,
        String sourceContent,
        String patchSnippet,
        int byteSize,
        boolean isTruncated,
        boolean isExcluded,
        String exclusionReason
) {
    public static VerifiedFileContext from(ContextFileEntryEntity entity) {
        boolean excluded = entity.getStatus() != ContextFileStatus.RETRIEVED
                && entity.getStatus() != ContextFileStatus.REPOSITORY_CONTEXT;
        return new VerifiedFileContext(
                entity.getFilePath(),
                entity.getChangeType(),
                entity.getLanguage(),
                entity.getChangedLineRanges(),
                entity.getRetrievedLineRanges(),
                entity.getSourceContent(),
                entity.getPatchSnippet(),
                entity.getByteSize(),
                entity.isTruncated(),
                excluded,
                entity.getStatusDetail()
        );
    }

    public static VerifiedFileContext from(AgentContextFile file) {
        return new VerifiedFileContext(
                file.filePath(),
                file.changeType(),
                file.language(),
                file.changedLineRanges(),
                file.retrievedLineRanges(),
                file.sourceContent(),
                file.patchSnippet(),
                file.byteSize(),
                false,
                false,
                null
        );
    }
}
