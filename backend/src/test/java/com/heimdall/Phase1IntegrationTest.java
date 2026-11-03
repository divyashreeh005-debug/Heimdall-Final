package com.heimdall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5433/heimdall",
        "spring.datasource.username=heimdall",
        "spring.datasource.password=heimdall",
        "heimdall.github.webhook-secret=test-integration-secret-xyz"
})
@EnabledIf("composePostgresIsReachable")
class Phase1IntegrationTest {

    private static final String SECRET = "test-integration-secret-xyz";

    static boolean composePostgresIsReachable() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5433/heimdall", "heimdall", "heimdall")) {
            return connection.isValid(2);
        } catch (Exception ex) {
            return false;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @org.junit.jupiter.api.BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM review_jobs");
        jdbcTemplate.execute("DELETE FROM pull_requests");
        jdbcTemplate.execute("DELETE FROM repositories");
        jdbcTemplate.execute("DELETE FROM webhook_deliveries");
    }

    @Test
    void endToEndWebhookIngestionPersistsRepositoryPullRequestAndJob() throws Exception {
        String deliveryId = "del-integ-" + UUID.randomUUID();
        String payload = """
                {
                  "action": "opened",
                  "installation": { "id": 54321 },
                  "repository": {
                    "id": 987654,
                    "name": "core-service",
                    "full_name": "acme-corp/core-service",
                    "default_branch": "main",
                    "owner": { "login": "acme-corp" }
                  },
                  "pull_request": {
                    "id": 112233,
                    "number": 101,
                    "title": "Fix memory leak in connection pool",
                    "state": "open",
                    "html_url": "https://github.com/acme-corp/core-service/pull/101",
                    "user": { "login": "alice" },
                    "base": { "ref": "main", "sha": "base999" },
                    "head": { "ref": "fix/leak", "sha": "head999" }
                  }
                }
                """;

        String signature = computeHmacSha256(payload.getBytes(StandardCharsets.UTF_8), SECRET);

        // 1. Deliver valid webhook
        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", deliveryId)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PROCESSED"))
                .andExpect(jsonPath("$.jobId").isNotEmpty());

        // 2. Verify rows in PostgreSQL
        Integer deliveryCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM webhook_deliveries WHERE delivery_id = ?",
                Integer.class,
                deliveryId
        );
        assertThat(deliveryCount).isEqualTo(1);

        Integer repoCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM repositories WHERE full_name = 'acme-corp/core-service'",
                Integer.class
        );
        assertThat(repoCount).isEqualTo(1);

        Integer prCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pull_requests WHERE pr_number = 101 AND head_sha = 'head999'",
                Integer.class
        );
        assertThat(prCount).isEqualTo(1);

        Integer jobCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM review_jobs WHERE pr_number = 101 AND head_sha = 'head999'",
                Integer.class
        );
        assertThat(jobCount).isEqualTo(1);

        // 3. Verify read API endpoints
        mockMvc.perform(get("/api/v1/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.repositoryFullName=='acme-corp/core-service')].prNumber").value(101));

        mockMvc.perform(get("/api/v1/repositories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.fullName=='acme-corp/core-service')].defaultBranch").value("main"));

        // 4. Test Delivery Idempotency: replay the same delivery ID
        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", deliveryId)
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", signature)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DUPLICATE"));

        // Verify count remains 1
        Integer replayCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM review_jobs WHERE pr_number = 101 AND head_sha = 'head999'",
                Integer.class
        );
        assertThat(replayCount).isEqualTo(1);
    }

    private static String computeHmacSha256(byte[] data, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(data);
        StringBuilder sb = new StringBuilder("sha256=");
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
