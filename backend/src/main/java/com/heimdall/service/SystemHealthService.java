package com.heimdall.service;

import com.heimdall.api.dto.HealthCheckDto;
import com.heimdall.api.dto.SystemHealthResponse;
import com.heimdall.api.dto.SystemReadinessResponse;
import com.heimdall.api.dto.UpcomingCapabilityDto;
import com.heimdall.common.ComponentStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.SystemInfoEntity;
import com.heimdall.persistence.repository.SystemInfoRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class SystemHealthService {

    static final String SCHEMA_PHASE_KEY = "schema.phase";

    private static final Logger log = LoggerFactory.getLogger(SystemHealthService.class);

    private static final String APPLICATION_VERSION = "0.0.1-SNAPSHOT";

    private final DataSource dataSource;
    private final SystemInfoRepository systemInfoRepository;
    private final HeimdallProperties properties;
    private final HttpClient httpClient;

    @org.springframework.beans.factory.annotation.Autowired
    public SystemHealthService(DataSource dataSource,
                               SystemInfoRepository systemInfoRepository,
                               HeimdallProperties properties) {
        this(dataSource, systemInfoRepository, properties, HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(1000))
                .build());
    }

    public SystemHealthService(DataSource dataSource,
                               SystemInfoRepository systemInfoRepository,
                               HeimdallProperties properties,
                               HttpClient httpClient) {
        this.dataSource = dataSource;
        this.systemInfoRepository = systemInfoRepository;
        this.properties = properties;
        this.httpClient = httpClient;
    }

    public SystemHealthResponse getHealth(boolean includeUpcoming) {
        HealthCheckDto application = new HealthCheckDto(
                "application",
                ComponentStatus.UP,
                "Process is running"
        );
        HealthCheckDto database = checkDatabase();
        HealthCheckDto github = checkGitHub();
        HealthCheckDto lmStudio = checkLmStudio();

        ComponentStatus overall = database.status() == ComponentStatus.UP ? ComponentStatus.UP : ComponentStatus.DOWN;
        String currentPhase = getSchemaPhase();

        return new SystemHealthResponse(
                "HEIMDALL",
                APPLICATION_VERSION,
                currentPhase,
                overall,
                Instant.now(),
                List.of(application, database, github, lmStudio),
                includeUpcoming ? upcomingCapabilities() : List.of()
        );
    }

    public SystemReadinessResponse getReadiness() {
        HealthCheckDto database = checkDatabase();
        ComponentStatus status = database.status();
        return new SystemReadinessResponse(status, Instant.now(), List.of(database));
    }

    public boolean isReady() {
        return getReadiness().status() == ComponentStatus.UP;
    }

    private String getSchemaPhase() {
        try {
            return systemInfoRepository
                    .findByKey(SCHEMA_PHASE_KEY)
                    .map(SystemInfoEntity::getValue)
                    .orElse("3");
        } catch (Exception ex) {
            return "3";
        }
    }

    private HealthCheckDto checkDatabase() {
        try (Connection connection = dataSource.getConnection()) {
            if (!connection.isValid(2)) {
                log.warn("Database connection reported invalid");
                return new HealthCheckDto("database", ComponentStatus.DOWN, "Connection is not valid");
            }
            String schemaPhase = getSchemaPhase();
            String catalog = connection.getCatalog();
            return new HealthCheckDto(
                    "database",
                    ComponentStatus.UP,
                    "Connected to PostgreSQL catalog '%s'; schema phase %s".formatted(catalog, schemaPhase)
            );
        } catch (Exception ex) {
            log.warn("Database readiness check failed: {}", ex.getMessage());
            return new HealthCheckDto("database", ComponentStatus.DOWN, "Database is not reachable");
        }
    }

    private HealthCheckDto checkGitHub() {
        boolean configured = properties.getGithub().isConfigured();
        if (configured) {
            String appId = properties.getGithub().getAppId();
            return new HealthCheckDto(
                    "github",
                    ComponentStatus.UP,
                    "GitHub App configured (App ID: %s)".formatted(appId)
            );
        } else {
            return new HealthCheckDto(
                    "github",
                    ComponentStatus.DOWN,
                    "Integration active (unconfigured): GitHub App credentials pending in environment. Add GITHUB_APP_ID, GITHUB_WEBHOOK_SECRET, and GITHUB_APP_PRIVATE_KEY to .env"
            );
        }
    }

    private HealthCheckDto checkLmStudio() {
        String baseUrl = properties.getLlm().getBaseUrl();
        String model = properties.getLlm().getModel();
        try {
            String endpoint = baseUrl.replaceAll("/+$", "") + "/models";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .timeout(Duration.ofMillis(1200))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return new HealthCheckDto(
                        "lm-studio",
                        ComponentStatus.UP,
                        "LM Studio OpenAI endpoint reachable at %s (target model: %s)".formatted(baseUrl, model)
                );
            } else {
                return new HealthCheckDto(
                        "lm-studio",
                        ComponentStatus.DOWN,
                        "LM Studio returned HTTP %d from %s".formatted(response.statusCode(), endpoint)
                );
            }
        } catch (Exception ex) {
            return new HealthCheckDto(
                    "lm-studio",
                    ComponentStatus.DOWN,
                    "LM Studio offline or unreachable at %s (start LM Studio local server on port 1234)".formatted(baseUrl)
            );
        }
    }

    private List<UpcomingCapabilityDto> upcomingCapabilities() {
        return List.of(
                new UpcomingCapabilityDto(
                        "specialized-review-agents",
                        "Specialized Review Agents (BugDetection & SecurityReview)",
                        "2",
                        "implemented",
                        "BugDetectionAgent and SecurityReviewAgent execute parallel reviews with structured JSON contracts."
                ),
                new UpcomingCapabilityDto(
                        "lm-studio-inference",
                        "LM Studio Local LLM Inference",
                        "2",
                        "implemented",
                        "OpenAI-compatible inference runtime connected to local models (e.g. Qwen2.5-Coder-7B-Instruct)."
                ),
                new UpcomingCapabilityDto(
                        "evidence-verification-guard",
                        "Evidence Verification Guard",
                        "3",
                        "implemented",
                        "Independent 10-check verification subsystem validating source existence, lines, and evidence snippets."
                ),
                new UpcomingCapabilityDto(
                        "deterministic-risk-engine",
                        "Deterministic Risk Engine (MERGE / REVIEW / BLOCK)",
                        "3",
                        "implemented",
                        "Zero-hallucination deterministic rule engine evaluating verified defect severity, scope, and evidence."
                ),
                new UpcomingCapabilityDto(
                        "github-checks-publishing",
                        "GitHub Checks API Status Publishing",
                        "4",
                        "not_implemented",
                        "Publishing read-only check runs and review summaries back to GitHub pull requests."
                ),
                new UpcomingCapabilityDto(
                        "multi-model-evaluation",
                        "Empirical Evaluation & Benchmark Harness",
                        "4",
                        "not_implemented",
                        "Systematic comparative measurement of unsupported-finding rates, verification loss, and precision."
                )
        );
    }
}
