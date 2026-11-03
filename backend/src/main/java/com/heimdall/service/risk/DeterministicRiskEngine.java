package com.heimdall.service.risk;

import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import java.util.List;
import java.util.Optional;

public interface DeterministicRiskEngine {

    String ENGINE_VERSION = "1.0.0";

    RiskAssessmentResult evaluate(
            ReviewJobEntity job,
            PullRequestEntity pr,
            Optional<PullRequestContextEntity> contextOpt,
            List<AgentExecutionEntity> executions,
            List<ReviewFindingEntity> findings,
            List<FindingVerificationEntity> verifications
    );
}
