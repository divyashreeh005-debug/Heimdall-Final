package com.heimdall.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ContextFileEntryDto(
        UUID id,
        String filePath,
        String oldFilePath,
        String changeType,
        String language,
        String changedLineRanges,
        String retrievedLineRanges,
        String status,
        String statusDetail,
        int byteSize,
        boolean isTruncated
) {
}
