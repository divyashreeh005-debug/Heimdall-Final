package com.heimdall.service.github;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.service.context.GitHubPullRequestFile;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class GitHubApiClient {

        private static final Logger log = LoggerFactory.getLogger(GitHubApiClient.class);

        private static final String GITHUB_API_VERSION = "2022-11-28";
        private static final int PER_PAGE = 100;
        private static final int MAX_PAGES = 100;

        private final RestClient restClient;
        private final GitHubJwtGenerator jwtGenerator;
        private final HeimdallProperties properties;
        private final ObjectMapper objectMapper;

        private final Map<Long, CachedToken> tokenCache = new ConcurrentHashMap<>();

        // Temporary cache to prevent "bad_verification_code" if the frontend calls the
        // callback twice
        private final Map<String, String> usedCodes = new ConcurrentHashMap<>();

        private record CachedToken(String token, Instant expiresAt) {
                boolean isValid() {
                        return Instant.now().plusSeconds(300).isBefore(expiresAt);
                }
        }

        @org.springframework.beans.factory.annotation.Autowired
        public GitHubApiClient(
                        RestClient.Builder restClientBuilder,
                        GitHubJwtGenerator jwtGenerator,
                        HeimdallProperties properties,
                        ObjectMapper objectMapper) {

                org.springframework.http.client.SimpleClientHttpRequestFactory requestFactory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
                requestFactory.setConnectTimeout(10_000);
                requestFactory.setReadTimeout(10_000);
                this.restClient = restClientBuilder.requestFactory(requestFactory).build();
                this.jwtGenerator = jwtGenerator;
                this.properties = properties;
                this.objectMapper = objectMapper;
        }

        GitHubApiClient(
                        RestClient restClient,
                        GitHubJwtGenerator jwtGenerator,
                        HeimdallProperties properties,
                        ObjectMapper objectMapper) {
                this.restClient = restClient;
                this.jwtGenerator = jwtGenerator;
                this.properties = properties;
                this.objectMapper = objectMapper;
        }

        // =========================================================
        // INSTALLATION AUTHENTICATION
        // =========================================================

        public String getInstallationToken(long installationId) {
                CachedToken cached = tokenCache.get(installationId);
                if (cached != null && cached.isValid()) {
                        return cached.token();
                }

                String jwt = jwtGenerator.createJwt();
                String url = properties.getGithub().getApiBaseUrl() + "/app/installations/" + installationId
                                + "/access_tokens";

                log.info("Requesting installation token for installationId={}", installationId);

                try {
                        String responseBody = restClient.post()
                                        .uri(url)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .retrieve()
                                        .onStatus(HttpStatusCode::isError, (request, response) -> {
                                                int code = response.getStatusCode().value();
                                                if (code == 403 || code == 429) {
                                                        String resetHeader = response.getHeaders()
                                                                        .getFirst("x-ratelimit-reset");
                                                        long resetEpoch = resetHeader != null
                                                                        ? Long.parseLong(resetHeader)
                                                                        : 0;
                                                        throw new GitHubRateLimitException(
                                                                        "GitHub rate limit reached during token request",
                                                                        resetEpoch);
                                                }
                                                throw new GitHubApiException(
                                                                "Failed to retrieve installation token: HTTP " + code,
                                                                code);
                                        })
                                        .body(String.class);

                        JsonNode root = objectMapper.readTree(responseBody);
                        String token = root.path("token").asText();
                        String expiresAtText = root.path("expires_at").asText();

                        if (token == null || token.isBlank()) {
                                throw new GitHubApiException("GitHub response did not contain an access token");
                        }

                        Instant expiresAt = expiresAtText != null && !expiresAtText.isBlank()
                                        ? Instant.parse(expiresAtText)
                                        : Instant.now().plusSeconds(3600);

                        tokenCache.put(installationId, new CachedToken(token, expiresAt));
                        return token;

                } catch (GitHubApiException ex) {
                        throw ex;
                } catch (Exception ex) {
                        log.error("Failed to obtain installation token for {}: {}", installationId, ex.getMessage());
                        throw new GitHubApiException(
                                        "Error contacting GitHub API for installation token: " + ex.getMessage(), ex);
                }
        }

        // =========================================================
        // PHASE 4.1 - GITHUB APP INSTALLATIONS
        // =========================================================

        public List<JsonNode> listAppInstallations() {
                String jwt = jwtGenerator.createJwt();
                String url = properties.getGithub().getApiBaseUrl() + "/app/installations";
                log.info("Fetching GitHub App installations");
                return fetchPagedArray(url, jwt, true, "GitHub App installations");
        }

        public String exchangeUserAuthorizationCode(String code) {
                // Return cached token if the frontend accidentally double-fires the callback
                if (usedCodes.containsKey(code)) {
                        return usedCodes.get(code);
                }

                var github = properties.getGithub();
                if (github.getClientId() == null || github.getClientId().isBlank()
                                || github.getClientSecret() == null || github.getClientSecret().isBlank()) {
                        throw new IllegalStateException("GitHub App client ID and client secret must be configured");
                }

                org.springframework.util.LinkedMultiValueMap<String, String> form = new org.springframework.util.LinkedMultiValueMap<>();
                form.add("client_id", github.getClientId());
                form.add("client_secret", github.getClientSecret());
                form.add("code", code);

                JsonNode response = restClient.post()
                                .uri("https://github.com/login/oauth/access_token")
                                .contentType(org.springframework.http.MediaType.APPLICATION_FORM_URLENCODED)
                                .accept(org.springframework.http.MediaType.APPLICATION_JSON)
                                .body(form)
                                .retrieve().body(JsonNode.class);

                String token = response == null ? null : response.path("access_token").asText(null);
                if (token == null || token.isBlank()) {
                        throw new GitHubApiException("GitHub user authorization did not return an access token");
                }

                usedCodes.put(code, token);
                return token;
        }

        public List<JsonNode> listUserInstallations(String userToken) {
                List<JsonNode> result = new ArrayList<>();
                for (int page = 1; page <= MAX_PAGES; page++) {
                        JsonNode root = restClient.get()
                                        .uri(properties.getGithub().getApiBaseUrl() + "/user/installations?per_page="
                                                        + PER_PAGE + "&page=" + page)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .retrieve().body(JsonNode.class);
                        JsonNode installations = root == null ? null : root.path("installations");
                        if (installations == null || !installations.isArray()) {
                                throw new GitHubApiException("GitHub user installations response was invalid");
                        }
                        installations.forEach(result::add);
                        if (installations.size() < PER_PAGE)
                                break;
                }
                return result;
        }

        // =========================================================
        // PHASE 4.1 - INSTALLATION REPOSITORIES
        // =========================================================

        public List<JsonNode> listInstallationRepositories(long installationId) {
                String token = getInstallationToken(installationId);
                String url = properties.getGithub().getApiBaseUrl() + "/installation/repositories";
                log.info("Fetching repositories for installationId={}", installationId);

                List<JsonNode> repositories = new ArrayList<>();
                for (int page = 1; page <= MAX_PAGES; page++) {
                        String pagedUrl = url + "?per_page=" + PER_PAGE + "&page=" + page;
                        JsonNode root = getJson(pagedUrl, token, false, "installation repositories");
                        JsonNode repositoryArray = root.path("repositories");

                        if (!repositoryArray.isArray()) {
                                throw new GitHubApiException("Invalid GitHub response: repositories array missing");
                        }
                        if (repositoryArray.isEmpty()) {
                                break;
                        }
                        repositoryArray.forEach(repositories::add);
                        if (repositoryArray.size() < PER_PAGE) {
                                break;
                        }
                        if (page == MAX_PAGES) {
                                log.warn("Repository pagination reached maximum page limit for installation {}",
                                                installationId);
                        }
                }
                return repositories;
        }

        // =========================================================
        // PHASE 4.1 - PULL REQUEST BROWSING
        // =========================================================

        public List<JsonNode> listPullRequests(String owner, String repo, long installationId) {
                validateRepositoryCoordinates(owner, repo);
                String token = getInstallationToken(installationId);
                String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo
                                + "/pulls?state=open";
                log.info("Fetching open pull requests for {}/{}", owner, repo);
                return fetchPagedArray(url, token, false, "pull requests");
        }

        // =========================================================
        // SHARED GITHUB API HELPERS
        // =========================================================

        private List<JsonNode> fetchPagedArray(String baseUrl, String token, boolean appJwt, String operation) {
                List<JsonNode> results = new ArrayList<>();
                for (int page = 1; page <= MAX_PAGES; page++) {
                        String separator = baseUrl.contains("?") ? "&" : "?";
                        String url = baseUrl + separator + "per_page=" + PER_PAGE + "&page=" + page;
                        JsonNode root = getJson(url, token, appJwt, operation);

                        if (!root.isArray()) {
                                throw new GitHubApiException(
                                                "Invalid GitHub response: expected JSON array for " + operation);
                        }
                        if (root.isEmpty()) {
                                break;
                        }
                        root.forEach(results::add);
                        if (root.size() < PER_PAGE) {
                                break;
                        }
                        if (page == MAX_PAGES) {
                                log.warn("Pagination reached maximum page limit for {}", operation);
                        }
                }
                return results;
        }

        private JsonNode getJson(String url, String token, boolean appJwt, String operation) {
                String authorization = "Bearer " + token;
                try {
                        String responseBody = restClient.get()
                                        .uri(url)
                                        .header(HttpHeaders.AUTHORIZATION, authorization)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .retrieve()
                                        .onStatus(HttpStatusCode::isError, (request, response) -> {
                                                int code = response.getStatusCode().value();
                                                if (code == 401) {
                                                        throw new GitHubApiException(
                                                                        "GitHub authentication failed during "
                                                                                        + operation,
                                                                        401);
                                                }
                                                if (code == 403 || code == 429) {
                                                        String resetHeader = response.getHeaders()
                                                                        .getFirst("x-ratelimit-reset");
                                                        long resetEpoch = resetHeader != null
                                                                        ? Long.parseLong(resetHeader)
                                                                        : 0;
                                                        throw new GitHubRateLimitException(
                                                                        "GitHub rate limit or permission restriction during "
                                                                                        + operation,
                                                                        resetEpoch);
                                                }
                                                throw new GitHubApiException("GitHub API request failed during "
                                                                + operation + ": HTTP " + code, code);
                                        })
                                        .body(String.class);
                        return objectMapper.readTree(responseBody);
                } catch (GitHubApiException ex) {
                        throw ex;
                } catch (Exception ex) {
                        log.error("GitHub API error during {}: {}", operation, ex.getMessage());
                        throw new GitHubApiException("Failed to retrieve " + operation + ": " + ex.getMessage(), ex);
                }
        }

        private void validateRepositoryCoordinates(String owner, String repo) {
                if (owner == null || owner.isBlank() || repo == null || repo.isBlank()) {
                        throw new IllegalArgumentException("Repository owner and name are required");
                }
                if (owner.contains("/") || repo.contains("/")) {
                        throw new IllegalArgumentException("Invalid repository owner or name");
                }
        }

        // =========================================================
        // EXISTING PULL REQUEST DIFF RETRIEVAL
        // =========================================================

        public DiffResult getPullRequestDiff(String owner, String repo, int prNumber, long installationId) {
                int maxRetries = properties.getGithub().getMaxRetries();
                int attempts = 0;
                Exception lastException = null;

                while (attempts <= maxRetries) {
                        attempts++;
                        try {
                                String token = getInstallationToken(installationId);
                                String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo
                                                + "/pulls/" + prNumber;
                                log.info("Fetching diff for {}/{} PR #{} (attempt {}/{})", owner, repo, prNumber,
                                                attempts, maxRetries + 1);

                                byte[] diffBytes = restClient.get()
                                                .uri(url)
                                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                                .header(HttpHeaders.ACCEPT, "application/vnd.github.v3.diff")
                                                .retrieve()
                                                .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                                                        int code = response.getStatusCode().value();
                                                        if (code == 401) {
                                                                tokenCache.remove(installationId);
                                                                throw new GitHubApiException(
                                                                                "GitHub API reported unauthorized",
                                                                                401);
                                                        }
                                                        if (code == 404) {
                                                                throw new GitHubApiException(
                                                                                "Pull request not found: " + owner + "/"
                                                                                                + repo + "#" + prNumber,
                                                                                404);
                                                        }
                                                        if (code == 403 || code == 429) {
                                                                String resetHeader = response.getHeaders()
                                                                                .getFirst("x-ratelimit-reset");
                                                                long resetEpoch = resetHeader != null
                                                                                ? Long.parseLong(resetHeader)
                                                                                : 0;
                                                                throw new GitHubRateLimitException(
                                                                                "GitHub rate limit exceeded fetching diff",
                                                                                resetEpoch);
                                                        }
                                                        throw new GitHubApiException(
                                                                        "GitHub client error fetching diff: HTTP "
                                                                                        + code,
                                                                        code);
                                                })
                                                .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                                                        throw new GitHubApiException(
                                                                        "GitHub server error fetching diff: HTTP "
                                                                                        + response.getStatusCode()
                                                                                                        .value(),
                                                                        response.getStatusCode().value());
                                                })
                                                .body(byte[].class);

                                if (diffBytes == null || diffBytes.length == 0) {
                                        return new DiffResult("", 0, false);
                                }

                                int maxDiffBytes = properties.getGithub().getMaxDiffBytes();
                                int originalSize = diffBytes.length;
                                boolean truncated = false;

                                if (originalSize > maxDiffBytes) {
                                        log.warn("Pull request diff ({} bytes) exceeds configured limit ({} bytes); truncating",
                                                        originalSize, maxDiffBytes);
                                        byte[] truncatedBytes = new byte[maxDiffBytes];
                                        System.arraycopy(diffBytes, 0, truncatedBytes, 0, maxDiffBytes);
                                        diffBytes = truncatedBytes;
                                        truncated = true;
                                }

                                String diffContent = new String(diffBytes, StandardCharsets.UTF_8);
                                return new DiffResult(diffContent, originalSize, truncated);

                        } catch (GitHubRateLimitException ex) {
                                throw ex;
                        } catch (GitHubApiException ex) {
                                if (ex.getStatusCode() == 404 || ex.getStatusCode() == 401) {
                                        throw ex;
                                }
                                lastException = ex;
                        } catch (Exception ex) {
                                lastException = ex;
                        }

                        if (attempts <= maxRetries) {
                                long backoffMs = (long) Math.pow(2, attempts) * 100;
                                log.warn("GitHub API transient failure, retrying in {}ms: {}", backoffMs,
                                                lastException.getMessage());
                                try {
                                        Thread.sleep(backoffMs);
                                } catch (InterruptedException ie) {
                                        Thread.currentThread().interrupt();
                                        throw new GitHubApiException("Interrupted during GitHub API retry backoff", ie);
                                }
                        }
                }
                throw new GitHubApiException("Failed to retrieve pull request diff after " + attempts + " attempts",
                                lastException);
        }

        // =========================================================
        // EXISTING PULL REQUEST CHANGED FILES
        // =========================================================

        public List<GitHubPullRequestFile> getPullRequestFiles(String owner, String repo, int prNumber,
                        long installationId) {
                String token = getInstallationToken(installationId);
                List<GitHubPullRequestFile> allFiles = new ArrayList<>();
                int page = 1;
                int perPage = 100;

                while (true) {
                        String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo + "/pulls/"
                                        + prNumber + "/files?per_page=" + perPage + "&page=" + page;
                        log.info("Fetching changed files for {}/{} PR #{} (page {})", owner, repo, prNumber, page);

                        String responseJson = restClient.get()
                                        .uri(url)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .retrieve()
                                        .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                                                int code = response.getStatusCode().value();
                                                if (code == 401) {
                                                        tokenCache.remove(installationId);
                                                        throw new GitHubApiException("GitHub API reported unauthorized",
                                                                        401);
                                                }
                                                if (code == 403 || code == 429) {
                                                        String resetHeader = response.getHeaders()
                                                                        .getFirst("x-ratelimit-reset");
                                                        long resetEpoch = resetHeader != null
                                                                        ? Long.parseLong(resetHeader)
                                                                        : 0;
                                                        throw new GitHubRateLimitException(
                                                                        "GitHub rate limit exceeded fetching files",
                                                                        resetEpoch);
                                                }
                                                throw new GitHubApiException(
                                                                "Failed to retrieve pull request files: HTTP " + code,
                                                                code);
                                        })
                                        .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                                                throw new GitHubApiException(
                                                                "GitHub server error fetching files: HTTP "
                                                                                + response.getStatusCode().value(),
                                                                response.getStatusCode().value());
                                        })
                                        .body(String.class);

                        try {
                                List<GitHubPullRequestFile> pageFiles = objectMapper.readValue(responseJson,
                                                new TypeReference<List<GitHubPullRequestFile>>() {
                                                });
                                if (pageFiles == null || pageFiles.isEmpty()) {
                                        break;
                                }
                                allFiles.addAll(pageFiles);
                                if (pageFiles.size() < perPage) {
                                        break;
                                }
                                page++;
                        } catch (Exception ex) {
                                log.error("Failed to parse changed files JSON for PR #{}: {}", prNumber,
                                                ex.getMessage());
                                throw new GitHubApiException("Failed to parse PR changed files: " + ex.getMessage(),
                                                ex);
                        }
                }
                return allFiles;
        }

        // =========================================================
        // REPOSITORY TREE RETRIEVAL
        // =========================================================

        public List<JsonNode> getRepositoryTree(String owner, String repo, String branch, long installationId) {
                validateRepositoryCoordinates(owner, repo);
                String token = getInstallationToken(installationId);
                String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo
                                + "/git/trees/" + branch + "?recursive=1";
                log.info("Fetching repository tree for {}/{} at ref {}", owner, repo, branch);

                JsonNode root = getJson(url, token, false, "repository tree");
                JsonNode treeArray = root.path("tree");
                if (!treeArray.isArray()) {
                        log.warn("GitHub repository tree response for {}/{} had no tree array", owner, repo);
                        return List.of();
                }

                List<JsonNode> entries = new ArrayList<>();
                for (JsonNode node : treeArray) {
                        if (!"tree".equals(node.path("type").asText())) {
                                entries.add(node);
                        }
                }
                return entries;
        }

        // =========================================================
        // EXISTING FILE CONTENT RETRIEVAL
        // =========================================================

        public String getFileContentAtCommit(String owner, String repo, String path, String commitSha,
                        long installationId) {
                String token = getInstallationToken(installationId);
                String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo + "/contents/"
                                + path + "?ref=" + commitSha;
                log.info("Fetching raw file content for {}/{} at {} (commit {})", owner, repo, path, commitSha);

                try {
                        String responseJson = restClient.get()
                                        .uri(url)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .retrieve()
                                        .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                                                int code = response.getStatusCode().value();
                                                if (code == 404) {
                                                        throw new GitHubApiException("File not found at commit "
                                                                        + commitSha + ": " + path, 404);
                                                }
                                                if (code == 403 || code == 429) {
                                                        String resetHeader = response.getHeaders()
                                                                        .getFirst("x-ratelimit-reset");
                                                        long resetEpoch = resetHeader != null
                                                                        ? Long.parseLong(resetHeader)
                                                                        : 0;
                                                        throw new GitHubRateLimitException(
                                                                        "GitHub rate limit exceeded fetching file content",
                                                                        resetEpoch);
                                                }
                                                throw new GitHubApiException(
                                                                "Failed to fetch file content: HTTP " + code, code);
                                        })
                                        .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                                                throw new GitHubApiException(
                                                                "GitHub server error fetching file content: HTTP "
                                                                                + response.getStatusCode().value(),
                                                                response.getStatusCode().value());
                                        })
                                        .body(String.class);

                        JsonNode root = objectMapper.readTree(responseJson);
                        String encoding = root.path("encoding").asText("");
                        String content = root.path("content").asText("");

                        if ("base64".equalsIgnoreCase(encoding) && !content.isBlank()) {
                                String cleanBase64 = content.replaceAll("\\s+", "");
                                byte[] decoded = Base64.getDecoder().decode(cleanBase64);
                                return new String(decoded, StandardCharsets.UTF_8);
                        }
                        return content;
                } catch (GitHubApiException ex) {
                        throw ex;
                } catch (Exception ex) {
                        log.error("Error fetching file content for {}/{}/{}: {}", owner, repo, path, ex.getMessage());
                        throw new GitHubApiException("Error fetching file content: " + ex.getMessage(), ex);
                }
        }

        // =========================================================
        // PHASE 5 - PULL REQUEST INLINE REVIEW COMMENTS
        // =========================================================

        public void postReviewComment(String owner, String repo, int prNumber, String commitId,
                        String path, int line, String body, long installationId) {
                validateRepositoryCoordinates(owner, repo);
                String token = getInstallationToken(installationId);
                String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo
                                + "/pulls/" + prNumber + "/comments";

                Map<String, Object> payload = Map.of(
                                "body", body,
                                "commit_id", commitId,
                                "path", path,
                                "line", Math.max(1, line),
                                "side", "RIGHT");

                log.info("Posting inline review comment on {}/{} PR #{} ({}:{})", owner, repo, prNumber, path, line);

                try {
                        restClient.post()
                                        .uri(url)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                        .body(payload)
                                        .retrieve()
                                        .onStatus(HttpStatusCode::isError, (request, response) -> {
                                                int code = response.getStatusCode().value();
                                                if (code == 401) {
                                                        tokenCache.remove(installationId);
                                                        throw new GitHubApiException(
                                                                        "GitHub API reported unauthorized",
                                                                        401);
                                                }
                                                if (code == 403 || code == 429) {
                                                        String resetHeader = response.getHeaders()
                                                                        .getFirst("x-ratelimit-reset");
                                                        long resetEpoch = resetHeader != null
                                                                        ? Long.parseLong(resetHeader)
                                                                        : 0;
                                                        throw new GitHubRateLimitException(
                                                                        "GitHub rate limit exceeded posting review comment",
                                                                        resetEpoch);
                                                }
                                                throw new GitHubApiException(
                                                                "Failed to post review comment: HTTP " + code,
                                                                code);
                                        })
                                        .toBodilessEntity();
                } catch (GitHubApiException ex) {
                        throw ex;
                } catch (Exception ex) {
                        log.error("Failed to post review comment on {}/{} PR #{}: {}", owner, repo, prNumber,
                                        ex.getMessage());
                        throw new GitHubApiException("Failed to post review comment: " + ex.getMessage(), ex);
                }
        }

        public void postCheckRun(String owner, String repo, String headSha, String conclusion,
                        String title, String summary, long installationId) {
                validateRepositoryCoordinates(owner, repo);
                String token = getInstallationToken(installationId);
                String url = properties.getGithub().getApiBaseUrl() + "/repos/" + owner + "/" + repo
                                + "/check-runs";

                Map<String, Object> payload = Map.of(
                                "name", "HEIMDALL Review",
                                "head_sha", headSha,
                                "status", "completed",
                                "conclusion", conclusion,
                                "output", Map.of(
                                                "title", title,
                                                "summary", summary));

                log.info("Posting GitHub check run on {}/{} for SHA {} (conclusion={})", owner, repo, headSha,
                                conclusion);

                try {
                        restClient.post()
                                        .uri(url)
                                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                                        .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
                                        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                                        .body(payload)
                                        .retrieve()
                                        .onStatus(HttpStatusCode::isError, (request, response) -> {
                                                int code = response.getStatusCode().value();
                                                if (code == 401) {
                                                        tokenCache.remove(installationId);
                                                        throw new GitHubApiException(
                                                                        "GitHub API reported unauthorized",
                                                                        401);
                                                }
                                                if (code == 403 || code == 429) {
                                                        String resetHeader = response.getHeaders()
                                                                        .getFirst("x-ratelimit-reset");
                                                        long resetEpoch = resetHeader != null
                                                                        ? Long.parseLong(resetHeader)
                                                                        : 0;
                                                        throw new GitHubRateLimitException(
                                                                        "GitHub rate limit exceeded posting check run",
                                                                        resetEpoch);
                                                }
                                                throw new GitHubApiException(
                                                                "Failed to post check run: HTTP " + code,
                                                                code);
                                        })
                                        .toBodilessEntity();
                } catch (GitHubApiException ex) {
                        throw ex;
                } catch (Exception ex) {
                        log.error("Failed to post check run on {}/{} for SHA {}: {}", owner, repo, headSha,
                                        ex.getMessage());
                        throw new GitHubApiException("Failed to post check run: " + ex.getMessage(), ex);
                }
        }

        // =========================================================
        // CACHE MANAGEMENT
        // =========================================================

        public void clearCache() {
                tokenCache.clear();
                usedCodes.clear();
        }
}