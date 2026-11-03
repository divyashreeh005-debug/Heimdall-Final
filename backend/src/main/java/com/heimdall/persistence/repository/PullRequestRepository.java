package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PullRequestRepository extends JpaRepository<PullRequestEntity, UUID> {
    Optional<PullRequestEntity> findByRepositoryAndPrNumber(RepositoryEntity repository, Integer prNumber);
    Optional<PullRequestEntity> findByRepository_IdAndPrNumber(UUID repositoryId, Integer prNumber);
}
