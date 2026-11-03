package com.heimdall.service.verification;

import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.service.agent.ReviewFinding;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class DefaultVerificationGuard implements VerificationGuard {

    private static final Logger log = LoggerFactory.getLogger(DefaultVerificationGuard.class);

    @Override
    public VerificationResult verify(ReviewFinding finding, VerificationContext context) {
        Objects.requireNonNull(finding, "finding must not be null");
        Objects.requireNonNull(context, "context must not be null");

        UUID findingId = finding.id();
        String headSha = context.headSha();

        // Check 1: Finding Completeness and Schema Validation
        if (finding.title() == null || finding.title().isBlank()) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_SCHEMA_INVALID,
                    "Finding title is missing or blank", List.of(), headSha);
        }
        if (finding.description() == null || finding.description().isBlank()) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_SCHEMA_INVALID,
                    "Finding description is missing or blank", List.of(), headSha);
        }
        if (finding.evidenceSnippet() == null || finding.evidenceSnippet().isBlank()) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_SCHEMA_INVALID,
                    "Finding evidenceSnippet is missing or blank", List.of(), headSha);
        }
        if (finding.startLine() <= 0 || finding.endLine() < finding.startLine()) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_LINE_OUT_OF_BOUNDS,
                    "Invalid line range: startLine=" + finding.startLine() + ", endLine=" + finding.endLine(),
                    List.of(), headSha);
        }

        // Check 2: File Path Normalization and Path Traversal Protection
        String rawPath = finding.filePath();
        if (rawPath == null || rawPath.isBlank()) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_SCHEMA_INVALID,
                    "File path is missing or blank", List.of(), headSha);
        }
        String normalizedPath = VerificationContext.normalizePath(rawPath);
        if (isProhibitedPath(rawPath, normalizedPath)) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_PATH_TRAVERSAL,
                    "File path contains prohibited path traversal ('..') or absolute path: " + rawPath,
                    List.of(), headSha);
        }

        // Check 3: File Existence Validation
        Optional<VerifiedFileContext> fileOpt = context.getFile(normalizedPath);
        if (fileOpt.isEmpty()) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_FILE_NOT_FOUND,
                    "Target file '" + normalizedPath + "' does not exist in repository pull request context",
                    List.of(normalizedPath), headSha);
        }
        VerifiedFileContext file = fileOpt.get();

        // Check 4: Detection of Unavailable, Truncated or Insufficient Context
        if (file.isExcluded()) {
            String detail = file.exclusionReason() != null ? file.exclusionReason() : "File excluded from context";
            return VerificationResult.unverified(findingId, VerificationMethod.EXCLUDED_FILE_CONTEXT,
                    "File context was excluded from retrieval: " + detail,
                    List.of(normalizedPath), headSha, false, context.contextTruncated());
        }

        if (file.isTruncated()) {
            return VerificationResult.unverified(findingId, VerificationMethod.INSUFFICIENT_CONTEXT_OR_TRUNCATED,
                    "File content was truncated due to budget constraints; evidence cannot be verified reliably",
                    List.of(normalizedPath), headSha, false, true);
        }

        // Check 5: Line-Range Validation Against Retrieved Source
        List<LineRangeHelper.Range> retrievedRanges = LineRangeHelper.parseRanges(file.retrievedLineRanges());
        if (!LineRangeHelper.isWithinAny(retrievedRanges, finding.startLine(), finding.endLine())) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_LINE_OUT_OF_BOUNDS,
                    "Claimed line range " + finding.startLine() + "-" + finding.endLine()
                            + " is outside retrieved file context boundaries (" + file.retrievedLineRanges() + ")",
                    List.of(normalizedPath + ":L" + finding.startLine() + "-L" + finding.endLine()), headSha);
        }

        // Check 6: Evidence Excerpt Matching Against Source or Patch
        boolean evidenceMatches = matchesEvidence(finding.evidenceSnippet(), file);
        if (!evidenceMatches) {
            return VerificationResult.rejected(findingId, VerificationMethod.REJECTED_EVIDENCE_MISMATCH,
                    "Claimed evidence excerpt was not found in the verified file source or patch diff for " + normalizedPath,
                    List.of(normalizedPath + ":L" + finding.startLine() + "-L" + finding.endLine(), finding.evidenceSnippet()),
                    headSha);
        }

        // Check 7: Changed-Line Relevance Checking
        List<LineRangeHelper.Range> changedRanges = LineRangeHelper.parseRanges(file.changedLineRanges());
        boolean changedLineOverlap = LineRangeHelper.overlapsAny(changedRanges, finding.startLine(), finding.endLine())
                || (file.patchSnippet() != null && file.patchSnippet().contains(finding.evidenceSnippet().trim()));

        List<String> evidenceRefs = List.of(
                normalizedPath + ":L" + finding.startLine() + "-L" + finding.endLine(),
                "snippet: " + (finding.evidenceSnippet().length() > 80
                        ? finding.evidenceSnippet().substring(0, 80) + "..."
                        : finding.evidenceSnippet())
        );

        // Check 8: Independent Defect Confirmation
        Optional<DeterministicDefectConfirmer.Confirmation> confirmationOpt =
                DeterministicDefectConfirmer.confirm(finding.agentType(), finding.title(), finding.evidenceSnippet(), file.sourceContent());

        if (confirmationOpt.isPresent()) {
            DeterministicDefectConfirmer.Confirmation conf = confirmationOpt.get();
            log.info("Finding {} on {}:L{}-L{} VERIFIED via {}", findingId, normalizedPath,
                    finding.startLine(), finding.endLine(), conf.method());
            return VerificationResult.verified(
                    findingId,
                    conf.method(),
                    conf.reason(),
                    evidenceRefs,
                    headSha,
                    changedLineOverlap,
                    context.contextTruncated()
            );
        }

        // If evidence and location match, but defect cannot be proven deterministically:
        // Must remain UNVERIFIED per core principle: "Evidence verifies. A matching code excerpt alone does not prove that a defect exists."
        log.info("Finding {} on {}:L{}-L{} UNVERIFIED: evidence matched but defect not independently provable",
                findingId, normalizedPath, finding.startLine(), finding.endLine());
        String unverifiedReason = changedLineOverlap
                ? "Evidence excerpt and source location verified against PR diff changes, but defect confirmation cannot be proven deterministically. Retained as UNVERIFIED candidate requiring engineering review."
                : "Evidence excerpt and source location verified, but finding references unmodified context lines outside the PR diff. Retained as UNVERIFIED candidate.";

        return VerificationResult.unverified(
                findingId,
                VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT,
                unverifiedReason,
                evidenceRefs,
                headSha,
                changedLineOverlap,
                context.contextTruncated()
        );
    }

    @Override
    public VerificationResult verify(ReviewFindingEntity findingEntity, VerificationContext context) {
        Objects.requireNonNull(findingEntity, "findingEntity must not be null");

        // Verify Job Association
        if (findingEntity.getJob() != null && !findingEntity.getJob().getId().equals(context.jobId())) {
            return VerificationResult.rejected(
                    findingEntity.getId(),
                    VerificationMethod.REJECTED_JOB_MISMATCH,
                    "Finding belongs to job " + findingEntity.getJob().getId() + " but verification context is for job " + context.jobId(),
                    List.of(),
                    context.headSha()
            );
        }

        ReviewFinding finding;
        try {
            finding = ReviewFinding.builder()
                    .id(findingEntity.getId())
                    .executionId(findingEntity.getExecution() != null ? findingEntity.getExecution().getId() : null)
                    .agentType(findingEntity.getAgentType())
                    .title(findingEntity.getTitle())
                    .description(findingEntity.getDescription())
                    .severity(findingEntity.getSeverity())
                    .confidence(findingEntity.getConfidence() != null ? findingEntity.getConfidence().doubleValue() : 0.75)
                    .filePath(findingEntity.getFilePath())
                    .lineRange(findingEntity.getStartLine(), findingEntity.getEndLine())
                    .evidenceSnippet(findingEntity.getEvidenceSnippet())
                    .reasoningSummary(findingEntity.getReasoningSummary())
                    .suggestedRemediation(findingEntity.getSuggestedRemediation())
                    .verificationStatus(findingEntity.getVerificationStatus())
                    .build();
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage();
            if (msg.contains("path traversal") || msg.contains("not absolute")) {
                return VerificationResult.rejected(
                        findingEntity.getId(),
                        VerificationMethod.REJECTED_PATH_TRAVERSAL,
                        msg,
                        List.of(findingEntity.getFilePath() != null ? findingEntity.getFilePath() : ""),
                        context.headSha()
                );
            }
            if (msg.contains("startLine") || msg.contains("endLine")) {
                return VerificationResult.rejected(
                        findingEntity.getId(),
                        VerificationMethod.REJECTED_LINE_OUT_OF_BOUNDS,
                        msg,
                        List.of(),
                        context.headSha()
                );
            }
            return VerificationResult.rejected(
                    findingEntity.getId(),
                    VerificationMethod.REJECTED_SCHEMA_INVALID,
                    msg,
                    List.of(),
                    context.headSha()
            );
        }

        return verify(finding, context);
    }

    @Override
    public List<VerificationResult> verifyAll(List<ReviewFinding> findings, VerificationContext context) {
        if (findings == null || findings.isEmpty()) {
            return List.of();
        }
        List<VerificationResult> results = new ArrayList<>(findings.size());
        for (ReviewFinding finding : findings) {
            results.add(verify(finding, context));
        }
        return results;
    }

    private static boolean isProhibitedPath(String rawPath, String normalizedPath) {
        if (rawPath.startsWith("/") || rawPath.startsWith("\\")) {
            return true;
        }
        if (rawPath.length() >= 2 && Character.isLetter(rawPath.charAt(0)) && rawPath.charAt(1) == ':') {
            return true;
        }
        for (String segment : normalizedPath.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesEvidence(String snippet, VerifiedFileContext file) {
        if (snippet == null || snippet.isBlank()) {
            return false;
        }
        String source = file.sourceContent();
        String patch = file.patchSnippet();

        if (source != null && source.contains(snippet)) {
            return true;
        }
        if (patch != null && patch.contains(snippet)) {
            return true;
        }

        // Whitespace-normalized match
        String cleanSnippet = snippet.replaceAll("\\s+", " ").trim();
        if (source != null && source.replaceAll("\\s+", " ").contains(cleanSnippet)) {
            return true;
        }
        if (patch != null && patch.replaceAll("\\s+", " ").contains(cleanSnippet)) {
            return true;
        }

        // Significant line-by-line match (>= 12 characters)
        for (String line : snippet.split("\r?\n")) {
            String trimmed = line.trim();
            if (trimmed.length() >= 12) {
                if (source != null && source.contains(trimmed)) {
                    return true;
                }
                if (patch != null && patch.contains(trimmed)) {
                    return true;
                }
            }
        }

        return false;
    }
}
