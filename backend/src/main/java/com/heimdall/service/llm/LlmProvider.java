package com.heimdall.service.llm;

import java.util.concurrent.CompletableFuture;

public interface LlmProvider {

    /**
     * Executes a chat completion against the underlying AI inference engine.
     *
     * @param systemPrompt System instructions guiding role, boundaries, and schema.
     * @param userPrompt Bounded context and evaluation request.
     * @return CompletableFuture resolving to the raw model completion string (expected JSON).
     */
    CompletableFuture<String> chatCompletion(String systemPrompt, String userPrompt);

    /**
     * Checks if the underlying inference service is currently responsive.
     */
    boolean isAvailable();
}
