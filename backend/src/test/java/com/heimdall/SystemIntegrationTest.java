package com.heimdall;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
        "spring.datasource.password=heimdall"
})
@EnabledIf("composePostgresIsReachable")
class SystemIntegrationTest {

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

    @Test
    void flywayMigrationCreatesSystemInfoAndHealthReadsIt() throws Exception {
        String phase = jdbcTemplate.queryForObject(
                "SELECT info_value FROM system_info WHERE info_key = 'schema.phase'",
                String.class
        );
        assertThat(phase).isEqualTo("3");

        // Verify Phase 1, Phase 2, and Phase 3 tables exist
        Integer tablesCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public' " +
                "AND table_name IN ('webhook_deliveries', 'repositories', 'pull_requests', 'review_jobs', 'pull_request_contexts', 'context_file_entries', 'agent_executions', 'review_findings', 'finding_verifications', 'verification_audit_log', 'risk_assessments')",
                Integer.class
        );
        assertThat(tablesCount).isEqualTo(11);

        mockMvc.perform(get("/api/v1/system/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.phase").value("3"))
                .andExpect(jsonPath("$.checks[?(@.name=='database')].status").value("UP"));

        mockMvc.perform(get("/api/v1/system/ready"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
