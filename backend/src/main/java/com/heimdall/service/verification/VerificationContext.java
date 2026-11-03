package com.heimdall.service.verification;

import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.service.agent.AgentInput;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

public record VerificationContext(
        UUID jobId,
        UUID repositoryId,
        String repositoryFullName,
        String headSha,
        String baseSha,
        boolean contextTruncated,
        String truncationReason,
        Map<String, VerifiedFileContext> filesByPath
) {
    public VerificationContext {
        Objects.requireNonNull(jobId, "jobId must not be null");
        Objects.requireNonNull(headSha, "headSha must not be null");
        filesByPath = filesByPath != null ? Map.copyOf(filesByPath) : Map.of();
    }

    public Optional<VerifiedFileContext> getFile(String normalizedPath) {
        if (normalizedPath == null) return Optional.empty();
        return Optional.ofNullable(filesByPath.get(normalizePath(normalizedPath)));
    }

    public static VerificationContext from(PullRequestContextEntity contextEntity) {
        ReviewJobEntity job = contextEntity.getJob();
        Map<String, VerifiedFileContext> files = contextEntity.getFileEntries().stream()
                .collect(Collectors.toMap(
                        f -> normalizePath(f.getFilePath()),
                        VerifiedFileContext::from,
                        (existing, replacement) -> existing
                ));

        return new VerificationContext(
                job.getId(),
                job.getRepository().getId(),
                job.getRepository().getFullName(),
                job.getHeadSha(),
                job.getBaseSha(),
                contextEntity.isTruncated(),
                contextEntity.getTruncationReason(),
                files
        );
    }

    public static VerificationContext from(AgentInput input) {
        Map<String, VerifiedFileContext> files = input.contextFiles().stream()
                .collect(Collectors.toMap(
                        f -> normalizePath(f.filePath()),
                        VerifiedFileContext::from,
                        (existing, replacement) -> existing
                ));

        return new VerificationContext(
                input.reviewJobId(),
                input.repositoryId(),
                input.repositoryFullName(),
                input.headSha(),
                input.baseSha(),
                false,
                null,
                files
        );
    }

    public static String normalizePath(String path) {
        if (path == null) return "";
        return path.replace('\\', '/').replaceAll("^/+", "").trim();
    }
}
