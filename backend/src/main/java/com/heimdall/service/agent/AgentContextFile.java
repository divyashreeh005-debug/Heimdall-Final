package com.heimdall.service.agent;

import com.heimdall.common.ChangeType;
import java.util.Objects;

public record AgentContextFile(
        String filePath,
        ChangeType changeType,
        String language,
        String changedLineRanges,
        String retrievedLineRanges,
        String sourceContent,
        String patchSnippet,
        int byteSize,
        boolean repositoryContext,
        String contextRelation
) {
    public AgentContextFile(
            String filePath,
            ChangeType changeType,
            String language,
            String changedLineRanges,
            String retrievedLineRanges,
            String sourceContent,
            String patchSnippet,
            int byteSize
    ) {
        this(filePath, changeType, language, changedLineRanges, retrievedLineRanges, sourceContent, patchSnippet, byteSize, false, null);
    }

    public AgentContextFile(
            String filePath,
            ChangeType changeType,
            String language,
            String changedLineRanges,
            String retrievedLineRanges,
            String sourceContent,
            String patchSnippet,
            int byteSize,
            boolean repositoryContext
    ) {
        this(filePath, changeType, language, changedLineRanges, retrievedLineRanges, sourceContent, patchSnippet, byteSize, repositoryContext, null);
    }

    public AgentContextFile {
        Objects.requireNonNull(filePath, "filePath must not be null");
        if (changeType == null) {
            changeType = ChangeType.MODIFIED;
        }
    }
}
