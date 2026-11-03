package com.heimdall.service.verification;

import com.heimdall.common.AgentType;
import com.heimdall.common.ChangeType;
import com.heimdall.common.ContextFileStatus;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.ContextFileEntryEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.service.agent.AgentContextFile;
import com.heimdall.service.agent.ReviewFinding;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VerificationGuardTest {

    private DefaultVerificationGuard verificationGuard;
    private UUID jobId;
    private UUID repoId;
    private String headSha;
    private String baseSha;

    private String validJavaSource;
    private String validPatchSnippet;
    private VerifiedFileContext validFileContext;
    private VerificationContext defaultContext;

    @BeforeEach
    void setUp() {
        verificationGuard = new DefaultVerificationGuard();
        jobId = UUID.randomUUID();
        repoId = UUID.randomUUID();
        headSha = "head-commit-sha-123456";
        baseSha = "base-commit-sha-654321";

        validJavaSource = """
                package com.example.service;

                public class MetricCalculator {
                    public double calculateAverage(int[] values) {
                        if (values == null || values.length == 0) {
                            return 0.0;
                        }
                        int sum = 0;
                        for (int i = 0; i <= values.length; i++) {
                            sum += values[i];
                        }
                        return (double) sum / values.length;
                    }
                }
                """;

        validPatchSnippet = """
                @@ -7,4 +7,6 @@
                 int sum = 0;
                -for (int i = 0; i < values.length; i++) {
                +for (int i = 0; i <= values.length; i++) {
                     sum += values[i];
                """;

        validFileContext = new VerifiedFileContext(
                "src/main/java/com/example/service/MetricCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "8-12",
                "1-18",
                validJavaSource,
                validPatchSnippet,
                validJavaSource.length(),
                false,
                false,
                null
        );

        defaultContext = new VerificationContext(
                jobId,
                repoId,
                "acme/analytics",
                headSha,
                baseSha,
                false,
                null,
                Map.of(validFileContext.filePath(), validFileContext)
        );
    }

    @Test
    void verifiesOffByOneLoopBoundaryViaDeterministicSyntacticConfirmation() {
        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Off-by-one array boundary condition")
                .description("Loop condition uses <= with length")
                .severity(FindingSeverity.CRITICAL)
                .confidence(0.95)
                .filePath("src/main/java/com/example/service/MetricCalculator.java")
                .lineRange(9, 11)
                .evidenceSnippet("for (int i = 0; i <= values.length; i++) {")
                .reasoningSummary("ArrayIndexOutOfBoundsException at index values.length")
                .suggestedRemediation("Change <= to <")
                .build();

        VerificationResult result = verificationGuard.verify(finding, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(result.method()).isEqualTo(VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION);
        assertThat(result.changedLineOverlap()).isTrue();
        assertThat(result.reason()).contains("ArrayIndexOutOfBoundsException");
        assertThat(result.evidenceReferences()).isNotEmpty();
    }

    @Test
    void verifiesSqlInjectionViaDeterministicSecurityPatternConfirmation() {
        String secSource = """
                package com.example.repo;
                import org.springframework.jdbc.core.JdbcTemplate;
                public class AccountRepository {
                    private JdbcTemplate jdbcTemplate;
                    public void findUser(String id) {
                        String query = "SELECT * FROM users WHERE id = '" + id + "'";
                        jdbcTemplate.queryForList(query);
                    }
                }
                """;

        VerifiedFileContext secFile = new VerifiedFileContext(
                "src/main/java/com/example/repo/AccountRepository.java",
                ChangeType.MODIFIED,
                "java",
                "6-8",
                "1-12",
                secSource,
                "+ String query = \"SELECT * FROM users WHERE id = '\" + id + \"'\";",
                secSource.length(),
                false,
                false,
                null
        );

        VerificationContext secContext = new VerificationContext(
                jobId, repoId, "acme/analytics", headSha, baseSha, false, null,
                Map.of(secFile.filePath(), secFile)
        );

        ReviewFinding secFinding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.SECURITY)
                .title("SQL Injection via raw concatenation")
                .description("Query dynamically concatenated with unescaped input")
                .severity(FindingSeverity.CRITICAL)
                .confidence(0.95)
                .filePath("src/main/java/com/example/repo/AccountRepository.java")
                .lineRange(6, 7)
                .evidenceSnippet("String query = \"SELECT * FROM users WHERE id = '\" + id + \"'\";")
                .reasoningSummary("User parameter allows arbitrary SQL injection")
                .suggestedRemediation("Use parameterized PreparedStatement")
                .build();

        VerificationResult result = verificationGuard.verify(secFinding, secContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(result.method()).isEqualTo(VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION);
        assertThat(result.changedLineOverlap()).isTrue();
        assertThat(result.reason()).contains("SQL");
    }

    @Test
    void leavesFindingUnverifiedWhenEvidenceMatchesButDefectCannotBeConfirmedDeterministically() {
        // A plausible semantic bug (e.g. calculation assumption), where snippet exists in code, but no deterministic rule can prove it
        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Subtle calculation assumption")
                .description("Calculation assumes values are pre-sorted")
                .severity(FindingSeverity.MEDIUM)
                .confidence(0.70)
                .filePath("src/main/java/com/example/service/MetricCalculator.java")
                .lineRange(5, 7)
                .evidenceSnippet("if (values == null || values.length == 0) {\n            return 0.0;\n        }")
                .reasoningSummary("Empty check returns 0.0 instead of NaN")
                .suggestedRemediation("Consider returning Double.NaN")
                .build();

        VerificationResult result = verificationGuard.verify(finding, defaultContext);

        // Core principle: "AI can suggest. Evidence verifies. A matching code excerpt alone does not prove that a defect exists."
        assertThat(result.status()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(result.method()).isEqualTo(VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT);
        assertThat(result.reason()).contains("Retained as UNVERIFIED candidate");
    }

    @Test
    void rejectsFindingWhenFileDoesNotExistInRepositoryContext() {
        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Issue in non-existent file")
                .description("Hallucinated file")
                .severity(FindingSeverity.LOW)
                .confidence(0.5)
                .filePath("src/main/java/com/example/service/NonExistentService.java")
                .lineRange(1, 5)
                .evidenceSnippet("int a = 1;")
                .reasoningSummary("Non-existent file")
                .suggestedRemediation("None")
                .build();

        VerificationResult result = verificationGuard.verify(finding, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(result.method()).isEqualTo(VerificationMethod.REJECTED_FILE_NOT_FOUND);
        assertThat(result.reason()).contains("does not exist in repository pull request context");
    }

    @Test
    void rejectsFindingWithPathTraversal() {
        ReviewFindingEntity findingEntity = new ReviewFindingEntity();
        findingEntity.setId(UUID.randomUUID());
        findingEntity.setAgentType(AgentType.SECURITY);
        findingEntity.setTitle("Path traversal attempt in finding");
        findingEntity.setDescription("Prohibited relative path");
        findingEntity.setSeverity(FindingSeverity.HIGH);
        findingEntity.setConfidence(BigDecimal.valueOf(0.8));
        findingEntity.setFilePath("src/main/../../etc/passwd");
        findingEntity.setStartLine(1);
        findingEntity.setEndLine(2);
        findingEntity.setEvidenceSnippet("root:x:0:0");
        findingEntity.setReasoningSummary("Traversal attempt");
        findingEntity.setSuggestedRemediation("Fix path");

        VerificationResult result = verificationGuard.verify(findingEntity, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(result.method()).isEqualTo(VerificationMethod.REJECTED_PATH_TRAVERSAL);
        assertThat(result.reason()).contains("path traversal");
    }

    @Test
    void rejectsFindingWithAbsoluteFilePath() {
        ReviewFindingEntity findingEntity = new ReviewFindingEntity();
        findingEntity.setId(UUID.randomUUID());
        findingEntity.setAgentType(AgentType.BUG);
        findingEntity.setTitle("Absolute path finding");
        findingEntity.setDescription("Absolute path");
        findingEntity.setSeverity(FindingSeverity.LOW);
        findingEntity.setConfidence(BigDecimal.valueOf(0.5));
        findingEntity.setFilePath("/etc/app/config.json");
        findingEntity.setStartLine(1);
        findingEntity.setEndLine(2);
        findingEntity.setEvidenceSnippet("{ \"key\": 1 }");
        findingEntity.setReasoningSummary("Absolute path");
        findingEntity.setSuggestedRemediation("Fix path");

        VerificationResult result = verificationGuard.verify(findingEntity, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(result.method()).isEqualTo(VerificationMethod.REJECTED_PATH_TRAVERSAL);
    }

    @Test
    void rejectsFindingWhenLineRangeIsOutOfBoundsOfRetrievedContext() {
        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Line out of bounds")
                .description("Lines 500-510 exceed retrieved bounds 1-18")
                .severity(FindingSeverity.HIGH)
                .confidence(0.8)
                .filePath("src/main/java/com/example/service/MetricCalculator.java")
                .lineRange(500, 510)
                .evidenceSnippet("int x = 100;")
                .reasoningSummary("Out of bounds line")
                .suggestedRemediation("Fix lines")
                .build();

        VerificationResult result = verificationGuard.verify(finding, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(result.method()).isEqualTo(VerificationMethod.REJECTED_LINE_OUT_OF_BOUNDS);
        assertThat(result.reason()).contains("outside retrieved file context boundaries");
    }

    @Test
    void rejectsFindingWhenEvidenceSnippetDoesNotMatchSourceOrPatch() {
        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Fabricated snippet finding")
                .description("Model claimed this snippet exists")
                .severity(FindingSeverity.HIGH)
                .confidence(0.9)
                .filePath("src/main/java/com/example/service/MetricCalculator.java")
                .lineRange(8, 12)
                .evidenceSnippet("Map<String, String> cache = new ConcurrentHashMap<>();")
                .reasoningSummary("Cache issue")
                .suggestedRemediation("Review cache")
                .build();

        VerificationResult result = verificationGuard.verify(finding, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(result.method()).isEqualTo(VerificationMethod.REJECTED_EVIDENCE_MISMATCH);
        assertThat(result.reason()).contains("Claimed evidence excerpt was not found");
    }

    @Test
    void leavesFindingUnverifiedWhenFileContextIsExcluded() {
        VerifiedFileContext excludedFile = new VerifiedFileContext(
                "config/secrets.env",
                ChangeType.MODIFIED,
                "env",
                "1-5",
                "1-5",
                null,
                null,
                100,
                false,
                true,
                "Excluded sensitive credentials file"
        );

        VerificationContext ctxWithExcluded = new VerificationContext(
                jobId, repoId, "acme/analytics", headSha, baseSha, false, null,
                Map.of(excludedFile.filePath(), excludedFile)
        );

        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.SECURITY)
                .title("Sensitive file issue")
                .description("Credentials in file")
                .severity(FindingSeverity.CRITICAL)
                .confidence(0.9)
                .filePath("config/secrets.env")
                .lineRange(1, 2)
                .evidenceSnippet("API_KEY=12345")
                .reasoningSummary("Exposed secret")
                .suggestedRemediation("Remove key")
                .build();

        VerificationResult result = verificationGuard.verify(finding, ctxWithExcluded);

        assertThat(result.status()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(result.method()).isEqualTo(VerificationMethod.EXCLUDED_FILE_CONTEXT);
        assertThat(result.reason()).contains("File context was excluded from retrieval");
    }

    @Test
    void leavesFindingUnverifiedWhenFileContentIsTruncated() {
        VerifiedFileContext truncatedFile = new VerifiedFileContext(
                "src/main/java/com/example/service/MetricCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "8-12",
                "1-18",
                validJavaSource,
                validPatchSnippet,
                validJavaSource.length(),
                true, // Truncated!
                false,
                null
        );

        VerificationContext ctxWithTruncation = new VerificationContext(
                jobId, repoId, "acme/analytics", headSha, baseSha, true, "File size limit exceeded",
                Map.of(truncatedFile.filePath(), truncatedFile)
        );

        ReviewFinding finding = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Off-by-one with truncated file")
                .description("Truncated context")
                .severity(FindingSeverity.HIGH)
                .confidence(0.9)
                .filePath("src/main/java/com/example/service/MetricCalculator.java")
                .lineRange(9, 11)
                .evidenceSnippet("for (int i = 0; i <= values.length; i++) {")
                .reasoningSummary("Loop error")
                .suggestedRemediation("Fix loop")
                .build();

        VerificationResult result = verificationGuard.verify(finding, ctxWithTruncation);

        assertThat(result.status()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(result.method()).isEqualTo(VerificationMethod.INSUFFICIENT_CONTEXT_OR_TRUNCATED);
        assertThat(result.contextTruncated()).isTrue();
    }

    @Test
    void rejectsFindingWhenReviewJobAssociationMismatches() {
        ReviewJobEntity otherJob = new ReviewJobEntity();
        otherJob.setId(UUID.randomUUID()); // Different job ID!

        ReviewFindingEntity findingEntity = new ReviewFindingEntity();
        findingEntity.setId(UUID.randomUUID());
        findingEntity.setJob(otherJob);
        findingEntity.setAgentType(AgentType.BUG);
        findingEntity.setTitle("Cross-job finding");
        findingEntity.setDescription("Belongs to a different job");
        findingEntity.setSeverity(FindingSeverity.LOW);
        findingEntity.setConfidence(BigDecimal.valueOf(0.5));
        findingEntity.setFilePath("src/main/java/com/example/service/MetricCalculator.java");
        findingEntity.setStartLine(1);
        findingEntity.setEndLine(2);
        findingEntity.setEvidenceSnippet("package com.example.service;");
        findingEntity.setReasoningSummary("Reasoning");
        findingEntity.setSuggestedRemediation("Remediation");

        VerificationResult result = verificationGuard.verify(findingEntity, defaultContext);

        assertThat(result.status()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(result.method()).isEqualTo(VerificationMethod.REJECTED_JOB_MISMATCH);
        assertThat(result.reason()).contains("verification context is for job " + jobId);
    }
}
