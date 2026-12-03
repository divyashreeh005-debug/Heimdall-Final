package com.heimdall.service.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.config.HeimdallProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GitHubApiClientTest {

    private MockRestServiceServer mockServer;
    private GitHubJwtGenerator jwtGenerator;
    private HeimdallProperties properties;
    private GitHubApiClient apiClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();

        jwtGenerator = mock(GitHubJwtGenerator.class);
        when(jwtGenerator.createJwt()).thenReturn("mock.app.jwt");

        properties = new HeimdallProperties();
        properties.getGithub().setApiBaseUrl("https://api.github.test");
        properties.getGithub().setMaxDiffBytes(100);
        properties.getGithub().setMaxRetries(1);

        apiClient = new GitHubApiClient(builder.build(), jwtGenerator, properties, new ObjectMapper());
    }

    @Test
    void retrievesAndCachesInstallationToken() {
        mockServer.expect(requestTo("https://api.github.test/app/installations/12345/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer mock.app.jwt"))
                .andExpect(header(HttpHeaders.ACCEPT, "application/vnd.github+json"))
                .andRespond(withSuccess("""
                        {
                          "token": "ghs_test_token_123456",
                          "expires_at": "2099-01-01T00:00:00Z"
                        }
                        """, MediaType.APPLICATION_JSON));

        String token = apiClient.getInstallationToken(12345L);
        assertThat(token).isEqualTo("ghs_test_token_123456");

        // Second call should reuse cached token without hitting mockServer again
        String cachedToken = apiClient.getInstallationToken(12345L);
        assertThat(cachedToken).isEqualTo("ghs_test_token_123456");

        mockServer.verify();
    }

    @Test
    void fetchesPullRequestDiffSuccessfully() {
        mockServer.expect(requestTo("https://api.github.test/app/installations/12345/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"token\": \"ghs_tok\", \"expires_at\": \"2099-01-01T00:00:00Z\"}", MediaType.APPLICATION_JSON));

        String diffBody = "diff --git a/file.txt b/file.txt\n+hello world\n";

        mockServer.expect(requestTo("https://api.github.test/repos/owner/repo/pulls/10"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ghs_tok"))
                .andExpect(header(HttpHeaders.ACCEPT, "application/vnd.github.v3.diff"))
                .andRespond(withSuccess(diffBody, MediaType.parseMediaType("application/vnd.github.v3.diff")));

        DiffResult result = apiClient.getPullRequestDiff("owner", "repo", 10, 12345L);

        assertThat(result.content()).isEqualTo(diffBody);
        assertThat(result.sizeBytes()).isEqualTo(diffBody.getBytes().length);
        assertThat(result.truncated()).isFalse();

        mockServer.verify();
    }

    @Test
    void truncatesDiffWhenExceedingMaxDiffBytes() {
        properties.getGithub().setMaxDiffBytes(20);

        mockServer.expect(requestTo("https://api.github.test/app/installations/12345/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"token\": \"ghs_tok\", \"expires_at\": \"2099-01-01T00:00:00Z\"}", MediaType.APPLICATION_JSON));

        String largeDiff = "diff --git a/large.txt b/large.txt\n+very long content exceeding twenty bytes limit\n";

        mockServer.expect(requestTo("https://api.github.test/repos/owner/repo/pulls/10"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(largeDiff, MediaType.parseMediaType("application/vnd.github.v3.diff")));

        DiffResult result = apiClient.getPullRequestDiff("owner", "repo", 10, 12345L);

        assertThat(result.truncated()).isTrue();
        assertThat(result.sizeBytes()).isEqualTo(largeDiff.getBytes().length);
        assertThat(result.content().getBytes().length).isEqualTo(20);

        mockServer.verify();
    }

    @Test
    void handles404NotFoundGracefully() {
        mockServer.expect(requestTo("https://api.github.test/app/installations/12345/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"token\": \"ghs_tok\", \"expires_at\": \"2099-01-01T00:00:00Z\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.github.test/repos/owner/repo/pulls/999"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> apiClient.getPullRequestDiff("owner", "repo", 999, 12345L))
                .isInstanceOf(GitHubApiException.class)
                .hasMessageContaining("Pull request not found")
                .matches(ex -> ((GitHubApiException) ex).getStatusCode() == 404);

        mockServer.verify();
    }

    @Test
    void handlesRateLimit429WithResetTimestamp() {
        mockServer.expect(requestTo("https://api.github.test/app/installations/12345/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .header("x-ratelimit-reset", "1767225600"));

        assertThatThrownBy(() -> apiClient.getInstallationToken(12345L))
                .isInstanceOf(GitHubRateLimitException.class)
                .hasMessageContaining("rate limit reached")
                .matches(ex -> ((GitHubRateLimitException) ex).getResetTimestampEpochSeconds() == 1767225600L);

        mockServer.verify();
    }

    @Test
    void fetchesRepositoryTreeExcludingDirectories() {
        mockServer.expect(requestTo("https://api.github.test/app/installations/12345/access_tokens"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"token\": \"ghs_tok\", \"expires_at\": \"2099-01-01T00:00:00Z\"}", MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("https://api.github.test/repos/owner/repo/git/trees/head123?recursive=1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ghs_tok"))
                .andRespond(withSuccess("""
                        {
                          "sha": "head123",
                          "tree": [
                            { "path": "src", "type": "tree" },
                            { "path": "src/main.py", "type": "blob" },
                            { "path": "src/utils.py", "type": "blob" }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        var nodes = apiClient.getRepositoryTree("owner", "repo", "head123", 12345L);

        assertThat(nodes).hasSize(2);
        assertThat(nodes.get(0).path("path").asText()).isEqualTo("src/main.py");
        assertThat(nodes.get(1).path("path").asText()).isEqualTo("src/utils.py");

        mockServer.verify();
    }
}
