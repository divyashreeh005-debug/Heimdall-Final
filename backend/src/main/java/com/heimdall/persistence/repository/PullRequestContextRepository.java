package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.PullRequestContextEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PullRequestContextRepository extends JpaRepository<PullRequestContextEntity, UUID> {
    Optional<PullRequestContextEntity> findByJob_Id(UUID jobId);
    Optional<PullRequestContextEntity> findByRepository_IdAndPrNumber(UUID repositoryId, Integer prNumber);
}
