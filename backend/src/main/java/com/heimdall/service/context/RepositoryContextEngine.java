package com.heimdall.service.context;

import com.heimdall.common.ChangeType;
import com.heimdall.common.ContextFileStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.ContextFileEntryEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.service.github.GitHubApiClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RepositoryContextEngine {

    private static final Logger log = LoggerFactory.getLogger(RepositoryContextEngine.class);

    private final GitHubApiClient gitHubApiClient;
    private final FileClassifier fileClassifier;
    private final PatchParser patchParser;
    private final PullRequestContextRepository contextRepository;
    private final HeimdallProperties properties;

    public RepositoryContextEngine(GitHubApiClient gitHubApiClient,
                                   FileClassifier fileClassifier,
                                   PatchParser patchParser,
                                   PullRequestContextRepository contextRepository,
                                   HeimdallProperties properties) {
        this.gitHubApiClient = gitHubApiClient;
        this.fileClassifier = fileClassifier;
        this.patchParser = patchParser;
        this.contextRepository = contextRepository;
        this.properties = properties;
    }

    @Transactional
    public PullRequestContextEntity assembleContext(ReviewJobEntity job) {
        RepositoryEntity repo = job.getRepository();
        PullRequestEntity pr = job.getPullRequest();

        log.info("Assembling repository context for job={}, repo={}, PR #{}",
                job.getId(), repo.getFullName(), pr.getPrNumber());

        PullRequestContextEntity context = new PullRequestContextEntity(
                job, repo, pr, pr.getPrNumber(), job.getBaseSha(), job.getHeadSha()
        );

        // 1. Fetch changed files list via GitHub PR files API
        List<GitHubPullRequestFile> prFiles;
        try {
            prFiles = gitHubApiClient.getPullRequestFiles(
                    repo.getOwner(), repo.getName(), pr.getPrNumber(), repo.getInstallationId()
            );
        } catch (Exception ex) {
            log.error("Could not retrieve changed files for review job {} from GitHub", job.getId(), ex);
            throw new IllegalStateException("Unable to retrieve the current pull request diff from GitHub; review cannot continue safely", ex);
        }

        // A manual review may be scoped to a user-selected subset. Webhook reviews
        // leave selectedFiles empty and therefore retain the existing all-files behaviour.
        List<String> selected = job.getSelectedFiles();
        if (selected != null && !selected.isEmpty()) {
            java.util.Set<String> requested = new java.util.HashSet<>(selected);
            java.util.Set<String> available = prFiles.stream().map(GitHubPullRequestFile::filename)
                    .collect(java.util.stream.Collectors.toSet());
            if (!available.containsAll(requested)) {
                throw new IllegalStateException("Selected files no longer match the pull request diff");
            }
            prFiles = prFiles.stream().filter(file -> requested.contains(file.filename())).toList();
        }
        context.setTotalFilesChanged(prFiles.size());

        HeimdallProperties.ContextEngine config = properties.getContext();
        int maxFiles = config.getMaxFiles();
        int maxFileBytes = config.getMaxFileSizeBytes();
        int maxTotalBytes = config.getMaxTotalContextBytes();
        int maxLines = config.getMaxRetrievedLines();
        int surroundingLines = config.getSurroundingContextLines();

        int currentTotalBytes = 0;
        int currentTotalLines = 0;
        int retrievedFilesCount = 0;
        boolean budgetExhausted = false;

        for (int i = 0; i < prFiles.size(); i++) {
            GitHubPullRequestFile file = prFiles.get(i);
            String filePath = file.filename();
            String oldPath = file.previousFilename();
            ChangeType changeType = file.getChangeType();
            String language = file.filename() != null ? fileClassifier.detectLanguage(file.filename()) : "unknown";

            ContextFileEntryEntity entry = new ContextFileEntryEntity(filePath, oldPath, changeType, language);
            entry.setPatchSnippet(file.patch());

            // A. Check if binary file
            if (fileClassifier.isBinary(filePath)) {
                entry.setStatus(ContextFileStatus.EXCLUDED_BINARY);
                entry.setStatusDetail("Binary or media asset excluded from textual analysis");
                context.addFileEntry(entry);
                continue;
            }

            // B. Check if sensitive / credential file
            if (fileClassifier.isSensitive(filePath)) {
                entry.setStatus(ContextFileStatus.EXCLUDED_SENSITIVE);
                entry.setStatusDetail("Excluded to prevent credential and secret exposure in analysis context");
                context.addFileEntry(entry);
                continue;
            }

            // C. Check if deleted file
            if (changeType == ChangeType.DELETED) {
                entry.setStatus(ContextFileStatus.DIFF_ONLY);
                entry.setStatusDetail("File was removed in PR; patch snippet preserved");
                context.addFileEntry(entry);
                continue;
            }

            // D. Check file count budget
            if (retrievedFilesCount >= maxFiles) {
                entry.setStatus(ContextFileStatus.DIFF_ONLY);
                entry.setStatusDetail("File retrieval skipped: maximum file count limit (" + maxFiles + ") reached");
                context.setTruncated(true);
                context.setTruncationReason("File limit exceeded (" + maxFiles + " files)");
                context.addFileEntry(entry);
                continue;
            }

            // E. Check total context byte budget
            if (budgetExhausted || currentTotalBytes >= maxTotalBytes) {
                entry.setStatus(ContextFileStatus.DIFF_ONLY);
                entry.setStatusDetail("File retrieval skipped: total context byte budget exhausted");
                context.setTruncated(true);
                context.setTruncationReason("Context byte budget limit reached (" + maxTotalBytes + " bytes)");
                context.addFileEntry(entry);
                continue;
            }

            // F. Parse patch to find changed line ranges
            PatchParser.ParsedPatch parsedPatch = patchParser.parsePatch(file.patch());
            if (!parsedPatch.changedRanges().isEmpty()) {
                entry.setChangedLineRanges(parsedPatch.changedRanges().toString());
            }

            // G. Retrieve source content at head commit SHA
            try {
                String fullSource = gitHubApiClient.getFileContentAtCommit(
                        repo.getOwner(), repo.getName(), filePath, job.getHeadSha(), repo.getInstallationId()
                );

                byte[] sourceBytes = fullSource != null ? fullSource.getBytes(StandardCharsets.UTF_8) : new byte[0];

                if (sourceBytes.length > maxFileBytes) {
                    entry.setStatus(ContextFileStatus.EXCLUDED_TOO_LARGE);
                    entry.setStatusDetail("File size (" + sourceBytes.length + " bytes) exceeds maximum allowed (" + maxFileBytes + " bytes)");
                    entry.setByteSize(sourceBytes.length);
                    context.addFileEntry(entry);
                    continue;
                }

                boolean noParsedRanges = parsedPatch.changedRanges().isEmpty() && file.patch() != null;
                String contextSnippet = noParsedRanges
                        ? extractFirstLines(fullSource, 100)
                        : patchParser.extractSurroundingContext(
                                fullSource, parsedPatch.changedRanges(), surroundingLines
                        );

                int snippetBytes = contextSnippet.getBytes(StandardCharsets.UTF_8).length;
                int snippetLines = contextSnippet.isEmpty() ? 0 : contextSnippet.split("\r?\n").length;

                if (!noParsedRanges && currentTotalLines + snippetLines > maxLines) {
                    entry.setStatus(ContextFileStatus.DIFF_ONLY);
                    entry.setStatusDetail("Context line limit (" + maxLines + ") reached; using diff only");
                    context.setTruncated(true);
                    context.setTruncationReason("Retrieved line limit reached (" + maxLines + " lines)");
                    budgetExhausted = true;
                    context.addFileEntry(entry);
                    continue;
                }

                entry.setSourceContent(contextSnippet);
                entry.setByteSize(snippetBytes);
                entry.setRetrievedLineRanges(noParsedRanges
                        ? "First " + snippetLines + " lines (fallback)"
                        : "Surrounding " + surroundingLines + " lines around changes");
                entry.setStatus(ContextFileStatus.RETRIEVED);
                entry.setStatusDetail(noParsedRanges
                        ? "Retrieved first 100 lines fallback context successfully"
                        : "Retrieved surrounding context successfully");

                currentTotalBytes += snippetBytes;
                currentTotalLines += snippetLines;
                retrievedFilesCount++;

            } catch (Exception ex) {
                log.warn("Failed retrieving file content for {} at {}: {}", filePath, job.getHeadSha(), ex.getMessage());
                entry.setStatus(ContextFileStatus.FETCH_FAILED);
                entry.setStatusDetail("Source retrieval error: " + ex.getMessage());
            }

            context.addFileEntry(entry);
        }

        context.setRetrievedFilesCount(retrievedFilesCount);
        context.setTotalContextBytes(currentTotalBytes);

        log.info("Context assembled for job={}: {} files changed, {} retrieved, {} bytes total, truncated={}",
                job.getId(), context.getTotalFilesChanged(), retrievedFilesCount, currentTotalBytes, context.isTruncated());

        return contextRepository.save(context);
    }

    @Transactional(readOnly = true)
    public Optional<PullRequestContextEntity> getContextForJob(java.util.UUID jobId) {
        return contextRepository.findByJob_Id(jobId);
    }

    private static String extractFirstLines(String fullSource, int maxLinesToExtract) {
        if (fullSource == null || fullSource.isBlank()) {
            return "";
        }
        String[] lines = fullSource.split("\r?\n");
        int limit = Math.min(maxLinesToExtract, lines.length);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            sb.append(String.format("%4d | %s\n", i + 1, lines[i]));
        }
        return sb.toString();
    }
}
