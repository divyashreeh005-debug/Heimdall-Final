package com.heimdall.service.agent;

import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewFindingTest {

    @Test
    void validFindingBuildsSuccessfully() {
        ReviewFinding finding = ReviewFinding.builder()
                .agentType(AgentType.SECURITY)
                .title("Potential SQL Injection")
                .description("Untrusted user input concatenated into query string")
                .severity(FindingSeverity.HIGH)
                .confidence(0.92)
                .filePath("src/main/java/com/example/UserDao.java")
                .lineRange(45, 52)
                .evidenceSnippet("String query = \"SELECT * FROM users WHERE id = '\" + id + \"';\";")
                .reasoningSummary("User-controlled variable concatenated into raw SQL string")
                .suggestedRemediation("Use PreparedStatement with parameterized query: SELECT * FROM users WHERE id = ?")
                .build();

        assertThat(finding.id()).isNotNull();
        assertThat(finding.agentType()).isEqualTo(AgentType.SECURITY);
        assertThat(finding.title()).isEqualTo("Potential SQL Injection");
        assertThat(finding.severity()).isEqualTo(FindingSeverity.HIGH);
        assertThat(finding.confidence()).isEqualTo(0.92);
        assertThat(finding.filePath()).isEqualTo("src/main/java/com/example/UserDao.java");
        assertThat(finding.startLine()).isEqualTo(45);
        assertThat(finding.endLine()).isEqualTo(52);
        assertThat(finding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @ParameterizedTest
    @ValueSource(doubles = {-0.01, -1.0, 1.01, 10.0, Double.NaN, Double.POSITIVE_INFINITY})
    void rejectsInvalidConfidence(double invalidConfidence) {
        assertThatThrownBy(() -> ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("Bug")
                .description("Desc")
                .severity(FindingSeverity.LOW)
                .confidence(invalidConfidence)
                .filePath("src/main/App.java")
                .lineRange(10, 10)
                .evidenceSnippet("int a = 1;")
                .reasoningSummary("Reason")
                .suggestedRemediation("Fix")
                .build()
        ).isInstanceOf(IllegalArgumentException.class)
         .hasMessageContaining("confidence");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "../etc/passwd",
            "foo/../../bar.txt",
            "/absolute/path/file.java",
            "C:/Windows/System32/calc.exe",
            "C:\\Users\\admin\\secret.txt",
            "",
            "   "
    })
    void rejectsInvalidOrUnsafeFilePath(String unsafePath) {
        assertThatThrownBy(() -> ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("Bug")
                .description("Desc")
                .severity(FindingSeverity.LOW)
                .confidence(0.8)
                .filePath(unsafePath)
                .lineRange(1, 5)
                .evidenceSnippet("snippet")
                .reasoningSummary("reason")
                .suggestedRemediation("remedy")
                .build()
        ).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidLineRanges() {
        // startLine <= 0
        assertThatThrownBy(() -> ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("Bug")
                .description("Desc")
                .severity(FindingSeverity.LOW)
                .confidence(0.8)
                .filePath("src/App.java")
                .lineRange(0, 5)
                .evidenceSnippet("snippet")
                .reasoningSummary("reason")
                .suggestedRemediation("remedy")
                .build()
        ).isInstanceOf(IllegalArgumentException.class)
         .hasMessageContaining("startLine");

        // endLine < startLine
        assertThatThrownBy(() -> ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("Bug")
                .description("Desc")
                .severity(FindingSeverity.LOW)
                .confidence(0.8)
                .filePath("src/App.java")
                .lineRange(20, 10)
                .evidenceSnippet("snippet")
                .reasoningSummary("reason")
                .suggestedRemediation("remedy")
                .build()
        ).isInstanceOf(IllegalArgumentException.class)
         .hasMessageContaining("endLine");
    }

    @Test
    void rejectsMissingRequiredFields() {
        // Missing title
        assertThatThrownBy(() -> ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("")
                .description("Desc")
                .severity(FindingSeverity.LOW)
                .confidence(0.5)
                .filePath("src/App.java")
                .lineRange(1, 1)
                .evidenceSnippet("evidence")
                .reasoningSummary("reason")
                .suggestedRemediation("fix")
                .build()
        ).isInstanceOf(IllegalArgumentException.class);

        // Missing evidence snippet
        assertThatThrownBy(() -> ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("Bug")
                .description("Desc")
                .severity(FindingSeverity.LOW)
                .confidence(0.5)
                .filePath("src/App.java")
                .lineRange(1, 1)
                .evidenceSnippet("   ")
                .reasoningSummary("reason")
                .suggestedRemediation("fix")
                .build()
        ).isInstanceOf(IllegalArgumentException.class);
    }
}
