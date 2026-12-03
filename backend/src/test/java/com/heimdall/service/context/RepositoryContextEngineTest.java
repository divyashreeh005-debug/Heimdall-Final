package com.heimdall.service.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.heimdall.common.ContextFileStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.service.github.GitHubApiClient;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class RepositoryContextEngineTest {

    private GitHubApiClient gitHubApiClient;
    private FileClassifier fileClassifier;
    private PatchParser patchParser;
    private PullRequestContextRepository contextRepository;
    private HeimdallProperties properties;
    private RepositoryContextEngine engine;

    private RepositoryEntity repository;
    private PullRequestEntity pullRequest;
    private ReviewJobEntity job;

    @BeforeEach
    void setUp() {
        gitHubApiClient = mock(GitHubApiClient.class);
        fileClassifier = new FileClassifier();
        patchParser = new PatchParser();
        contextRepository = mock(PullRequestContextRepository.class);
        properties = new HeimdallProperties();

        engine = new RepositoryContextEngine(
                gitHubApiClient, fileClassifier, patchParser, contextRepository, properties
        );

        when(contextRepository.save(any(PullRequestContextEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        repository = new RepositoryEntity(1L, "acme", "repo", "acme/repo", 100L, "main");
        pullRequest = new PullRequestEntity(repository, 10L, 5, "Fix bug", "dev", "main", "base123", "fix", "head123", "open", null);
        job = new ReviewJobEntity(repository, pullRequest, 5, "head123", "base123", "opened", null);
    }

    @Test
    void assemblesContextForSourceFilesAndExcludesBinariesAndSecrets() {
        List<GitHubPullRequestFile> files = List.of(
                new GitHubPullRequestFile("s1", "src/App.java", null, "modified", 5, 2, 7, "@@ -1,2 +1,3 @@\n+newLine\n", null, null),
                new GitHubPullRequestFile("s2", "assets/logo.png", null, "added", 0, 0, 0, null, null, null),
                new GitHubPullRequestFile("s3", ".env", null, "modified", 1, 0, 1, "@@ -1 +1 @@\n+SECRET=xyz\n", null, null),
                new GitHubPullRequestFile("s4", "legacy/old.txt", null, "removed", 0, 10, 10, null, null, null)
        );

        when(gitHubApiClient.getPullRequestFiles(eq("acme"), eq("repo"), eq(5), eq(100L)))
                .thenReturn(files);

        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("src/App.java"), eq("head123"), eq(100L)))
                .thenReturn("public class App {\n    int a = 1;\n}\n");

        PullRequestContextEntity context = engine.assembleContext(job);

        assertThat(context.getTotalFilesChanged()).isEqualTo(4);
        assertThat(context.getFileEntries()).hasSize(4);

        // Check App.java was retrieved
        var appEntry = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("src/App.java")).findFirst().orElseThrow();
        assertThat(appEntry.getStatus()).isEqualTo(ContextFileStatus.RETRIEVED);
        assertThat(appEntry.getSourceContent()).contains("public class App");

        // Check binary file was excluded
        var binaryEntry = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("assets/logo.png")).findFirst().orElseThrow();
        assertThat(binaryEntry.getStatus()).isEqualTo(ContextFileStatus.EXCLUDED_BINARY);

        // Check secret file was excluded
        var secretEntry = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals(".env")).findFirst().orElseThrow();
        assertThat(secretEntry.getStatus()).isEqualTo(ContextFileStatus.EXCLUDED_SENSITIVE);

        // Check deleted file was marked DIFF_ONLY
        var deletedEntry = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("legacy/old.txt")).findFirst().orElseThrow();
        assertThat(deletedEntry.getStatus()).isEqualTo(ContextFileStatus.DIFF_ONLY);

        // Verify gitHubApiClient never attempted to fetch content of binary, secret or deleted files
        verify(gitHubApiClient, never()).getFileContentAtCommit(anyString(), anyString(), eq("assets/logo.png"), anyString(), anyLong());
        verify(gitHubApiClient, never()).getFileContentAtCommit(anyString(), anyString(), eq(".env"), anyString(), anyLong());
        verify(gitHubApiClient, never()).getFileContentAtCommit(anyString(), anyString(), eq("legacy/old.txt"), anyString(), anyLong());
    }

    @Test
    void enforcesFileCountBudgetAndTruncates() {
        properties.getContext().setMaxFiles(1);

        List<GitHubPullRequestFile> files = List.of(
                new GitHubPullRequestFile("s1", "FileA.java", null, "modified", 1, 0, 1, "@@ -1 +1 @@\n+a\n", null, null),
                new GitHubPullRequestFile("s2", "FileB.java", null, "modified", 1, 0, 1, "@@ -1 +1 @@\n+b\n", null, null)
        );

        when(gitHubApiClient.getPullRequestFiles(anyString(), anyString(), anyInt(), anyLong()))
                .thenReturn(files);
        when(gitHubApiClient.getFileContentAtCommit(anyString(), anyString(), eq("FileA.java"), anyString(), anyLong()))
                .thenReturn("class FileA {}");

        PullRequestContextEntity context = engine.assembleContext(job);

        assertThat(context.getRetrievedFilesCount()).isEqualTo(1);
        assertThat(context.isTruncated()).isTrue();
        assertThat(context.getTruncationReason()).contains("File limit exceeded");

        var fileB = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("FileB.java")).findFirst().orElseThrow();
        assertThat(fileB.getStatus()).isEqualTo(ContextFileStatus.DIFF_ONLY);
    }

    @Test
    void excludesIndividualFilesExceedingMaxFileSize() {
        properties.getContext().setMaxFileSizeBytes(50);

        List<GitHubPullRequestFile> files = List.of(
                new GitHubPullRequestFile("s1", "Huge.java", null, "modified", 1, 0, 1, "@@ -1 +1 @@\n+x\n", null, null)
        );

        when(gitHubApiClient.getPullRequestFiles(anyString(), anyString(), anyInt(), anyLong()))
                .thenReturn(files);
        when(gitHubApiClient.getFileContentAtCommit(anyString(), anyString(), eq("Huge.java"), anyString(), anyLong()))
                .thenReturn("A".repeat(200)); // 200 bytes > 50 bytes limit

        PullRequestContextEntity context = engine.assembleContext(job);

        var hugeEntry = context.getFileEntries().getFirst();
        assertThat(hugeEntry.getStatus()).isEqualTo(ContextFileStatus.EXCLUDED_TOO_LARGE);
        assertThat(hugeEntry.getSourceContent()).isNull();
    }

    @Test
    void assemblesRepositoryWideContextForCodeFilesWithoutDuplicatingPrFiles() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        List<GitHubPullRequestFile> files = List.of(
                new GitHubPullRequestFile("s1", "utils.py", null, "modified", 1, 0, 1, "@@ -1 +1 @@\n+def query(): pass\n", null, null)
        );

        when(gitHubApiClient.getPullRequestFiles(eq("acme"), eq("repo"), eq(5), eq(100L)))
                .thenReturn(files);
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("utils.py"), eq("head123"), eq(100L)))
                .thenReturn("def query():\n    pass\n");

        var treeNodes = List.of(
                mapper.readTree("{\"path\": \"utils.py\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"main.py\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"sibling.py\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"other/unrelated.py\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"README.md\", \"type\": \"blob\"}")
        );
        when(gitHubApiClient.getRepositoryTree(eq("acme"), eq("repo"), eq("head123"), eq(100L)))
                .thenReturn(treeNodes);
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("main.py"), eq("head123"), eq(100L)))
                .thenReturn("from utils import query\nquery()\n");
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("sibling.py"), eq("head123"), eq(100L)))
                .thenReturn("def sibling_helper(): pass\n");
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("other/unrelated.py"), eq("head123"), eq(100L)))
                .thenReturn("print('hello world')\n");

        PullRequestContextEntity context = engine.assembleContext(job);

        assertThat(context.getTotalFilesChanged()).isEqualTo(1);
        assertThat(context.getRetrievedFilesCount()).isEqualTo(3);
        assertThat(context.getFileEntries()).hasSize(3);

        var importerEntry = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("main.py")).findFirst().orElseThrow();
        assertThat(importerEntry.getStatus()).isEqualTo(ContextFileStatus.REPOSITORY_CONTEXT);
        assertThat(importerEntry.getStatusDetail()).contains("import tracing");
        assertThat(importerEntry.getSourceContent()).contains("from utils import query");
        assertThat(importerEntry.getRetrievedLineRanges()).isEqualTo("1-2");

        var siblingEntry = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("sibling.py")).findFirst().orElseThrow();
        assertThat(siblingEntry.getStatus()).isEqualTo(ContextFileStatus.REPOSITORY_CONTEXT);
        assertThat(siblingEntry.getStatusDetail()).contains("directory sibling fallback");
        assertThat(siblingEntry.getSourceContent()).contains("def sibling_helper");
    }

    @Test
    void capturesBidirectionalCalleesAndSamePackageJavaCallersInMediumRepo() throws Exception {
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        List<GitHubPullRequestFile> files = List.of(
                new GitHubPullRequestFile(
                        "s1",
                        "src/main/java/com/acme/OrderController.java",
                        null,
                        "modified",
                        1,
                        1,
                        2,
                        "@@ -5,1 +5,1 @@\n-public void submitOrder(String id) {}\n+public void submitOrder(String id, boolean urgent) {}\n",
                        null,
                        null
                )
        );

        String controllerSource = """
                package com.acme;
                import com.acme.billing.BillingClient;
                public class OrderController {
                    private BillingClient billing;
                    public void submitOrder(String id, boolean urgent) { billing.charge(id); }
                }
                """;

        when(gitHubApiClient.getPullRequestFiles(eq("acme"), eq("repo"), eq(5), eq(100L)))
                .thenReturn(files);
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("src/main/java/com/acme/OrderController.java"), eq("head123"), eq(100L)))
                .thenReturn(controllerSource);

        var treeNodes = List.of(
                mapper.readTree("{\"path\": \"src/main/java/com/acme/OrderController.java\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"src/main/java/com/acme/billing/BillingClient.java\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"src/main/java/com/acme/CheckoutFlow.java\", \"type\": \"blob\"}"),
                mapper.readTree("{\"path\": \"node_modules/fake/BillingClient.js\", \"type\": \"blob\"}")
        );
        when(gitHubApiClient.getRepositoryTree(eq("acme"), eq("repo"), eq("head123"), eq(100L)))
                .thenReturn(treeNodes);
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("src/main/java/com/acme/billing/BillingClient.java"), eq("head123"), eq(100L)))
                .thenReturn("package com.acme.billing;\npublic class BillingClient { public void charge(String id) {} }\n");
        when(gitHubApiClient.getFileContentAtCommit(eq("acme"), eq("repo"), eq("src/main/java/com/acme/CheckoutFlow.java"), eq("head123"), eq(100L)))
                .thenReturn("package com.acme;\npublic class CheckoutFlow { void run(OrderController c) { c.submitOrder(\"1\"); } }\n");

        PullRequestContextEntity context = engine.assembleContext(job);

        var callee = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("src/main/java/com/acme/billing/BillingClient.java"))
                .findFirst().orElseThrow();
        assertThat(callee.getStatus()).isEqualTo(ContextFileStatus.REPOSITORY_CONTEXT);
        assertThat(callee.getStatusDetail()).contains("callee");

        var samePackageCaller = context.getFileEntries().stream()
                .filter(e -> e.getFilePath().equals("src/main/java/com/acme/CheckoutFlow.java"))
                .findFirst().orElseThrow();
        assertThat(samePackageCaller.getStatus()).isEqualTo(ContextFileStatus.REPOSITORY_CONTEXT);
        assertThat(samePackageCaller.getStatusDetail()).contains("same-package caller");
        assertThat(samePackageCaller.getStatusDetail()).contains("submitOrder");

        verify(gitHubApiClient, never()).getFileContentAtCommit(
                anyString(), anyString(), eq("node_modules/fake/BillingClient.js"), anyString(), anyLong()
        );
    }
}
