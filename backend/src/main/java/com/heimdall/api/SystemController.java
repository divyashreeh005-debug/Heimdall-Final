package com.heimdall.api;

import com.heimdall.api.dto.SystemHealthResponse;
import com.heimdall.api.dto.SystemReadinessResponse;
import com.heimdall.common.ComponentStatus;
import com.heimdall.service.SystemHealthService;
import jakarta.validation.constraints.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/system")
public class SystemController {

    private static final Logger log = LoggerFactory.getLogger(SystemController.class);

    private final SystemHealthService systemHealthService;

    public SystemController(SystemHealthService systemHealthService) {
        this.systemHealthService = systemHealthService;
    }

    @GetMapping("/health")
    public SystemHealthResponse health(
            @RequestParam(name = "detail", defaultValue = "full")
            @Pattern(regexp = "full|summary", message = "detail must be 'full' or 'summary'")
            String detail) {
        boolean includeUpcoming = "full".equals(detail);
        SystemHealthResponse response = systemHealthService.getHealth(includeUpcoming);
        log.info("Health check requested detail={} overall={}", detail, response.status());
        return response;
    }

    @GetMapping("/ready")
    public ResponseEntity<SystemReadinessResponse> ready() {
        SystemReadinessResponse response = systemHealthService.getReadiness();
        HttpStatus status = response.status() == ComponentStatus.UP ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        log.info("Readiness check overall={}", response.status());
        return ResponseEntity.status(status).body(response);
    }
}
