package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.PullRequestContextEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PullRequestContextRepository extends JpaRepository<PullRequestContextEntity, UUID> {
    Optional<PullRequestContextEntity> findByJob_Id(UUID jobId);

    Optional<PullRequestContextEntity> findByRepository_IdAndPrNumber(UUID repositoryId, Integer prNumber);

    @Modifying
    @Query("DELETE FROM PullRequestContextEntity c WHERE c.job.id = :jobId")
    void deleteByJobId(@Param("jobId") UUID jobId);
}
