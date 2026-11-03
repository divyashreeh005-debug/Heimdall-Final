package com.heimdall.service.verification;

import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.service.agent.ReviewFinding;
import java.util.List;

public interface VerificationGuard {

    VerificationResult verify(ReviewFinding finding, VerificationContext context);

    VerificationResult verify(ReviewFindingEntity findingEntity, VerificationContext context);

    List<VerificationResult> verifyAll(List<ReviewFinding> findings, VerificationContext context);
}
