package com.heimdall.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.heimdall.api.dto.HealthCheckDto;
import com.heimdall.api.dto.SystemHealthResponse;
import com.heimdall.api.dto.SystemReadinessResponse;
import com.heimdall.common.ComponentStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.SystemInfoEntity;
import com.heimdall.persistence.repository.SystemInfoRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SystemHealthServiceTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private SystemInfoRepository systemInfoRepository;

    private HeimdallProperties properties;
    private SystemHealthService service;

    @BeforeEach
    void setUp() {
        properties = new HeimdallProperties();
        service = new SystemHealthService(dataSource, systemInfoRepository, properties);
    }

    @Test
    void healthReportsUpWhenDatabaseIsReachable() throws Exception {
        stubHealthyDatabase();

        SystemHealthResponse response = service.getHealth(true);

        assertThat(response.status()).isEqualTo(ComponentStatus.UP);
        assertThat(response.application()).isEqualTo("HEIMDALL");
        assertThat(response.phase()).isEqualTo("1");
        assertThat(response.checks()).extracting(HealthCheckDto::name).containsExactly("application", "database", "github", "lm-studio");
        assertThat(response.upcomingCapabilities()).isNotEmpty();
        assertThat(response.upcomingCapabilities()).anyMatch(item -> "implemented".equals(item.status()));
    }

    @Test
    void healthOmitsUpcomingCapabilitiesForSummaryDetail() throws Exception {
        stubHealthyDatabase();

        SystemHealthResponse response = service.getHealth(false);

        assertThat(response.upcomingCapabilities()).isEmpty();
        assertThat(response.status()).isEqualTo(ComponentStatus.UP);
    }

    @Test
    void readinessIsDownWhenConnectionCannotBeOpened() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("refused"));

        SystemReadinessResponse response = service.getReadiness();

        assertThat(response.status()).isEqualTo(ComponentStatus.DOWN);
        assertThat(service.isReady()).isFalse();
        assertThat(response.checks()).hasSize(1);
        assertThat(response.checks().getFirst().status()).isEqualTo(ComponentStatus.DOWN);
    }

    private void stubHealthyDatabase() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.isValid(2)).thenReturn(true);
        when(connection.getCatalog()).thenReturn("heimdall");
        when(systemInfoRepository.findByKey(SystemHealthService.SCHEMA_PHASE_KEY))
                .thenReturn(Optional.of(new SystemInfoEntity(
                        UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        SystemHealthService.SCHEMA_PHASE_KEY,
                        "1",
                        Instant.parse("2026-01-01T00:00:00Z")
                )));
    }
}
