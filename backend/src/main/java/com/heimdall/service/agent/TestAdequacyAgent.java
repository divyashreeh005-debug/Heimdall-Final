package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.common.AgentType;
import com.heimdall.service.llm.LlmProvider;
import org.springframework.stereotype.Component;

/**
 * Test Adequacy Agent — detects missing unit tests, untested edge cases,
 * mocking anti-patterns, and coverage gaps around changed code in pull request
 * changes.
 *
 * <p>All inference orchestration, grounding validation, and error handling are
 * inherited from {@link AbstractLlmReviewAgent}.
 */
@Component
public class TestAdequacyAgent extends AbstractLlmReviewAgent {

    public static final String AGENT_ID = "test-adequacy-agent";

    public TestAdequacyAgent(LlmProvider llmProvider, ObjectMapper objectMapper) {
        super(llmProvider, objectMapper);
    }

    @Override
    public String getAgentId() {
        return AGENT_ID;
    }

    @Override
    public AgentType getAgentType() {
        return AgentType.TEST_ADEQUACY;
    }

    @Override
    protected String getSystemPrompt() {
        return TestAdequacyPrompt.SYSTEM_PROMPT;
    }

    public Class<TestFindingsResponse> getResultSchemaClass() {
        return TestFindingsResponse.class;
    }
}
