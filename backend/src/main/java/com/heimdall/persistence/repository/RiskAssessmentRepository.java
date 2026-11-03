package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.RiskAssessmentEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface RiskAssessmentRepository extends JpaRepository<RiskAssessmentEntity, UUID> {

    Optional<RiskAssessmentEntity> findByJobIdAndIsCurrentTrue(UUID jobId);

    List<RiskAssessmentEntity> findByJobIdOrderByAssessedAtDesc(UUID jobId);

    List<RiskAssessmentEntity> findByRepositoryIdOrderByAssessedAtDesc(UUID repositoryId);

    @Modifying
    @Query("UPDATE RiskAssessmentEntity r SET r.isCurrent = false WHERE r.job.id = :jobId AND r.isCurrent = true")
    int archiveCurrentForJob(@Param("jobId") UUID jobId);
}
