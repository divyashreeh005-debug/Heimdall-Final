package com.heimdall.config;

import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "heimdall")
public class HeimdallProperties {

    private String frontendUrl = "http://localhost:5173";
    private final Cors cors = new Cors();
    private final GitHub github = new GitHub();
    private final ContextEngine context = new ContextEngine();
    private final AgentConfig agent = new AgentConfig();
    private final LlmConfig llm = new LlmConfig();
    private final Security security = new Security();

    public String getFrontendUrl() { return frontendUrl; }
    public void setFrontendUrl(String frontendUrl) { this.frontendUrl = frontendUrl; }

    public Cors getCors() {
        return cors;
    }

    public GitHub getGithub() {
        return github;
    }

    public ContextEngine getContext() {
        return context;
    }

    public AgentConfig getAgent() {
        return agent;
    }

    public LlmConfig getLlm() {
        return llm;
    }

    public Security getSecurity() {
        return security;
    }

    public static class Security {
        private boolean devModeAllowed = false;
        private String apiSecretKey;

        public boolean isDevModeAllowed() {
            return devModeAllowed;
        }

        public void setDevModeAllowed(boolean devModeAllowed) {
            this.devModeAllowed = devModeAllowed;
        }

        public String getApiSecretKey() {
            return apiSecretKey;
        }

        public void setApiSecretKey(String apiSecretKey) {
            this.apiSecretKey = apiSecretKey;
        }
    }

    public static class Cors {
        @NotEmpty
        private List<String> allowedOrigins = List.of("http://localhost:5173");

        public List<String> getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(List<String> allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }
    }

    public static class GitHub {
        private String appId;
        private String privateKey;
        private String privateKeyPath;
        private String webhookSecret;
        private String clientId;
        private String clientSecret;
        private String appSlug;
        private String setupCallbackUrl;
        private String apiBaseUrl = "https://api.github.com";
        private int maxDiffBytes = 2 * 1024 * 1024; // 2 MB default safety limit
        private int maxRetries = 3;

        public String getAppId() {
            return appId;
        }

        public void setAppId(String appId) {
            this.appId = appId;
        }

        public String getPrivateKey() {
            return privateKey;
        }

        public void setPrivateKey(String privateKey) {
            this.privateKey = privateKey;
        }

        public String getPrivateKeyPath() {
            return privateKeyPath;
        }

        public void setPrivateKeyPath(String privateKeyPath) {
            this.privateKeyPath = privateKeyPath;
        }

        public String getWebhookSecret() {
            return webhookSecret;
        }

        public void setWebhookSecret(String webhookSecret) {
            this.webhookSecret = webhookSecret;
        }

        public String getClientId() { return clientId; }
        public void setClientId(String clientId) { this.clientId = clientId; }
        public String getClientSecret() { return clientSecret; }
        public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
        public String getAppSlug() { return appSlug; }
        public void setAppSlug(String appSlug) { this.appSlug = appSlug; }
        public String getSetupCallbackUrl() { return setupCallbackUrl; }
        public void setSetupCallbackUrl(String setupCallbackUrl) { this.setupCallbackUrl = setupCallbackUrl; }

        public String getApiBaseUrl() {
            return apiBaseUrl;
        }

        public void setApiBaseUrl(String apiBaseUrl) {
            this.apiBaseUrl = apiBaseUrl;
        }

        public int getMaxDiffBytes() {
            return maxDiffBytes;
        }

        public void setMaxDiffBytes(int maxDiffBytes) {
            this.maxDiffBytes = maxDiffBytes;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        public boolean isConfigured() {
            return appId != null && !appId.isBlank()
                    && webhookSecret != null && !webhookSecret.isBlank()
                    && ((privateKey != null && !privateKey.isBlank()) || (privateKeyPath != null && !privateKeyPath.isBlank()));
        }
    }

    public static class ContextEngine {
        private int maxFiles = 30;
        private int maxFileSizeBytes = 256 * 1024; // 256 KB max per individual file
        private int maxTotalContextBytes = 1024 * 1024; // 1 MB total context budget
        private int maxRetrievedLines = 3000;
        private int surroundingContextLines = 25;

        public int getMaxFiles() {
            return maxFiles;
        }

        public void setMaxFiles(int maxFiles) {
            this.maxFiles = maxFiles;
        }

        public int getMaxFileSizeBytes() {
            return maxFileSizeBytes;
        }

        public void setMaxFileSizeBytes(int maxFileSizeBytes) {
            this.maxFileSizeBytes = maxFileSizeBytes;
        }

        public int getMaxTotalContextBytes() {
            return maxTotalContextBytes;
        }

        public void setMaxTotalContextBytes(int maxTotalContextBytes) {
            this.maxTotalContextBytes = maxTotalContextBytes;
        }

        public int getMaxRetrievedLines() {
            return maxRetrievedLines;
        }

        public void setMaxRetrievedLines(int maxRetrievedLines) {
            this.maxRetrievedLines = maxRetrievedLines;
        }

        public int getSurroundingContextLines() {
            return surroundingContextLines;
        }

        public void setSurroundingContextLines(int surroundingContextLines) {
            this.surroundingContextLines = surroundingContextLines;
        }
    }

    public static class AgentConfig {
        private boolean enabled = true;
        private int timeoutSeconds = 30;
        private int corePoolSize = 2;
        private int maxPoolSize = 8;
        private int queueCapacity = 50;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public int getCorePoolSize() {
            return corePoolSize;
        }

        public void setCorePoolSize(int corePoolSize) {
            this.corePoolSize = corePoolSize;
        }

        public int getMaxPoolSize() {
            return maxPoolSize;
        }

        public void setMaxPoolSize(int maxPoolSize) {
            this.maxPoolSize = maxPoolSize;
        }

        public int getQueueCapacity() {
            return queueCapacity;
        }

        public void setQueueCapacity(int queueCapacity) {
            this.queueCapacity = queueCapacity;
        }
    }

    public static class LlmConfig {
        private String baseUrl = "http://127.0.0.1:1234/v1";
        private String model = "qwen2.5-coder-7b-instruct";
        private String apiKey;
        private int timeoutSeconds = 60;
        private double temperature = 0.1;
        private int maxTokens = 2048;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = model;
        }

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public double getTemperature() {
            return temperature;
        }

        public void setTemperature(double temperature) {
            this.temperature = temperature;
        }

        public int getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
        }
    }
}
