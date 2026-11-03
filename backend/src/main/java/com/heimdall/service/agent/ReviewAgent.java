package com.heimdall.service.agent;

import com.heimdall.common.AgentType;
import java.util.concurrent.CompletableFuture;

public interface ReviewAgent {

    /**
     * Unique stable identifier of this agent instance (e.g., "security-sast-agent", "bug-analyzer").
     */
    String getAgentId();

    /**
     * The category of analysis this agent performs.
     */
    AgentType getAgentType();

    /**
     * Executes the review asynchronously given the bounded context slice.
     * The agent MUST NOT access or modify orchestration or persistence lifecycle directly.
     */
    CompletableFuture<AgentResult> execute(AgentInput input);
}
