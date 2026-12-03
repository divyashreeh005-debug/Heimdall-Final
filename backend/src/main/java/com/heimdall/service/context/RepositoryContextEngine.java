package com.heimdall.service.context;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RepositoryContextEngine {

    private static final Logger log = LoggerFactory.getLogger(RepositoryContextEngine.class);
    private static final int MAX_RELATED_FILES = 6;
    private static final int MAX_FALLBACK_SIBLINGS = 2;
    private static final int MAX_REPO_CONTEXT_BYTES = 14_000;
    private static final int MAX_SCAN_CANDIDATES = 60;
    private static final int FETCH_BATCH_SIZE = 4;
    private static final int MAX_SCAN_FILE_CHARS = 120_000;
    private static final Set<String> REPO_CONTEXT_EXTENSIONS = Set.of(
            "py", "java", "ts", "tsx", "js", "jsx", "go", "rb", "kt", "cs"
    );

    private record SmartRagResult(int addedCount, int addedBytes) {}

    private final GitHubApiClient gitHubApiClient;
    private final FileClassifier fileClassifier;
    private final PatchParser patchParser;
    private final PullRequestContextRepository contextRepository;
    private final HeimdallProperties properties;
    private final SecretScanner secretScanner;
    private final DependencyContextAnalyzer dependencyAnalyzer;

    public RepositoryContextEngine(GitHubApiClient gitHubApiClient,
                                   FileClassifier fileClassifier,
                                   PatchParser patchParser,
                                   PullRequestContextRepository contextRepository,
                                   HeimdallProperties properties) {
        this(gitHubApiClient, fileClassifier, patchParser, contextRepository, properties,
                new SecretScanner(), new DependencyContextAnalyzer());
    }

    public RepositoryContextEngine(GitHubApiClient gitHubApiClient,
                                   FileClassifier fileClassifier,
                                   PatchParser patchParser,
                                   PullRequestContextRepository contextRepository,
                                   HeimdallProperties properties,
                                   SecretScanner secretScanner) {
        this(gitHubApiClient, fileClassifier, patchParser, contextRepository, properties,
                secretScanner, new DependencyContextAnalyzer());
    }

    @Autowired
    public RepositoryContextEngine(GitHubApiClient gitHubApiClient,
                                   FileClassifier fileClassifier,
                                   PatchParser patchParser,
                                   PullRequestContextRepository contextRepository,
                                   HeimdallProperties properties,
                                   SecretScanner secretScanner,
                                   DependencyContextAnalyzer dependencyAnalyzer) {
        this.gitHubApiClient = gitHubApiClient;
        this.fileClassifier = fileClassifier;
        this.patchParser = patchParser;
        this.contextRepository = contextRepository;
        this.properties = properties;
        this.secretScanner = secretScanner;
        this.dependencyAnalyzer = dependencyAnalyzer;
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
        Map<String, String> changedFullSources = new LinkedHashMap<>();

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

            if (file.patch() != null && secretScanner.containsSecrets(file.patch())) {
                entry.setStatus(ContextFileStatus.EXCLUDED_SENSITIVE);
                entry.setStatusDetail("Excluded: Hardcoded secret detected in diff");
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

                if (fullSource != null && !fullSource.isBlank() && !secretScanner.containsSecrets(fullSource)) {
                    changedFullSources.put(filePath, fullSource);
                }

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

        SmartRagResult smartRagResult = assembleRepositoryWideContext(
                job, repo, prFiles, changedFullSources, context, maxFileBytes, maxTotalBytes, currentTotalBytes
        );
        retrievedFilesCount += smartRagResult.addedCount();
        currentTotalBytes += smartRagResult.addedBytes();

        context.setRetrievedFilesCount(retrievedFilesCount);
        context.setTotalContextBytes(currentTotalBytes);

        log.info("Context assembled for job={}: {} files changed, {} retrieved, {} bytes total, truncated={}",
                job.getId(), context.getTotalFilesChanged(), retrievedFilesCount, currentTotalBytes, context.isTruncated());

        return contextRepository.save(context);
    }

    private SmartRagResult assembleRepositoryWideContext(
            ReviewJobEntity job,
            RepositoryEntity repo,
            List<GitHubPullRequestFile> prFiles,
            Map<String, String> changedFullSources,
            PullRequestContextEntity context,
            int maxFileBytes,
            int maxTotalBytes,
            int currentTotalBytes
    ) {
        // ---- BIDIRECTIONAL DEPENDENCY-AWARE RAG (Callers + Callees + Symbol Windows) ----
        try {
            Set<String> existingPaths = context.getFileEntries().stream()
                    .map(ContextFileEntryEntity::getFilePath)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toCollection(HashSet::new));

            Set<String> changedBaseNames = dependencyAnalyzer.extractBaseNames(existingPaths);
            if (changedBaseNames.isEmpty()) {
                return new SmartRagResult(0, 0);
            }

            List<JsonNode> tree = gitHubApiClient.getRepositoryTree(
                    repo.getOwner(), repo.getName(), job.getHeadSha(), repo.getInstallationId()
            );
            if (tree == null || tree.isEmpty()) {
                return new SmartRagResult(0, 0);
            }

            List<String> eligiblePaths = tree.stream()
                    .filter(node -> "blob".equals(node.path("type").asText()))
                    .map(node -> node.path("path").asText(""))
                    .filter(path -> !path.isBlank() && !existingPaths.contains(path))
                    .filter(this::isRepositoryCodeFile)
                    .filter(path -> !fileClassifier.isBinary(path) && !fileClassifier.isSensitive(path))
                    .filter(path -> !dependencyAnalyzer.isIgnoredRepoPath(path))
                    .toList();

            if (eligiblePaths.isEmpty()) {
                return new SmartRagResult(0, 0);
            }

            Set<String> exactCalleePaths = dependencyAnalyzer.resolveExactCalleePaths(changedFullSources, eligiblePaths);
            Set<String> changedSymbols = dependencyAnalyzer.extractChangedSymbols(prFiles, changedFullSources);
            Set<String> changedDirs = existingPaths.stream()
                    .map(DependencyContextAnalyzer::extractParentDir)
                    .collect(Collectors.toSet());

            log.info("Dependency RAG context for job {}: baseNames={}, symbols={}, exactCallees={}",
                    job.getId(), changedBaseNames, changedSymbols, exactCalleePaths);

            Map<String, Pattern> importPatterns = dependencyAnalyzer.buildImportPatterns(changedBaseNames);
            Map<String, Pattern> symbolPatterns = dependencyAnalyzer.buildSymbolPatterns(changedSymbols);

            List<DependencyContextAnalyzer.RankedCandidate> rankedCandidates = dependencyAnalyzer.rankTreeCandidates(
                    eligiblePaths, exactCalleePaths, changedDirs, changedBaseNames
            );

            int scanLimit = Math.min(MAX_SCAN_CANDIDATES, rankedCandidates.size());
            int effectiveMaxTotalBytes = Math.min(maxTotalBytes, currentTotalBytes + MAX_REPO_CONTEXT_BYTES);
            Map<String, String> scannedContentByPath = new LinkedHashMap<>();
            List<DependencyContextAnalyzer.RankedCandidate> siblingQueue = new ArrayList<>();
            int addedBytes = 0;
            int addedCount = 0;

            try (ExecutorService fetchPool = Executors.newFixedThreadPool(FETCH_BATCH_SIZE)) {
                for (int start = 0; start < scanLimit; start += FETCH_BATCH_SIZE) {
                    if (addedCount >= MAX_RELATED_FILES || currentTotalBytes + addedBytes >= effectiveMaxTotalBytes) {
                        break;
                    }
                    int end = Math.min(scanLimit, start + FETCH_BATCH_SIZE);
                    List<DependencyContextAnalyzer.RankedCandidate> batch = rankedCandidates.subList(start, end);

                    List<CompletableFuture<String>> futures = batch.stream()
                            .map(candidate -> CompletableFuture.supplyAsync(() -> {
                                try {
                                    return fetchBoundedCodeContent(repo, job, candidate.path(), maxFileBytes);
                                } catch (Exception ex) {
                                    log.warn("Failed fetching candidate {}: {}", candidate.path(), ex.getMessage());
                                    return null;
                                }
                            }, fetchPool))
                            .toList();

                    for (int i = 0; i < batch.size(); i++) {
                        if (addedCount >= MAX_RELATED_FILES || currentTotalBytes + addedBytes >= effectiveMaxTotalBytes) {
                            break;
                        }
                        DependencyContextAnalyzer.RankedCandidate candidate = batch.get(i);
                        String path = candidate.path();
                        String content = futures.get(i).join();
                        if (content == null) {
                            continue;
                        }
                        scannedContentByPath.put(path, content);

                        String relationDetail = classifyRelation(
                                candidate, content, importPatterns, symbolPatterns
                        );
                        if (relationDetail == null) {
                            if (candidate.sameDir()) {
                                siblingQueue.add(candidate);
                            }
                            continue;
                        }

                        log.info("Found related file ({}): {}", relationDetail, path);
                        int entryBytes = appendRelatedContextFile(
                                context, existingPaths, path, content, relationDetail,
                                importPatterns, symbolPatterns,
                                currentTotalBytes + addedBytes, effectiveMaxTotalBytes
                        );
                        if (entryBytes > 0) {
                            addedBytes += entryBytes;
                            addedCount++;
                        }
                    }
                }
            }

            // Directory-sibling fallback if bidirectional tracing found < 2 files
            if (addedCount < MAX_FALLBACK_SIBLINGS && currentTotalBytes + addedBytes < effectiveMaxTotalBytes) {
                log.info("Dependency tracing found {} related files; applying directory sibling fallback", addedCount);
                for (DependencyContextAnalyzer.RankedCandidate candidate : siblingQueue) {
                    if (addedCount >= MAX_FALLBACK_SIBLINGS || currentTotalBytes + addedBytes >= effectiveMaxTotalBytes) {
                        break;
                    }
                    String path = candidate.path();
                    if (existingPaths.contains(path)) {
                        continue;
                    }
                    String content = scannedContentByPath.get(path);
                    if (content == null) {
                        continue;
                    }
                    log.info("Found related file (directory sibling): {}", path);
                    int entryBytes = appendRelatedContextFile(
                            context, existingPaths, path, content,
                            "Related file fetched via directory sibling fallback",
                            importPatterns, symbolPatterns,
                            currentTotalBytes + addedBytes, effectiveMaxTotalBytes
                    );
                    if (entryBytes > 0) {
                        addedBytes += entryBytes;
                        addedCount++;
                    }
                }
            }

            log.info("Smart RAG added {} related files for job {} ({} bytes)", addedCount, job.getId(), addedBytes);
            return new SmartRagResult(addedCount, addedBytes);
        } catch (Exception ex) {
            log.warn("Smart RAG failed for job {}: {}", job.getId(), ex.getMessage());
            return new SmartRagResult(0, 0);
        }
    }

    private String classifyRelation(
            DependencyContextAnalyzer.RankedCandidate candidate,
            String content,
            Map<String, Pattern> importPatterns,
            Map<String, Pattern> symbolPatterns
    ) {
        if (candidate.exactCallee()) {
            return "Related callee imported by changed PR file";
        }
        String matchedImport = dependencyAnalyzer.findFirstMatch(content, importPatterns);
        if (matchedImport != null) {
            return "Related file fetched via import tracing (caller/importer referencing " + matchedImport + ")";
        }
        if (candidate.sameDir() || candidate.testCompanion()) {
            String matchedSymbol = dependencyAnalyzer.findFirstMatch(content, symbolPatterns);
            if (matchedSymbol != null) {
                return candidate.testCompanion()
                        ? "Related test caller referencing changed symbol '" + matchedSymbol + "'"
                        : "Related same-package caller referencing changed symbol '" + matchedSymbol + "'";
            }
        }
        return null;
    }

    private String fetchBoundedCodeContent(RepositoryEntity repo, ReviewJobEntity job, String path, int maxFileBytes) {
        String content = gitHubApiClient.getFileContentAtCommit(
                repo.getOwner(), repo.getName(), path, job.getHeadSha(), repo.getInstallationId()
        );
        if (content == null || content.isBlank() || content.length() > MAX_SCAN_FILE_CHARS) {
            return null;
        }
        byte[] rawBytes = content.getBytes(StandardCharsets.UTF_8);
        return rawBytes.length > maxFileBytes ? null : content;
    }

    private int appendRelatedContextFile(
            PullRequestContextEntity context,
            Set<String> existingPaths,
            String path,
            String content,
            String statusDetail,
            Map<String, Pattern> importPatterns,
            Map<String, Pattern> symbolPatterns,
            int usedBytes,
            int maxTotalBytes
    ) {
        if (secretScanner.containsSecrets(content)) {
            log.info("Skipping related file {} because secret scanner flagged sensitive content", path);
            return 0;
        }

        DependencyContextAnalyzer.FocusedSource focused = dependencyAnalyzer.buildFocusedSource(
                content, patchParser, importPatterns, symbolPatterns
        );
        int snippetBytes = focused.content().getBytes(StandardCharsets.UTF_8).length;
        if (usedBytes + snippetBytes > maxTotalBytes) {
            return 0;
        }

        ContextFileEntryEntity entry = new ContextFileEntryEntity(
                path, null, ChangeType.UNKNOWN, fileClassifier.detectLanguage(path)
        );
        entry.setStatus(ContextFileStatus.REPOSITORY_CONTEXT);
        entry.setStatusDetail(statusDetail);
        entry.setSourceContent(focused.content());
        entry.setByteSize(snippetBytes);
        entry.setRetrievedLineRanges(focused.retrievedLineRanges());
        entry.setTruncated(focused.truncated());

        context.addFileEntry(entry);
        existingPaths.add(path);
        return snippetBytes;
    }

    private boolean isRepositoryCodeFile(String path) {
        String ext = fileClassifier.getExtension(path);
        return REPO_CONTEXT_EXTENSIONS.contains(ext);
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
