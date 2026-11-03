package com.heimdall.api;

import com.heimdall.api.dto.WebhookResponseDto;
import com.heimdall.service.github.ReviewJobService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {

    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final ReviewJobService reviewJobService;

    public WebhookController(ReviewJobService reviewJobService) {
        this.reviewJobService = reviewJobService;
    }

    @PostMapping("/github")
    public ResponseEntity<WebhookResponseDto> handleGitHubWebhook(
            @RequestHeader(value = "X-GitHub-Delivery", required = false) String deliveryId,
            @RequestHeader(value = "X-GitHub-Event", required = false) String eventType,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signatureHeader,
            @RequestBody(required = false) byte[] payload) {

        log.info("Received GitHub webhook deliveryId={} event={}", deliveryId, eventType);

        byte[] rawPayload = payload != null ? payload : new byte[0];
        WebhookResponseDto response = reviewJobService.handleWebhookEvent(deliveryId, eventType, signatureHeader, rawPayload);

        HttpStatus status = "PROCESSED".equals(response.status()) && response.jobId() != null
                ? HttpStatus.ACCEPTED
                : HttpStatus.OK;

        return ResponseEntity.status(status).body(response);
    }
}
