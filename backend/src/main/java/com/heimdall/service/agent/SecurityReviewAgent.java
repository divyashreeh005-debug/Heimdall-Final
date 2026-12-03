package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.common.AgentType;
import com.heimdall.service.llm.LlmProvider;
import org.springframework.stereotype.Component;

/**
 * Security Review Agent — detects security vulnerabilities, insecure patterns,
 * credential exposure, injection risks and broken access control in pull request
 * changes.
 *
 * <p>This agent contains no HTTP client logic, retry logic, timeout handling or
 * prompt-building logic of its own.  All inference orchestration is inherited
 * from {@link AbstractLlmReviewAgent}.
 */
@Component
public class SecurityReviewAgent extends AbstractLlmReviewAgent {

    public static final String AGENT_ID = "security-review-agent";

    public SecurityReviewAgent(LlmProvider llmProvider, ObjectMapper objectMapper) {
        super(llmProvider, objectMapper);
    }

    @Override
    public String getAgentId() {
        return AGENT_ID;
    }

    @Override
    public AgentType getAgentType() {
        return AgentType.SECURITY;
    }

    @Override
    protected String getSystemPrompt() {
        return SecurityFindingPrompt.SYSTEM_PROMPT;
    }

    /**
     * Returns the POJO class that the raw model JSON is expected to conform to.
     * Not currently called by the base class (which uses tree-based parsing),
     * but provided so callers or future infrastructure can deserialize the
     * response into a typed object for additional validation.
     */
    public Class<SecurityFindingsResponse> getResultSchemaClass() {
        return SecurityFindingsResponse.class;
    }
}
