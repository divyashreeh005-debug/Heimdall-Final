package com.heimdall.persistence.repository;

import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ReviewFindingRepository extends JpaRepository<ReviewFindingEntity, UUID> {

    List<ReviewFindingEntity> findByJobId(UUID jobId);

    List<ReviewFindingEntity> findByExecutionId(UUID executionId);

    List<ReviewFindingEntity> findByJobIdAndAgentType(UUID jobId, AgentType agentType);

    List<ReviewFindingEntity> findByJobIdAndSeverity(UUID jobId, FindingSeverity severity);

    List<ReviewFindingEntity> findByJobIdAndSeverityAndAgentType(UUID jobId, FindingSeverity severity,
            AgentType agentType);

    @Modifying
    @Query("DELETE FROM ReviewFindingEntity f WHERE f.job.id = :jobId")
    void deleteByJobId(@Param("jobId") UUID jobId);
}
