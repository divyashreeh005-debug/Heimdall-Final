package com.heimdall.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.heimdall.api.dto.RepositoryDto;
import com.heimdall.api.dto.ReviewJobDto;
import com.heimdall.api.dto.WebhookResponseDto;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.service.context.RepositoryContextEngine;
import com.heimdall.service.github.MalformedPayloadException;
import com.heimdall.service.github.ReviewJobService;
import com.heimdall.service.github.WebhookSignatureException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class WebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReviewJobService reviewJobService;

    @MockitoBean
    private ReviewJobRepository reviewJobRepository;

    @MockitoBean
    private RepositoryContextEngine contextEngine;

    @Test
    void rejectsInvalidSignatureWithUnauthorized401() throws Exception {
        when(reviewJobService.handleWebhookEvent(eq("del-1"), eq("pull_request"), eq("sha256=bad"), any()))
                .thenThrow(new WebhookSignatureException("Invalid signature"));

        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", "del-1")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", "sha256=bad")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"opened\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("Invalid signature"));
    }

    @Test
    void rejectsMalformedPayloadWithBadRequest400() throws Exception {
        when(reviewJobService.handleWebhookEvent(eq("del-2"), eq("pull_request"), any(), any()))
                .thenThrow(new MalformedPayloadException("Malformed JSON payload"));

        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", "del-2")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", "sha256=good")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{invalid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Malformed JSON payload"));
    }

    @Test
    void processesValidPullRequestEventAndReturns202() throws Exception {
        UUID jobId = UUID.randomUUID();
        when(reviewJobService.handleWebhookEvent(eq("del-3"), eq("pull_request"), any(), any()))
                .thenReturn(WebhookResponseDto.processed("del-3", "Review job queued", jobId.toString()));

        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", "del-3")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", "sha256=valid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"opened\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PROCESSED"))
                .andExpect(jsonPath("$.jobId").value(jobId.toString()));
    }

    @Test
    void acknowledgesDuplicateDeliveryWith200Ok() throws Exception {
        when(reviewJobService.handleWebhookEvent(eq("del-dup"), eq("pull_request"), any(), any()))
                .thenReturn(WebhookResponseDto.duplicate("del-dup", "Delivery already recorded", null));

        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", "del-dup")
                        .header("X-GitHub-Event", "pull_request")
                        .header("X-Hub-Signature-256", "sha256=valid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"opened\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DUPLICATE"));
    }

    @Test
    void acknowledgesPingEventWith200Ok() throws Exception {
        when(reviewJobService.handleWebhookEvent(eq("del-ping"), eq("ping"), any(), any()))
                .thenReturn(WebhookResponseDto.ping("del-ping"));

        mockMvc.perform(post("/api/v1/webhooks/github")
                        .header("X-GitHub-Delivery", "del-ping")
                        .header("X-GitHub-Event", "ping")
                        .header("X-Hub-Signature-256", "sha256=valid")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"zen\":\"Design for failure\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PONG"));
    }

    @Test
    void listsRecentJobs() throws Exception {
        UUID jobId = UUID.randomUUID();
        when(reviewJobService.getRecentJobs()).thenReturn(List.of(
                new ReviewJobDto(jobId, "owner/repo", 1, "head123", "base123", "opened", "QUEUED", 0, null, 100, false, Instant.now(), null)
        ));

        mockMvc.perform(get("/api/v1/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(jobId.toString()))
                .andExpect(jsonPath("$[0].repositoryFullName").value("owner/repo"))
                .andExpect(jsonPath("$[0].status").value("QUEUED"));
    }

    @Test
    void getsJobById() throws Exception {
        UUID jobId = UUID.randomUUID();
        RepositoryEntity repo = new RepositoryEntity(1L, "owner", "repo", "owner/repo", 123L, "main");
        ReviewJobEntity jobEntity = new ReviewJobEntity(repo, null, 1, "head123", "base123", "opened", null);
        jobEntity.setId(jobId);
        when(reviewJobRepository.findById(jobId)).thenReturn(Optional.of(jobEntity));
        when(reviewJobRepository.findByIdWithRepository(jobId)).thenReturn(Optional.of(jobEntity));

        when(reviewJobService.getJobById(jobId)).thenReturn(Optional.of(
                new ReviewJobDto(jobId, "owner/repo", 1, "head123", "base123", "opened", "COMPLETED", 1, null, 500, false, Instant.now(), Instant.now())
        ));

        mockMvc.perform(get("/api/v1/jobs/" + jobId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void getsJobContext() throws Exception {
        UUID jobId = UUID.randomUUID();
        RepositoryEntity repo = new RepositoryEntity(1L, "owner", "repo", "owner/repo", 123L, "main");
        PullRequestEntity pr = new PullRequestEntity(repo, 10L, 1, "Title", "author", "main", "base", "fix", "head", "open", null);
        ReviewJobEntity jobEntity = new ReviewJobEntity(repo, pr, 1, "head", "base", "opened", null);
        jobEntity.setId(jobId);
        when(reviewJobRepository.findById(jobId)).thenReturn(Optional.of(jobEntity));
        when(reviewJobRepository.findByIdWithRepository(jobId)).thenReturn(Optional.of(jobEntity));

        PullRequestContextEntity ctxEntity = new PullRequestContextEntity(jobEntity, repo, pr, 1, "base", "head");
        ctxEntity.setId(UUID.randomUUID());
        ctxEntity.setTotalFilesChanged(1);
        ctxEntity.setRetrievedFilesCount(1);
        ctxEntity.setTotalContextBytes(120);

        when(contextEngine.getContextForJob(jobId)).thenReturn(Optional.of(ctxEntity));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/context"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.repositoryFullName").value("owner/repo"))
                .andExpect(jsonPath("$.prNumber").value(1))
                .andExpect(jsonPath("$.totalFilesChanged").value(1));
    }

    @Test
    void listsRepositories() throws Exception {
        UUID repoId = UUID.randomUUID();
        when(reviewJobService.getRepositories()).thenReturn(List.of(
                new RepositoryDto(repoId, 12345L, "owner/repo", "main", 999L, Instant.now())
        ));

        mockMvc.perform(get("/api/v1/repositories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("owner/repo"));
    }
}
