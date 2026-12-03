package com.heimdall.service;

import com.heimdall.api.dto.AnalyticsSummaryDto;
import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.RiskAssessmentEntity;
import com.heimdall.persistence.entity.UserGitHubInstallationEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.FindingVerificationRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.RiskAssessmentRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.security.AuthorizationService;
import com.heimdall.service.risk.RiskDecision;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalyticsService {

    private final ReviewJobRepository jobRepository;
    private final ReviewFindingRepository findingRepository;
    private final FindingVerificationRepository verificationRepository;
    private final AgentExecutionRepository executionRepository;
    private final RiskAssessmentRepository riskAssessmentRepository;
    private final UserGitHubInstallationRepository userInstallationRepository;
    private final AuthorizationService authorizationService;

    public AnalyticsService(
            ReviewJobRepository jobRepository,
            ReviewFindingRepository findingRepository,
            FindingVerificationRepository verificationRepository,
            AgentExecutionRepository executionRepository,
            RiskAssessmentRepository riskAssessmentRepository,
            UserGitHubInstallationRepository userInstallationRepository,
            AuthorizationService authorizationService) {
        this.jobRepository = jobRepository;
        this.findingRepository = findingRepository;
        this.verificationRepository = verificationRepository;
        this.executionRepository = executionRepository;
        this.riskAssessmentRepository = riskAssessmentRepository;
        this.userInstallationRepository = userInstallationRepository;
        this.authorizationService = authorizationService;
    }

    @Transactional(readOnly = true)
    public AnalyticsSummaryDto getSummary() {
        var principal = authorizationService.getCurrentPrincipal();
        List<ReviewJobEntity> jobs;
        if (principal == null || principal.getUserId() == null) {
            jobs = List.of();
        } else {
            List<Long> installationIds = userInstallationRepository
                    .findByUserIdAndStatus(principal.getUserId(), "ACTIVE")
                    .stream()
                    .map(UserGitHubInstallationEntity::getInstallationId)
                    .toList();
            if (installationIds.isEmpty()) {
                jobs = List.of();
            } else {
                jobs = jobRepository.findVisibleJobsForUser(
                        principal.getUserId(), installationIds, Pageable.unpaged());
            }
        }

        Set<UUID> visibleJobIds = jobs.stream()
                .map(ReviewJobEntity::getId)
                .collect(Collectors.toSet());

        List<ReviewFindingEntity> findings = visibleJobIds.isEmpty()
                ? List.of()
                : visibleJobIds.stream()
                        .flatMap(jobId -> findingRepository.findByJobId(jobId).stream())
                        .toList();

        List<FindingVerificationEntity> verifications = visibleJobIds.isEmpty()
                ? List.of()
                : visibleJobIds.stream()
                        .flatMap(jobId -> verificationRepository.findByJobId(jobId).stream())
                        .toList();

        List<AgentExecutionEntity> executions = visibleJobIds.isEmpty()
                ? List.of()
                : visibleJobIds.stream()
                        .flatMap(jobId -> executionRepository.findByJobId(jobId).stream())
                        .toList();

        List<RiskAssessmentEntity> assessments = visibleJobIds.isEmpty()
                ? List.of()
                : visibleJobIds.stream()
                        .map(riskAssessmentRepository::findByJobIdAndIsCurrentTrue)
                        .flatMap(Optional::stream)
                        .toList();

        long total = jobs.size();
        long completed = jobs.stream().filter(j -> j.getStatus() == JobStatus.COMPLETED).count();
        long failed = jobs.stream().filter(j -> j.getStatus() == JobStatus.FAILED).count();

        double avgDuration = jobs.stream()
                .filter(j -> j.getCompletedAt() != null && j.getUpdatedAt() != null)
                .mapToLong(j -> {
                    var start = j.getCreatedAt();
                    var end = j.getCompletedAt();
                    if (start == null || end == null) {
                        return 0L;
                    }
                    long diff = Math.max(0L, Duration.between(start, end).toMillis());
                    // Cap at 5 minutes (300,000 ms) to filter out jobs left running overnight during dev
                    return Math.min(diff, 300_000L);
                })
                .average()
                .orElse(0.0);

        Map<String, Long> severityMap = findings.stream()
                .filter(f -> f.getSeverity() != null)
                .collect(Collectors.groupingBy(f -> f.getSeverity().name(), Collectors.counting()));

        Map<String, Long> agentMap = findings.stream()
                .filter(f -> f.getAgentType() != null)
                .collect(Collectors.groupingBy(f -> f.getAgentType().name(), Collectors.counting()));

        List<AnalyticsSummaryDto.DailyActivity> history = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ISO_LOCAL_DATE;
        LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
        for (int i = 6; i >= 0; i--) {
            LocalDate date = todayUtc.minusDays(i);
            String dateStr = date.format(fmt);
            long dailyJobs = jobs.stream()
                    .filter(j -> j.getCreatedAt() != null && j.getCreatedAt().toString().startsWith(dateStr))
                    .count();
            long dailyFindings = findings.stream()
                    .filter(f -> f.getCreatedAt() != null && f.getCreatedAt().toString().startsWith(dateStr))
                    .count();
            history.add(new AnalyticsSummaryDto.DailyActivity(dateStr, dailyJobs, dailyFindings));
        }

        Set<UUID> verifiedFindingIds = verifications.stream()
                .filter(v -> v.getFinding() != null && v.getFinding().getId() != null)
                .map(v -> v.getFinding().getId())
                .collect(Collectors.toSet());

        long totalFindings = Math.max(findings.size(), verifications.size());
        long verifiedFindings = verifications.stream()
                .filter(v -> v.getStatus() == VerificationStatus.VERIFIED)
                .count();
        long rejectedFromVerifications = verifications.stream()
                .filter(v -> v.getStatus() == VerificationStatus.REJECTED)
                .count();
        long rejectedWithoutVerification = findings.stream()
                .filter(f -> !verifiedFindingIds.contains(f.getId()))
                .filter(f -> f.getVerificationStatus() == VerificationStatus.REJECTED)
                .count();
        long rejectedFindings = rejectedFromVerifications + rejectedWithoutVerification;
        long unverifiedFromVerifications = verifications.stream()
                .filter(v -> v.getStatus() == VerificationStatus.UNVERIFIED)
                .count();
        long unverifiedWithoutVerification = Math.max(0L, totalFindings - verifications.size() - rejectedWithoutVerification);
        long unverifiedFindings = unverifiedFromVerifications + unverifiedWithoutVerification;
        double hallucinationRate = totalFindings > 0 ? (rejectedFindings * 100.0) / totalFindings : 0.0;

        Map<String, AnalyticsSummaryDto.AgentPerformanceMetrics> agentPerformance = executions.stream()
                .filter(e -> e.getAgentType() != null)
                .collect(Collectors.groupingBy(
                        e -> e.getAgentType().name(),
                        LinkedHashMap::new,
                        Collectors.collectingAndThen(Collectors.toList(), list -> {
                            long totalRuns = list.size();
                            long successRuns = list.stream()
                                    .filter(e -> e.getStatus() == AgentExecutionStatus.SUCCESS)
                                    .count();
                            double avgMs = list.stream()
                                    .filter(e -> e.getDurationMs() != null)
                                    .mapToLong(AgentExecutionEntity::getDurationMs)
                                    .average()
                                    .orElse(0.0);
                            return new AnalyticsSummaryDto.AgentPerformanceMetrics(totalRuns, successRuns, avgMs);
                        })));

        Map<String, Long> riskDecisions = new LinkedHashMap<>();
        for (RiskDecision decision : RiskDecision.values()) {
            riskDecisions.put(decision.name(), 0L);
        }
        for (RiskAssessmentEntity assessment : assessments) {
            if (assessment.getDecision() != null) {
                riskDecisions.merge(assessment.getDecision().name(), 1L, Long::sum);
            }
        }

        return new AnalyticsSummaryDto(
                total,
                completed,
                failed,
                avgDuration,
                severityMap,
                agentMap,
                history,
                totalFindings,
                verifiedFindings,
                unverifiedFindings,
                rejectedFindings,
                hallucinationRate,
                agentPerformance,
                riskDecisions);
    }
}
