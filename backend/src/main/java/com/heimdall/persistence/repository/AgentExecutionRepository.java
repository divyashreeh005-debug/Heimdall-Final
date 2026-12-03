package com.heimdall.persistence.repository;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AgentExecutionRepository extends JpaRepository<AgentExecutionEntity, UUID> {

    List<AgentExecutionEntity> findByJobId(UUID jobId);

    Optional<AgentExecutionEntity> findByJobIdAndAgentId(UUID jobId, String agentId);

    @Modifying
    @Query("""
                UPDATE AgentExecutionEntity e
                SET e.status = :status,
                    e.completedAt = :completedAt,
                    e.durationMs = :durationMs,
                    e.errorMessage = :errorMessage,
                    e.findingsCount = :findingsCount
                WHERE e.id = :id AND e.status = :expectedStatus
            """)
    int updateExecutionIfStatusMatches(
            @Param("id") UUID id,
            @Param("status") AgentExecutionStatus status,
            @Param("completedAt") Instant completedAt,
            @Param("durationMs") Long durationMs,
            @Param("errorMessage") String errorMessage,
            @Param("findingsCount") int findingsCount,
            @Param("expectedStatus") AgentExecutionStatus expectedStatus);

    @Modifying
    @Query("DELETE FROM AgentExecutionEntity a WHERE a.job.id = :jobId")
    void deleteByJobId(@Param("jobId") UUID jobId);
}
