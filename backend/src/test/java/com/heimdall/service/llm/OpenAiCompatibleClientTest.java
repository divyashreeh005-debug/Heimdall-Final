package com.heimdall.service.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.config.HeimdallProperties;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

class OpenAiCompatibleClientTest {

    private HeimdallProperties properties;
    private ObjectMapper objectMapper;
    private HttpClient mockHttpClient;
    private HttpResponse<String> mockResponse;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        properties = new HeimdallProperties();
        properties.getLlm().setBaseUrl("http://localhost:1234/v1");
        properties.getLlm().setModel("test-model");
        properties.getLlm().setTimeoutSeconds(10);
        properties.getLlm().setApiKey("test-api-key");

        objectMapper = new ObjectMapper();
        mockHttpClient = Mockito.mock(HttpClient.class);
        mockResponse = Mockito.mock(HttpResponse.class);
    }

    @Test
    void chatCompletionParsesSuccessfulResponse() {
        String jsonPayload = """
                {
                  "choices": [
                    {
                      "message": {
                        "role": "assistant",
                        "content": "{\\"findings\\": []}"
                      }
                    }
                  ]
                }
                """;

        when(mockResponse.statusCode()).thenReturn(200);
        when(mockResponse.body()).thenReturn(jsonPayload);
        doReturn(CompletableFuture.completedFuture(mockResponse))
                .when(mockHttpClient).sendAsync(any(HttpRequest.class), any());

        OpenAiCompatibleClient client = new OpenAiCompatibleClient(properties, objectMapper, mockHttpClient);
        String result = client.chatCompletion("System instruction", "User query").join();

        assertThat(result).isEqualTo("{\"findings\": []}");
    }

    @Test
    void chatCompletionStripsMarkdownCodeFences() {
        String markdownWrapped = "```json\n{\"findings\": [{\"title\": \"Bug\"}]}\n```";
        String extracted = OpenAiCompatibleClient.extractJson(markdownWrapped);
        assertThat(extracted).isEqualTo("{\"findings\": [{\"title\": \"Bug\"}]}");
    }

    @Test
    void chatCompletionHandlesHttpErrorResponse() {
        when(mockResponse.statusCode()).thenReturn(500);
        when(mockResponse.body()).thenReturn("Internal Server Error with ghp_1234567890abcdefghijklmnopqrstuvwxyz");
        doReturn(CompletableFuture.completedFuture(mockResponse))
                .when(mockHttpClient).sendAsync(any(HttpRequest.class), any());

        OpenAiCompatibleClient client = new OpenAiCompatibleClient(properties, objectMapper, mockHttpClient);

        assertThatThrownBy(() -> client.chatCompletion("System", "User").join())
                .hasCauseInstanceOf(LlmException.class)
                .hasMessageContaining("HTTP 500")
                .hasMessageNotContaining("ghp_1234567890abcdefghijklmnopqrstuvwxyz")
                .hasMessageContaining("[REDACTED]");
    }

    @Test
    void chatCompletionHandlesNetworkFailureGracefully() {
        when(mockHttpClient.sendAsync(any(HttpRequest.class), any()))
                .thenReturn(CompletableFuture.failedFuture(new IOException("Connection refused")));

        OpenAiCompatibleClient client = new OpenAiCompatibleClient(properties, objectMapper, mockHttpClient);

        assertThatThrownBy(() -> client.chatCompletion("System", "User").join())
                .hasCauseInstanceOf(LlmException.class)
                .hasMessageContaining("Connection refused");
    }

    @Test
    void isAvailableReturnsFalseWhenUnreachable() {
        properties.getLlm().setBaseUrl("http://127.0.0.1:1235/v1"); // Unbound port
        OpenAiCompatibleClient client = new OpenAiCompatibleClient(properties, objectMapper);
        assertThat(client.isAvailable()).isFalse();
    }
}
