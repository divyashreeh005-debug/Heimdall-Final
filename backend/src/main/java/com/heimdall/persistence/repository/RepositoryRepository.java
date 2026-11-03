package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.RepositoryEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RepositoryRepository extends JpaRepository<RepositoryEntity, UUID> {
    Optional<RepositoryEntity> findByGithubRepoId(Long githubRepoId);
    Optional<RepositoryEntity> findByFullName(String fullName);
    java.util.List<RepositoryEntity> findByInstallationId(Long installationId);
    java.util.List<RepositoryEntity> findByInstallationIdAndActiveTrue(Long installationId);
    java.util.List<RepositoryEntity> findByInstallationIdInAndActiveTrue(java.util.Collection<Long> installationIds);
}
