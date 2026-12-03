package com.heimdall.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.heimdall.api.dto.HealthCheckDto;
import com.heimdall.api.dto.SystemHealthResponse;
import com.heimdall.api.dto.SystemReadinessResponse;
import com.heimdall.common.ComponentStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.config.SecurityConfig;
import com.heimdall.security.ApiKeyAuthenticationFilter;
import com.heimdall.security.RequestIdFilter;
import com.heimdall.security.SecurityErrorHandlers;
import com.heimdall.service.SystemHealthService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SystemController.class)
@Import({
        SecurityConfig.class,
        RequestIdFilter.class,
        ApiKeyAuthenticationFilter.class,
        SecurityErrorHandlers.class
})
@EnableConfigurationProperties(HeimdallProperties.class)
class SystemControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SystemHealthService systemHealthService;

    @Test
    void healthReturnsPayloadFromService() throws Exception {
        when(systemHealthService.getHealth(true)).thenReturn(new SystemHealthResponse(
                "HEIMDALL",
                "0.0.1-SNAPSHOT",
                "0",
                ComponentStatus.UP,
                Instant.parse("2026-01-01T00:00:00Z"),
                List.of(new HealthCheckDto("application", ComponentStatus.UP, "Process is running")),
                List.of()));

        mockMvc.perform(get("/api/v1/system/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.application").value("HEIMDALL"))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.phase").value("0"));
    }

    @Test
    void healthRejectsUnknownDetailValues() throws Exception {
        mockMvc.perform(get("/api/v1/system/health").param("detail", "invented"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void readyReturns503WhenDatabaseIsDown() throws Exception {
        when(systemHealthService.getReadiness()).thenReturn(new SystemReadinessResponse(
                ComponentStatus.DOWN,
                Instant.parse("2026-01-01T00:00:00Z"),
                List.of(new HealthCheckDto("database", ComponentStatus.DOWN,
                        "Database is not reachable"))));

        mockMvc.perform(get("/api/v1/system/ready"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"));
    }

    @Test
    void unknownApiPathReturns401ForUnauthenticatedRequests() throws Exception {
        // Unauthenticated requests to denyAll()-matched paths hit the AuthenticationEntryPoint
        // (401), not the AccessDeniedHandler (403). Authenticated requests would get 403.
        mockMvc.perform(get("/api/v1/reviews"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
    }
}