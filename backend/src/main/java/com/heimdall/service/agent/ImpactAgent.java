package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.common.AgentType;
import com.heimdall.service.llm.LlmProvider;
import org.springframework.stereotype.Component;

/**
 * Impact Agent — detects breaking changes, affected callers, and nullability
 * regressions in pull request changes.
 *
 * <p>All inference orchestration, grounding validation, and error handling are
 * inherited from {@link AbstractLlmReviewAgent}.
 */
@Component
public class ImpactAgent extends AbstractLlmReviewAgent {

    public static final String AGENT_ID = "impact-agent";

    public ImpactAgent(LlmProvider llmProvider, ObjectMapper objectMapper) {
        super(llmProvider, objectMapper);
    }

    @Override
    public String getAgentId() {
        return AGENT_ID;
    }

    @Override
    public AgentType getAgentType() {
        return AgentType.IMPACT;
    }

    @Override
    protected String getSystemPrompt() {
        return ImpactPrompt.SYSTEM_PROMPT;
    }

    public Class<ImpactFindingsResponse> getResultSchemaClass() {
        return ImpactFindingsResponse.class;
    }
}
