package com.heimdall.service.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebhookPayloadParserTest {

    private WebhookPayloadParser parser;

    @BeforeEach
    void setUp() {
        parser = new WebhookPayloadParser(new ObjectMapper());
    }

    @Test
    void parsesValidPullRequestOpenedPayload() {
        String json = """
                {
                  "action": "opened",
                  "installation": { "id": 998877 },
                  "repository": {
                    "id": 123456,
                    "name": "heimdall",
                    "full_name": "heimdall-org/heimdall",
                    "default_branch": "main",
                    "owner": { "login": "heimdall-org" }
                  },
                  "pull_request": {
                    "id": 78910,
                    "number": 42,
                    "title": "Add secure webhook verification",
                    "state": "open",
                    "html_url": "https://github.com/heimdall-org/heimdall/pull/42",
                    "user": { "login": "octocat" },
                    "base": { "ref": "main", "sha": "base1234567890abcdef" },
                    "head": { "ref": "feature/webhooks", "sha": "headabcdef1234567890" }
                  }
                }
                """;

        WebhookEventDto event = parser.parsePullRequestPayload(json.getBytes(StandardCharsets.UTF_8));

        assertThat(event.action()).isEqualTo("opened");
        assertThat(event.installationId()).isEqualTo(998877L);
        assertThat(event.repo().id()).isEqualTo(123456L);
        assertThat(event.repo().fullName()).isEqualTo("heimdall-org/heimdall");
        assertThat(event.repo().owner()).isEqualTo("heimdall-org");
        assertThat(event.repo().name()).isEqualTo("heimdall");
        assertThat(event.repo().defaultBranch()).isEqualTo("main");

        assertThat(event.pullRequest().id()).isEqualTo(78910L);
        assertThat(event.pullRequest().number()).isEqualTo(42);
        assertThat(event.pullRequest().title()).isEqualTo("Add secure webhook verification");
        assertThat(event.pullRequest().authorLogin()).isEqualTo("octocat");
        assertThat(event.pullRequest().baseRef()).isEqualTo("main");
        assertThat(event.pullRequest().baseSha()).isEqualTo("base1234567890abcdef");
        assertThat(event.pullRequest().headRef()).isEqualTo("feature/webhooks");
        assertThat(event.pullRequest().headSha()).isEqualTo("headabcdef1234567890");
        assertThat(event.pullRequest().htmlUrl()).isEqualTo("https://github.com/heimdall-org/heimdall/pull/42");
    }

    @Test
    void rejectsEmptyOrNullPayload() {
        assertThatThrownBy(() -> parser.parsePullRequestPayload(null))
                .isInstanceOf(MalformedPayloadException.class)
                .hasMessageContaining("empty");

        assertThatThrownBy(() -> parser.parsePullRequestPayload(new byte[0]))
                .isInstanceOf(MalformedPayloadException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void rejectsMalformedJson() {
        byte[] malformed = "{ \"action\": \"opened\", ".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> parser.parsePullRequestPayload(malformed))
                .isInstanceOf(MalformedPayloadException.class)
                .hasMessageContaining("Failed to parse JSON");
    }

    @Test
    void rejectsPayloadMissingRequiredFields() {
        String missingRepo = """
                {
                  "action": "opened",
                  "pull_request": { "id": 1, "number": 1, "head": { "sha": "123" } }
                }
                """;

        assertThatThrownBy(() -> parser.parsePullRequestPayload(missingRepo.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(MalformedPayloadException.class)
                .hasMessageContaining("missing 'repository'");

        String missingPr = """
                {
                  "action": "opened",
                  "repository": { "id": 1, "name": "r", "full_name": "o/r", "owner": { "login": "o" } }
                }
                """;

        assertThatThrownBy(() -> parser.parsePullRequestPayload(missingPr.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(MalformedPayloadException.class)
                .hasMessageContaining("missing 'pull_request'");
    }

    @Test
    void parsesInstallationEvent() {
        String json = """
                {
                  "action": "deleted",
                  "installation": {
                    "id": 554433,
                    "account": { "login": "test-org" }
                  }
                }
                """;

        var event = parser.parseInstallationPayload(json.getBytes(StandardCharsets.UTF_8));
        assertThat(event.action()).isEqualTo("deleted");
        assertThat(event.installationId()).isEqualTo(554433L);
        assertThat(event.accountLogin()).isEqualTo("test-org");
    }
}
