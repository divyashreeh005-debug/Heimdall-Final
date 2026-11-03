package com.heimdall.service.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class WebhookPayloadParser {

    private final ObjectMapper objectMapper;

    public WebhookPayloadParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public record InstallationEvent(String action, long installationId, String accountLogin) {}

    public InstallationEvent parseInstallationPayload(byte[] payload) {
        if (payload == null || payload.length == 0) {
            throw new MalformedPayloadException("Webhook payload cannot be empty");
        }
        try {
            JsonNode root = objectMapper.readTree(payload);
            if (root == null || !root.isObject()) {
                throw new MalformedPayloadException("Webhook payload must be a JSON object");
            }
            String action = root.path("action").asText(null);
            if (action == null || action.isBlank()) {
                throw new MalformedPayloadException("Webhook payload missing 'action' field");
            }
            long installationId = root.path("installation").path("id").asLong(0);
            if (installationId == 0) {
                throw new MalformedPayloadException("Webhook payload missing 'installation.id'");
            }
            String accountLogin = root.path("installation").path("account").path("login").asText("");
            return new InstallationEvent(action, installationId, accountLogin);
        } catch (MalformedPayloadException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MalformedPayloadException("Failed to parse installation webhook payload: " + ex.getMessage(), ex);
        }
    }


    public record InstallationRepositoryChange(long installationId, java.util.List<JsonNode> added, java.util.List<JsonNode> removed) {}

    public InstallationRepositoryChange parseInstallationRepositoryChange(byte[] payload) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            long id = root.path("installation").path("id").asLong(0);
            if (id <= 0) throw new MalformedPayloadException("Missing installation.id");
            java.util.List<JsonNode> added = new java.util.ArrayList<>();
            java.util.List<JsonNode> removed = new java.util.ArrayList<>();
            root.path("repositories_added").forEach(added::add);
            root.path("repositories_removed").forEach(removed::add);
            return new InstallationRepositoryChange(id, added, removed);
        } catch (MalformedPayloadException ex) { throw ex; }
        catch (Exception ex) { throw new MalformedPayloadException("Failed to parse installation repository event", ex); }
    }

    public WebhookEventDto parsePullRequestPayload(byte[] payload) {
        if (payload == null || payload.length == 0) {
            throw new MalformedPayloadException("Webhook payload cannot be empty");
        }

        try {
            JsonNode root = objectMapper.readTree(payload);
            if (root == null || !root.isObject()) {
                throw new MalformedPayloadException("Webhook payload must be a JSON object");
            }

            String action = root.path("action").asText(null);
            if (action == null || action.isBlank()) {
                throw new MalformedPayloadException("Webhook payload missing 'action' field");
            }

            JsonNode repoNode = root.path("repository");
            if (repoNode.isMissingNode() || !repoNode.isObject()) {
                throw new MalformedPayloadException("Webhook payload missing 'repository' object");
            }

            long repoId = repoNode.path("id").asLong(0);
            String repoName = repoNode.path("name").asText(null);
            String fullName = repoNode.path("full_name").asText(null);
            String defaultBranch = repoNode.path("default_branch").asText("main");
            String owner = repoNode.path("owner").path("login").asText(null);

            if (repoId == 0 || repoName == null || fullName == null || owner == null) {
                throw new MalformedPayloadException("Webhook repository object missing required fields (id, name, full_name, owner.login)");
            }

            WebhookEventDto.RepoInfo repoInfo = new WebhookEventDto.RepoInfo(repoId, owner, repoName, fullName, defaultBranch);

            JsonNode prNode = root.path("pull_request");
            if (prNode.isMissingNode() || !prNode.isObject()) {
                throw new MalformedPayloadException("Webhook payload missing 'pull_request' object");
            }

            long prId = prNode.path("id").asLong(0);
            int prNumber = prNode.path("number").asInt(0);
            String title = prNode.path("title").asText("");
            String authorLogin = prNode.path("user").path("login").asText("unknown");
            String state = prNode.path("state").asText("open");
            String htmlUrl = prNode.path("html_url").asText(null);

            String baseRef = prNode.path("base").path("ref").asText("");
            String baseSha = prNode.path("base").path("sha").asText("");
            String headRef = prNode.path("head").path("ref").asText("");
            String headSha = prNode.path("head").path("sha").asText("");

            if (prId == 0 || prNumber == 0 || headSha.isBlank()) {
                throw new MalformedPayloadException("Webhook pull_request object missing required fields (id, number, head.sha)");
            }

            WebhookEventDto.PullRequestInfo prInfo = new WebhookEventDto.PullRequestInfo(
                    prId, prNumber, title, authorLogin, baseRef, baseSha, headRef, headSha, state, htmlUrl
            );

            Long installationId = null;
            JsonNode installNode = root.path("installation");
            if (!installNode.isMissingNode() && installNode.isObject()) {
                long id = installNode.path("id").asLong(0);
                if (id != 0) {
                    installationId = id;
                }
            }

            return new WebhookEventDto(action, repoInfo, prInfo, installationId);
        } catch (MalformedPayloadException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MalformedPayloadException("Failed to parse JSON webhook payload: " + ex.getMessage(), ex);
        }
    }
}
