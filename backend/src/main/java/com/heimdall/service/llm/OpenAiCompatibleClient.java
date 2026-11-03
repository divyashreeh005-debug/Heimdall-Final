package com.heimdall.service.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.heimdall.config.HeimdallProperties;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class OpenAiCompatibleClient implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleClient.class);

    private final HeimdallProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public OpenAiCompatibleClient(HeimdallProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build());
    }

    public OpenAiCompatibleClient(HeimdallProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Override
    public CompletableFuture<String> chatCompletion(String systemPrompt, String userPrompt) {
        HeimdallProperties.LlmConfig config = properties.getLlm();
        String endpoint = config.getBaseUrl().replaceAll("/+$", "") + "/chat/completions";

        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("model", config.getModel());
            root.put("temperature", config.getTemperature());
            root.put("max_tokens", config.getMaxTokens());
            root.put("stream", false);

            ArrayNode messages = root.putArray("messages");
            if (systemPrompt != null && !systemPrompt.isBlank()) {
                ObjectNode sysMsg = messages.addObject();
                sysMsg.put("role", "system");
                sysMsg.put("content", systemPrompt);
            }

            ObjectNode usrMsg = messages.addObject();
            usrMsg.put("role", "user");
            usrMsg.put("content", userPrompt);

            String requestBody = objectMapper.writeValueAsString(root);

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(endpoint))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(config.getTimeoutSeconds()))
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody));

            if (config.getApiKey() != null && !config.getApiKey().isBlank()) {
                reqBuilder.header("Authorization", "Bearer " + config.getApiKey().trim());
            }

            HttpRequest request = reqBuilder.build();
            long startNanos = System.nanoTime();

            return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                    .handle((response, throwable) -> {
                        long durationMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();

                        if (throwable != null) {
                            String errorMsg = "Inference request to " + endpoint + " failed: " + throwable.getMessage();
                            log.error("{} (duration={}ms)", errorMsg, durationMs);
                            throw new LlmException(errorMsg, throwable);
                        }

                        int statusCode = response.statusCode();
                        if (statusCode < 200 || statusCode >= 300) {
                            String err = "Inference server returned HTTP " + statusCode + " from " + endpoint;
                            log.error("{} (body={})", err, sanitizeBody(response.body()));
                            throw new LlmException(err + ": " + sanitizeBody(response.body()));
                        }

                        try {
                            JsonNode respJson = objectMapper.readTree(response.body());
                            JsonNode choices = respJson.path("choices");
                            if (choices.isMissingNode() || !choices.isArray() || choices.isEmpty()) {
                                throw new LlmException("Inference response missing 'choices' array: " + response.body());
                            }
                            JsonNode contentNode = choices.get(0).path("message").path("content");
                            if (contentNode.isMissingNode() || contentNode.isNull()) {
                                throw new LlmException("Inference response message content is null or missing");
                            }

                            String content = contentNode.asText();
                            log.info("Received inference response from {} (model={}, duration={}ms, length={})",
                                    endpoint, config.getModel(), durationMs, content.length());
                            return extractJson(content);
                        } catch (LlmException lex) {
                            throw lex;
                        } catch (Exception ex) {
                            throw new LlmException("Failed to parse inference response JSON: " + ex.getMessage(), ex);
                        }
                    });
        } catch (Exception ex) {
            return CompletableFuture.failedFuture(new LlmException("Failed to construct LLM request: " + ex.getMessage(), ex));
        }
    }

    @Override
    public boolean isAvailable() {
        try {
            String modelsEndpoint = properties.getLlm().getBaseUrl().replaceAll("/+$", "") + "/models";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(modelsEndpoint))
                    .timeout(Duration.ofSeconds(1))
                    .GET()
                    .build();

            HttpResponse<Void> resp = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            return false;
        }
    }

    public static String extractJson(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        // Strip markdown ```json ... ``` blocks
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            int lastBackticks = trimmed.lastIndexOf("```");
            if (firstNewline != -1 && lastBackticks > firstNewline) {
                return trimmed.substring(firstNewline + 1, lastBackticks).trim();
            }
        }
        return trimmed;
    }

    private String sanitizeBody(String body) {
        if (body == null) {
            return "";
        }
        String truncated = body.length() > 500 ? body.substring(0, 500) + "... [truncated]" : body;
        return truncated.replaceAll("(?i)(ghp_[a-zA-Z0-9]{36}|bearer\\s+[a-zA-Z0-9._-]+)", "[REDACTED]");
    }
}
